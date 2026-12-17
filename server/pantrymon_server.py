"""Self-hosted Pantrymon sync server (Python 3.12 standard library only).

Protocol (identical to the in-app peer server): POST /sync with an HMAC-signed JSON
state (see docs/superpowers/specs/2026-12-17-sync-and-quick-add-design.md); GET /health.
"""
import hashlib
import hmac
import json
import os
import sqlite3
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

TOMBSTONE_TTL_MS = 60 * 24 * 60 * 60 * 1000
MAX_BODY = 5 * 1024 * 1024
WINDOW_MS = 300_000
DATASETS = ("pantry", "shopping")


def merge(a: dict, b: dict, now_ms: int) -> dict:
    """Per-item last-write-wins; larger timestamp wins, tombstone wins ties."""
    out = {"v": 1, "device": "", "pantry": [], "shopping": [], "tombstones": []}
    tombstones = []
    for ds in DATASETS:
        best = {}  # id -> (timestamp, is_tombstone, payload)
        for st in (a, b):
            for item in st.get(ds, []):
                cur = best.get(item["id"])
                if cur is None or item["updatedAt"] > cur[0]:
                    best[item["id"]] = (item["updatedAt"], False, item)
        for st in (a, b):
            for t in st.get("tombstones", []):
                if t["dataset"] != ds:
                    continue
                cur = best.get(t["id"])
                if cur is None or t["at"] >= cur[0]:
                    best[t["id"]] = (t["at"], True, t)
        for _id in sorted(best):
            at, is_tomb, payload = best[_id]
            if not is_tomb:
                out[ds].append(payload)
            elif at >= now_ms - TOMBSTONE_TTL_MS:
                tombstones.append(payload)
    out["tombstones"] = sorted(tombstones, key=lambda t: (t["dataset"], t["id"]))
    return out


def sign(key: bytes, ts_ms: int, body: bytes) -> str:
    return hmac.new(key, str(ts_ms).encode() + b"." + body, hashlib.sha256).hexdigest()


def verify(key: bytes, ts_ms: int, body: bytes, sig: str, now_ms: int) -> str:
    if not hmac.compare_digest(sign(key, ts_ms, body), (sig or "").lower()):
        return "bad_signature"
    return "clock_skew" if abs(now_ms - ts_ms) > WINDOW_MS else "ok"


class Store:
    def __init__(self, path: str):
        os.makedirs(os.path.dirname(os.path.abspath(path)), exist_ok=True)
        self.lock = threading.Lock()
        self.db = sqlite3.connect(path, check_same_thread=False)
        self.db.execute("CREATE TABLE IF NOT EXISTS households (hh TEXT PRIMARY KEY, key BLOB NOT NULL, state TEXT NOT NULL)")
        self.db.commit()

    def get(self, hh: str):
        row = self.db.execute("SELECT key, state FROM households WHERE hh = ?", (hh,)).fetchone()
        return (bytes(row[0]), json.loads(row[1])) if row else None

    def save(self, hh: str, key: bytes, state: dict) -> None:
        self.db.execute(
            "INSERT INTO households(hh, key, state) VALUES (?,?,?) ON CONFLICT(hh) DO UPDATE SET state = excluded.state",
            (hh, key, json.dumps(state)),
        )
        self.db.commit()


def make_server(host: str, port: int, db_path: str) -> ThreadingHTTPServer:
    store = Store(db_path)

    class Handler(BaseHTTPRequestHandler):
        def log_message(self, fmt, *args):  # keep logs quiet and free of household ids
            pass

        def _reply(self, code: int, body: bytes = b"", headers: dict | None = None, ctype="text/plain"):
            self.send_response(code)
            self.send_header("Content-Type", ctype)
            self.send_header("Content-Length", str(len(body)))
            for k, v in (headers or {}).items():
                self.send_header(k, v)
            self.end_headers()
            self.wfile.write(body)

        def do_GET(self):
            if self.path == "/health":
                self._reply(200, b"ok")
            else:
                self._reply(404, b"not found")

        def do_POST(self):
            if self.path != "/sync":
                return self._reply(404, b"not found")
            length = int(self.headers.get("Content-Length") or 0)
            if length > MAX_BODY:
                return self._reply(413, b"too large")
            body = self.rfile.read(length)
            hh = self.headers.get("X-Pantrymon-Household", "")
            try:
                ts = int(self.headers.get("X-Pantrymon-Ts", ""))
            except ValueError:
                return self._reply(401, b"unauthorized")
            sig = self.headers.get("X-Pantrymon-Sig", "")
            now = int(time.time() * 1000)
            with store.lock:
                known = store.get(hh) if hh else None
                if known:
                    key, current = known
                else:
                    key_hex = self.headers.get("X-Pantrymon-Key")
                    try:
                        key = bytes.fromhex(key_hex) if key_hex else None
                    except ValueError:
                        key = None
                    if not key or hashlib.sha256(key).hexdigest() != hh:
                        return self._reply(401, b"unauthorized")
                    current = {"v": 1, "pantry": [], "shopping": [], "tombstones": []}
                result = verify(key, ts, body, sig, now)
                if result == "bad_signature":
                    return self._reply(401, b"unauthorized")
                if result == "clock_skew":
                    return self._reply(409, b"clock skew")
                try:
                    remote = json.loads(body)
                    if remote.get("v") != 1:
                        raise ValueError("version")
                    merged = merge(current, remote, now)
                except (ValueError, KeyError, TypeError, AttributeError):
                    return self._reply(400, b"bad request")
                merged["device"] = "server"
                store.save(hh, key, merged)
            out = json.dumps(merged, separators=(",", ":"), ensure_ascii=False).encode("utf-8")
            self._reply(200, out, {"X-Pantrymon-Ts": str(now), "X-Pantrymon-Sig": sign(key, now, out)}, "application/json")

    return ThreadingHTTPServer((host, port), Handler)


def main() -> None:
    port = int(os.environ.get("PANTRYMON_PORT", "8765"))
    db = os.environ.get("PANTRYMON_DB", "/data/pantrymon.db")
    server = make_server("0.0.0.0", port, db)
    print(f"Pantrymon sync server listening on :{port} (db: {db})", flush=True)
    server.serve_forever()


if __name__ == "__main__":
    main()
