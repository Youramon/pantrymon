# Design: Haushalts-Sync (WLAN + Self-Host-Server) und Schnell-Hinzufügen

Datum: 2026-12-17 · Status: vom Nutzer freigegeben (Ansatz und Umfang; Server von Anfang an dabei)

## 1. Schnell-Hinzufügen in der Einkaufsliste

**Ist-Stand:** `ShoppingScreen` hat die Eingabekarte (Textfeld, „Sprache", „KI-Erkennung") und rechts einen reinen Icon-Button „+" (`vm.addQuickManual`). Enter auf der Tastatur fügt ebenfalls hinzu. Hinzugefügt wird ohne Menge, danach per Tippen editierbar. Die Funktion existiert also schon, ist aber als reines Icon leicht zu übersehen.

**Änderung (klein):** Button mit Text „Hinzufügen" (de) / „Add" (en) neben dem Icon, `contentDescription` gesetzt, Textfeld behält Enter-Aktion. Ein UI-Test (Robolectric, `AppUiTest`-Stil) prüft: Text eintippen → Button → Eintrag in der Liste ohne Menge.

## 2. Sync

### Zweck
Mehrere Geräte eines Haushalts sollen **Vorrat und Einkaufsliste** teilen, ohne Cloud-Backend und ohne laufende Kosten. Vorbild ist OpenCook (oliexdev/openCook): Handy↔Handy im WLAN, optional ein selbst gehosteter Server mit demselben Protokoll.

### Ziele
- Vorrat und Einkaufsliste konvergieren auf allen Geräten, auch nach Offline-Phasen und in beliebiger Treffreihenfolge.
- Funktioniert ohne Server (WLAN) und mit Server (auch unterwegs); beides gleichzeitig möglich.
- Kein Account, keine Cloud; Pairing über einen Haushalts-Code.
- App bleibt vollständig offline nutzbar; Sync ist abschaltbar und standardmäßig aus.

### Nicht-Ziele
Rezepte, Chat, Wochenplan, Einstellungen, API-Keys werden nicht synchronisiert. Kein Hintergrunddienst bei geschlossener App, kein QR-Code, keine Verschlüsselung der Nutzdaten im LAN (nur Authentifizierung), keine Duplikat-Zusammenführung gleichnamiger Einträge, die auf zwei Geräten offline unabhängig angelegt wurden.

### Anti-Ziele
Sync darf nie lokale Daten stillschweigend verlieren (kein „Remote überschreibt alles"); ein fehlgeschlagener Sync darf die App nicht beeinträchtigen.

### Ansätze
1. **OpenCook-getreu:** Nachrichtenlog pro Feld mit Hybrid Logical Clock, Merkle-Baum. Sehr robust, aber großer Umbau der Repositories und für wenige hundert Einträge überdimensioniert.
2. **Zustandsbasiert, pro Eintrag Last-Write-Wins mit Tombstones (gewählt).** Die Repositories arbeiten ohnehin mit „ganze Liste transformieren" (`updateAll`) und jedes Item hat UUID und `updatedAt`. Austausch: Zustand (Items + Tombstones) wird verschickt, pro ID gewinnt der neuere Zeitstempel. Wenig Eingriff, leicht testbar.
3. **Dateibasiert (Syncthing):** JSON-Export in einen überwachten Ordner. Braucht Fremd-App, Konflikte schwer lösbar.

**Abweichung zur Ankündigung:** Ich hatte „pro Feld" gesagt. Pro **Eintrag** ist einfacher und passt zur Datenschicht; Preis: bearbeiten zwei Geräte gleichzeitig *verschiedene* Felder desselben Eintrags, gewinnt der später gespeicherte Eintrag komplett.

### Merge-Regel (Kern, rein funktional)
Pro `(dataset, id)` gibt es entweder ein lebendes Item (Zeitstempel = `updatedAtEpochMs`) oder einen Tombstone (Zeitstempel = `deletedAtEpochMs`). Es gewinnt der größere Zeitstempel; bei Gleichstand gewinnt der Tombstone. Ein später bearbeiteter Eintrag „lebt wieder auf". Datasets: `pantry`, `shopping`. Annahme: Uhren der Haushaltsgeräte laufen ungefähr richtig (Limitation, dokumentiert).

### Datenmodell
- Room v3→v4: Tabelle `sync_tombstones(dataset TEXT, id TEXT, deletedAtEpochMs INTEGER, PRIMARY KEY(dataset,id))` mit Migration und Schema-Export. Tombstones älter als 60 Tage werden beim Sync entfernt.
- `RoomPantryDataSource`/`RoomShoppingDataSource`: Entfernen in `updateAll`/`replaceAll` schreibt Tombstones in derselben Transaktion; ein Item, das wieder auftaucht, löscht seinen Tombstone.
- Sync-Anwendung schreibt über eigene DAO-Methoden **ohne** Tombstone-Erzeugung und behält fremde `updatedAt`.
- Einstellungen: `syncEnabled`, `deviceId` (UUID), `serverUrl`, `manualPeers` im SettingsStore; der **Haushalts-Code** (Geheimnis) im verschlüsselten `ApiKeyStore`.

### Protokoll (identisch für Peer und Server)
`POST /sync`, JSON, Header `X-Pantrymon-Ts` (ms), `X-Pantrymon-Sig` = HMAC-SHA256(Haushalts-Code, `ts + "." + body`) hex; Zeitfenster ±5 min gegen Replay. Der Code selbst wird nie gesendet.
Request: `{ "device": "<uuid>", "pantry": [...], "shopping": [...], "tombstones": [{"dataset","id","at"}] }` (kompletter lokaler Zustand).
Response: Merge-Ergebnis in gleicher Form (Gegenseite hat gemerged und gespeichert). Der Client wendet das Ergebnis lokal an. Bei unbekannter Signatur: HTTP 401. `GET /health` ohne Auth für Erreichbarkeitstest.
Item-JSON entspricht den Entity-Feldern (siehe `PantryItemEntity`/`ShoppingItemEntity`), Version-Feld `v: 1` im Request.

### Transport und Trigger
- **Peer-Server:** NanoHTTPD (klein, ohne Ktor-Ballast) auf zufälligem Port, nur aktiv wenn Sync an, App im Vordergrund und WLAN vorhanden. Bewirbt `_pantrymon._tcp` per NsdManager mit TXT `hh=<erste 8 Hex von SHA-256(Code)>`, damit nur Geräte des eigenen Haushalts angesprochen werden.
- **Client:** Entdeckte Peers, manuelle Peers (`ip:port`) und die Server-URL werden nacheinander angesprochen. Trigger: App-Start/Resume, Änderung lokaler Daten (Debounce 3 s), alle 60 s im Vordergrund, Knopf „Jetzt synchronisieren". Fehler eines Ziels werden geschützt übersprungen.
- Anwendung von Remote-Daten löst selbst keinen weiteren Sync aus (kein Ping-Pong).
- Manifest: `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE`, `CHANGE_WIFI_MULTICAST_STATE`; Klartext-HTTP nur für private Netze/Server-URL per `networkSecurityConfig`.

### Self-Host-Server
`server/` im Repo: Python-3.12-Standardbibliothek (`http.server` + `sqlite3`), keine Fremdpakete, `Dockerfile` und `docker-compose.yml`, Daten in einem Volume. Ein Server bedient mehrere Haushalte. Dieselbe Merge-Regel in Python, geprüft gegen dieselben Testvektoren (`server/tests/vectors.json`) wie die Kotlin-Tests.

*Authentifizierung (mein Call):* Die App leitet `key = SHA-256("pantrymon-sync-v1:" + Code)` ab und signiert mit `key` (siehe Protokoll). Der Haushalt wird durch `hh = SHA-256(key)` (Header `X-Pantrymon-Household`) identifiziert. Beim ersten gültig signierten Request eines unbekannten `hh` registriert der Server `key` (Header `X-Pantrymon-Key`, nur in diesem ersten Request); danach prüft er nur noch die HMAC. Der Server kennt den Code also nie, aber wer den Key im Klartext mitliest, könnte sich als Haushalt ausgeben. Empfehlung im README: Server hinter einen TLS-Proxy stellen. Peers im LAN prüfen dieselbe HMAC mit ihrem eigenen `key`.

### UI
Neuer Eintrag „Synchronisierung" in den Einstellungen: Schalter, Haushalt anlegen (Code wird erzeugt, kopier-/teilbar) oder beitreten (Code eingeben), Server-URL, manuelle Peers, Status (letzter Sync, gefundene Geräte, letzter Fehler), Knopf „Jetzt synchronisieren". Strings de/en.

### Tests
Kotlin: Merge (Konvergenz in allen Reihenfolgen, Tombstone vs. Update, Gleichstand), Migration 3→4, Tombstones bei Löschen/`replaceAll`, Signatur/Replay, Client↔Peer-Server über localhost mit zwei Datenbanken, UI-Test der Einstellungen. Python: `unittest` mit denselben Vektoren plus HTTP-Rundlauf. Gesamtprüfung: `./gradlew :app:testDebugUnitTest :app:assembleDebug`.

### Dem Builder überlassen
Genaue Compose-Layouts, String-Formulierungen, Debounce-/Intervallwerte, Fehlertexte.
