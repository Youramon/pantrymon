# Haushalts-Sync und Schnell-Hinzufügen Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Vorrat und Einkaufsliste zwischen Geräten synchronisieren (WLAN-Peer und selbst gehosteter Server) und den „Hinzufügen"-Button der Einkaufsliste sichtbar machen.

**Architecture:** Zustandsbasierter Sync mit Last-Write-Wins pro Eintrag und Tombstones. Ein reiner Merge-Kern (`SyncMerge`) wird von Client, Peer-Server (NanoHTTPD in der App) und Python-Server gleichermaßen genutzt. Ein HMAC-signiertes `POST /sync` überträgt den kompletten Zustand und liefert das Merge-Ergebnis zurück.

**Tech Stack:** Kotlin, Room (v3→v4), DataStore, OkHttp, kotlinx.serialization, NanoHTTPD, Android NsdManager, Python 3.12 stdlib (`http.server`, `sqlite3`), Docker.

**Spec:** `docs/superpowers/specs/2026-12-17-sync-and-quick-add-design.md`

## Global Constraints

- Wire-Version `v: 1`; Datasets exakt `pantry` und `shopping`.
- Signatur: `HMAC-SHA256(key, ts + "." + body)` als Hex; `key = SHA-256("pantrymon-sync-v1:" + Code)`; Header `X-Pantrymon-Ts`, `X-Pantrymon-Sig`, `X-Pantrymon-Household` (= `SHA-256(key)` Hex), `X-Pantrymon-Key` nur beim ersten Request; Zeitfenster ±5 min; falsche Signatur → HTTP 401.
- Merge: größerer Zeitstempel gewinnt, bei Gleichstand der Tombstone; Tombstones älter als 60 Tage werden verworfen.
- NSD-Diensttyp `_pantrymon._tcp`, TXT `hh` = erste 8 Hex-Zeichen von `SHA-256(key)`.
- Sync standardmäßig aus; Haushalts-Code nur im verschlüsselten `ApiKeyStore`.
- Keine Fremdpakete im Python-Server. Keine Synchronisierung von Rezepten, Chat, Wochenplan, Einstellungen, API-Keys.
- Strings immer in `values/strings.xml` (en) und `values-de/strings.xml` (de).
- Verifikation am Ende: `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug`. Git im Terminal: `/run/host/usr/bin/git -c core.fileMode=false`.

## Review Focus

- Löschen auf Gerät A während Gerät B dasselbe Item offline ändert: der spätere Zeitstempel gewinnt, keiner der Zustände geht stillschweigend verloren (Task 1).
- Backup-Wiederherstellung (`replaceAll`) darf nicht alle anderen Geräte leeren, wenn Items im Backup enthalten sind; entfernte Items werden zu Tombstones (Task 2).
- Server oder Peer nicht erreichbar / 401 / Timeout: Sync meldet Fehler im Status, App und lokale Daten bleiben unverändert (Task 5).
- Uhr eines Geräts um mehrere Minuten falsch: Request wird mit klarer Fehlermeldung abgelehnt statt still zu scheitern (Task 4).
- Anwenden von Remote-Daten darf keinen neuen Sync auslösen (Ping-Pong) und keine Tombstones erzeugen (Task 2/5).

---

### Task 1: Merge-Kern und Wire-Modelle

**Files:**
- Create: `app/src/main/java/com/youramon/pantrymon/sync/SyncModels.kt`, `app/src/main/java/com/youramon/pantrymon/sync/SyncMerge.kt`
- Create: `server/tests/vectors.json` (gemeinsame Testvektoren), `app/src/test/resources/sync_vectors.json` (identische Kopie)
- Test: `app/src/test/java/com/youramon/pantrymon/SyncMergeTest.kt`

**Interfaces:**
- Produces:
  - `@Serializable data class Tombstone(val dataset: String, val id: String, val at: Long)`
  - `@Serializable data class SyncState(val v: Int = 1, val device: String = "", val pantry: List<PantryItem> = emptyList(), val shopping: List<ShoppingItem> = emptyList(), val tombstones: List<Tombstone> = emptyList())`
  - `object SyncDatasets { const val PANTRY = "pantry"; const val SHOPPING = "shopping" }`
  - `fun SyncMerge.merge(a: SyncState, b: SyncState, nowMs: Long): SyncState` als `object SyncMerge` (Datenklassen sind die bestehenden `PantryItem`/`ShoppingItem`; Zeitstempel = `updatedAt.toEpochMilli()`).
  - `PantryItem`/`ShoppingItem` bleiben unverändert.

- [ ] **Step 1: Tests schreiben** in `SyncMergeTest`: `newerUpdateWins`, `tombstoneBeatsOlderUpdate`, `updateBeatsOlderTombstone_revives`, `tieGoesToTombstone`, `mergeIsCommutativeAndIdempotent` (a∪b == b∪a, merge(m,a)==m), `oldTombstonesArePruned` (>60 Tage), `matchesSharedVectors` (liest `sync_vectors.json`: Liste von `{a, b, now, expected}` im `SyncState`-JSON).
- [ ] **Step 2: Tests laufen lassen, Fehlschlag erwarten:** `./gradlew :app:testDebugUnitTest --tests '*SyncMergeTest*'` → FAIL (Klassen fehlen).
- [ ] **Step 3: Implementieren:** `SyncMerge.merge` baut pro Dataset eine Map `id → (Zeitstempel, Item|Tombstone)` nach der Regel in Global Constraints; Ergebnis sortiert nach ID (deterministisch); Items mit gewinnendem Tombstone werden entfernt, der Tombstone bleibt (wenn jünger als 60 Tage relativ zu `nowMs`). Vektoren-JSON mit mindestens 5 Fällen schreiben, inkl. Gleichstand.
- [ ] **Step 4: Tests laufen lassen:** gleicher Befehl → PASS.
- [ ] **Step 5: Commit** `git add app/src/main/java/com/youramon/pantrymon/sync app/src/test server/tests/vectors.json && git commit -m "Add sync merge core and shared vectors"`

---

### Task 2: Tombstones in Room (v4) und Sync-Anwendung

**Files:**
- Modify: `data/db/Entities.kt` (neue `SyncTombstoneEntity`), `data/db/Daos.kt` (neuer `SyncDao`), `data/db/PantryDatabase.kt` (Version 4, `MIGRATION_3_4`, `syncDao()`), `data/PantryRepository.kt` und `data/ShoppingRepository.kt` (`RoomPantryDataSource`/`RoomShoppingDataSource`)
- Create: `data/SyncStore.kt`
- Modify: `app/schemas/.../4.json` (wird von Room erzeugt)
- Test: `app/src/test/java/com/youramon/pantrymon/SyncStoreTest.kt` (Robolectric + In-Memory-Room, Stil wie `PantryUnitsAndRepositoryTest`/`MealPlanRepositoryTest`)

**Interfaces:**
- Consumes: `SyncState`, `Tombstone`, `SyncMerge` (Task 1).
- Produces:
  - `SyncStore(db: PantryDatabase, clock: Clock = Clock.systemUTC())` mit `suspend fun snapshot(deviceId: String): SyncState` und `suspend fun apply(merged: SyncState)` (eine Transaktion; schreibt Items mit Fremd-`updatedAt` direkt über die DAOs, löscht Items mit Tombstone, speichert Tombstones; erzeugt selbst **keine** Tombstones).
  - `val changes: Flow<Unit>` (emittiert bei lokalen Änderungen an Items oder Tombstones, nicht bei `apply`), implementiert über einen `MutableSharedFlow` und ein internes „applying"-Flag.
  - `@Entity(tableName="sync_tombstones", primaryKeys=["dataset","id"]) SyncTombstoneEntity(dataset, id, deletedAtEpochMs)`.

- [ ] **Step 1: Tests schreiben** in `SyncStoreTest`: `deleteViaUpdateAllCreatesTombstone`, `replaceAllTombstonesRemovedItems`, `reAddingItemRemovesTombstone`, `applyDoesNotCreateTombstonesAndKeepsRemoteUpdatedAt`, `applyDeletesItemWhenTombstoneWins`, `migration3to4CreatesTable` (Stil der bestehenden 2→3-Migrationstests, `MigrationTestHelper` oder Robolectric wie vorhanden).
- [ ] **Step 2: Fehlschlag erwarten:** `./gradlew :app:testDebugUnitTest --tests '*SyncStoreTest*'`
- [ ] **Step 3: Implementieren:** Entität, DAO (`upsert`, `getAll`, `deleteFor(dataset,id)`, `deleteOlderThan`), Migration `CREATE TABLE IF NOT EXISTS sync_tombstones (...)`, Version auf 4, `addMigrations(..., MIGRATION_3_4)`. In beiden `Room*DataSource.updateAll`/`replaceAll`: innerhalb der vorhandenen Transaktion Tombstones für entfernte IDs schreiben (Zeitstempel = jetzt) und für upsertete IDs vorhandene Tombstones löschen. `SyncStore.changes` wird von den DataSources nach erfolgreicher Transaktion angestoßen (Konstruktor-Parameter `onLocalChange: () -> Unit = {}`, in `AppContainer` mit `SyncStore` verdrahtet).
- [ ] **Step 4: Tests laufen lassen:** → PASS; außerdem `./gradlew :app:testDebugUnitTest` vollständig grün (bestehende Repository-Tests).
- [ ] **Step 5: Commit** `git commit -m "Add sync tombstones, Room v4 and SyncStore"`

---

### Task 3: Signatur und Schlüsselableitung

**Files:**
- Create: `sync/SyncAuth.kt`
- Test: `app/src/test/java/com/youramon/pantrymon/SyncAuthTest.kt`

**Interfaces:**
- Produces: `object SyncAuth` mit
  - `fun deriveKey(code: String): ByteArray`
  - `fun householdId(key: ByteArray): String` (SHA-256-Hex)
  - `fun peerTag(key: ByteArray): String` (erste 8 Hex von `householdId`)
  - `fun sign(key: ByteArray, tsMs: Long, body: String): String`
  - `fun verify(key: ByteArray, tsMs: Long, body: String, sig: String, nowMs: Long, windowMs: Long = 300_000): VerifyResult` mit `enum class VerifyResult { OK, BAD_SIGNATURE, CLOCK_SKEW }` (konstante Zeit-Vergleich per `MessageDigest.isEqual`).
  - `fun generateCode(random: java.security.SecureRandom = SecureRandom()): String` (16 Zeichen Base32 in 4er-Gruppen, z. B. `ABCD-EFGH-IJKL-MNOP`; `deriveKey` ignoriert Bindestriche, Groß-/Kleinschreibung und Leerzeichen).

- [ ] **Step 1: Tests schreiben:** `signVerifyRoundTrip`, `wrongKeyFails`, `tamperedBodyFails`, `skewedTimestampReturnsClockSkew`, `codeNormalizationYieldsSameKey`, `knownVector` (fester Code/Body/Timestamp → fest codierter Hex-Wert; derselbe Vektor wird in Task 7 im Python-Test geprüft, Wert dort aus Kotlin-Lauf übernehmen).
- [ ] **Step 2: Fehlschlag erwarten:** `./gradlew :app:testDebugUnitTest --tests '*SyncAuthTest*'`
- [ ] **Step 3: Implementieren** mit `javax.crypto.Mac("HmacSHA256")` und `MessageDigest`.
- [ ] **Step 4: Tests → PASS.**
- [ ] **Step 5: Commit** `git commit -m "Add sync auth helpers"`

---

### Task 4: Peer-Server und Client (HTTP)

**Files:**
- Modify: `gradle/libs.versions.toml` (`nanohttpd = "2.3.1"`, Library `org.nanohttpd:nanohttpd`), `app/build.gradle.kts` (`implementation(libs.nanohttpd)`), `app/proguard-rules.pro` (NanoHTTPD keep, falls nötig)
- Create: `sync/SyncResponder.kt`, `sync/PeerServer.kt`, `sync/SyncClient.kt`
- Test: `app/src/test/java/com/youramon/pantrymon/PeerSyncRoundTripTest.kt`

**Interfaces:**
- Consumes: `SyncStore`, `SyncMerge`, `SyncAuth`.
- Produces:
  - `class SyncResponder(private val store: SyncStore, private val key: () -> ByteArray?, private val clock: () -> Long = System::currentTimeMillis)` mit `suspend fun handle(tsHeader: String?, sigHeader: String?, body: String): ResponderResult` und `sealed interface ResponderResult { data class Ok(val bodyJson: String); object Unauthorized; object ClockSkew; object BadRequest }`; Handle merged `SyncState` aus dem Body mit lokalem Snapshot, wendet an, liefert Merge-Ergebnis.
  - `class PeerServer(responder: SyncResponder)` mit `fun start(): Int` (zufälliger Port, nur NanoHTTPD-`serve` für `POST /sync` und `GET /health`; 401/409(Skew)/400 auf `ResponderResult`) und `fun stop()`.
  - `class SyncClient(http: OkHttpClient, store: SyncStore, deviceId: String, clock: () -> Long = System::currentTimeMillis)` mit `suspend fun syncWith(baseUrl: String, key: ByteArray, registerKey: Boolean = false): SyncOutcome` und `sealed interface SyncOutcome { object Success; data class Failed(val reason: Reason, val detail: String?) }`, `enum class Reason { UNREACHABLE, UNAUTHORIZED, CLOCK_SKEW, SERVER_ERROR }`. Client sendet `snapshot`, empfängt Merge, wendet `store.apply` an.

- [ ] **Step 1: Tests schreiben:** `twoDevicesConvergeThroughPeerServer` (zwei In-Memory-DBs, A startet `PeerServer`, B ruft `syncWith("http://127.0.0.1:port")`, erwartet identische Zustände und gegenseitige Items/Löschungen), `wrongCodeIsUnauthorized`, `skewedClientClockIsRejectedWithClockSkew`, `unreachablePeerReturnsFailedAndLeavesStoreUntouched`, `applyDoesNotEmitChanges`.
- [ ] **Step 2: Fehlschlag erwarten:** `./gradlew :app:testDebugUnitTest --tests '*PeerSyncRoundTripTest*'`
- [ ] **Step 3: Implementieren.** Merge geschieht in `SyncResponder`, das Ergebnis wird zusätzlich im Response-Body zurückgegeben; Request-Größe auf 5 MB begrenzen.
- [ ] **Step 4: Tests → PASS.**
- [ ] **Step 5: Commit** `git commit -m "Add peer sync server and client"`

---

### Task 5: Sync-Manager, Entdeckung und Einstellungsspeicher

**Files:**
- Modify: `data/SettingsStore.kt` (Flows und Setter für `syncEnabled`, `deviceId`, `serverUrl`, `manualPeers: List<String>`, `lastSyncAt`, `lastSyncError`), `data/ApiKeyStore.kt` (`householdCode(): String?`, `setHouseholdCode(String?)`), `PantrymonApp.kt` (`AppContainer`: `syncStore`, `syncManager`, Start/Stop an Lifecycle), `AndroidManifest.xml` (Berechtigungen `ACCESS_WIFI_STATE`, `CHANGE_WIFI_MULTICAST_STATE`; `networkSecurityConfig` mit `cleartextTrafficPermitted` für Basis-Config), `res/xml/network_security_config.xml`
- Create: `sync/PeerDiscovery.kt` (NSD), `sync/SyncManager.kt`
- Test: `app/src/test/java/com/youramon/pantrymon/SyncManagerTest.kt`

**Interfaces:**
- Consumes: `SyncClient`, `PeerServer`, `SyncAuth`, `SyncStore.changes`.
- Produces:
  - `interface PeerDiscovery { val peers: StateFlow<List<String>>; fun start(port: Int, tag: String); fun stop() }` (Produktion: `NsdPeerDiscovery(context)`; Test: Fake). `peers` enthält Basis-URLs `http://host:port` nur für Dienste mit gleichem `hh`-Tag und nicht das eigene Gerät.
  - `class SyncManager(settings, apiKeys, store, client, serverFactory, discovery, scope)` mit `val status: StateFlow<SyncStatus>`, `fun onForeground()`, `fun onBackground()`, `fun syncNow()`.
  - `data class SyncStatus(val running: Boolean = false, val lastSyncAtMs: Long? = null, val lastError: String? = null, val peersFound: Int = 0)`.
  - Verhalten: `onForeground` startet (wenn `syncEnabled` und Code gesetzt) Peer-Server und Entdeckung, ruft `syncNow()`, danach Wiederholung alle 60 s und 3 s nach `store.changes` (Debounce); `onBackground` stoppt beides. `syncNow` synchronisiert nacheinander Server-URL (mit `registerKey = true` beim ersten Mal), manuelle Peers und entdeckte Peers; Fehler pro Ziel werden gesammelt und als `lastError` gesetzt, nie geworfen.

- [ ] **Step 1: Tests schreiben:** `syncNowSyncsServerManualAndDiscoveredPeers`, `failureOfOneTargetDoesNotStopOthersAndSetsLastError`, `disabledSyncDoesNothing`, `changeTriggersDebouncedSync` (Test-Scheduler), `onBackgroundStopsServerAndDiscovery`, `applyDoesNotRetrigger`.
- [ ] **Step 2: Fehlschlag erwarten:** `./gradlew :app:testDebugUnitTest --tests '*SyncManagerTest*'`
- [ ] **Step 3: Implementieren;** `deviceId` beim ersten Zugriff als UUID erzeugen; `ProcessLifecycleOwner` ist nicht vorhanden → `MainActivity` ruft `onForeground()` in `onStart` und `onBackground()` in `onStop`. NSD-Implementierung mit `NsdManager.registerService/discoverServices/resolveService` (Dienstname `pantrymon-<deviceId8>`, Multicast-Lock während der Entdeckung).
- [ ] **Step 4: Tests → PASS;** `./gradlew :app:testDebugUnitTest` vollständig grün.
- [ ] **Step 5: Commit** `git commit -m "Add sync manager, NSD discovery and sync settings"`

---

### Task 6: Einstellungs-UI „Synchronisierung" und Hinzufügen-Button

**Files:**
- Create: `ui/settings/SyncSettingsScreen.kt`
- Modify: `ui/settings/SettingsScreen.kt` und `ui/navigation/PantrymonAppShell.kt` (Navigationseintrag), `ui/settings/SettingsViewModel.kt` (Sync-Zustand und Aktionen), `ui/shopping/ShoppingScreen.kt` (Button mit Text), `res/values/strings.xml`, `res/values-de/strings.xml`
- Test: `app/src/test/java/com/youramon/pantrymon/ui/AppUiTest.kt` (erweitern) und `app/src/test/java/com/youramon/pantrymon/StringResourcesTest.kt` läuft unverändert mit

**Interfaces:**
- Consumes: `SyncManager.status`, `syncNow()`, `SettingsStore`-Sync-Flows, `ApiKeyStore.householdCode`, `SyncAuth.generateCode()`.
- Produces: Strings `shopping_quick_add_action` („Hinzufügen"/„Add"), `settings_sync_*` für Titel, Schalter, Haushalt anlegen/beitreten, Code anzeigen/kopieren/teilen, Server-URL, manuelle Peers, Status, „Jetzt synchronisieren", Fehlertexte für `Reason`.

- [ ] **Step 1: Tests schreiben:** in `AppUiTest`: `shoppingQuickAddButtonAddsItemWithoutQuantity` (Text eintippen, auf Button mit Text „Hinzufügen"/Tag `quickAddButton` klicken, Eintrag sichtbar, `quantity == null`); `syncSettingsCreateHouseholdShowsCode` (Schalter an, „Haushalt anlegen" → Code im Format `XXXX-XXXX-XXXX-XXXX` sichtbar).
- [ ] **Step 2: Fehlschlag erwarten:** `./gradlew :app:testDebugUnitTest --tests '*AppUiTest*'`
- [ ] **Step 3: Implementieren.** Der „+"-Button in `ShoppingScreen.kt` bekommt Text `stringResource(R.string.shopping_quick_add_action)` neben dem Icon, `testTag("quickAddButton")`; Enter-Aktion bleibt. Sync-Screen: Schalter, Haushalt anlegen/beitreten (Codefeld mit Validierung durch `deriveKey` auf mindestens 12 Zeichen), Code kopieren und teilen (Share-Intent), Serverfeld, Peer-Liste hinzufügen/entfernen, Statuszeile, Knopf.
- [ ] **Step 4: Tests → PASS;** vollständige Suite grün.
- [ ] **Step 5: Commit** `git commit -m "Add sync settings UI and visible quick-add button"`

---

### Task 7: Self-Host-Server (Python)

**Files:**
- Create: `server/pantrymon_server.py`, `server/Dockerfile`, `server/docker-compose.yml`, `server/README.md`, `server/tests/test_server.py`
- Uses: `server/tests/vectors.json` (Task 1)

**Interfaces:**
- Consumes: Protokoll und Merge-Regel aus Global Constraints (identisch zu Kotlin).
- Produces: `merge(a: dict, b: dict, now_ms: int) -> dict` (gleiche Struktur wie `SyncState`), `verify(key: bytes, ts: int, body: str, sig: str, now_ms: int) -> str` (`"ok"|"bad_signature"|"clock_skew"`), `class Store` (SQLite, Tabelle `households(hh TEXT PRIMARY KEY, key BLOB, state TEXT)`), `make_server(host, port, db_path) -> ThreadingHTTPServer`. Port per `PANTRYMON_PORT` (Default 8765), DB-Pfad per `PANTRYMON_DB` (Default `/data/pantrymon.db`).

- [ ] **Step 1: Tests schreiben** (`unittest`): `test_merge_matches_shared_vectors`, `test_sign_known_vector` (Wert aus Task 3), `test_first_request_registers_household`, `test_wrong_signature_401`, `test_clock_skew_409`, `test_roundtrip_two_clients_converge` (zwei Requests gegen `make_server` auf Port 0), `test_unknown_household_without_key_header_401`.
- [ ] **Step 2: Fehlschlag erwarten:** `python3 -m unittest discover -s server/tests` → FAIL.
- [ ] **Step 3: Implementieren** (`POST /sync`, `GET /health`, Request-Größe ≤ 5 MB; Merge-Ergebnis wird gespeichert und zurückgegeben; Tombstones älter als 60 Tage verworfen). Dockerfile `python:3.12-slim`, Volume `/data`; README mit Start (`docker compose up -d`), TLS-Proxy-Hinweis und Port.
- [ ] **Step 4: Tests → PASS** (gleicher Befehl). Zusätzlich Kotlin↔Python-Rundlauf manuell: Server lokal starten und in `SyncClientServerIT`-Test (optional, nur wenn Python verfügbar, sonst übersprungen via `Assume`) gegen `http://127.0.0.1:<port>` laufen lassen.
- [ ] **Step 5: Commit** `git commit -m "Add self-hosted sync server"`

---

### Task 8: Dokumentation und Gesamtprüfung

**Files:**
- Modify: `README.md` (Abschnitt Sync, Server-Start, Grenzen), `PROGRESS.md` (Milestone 7)

- [ ] **Step 1:** README und PROGRESS aktualisieren (Limitationen: Uhren, keine Hintergrundsync, Klartext im LAN, Duplikate bei gleichzeitigem Offline-Anlegen).
- [ ] **Step 2: Verifikation:** `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug` → exit code 0; `python3 -m unittest discover -s server/tests` → OK. Ergebnis in `PROGRESS.md` als „Not yet tested on a device" vermerken.
- [ ] **Step 3: Commit** `git commit -m "Document sync and update progress"`

---

### Task 9: Kosten-Hinweis und Koch-Historie für die KI (Nutzerwunsch während der Umsetzung)

**Files:**
- Modify: `ui/settings/CookingPreferencesScreen.kt`, `ui/settings/KitchenEquipmentScreen.kt` (Hinweiskarte), `ai/ChefContext.kt`, `ai/MealPlanAiService.kt` (Historie), `res/values*/strings.xml`
- Test: `app/src/test/java/com/youramon/pantrymon/RecentDishesPromptTest.kt`, Erweiterung `ui/AppUiTest.kt`

**Interfaces:**
- Produces: `fun recentDishesPromptLine(titles: List<String>, max: Int = 8): String?` in `ai/ChefContext.kt` (null bei leerer Liste; Titel dedupliziert, getrimmt, auf `max` begrenzt, Format `- Recently cooked (avoid repeating, suggest new ideas): A, B, C`).
- Quelle der Titel: zuletzt gekochte `SavedRecipe` (`lastCookedAt`) plus Wochenplan-Slots mit `cooked = true`, neueste zuerst. Nur wenn `varietyPreference` an ist.

- [ ] **Step 1: Tests:** `emptyHistoryYieldsNull`, `dedupesTrimsAndCapsAtEight`, `lineOmittedWhenVarietyOff` (Prompt-Builder), UI: Hinweistext (`settings_cost_hint`) in Kochpräferenzen und Küchenausstattung sichtbar.
- [ ] **Step 2: Fehlschlag erwarten.**
- [ ] **Step 3: Implementieren;** Hinweis: „Je mehr du hier angibst, desto größer wird jede KI-Anfrage – bei eigenem API-Key können dadurch geringfügig höhere Kosten entstehen. Gib nur an, was dir wichtig ist." (en analog). Historie kompakt halten (nur Titel).
- [ ] **Step 4: Tests → PASS.**
- [ ] **Step 5: Commit** `git commit -m "Add cost hint and recent-dishes history for AI prompts"`

---

### Task 10: Mehrere Artikel auf einmal hinzufügen (Nutzerwunsch während der Umsetzung)

**Files:**
- Modify: `ui/shopping/ShoppingSheets.kt` (Editor-Sheet: Umschalter „Mehrere hinzufügen"), `ui/shopping/ShoppingViewModel.kt`, `res/values*/strings.xml`
- Create: `model/BatchParse.kt`
- Test: `app/src/test/java/com/youramon/pantrymon/BatchParseTest.kt`, Erweiterung `ui/AppUiTest.kt`

**Interfaces:**
- Produces: `fun parseBatchLines(raw: String): List<String>` (pro Zeile ein Artikel; getrimmt, leere Zeilen und führende Aufzählungszeichen `-`/`•`/`*` entfernt, Duplikate innerhalb des Stapels case-insensitiv entfernt); `ShoppingViewModel.addBatch(lines: List<String>)` (fügt jeden Namen ohne Menge hinzu, gleicher Weg wie `addQuickManual`).
- UI: im „+"-Editor (nur beim Anlegen, nicht beim Bearbeiten) ein Schalter „Mehrere hinzufügen"; dann mehrzeiliges Feld, Enter = neue Zeile; „Hinzufügen" öffnet Bestätigungsdialog „N Artikel hinzufügen?" mit OK/Abbrechen; OK fügt alle hinzu und schließt das Sheet.

- [ ] **Step 1: Tests:** `BatchParseTest`: `splitsLinesTrimsAndDropsEmpty`, `stripsBulletsAndDedupes`; UI: Editor öffnen, Schalter, drei Zeilen eintippen, Hinzufügen, OK → drei Artikel ohne Menge in `shoppingRepository.snapshot()`.
- [ ] **Step 2: Fehlschlag erwarten.**
- [ ] **Step 3: Implementieren** (Strings: `shopping_batch_toggle`, `shopping_batch_hint`, `shopping_batch_confirm_title` mit `%1$d`, de/en).
- [ ] **Step 4: Tests → PASS;** Suite grün.
- [ ] **Step 5: Commit** `git commit -m "Add batch add to shopping editor"`
