# Pantrymon sync server (optional, self-hosted)

A tiny server (Python 3.12 standard library only) that lets your devices sync pantry and
shopping list even when they are not on the same Wi-Fi. No account, no cloud: it only
stores the merged state per household in a SQLite file.

```bash
cd server
docker compose up -d --build        # listens on :8765, data in the pantrymon-data volume
# or without Docker:
PANTRYMON_DB=./pantrymon.db python3 pantrymon_server.py
```

In the app: Settings → Sync → enable, create or join a household, enter
`http://<server-ip>:8765` as server URL.

**Security.** Requests are HMAC-signed with a key derived from the household code; the server
never sees the code. It does store the derived key and the data unencrypted, and traffic is plain
HTTP unless you put the server behind a TLS reverse proxy (recommended when it is reachable from the
internet). Anyone who can read the key in transit could impersonate the household.

**Tests.** `python3 -I -m unittest discover -s server/tests`
