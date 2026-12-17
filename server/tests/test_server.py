import hashlib
import hmac
import json
import os
import sys
import tempfile
import threading
import time
import unittest
import urllib.error
import urllib.request

sys.path.insert(0, os.path.join(os.path.dirname(__file__), ".."))
import pantrymon_server as srv  # noqa: E402

HERE = os.path.dirname(__file__)


def derive_key(code: str) -> bytes:
    norm = "".join(c for c in code.upper() if c.isalnum())
    return hashlib.sha256(("pantrymon-sync-v1:" + norm).encode()).digest()


def post(base, key, state, ts=None, register=False, sig_key=None, with_household=True):
    body = json.dumps(state).encode()
    ts = ts if ts is not None else int(time.time() * 1000)
    sig = hmac.new(sig_key or key, str(ts).encode() + b"." + body, hashlib.sha256).hexdigest()
    headers = {"X-Pantrymon-Ts": str(ts), "X-Pantrymon-Sig": sig, "Content-Type": "application/json"}
    if with_household:
        headers["X-Pantrymon-Household"] = hashlib.sha256(key).hexdigest()
    if register:
        headers["X-Pantrymon-Key"] = key.hex()
    req = urllib.request.Request(base + "/sync", data=body, headers=headers, method="POST")
    try:
        with urllib.request.urlopen(req, timeout=5) as r:
            return r.status, r.read(), dict(r.headers)
    except urllib.error.HTTPError as e:
        return e.code, e.read(), dict(e.headers)


def state(pantry=(), shopping=(), tombstones=()):
    return {"v": 1, "device": "t", "pantry": list(pantry), "shopping": list(shopping), "tombstones": list(tombstones)}


class MergeTest(unittest.TestCase):
    def test_merge_matches_shared_vectors(self):
        with open(os.path.join(HERE, "vectors.json")) as f:
            vectors = json.load(f)
        self.assertGreaterEqual(len(vectors), 5)
        for v in vectors:
            self.assertEqual(srv.merge(v["a"], v["b"], v["now"]), v["expected"], v["name"])
            self.assertEqual(srv.merge(v["b"], v["a"], v["now"]), v["expected"], v["name"] + " (swapped)")

    def test_sign_known_vector(self):
        key = derive_key("ABCDEFGHIJKLMNOP")
        self.assertEqual(hashlib.sha256(key).hexdigest(), "e70d5792ca18b735f3b397df3977f8c895e61ec602c7d371eaa0c5708633f9b2")
        self.assertEqual(
            srv.sign(key, 1800000000000, b'{"v":1}'),
            "23ae283aae0f6cafdd8f8c5624876beca7dbf4c2f24db592cee82434f8178cc3",
        )

    def test_verify_results(self):
        key = derive_key("ABCD-EFGH-IJKL-MNOP")
        now = 1_800_000_000_000
        sig = srv.sign(key, now, b"{}")
        self.assertEqual(srv.verify(key, now, b"{}", sig, now), "ok")
        self.assertEqual(srv.verify(key, now, b"{x}", sig, now), "bad_signature")
        old = now - 6 * 60_000
        self.assertEqual(srv.verify(key, old, b"{}", srv.sign(key, old, b"{}"), now), "clock_skew")


class ServerTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.server = srv.make_server("127.0.0.1", 0, os.path.join(self.tmp.name, "db.sqlite"))
        self.base = "http://127.0.0.1:%d" % self.server.server_address[1]
        threading.Thread(target=self.server.serve_forever, daemon=True).start()
        self.key = derive_key("ABCD-EFGH-IJKL-MNOP")

    def tearDown(self):
        self.server.shutdown()
        self.server.server_close()
        self.tmp.cleanup()

    def item(self, i, name, at):
        return {"id": i, "name": name, "addedAt": at, "updatedAt": at}

    def test_first_request_registers_household_and_response_is_signed(self):
        now = int(time.time() * 1000)
        code, body, headers = post(self.base, self.key, state([self.item("a", "Milch", now - 1000)]), register=True)
        self.assertEqual(code, 200)
        out = json.loads(body)
        self.assertEqual([p["name"] for p in out["pantry"]], ["Milch"])
        self.assertEqual(srv.verify(self.key, int(headers["X-Pantrymon-Ts"]), body, headers["X-Pantrymon-Sig"], int(time.time() * 1000)), "ok")
        # registered: later requests need no key header
        code, _, _ = post(self.base, self.key, state())
        self.assertEqual(code, 200)

    def test_unknown_household_without_key_header_401(self):
        code, _, _ = post(self.base, self.key, state())
        self.assertEqual(code, 401)

    def test_wrong_signature_401(self):
        post(self.base, self.key, state(), register=True)
        code, _, _ = post(self.base, self.key, state(), sig_key=derive_key("WXYZ-WXYZ-WXYZ-WXYZ"))
        self.assertEqual(code, 401)

    def test_register_with_mismatching_household_401(self):
        other = derive_key("WXYZ-WXYZ-WXYZ-WXYZ")
        body = json.dumps(state()).encode()
        ts = int(time.time() * 1000)
        headers = {
            "X-Pantrymon-Ts": str(ts), "X-Pantrymon-Sig": srv.sign(other, ts, body),
            "X-Pantrymon-Household": hashlib.sha256(self.key).hexdigest(), "X-Pantrymon-Key": other.hex(),
        }
        req = urllib.request.Request(self.base + "/sync", data=body, headers=headers, method="POST")
        with self.assertRaises(urllib.error.HTTPError) as cm:
            urllib.request.urlopen(req, timeout=5)
        self.assertEqual(cm.exception.code, 401)

    def test_clock_skew_409(self):
        code, _, _ = post(self.base, self.key, state(), ts=int(time.time() * 1000) - 10 * 60_000, register=True)
        self.assertEqual(code, 409)

    def test_bad_json_400(self):
        body = b"not json"
        ts = int(time.time() * 1000)
        headers = {"X-Pantrymon-Ts": str(ts), "X-Pantrymon-Sig": srv.sign(self.key, ts, body),
                   "X-Pantrymon-Household": hashlib.sha256(self.key).hexdigest(), "X-Pantrymon-Key": self.key.hex()}
        req = urllib.request.Request(self.base + "/sync", data=body, headers=headers, method="POST")
        with self.assertRaises(urllib.error.HTTPError) as cm:
            urllib.request.urlopen(req, timeout=5)
        self.assertEqual(cm.exception.code, 400)

    def test_health(self):
        with urllib.request.urlopen(self.base + "/health", timeout=5) as r:
            self.assertEqual(r.read(), b"ok")

    def test_roundtrip_two_clients_converge(self):
        now = int(time.time() * 1000)
        a = state([self.item("a", "Milch", now - 5000), self.item("b", "Reis", now - 5000)])
        post(self.base, self.key, a, register=True)
        # second client deleted "b" later and added "c"
        b = state([self.item("c", "Brot", now - 1000)], tombstones=[{"dataset": "pantry", "id": "b", "at": now - 2000}])
        code, body, _ = post(self.base, self.key, b)
        out = json.loads(body)
        self.assertEqual(sorted(p["id"] for p in out["pantry"]), ["a", "c"])
        self.assertEqual([t["id"] for t in out["tombstones"]], ["b"])
        # first client syncs again with its stale state and receives the converged one
        code, body, _ = post(self.base, self.key, a)
        self.assertEqual(sorted(p["id"] for p in json.loads(body)["pantry"]), ["a", "c"])


if __name__ == "__main__":
    unittest.main()
