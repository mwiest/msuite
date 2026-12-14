# Architecture

How the code is organised, and the sync design it is being built towards. What the apps do for the
user is in `product.md`; why it is built this way is in `decisions/`. A change in structure updates
this file in the same commit.

**Status (2026-11-04):** steps 2 to 10 are code: the merge core and the harness in
`core/model`, `core/sync` and `core/sync-testing`; storage (step 3) in `core/storage`; the ToDo app
in `apps/todo`; the crypto primitives, the batch envelope and the object-key grammar in
`core/crypto` and `core/sync`, with simulator Layer 3; the relay and compaction (step 9) in
`server` and `core/relay`; the relay image and hosting templates (step 10) in `server/Dockerfile`,
`render.yaml` and `deploy/`. The sections from "Sync" on describe the agreed design; parts that are code say so. Each part becomes
"what the code does" as its step in [`plans/v1-todo.md`](plans/v1-todo.md) lands; mark it then.

## Modules

| Module | Kind | Holds (intended) | Today |
|---|---|---|---|
| `core/model` | KMP (android, jvm) | Domain types, stable record IDs (UUID) and stable opaque field/op IDs, op definitions, the data-model version header (= 1), the identity `upcast` hook, the batch/snapshot encoder interface (kotlinx.serialization ProtoBuf, decision 0016) | `Hlc`, `DeviceId`, `FieldId`, `CoreFields`, `Stamp`, `Cell`, `PlugId`, `FractionalIndex`, `Batch`, `ProtoBatchEncoder`, `Value`, `ValueCodec`, `DATA_MODEL_VERSION` |
| `core/storage` | KMP (android, jvm) | SQLDelight database (decision 0046): the generic `field_state` table (decision 0035), ingested and unreadable batch keys, per-plug watermarks and unconfirmed publishes, the device ID | `LocalStore` over all its tables (see Sync → Data and merge) |
| `core/sync` | KMP (android, jvm) | HLC, LWW merge behind `merge()`, batch building and ingest, backend-plug interface (`put`/`list`/`get`), object keys, plug adapters | `HlcClock`, `merge()`, `ingest()`, `buildDelta()`, `Replica`, `BackendPlug`, `Backup`, `ObjectKey`/`ObjectKeyPrefix`/`groupId`, `suiteFolderIn()`, simulator Layer 1 |
| `core/relay` | KMP (android, jvm) | The relay wire contract shared with `server/`, and the plug that talks to it (decision 0079) | `RelayApi` paths/headers/status codes, `relayToken`, `RelayPlug`/`RelayRefused` |
| `core/s3` | KMP (android, jvm) | The S3-compatible object-storage plug (decisions 0084, 0087) | `SigV4` request signing (decision 0084), `S3Credentials`, `S3Config`, `S3Plug`/`S3Refused` (see Sync → S3) |
| `core/sync-testing` | Kotlin/JVM library, used by tests only | The multi-device simulator harness (decision 0057) | `Cluster`, `SimDevice`, `NetStep`, `SimState` (`MemoryState`, `ReplicaState`), `SimStore` (`BatchStore`, `PlugStore`, `EnvelopePlugStore`) with `Fetch`, `MemoryPlug`, `assertPlugContract`, `TestClock` |
| `core/crypto` | KMP (android, jvm) | Root secret, per-batch HKDF into AES-256-GCM, QR link payload, BIP39 recovery (cryptography-kotlin, decision 0010) | `sha256`, `hmacSha256`, `hkdf`, `pbkdf2Sha256`, `randomSecret`, `AesGcm`, the `BatchEnvelope` (the primitives and envelope of decisions 0010, 0070) and `LinkPayload`/`BackendType` (record 0072) with `S3Section` (record 0085), `RecoveryWords` over `BIP39_ENGLISH` (record 0073) and `BackupFile` (decisions 0092, 0093) |
| `core/design` | Compose Multiplatform (android only for now, source in `commonMain`) | Material 3 theme and shared components (decision 0018) | `MsuiteTheme` wrapping `MaterialTheme` with the logo's palette: teal at hue 195 (#3D7A8F, #BDD4DB) and anthracite greys (#474747), or a scheme passed in (the wallpaper's) |
| `apps/todo/domain` | KMP (android, jvm), no Compose, package `com.msuite.todo.domain` | ToDo logic: IDs, record types and fields, the projection over `field_state`, read-time rules, commands (decision 0051) | `TodoIds`, `TodoTypes`, `TodoFields`, `projectTodos()`, `todoStates()`, `toPickerMillis()`, `TodoSettings`/`SyncBackend` (none, folder, relay, S3 without its secret)/`RememberedBackends`, `ListCommands`, `TaskCommands`, `BackupActions`/`BackupPick`/`BackupCheck`/`passwordProblem()`, `LiveSyncActions`/`SyncStatus`, `syncSummary()`/`SyncSummary`, `syncSettingsProblem()`, `folderPath()`, `SnapshotFiles`, `StoredIdentity` (its `changes` count adoptions), `IdentityNames` (the name, decision 0095), `RootStore`, `SecretStore` (the S3 secret, never in `TodoSettings`), `LinkActions`/`LinkResult`/`LinkPreview`, `QrCodes`/`QrMatrix` |
| `apps/todo/shared` | Compose Multiplatform (android only for now, source in `commonMain`), package `com.msuite.todo` | The ToDo UI: screens and composition root (decisions 0019, 0037, 0051) | `TodoApp(replica, settings, version, shell, identity)` creates "My Tasks" if missing; `ShellServices` holds the platform halves (SAF picker, QR codes, clipboard, the wallpaper's color schemes on Android 12+); `TodoContainer` wires the commands and `todoStates()`; `TasksScreen`, `TaskEditorSheet`, `ListMenu` and the list dialogs, `SettingsScreen` (the list, `SettingsScaffold`, `SettingsRow`; see ToDo app wiring and UI), `SettingsPages` (Sync, Design), `BackupScreen` and `BackupDialogs` (save, restore, the password and merge-or-drop dialogs), `AboutScreen`, `SyncBackendSection` (the status card in `SyncStatusCard`, then off/folder/relay/S3 with the active one's Details row), `SyncMethodScreens` (the folder, relay and S3 screens; the S3 form in `S3Details`), `IdentityScreen` (the name and its dialog, the two link rows), `LinkScreens` (`LinkDeviceScreen` shows the code, `LinkToIdentityScreen` scans one), `RecoveryScreen` (words, copy and restore) |
| `apps/todo/android` | Android application `com.msuite.todo` | Thin shell: `MainActivity`, manifest, resources, Android-only implementations (decision 0037) | `TodoApplication` opens the one `Replica`, the `TodoSettings`, the `StoredIdentity` over `KeyStoreRootStore`, the S3 secret in `KeyStoreSecretStore` (both sit on `KeyStoreSealedFile`, one file each under the same KeyStore key), the app-scoped clipboard timer and the one OkHttp client the relay and S3 plugs share; `MainActivity` builds the relay and S3 plug factories into `LiveSyncActions` and calls `TodoApp`; `SafSnapshotFiles` (SAF), `ZxingQrCodes` (record 0074: encoder and camera scanner) and `AndroidSensitiveClipboard` (decision 0041); backup off (decision 0060) |
| `server` | Kotlin/JVM application | The dumb relay, a Ktor CIO binary (decision 0017) | `BlobStore` over a data directory, `relayModule` with the `/v1` routes and `/health`, `RelayConfig` from `MSUITE_RELAY_*`, `main` starting CIO |
| `web/` | Not a module | Deferred web app; see `web/README.md` | - |

Rules: apps depend on `core/*`, never on each other (decision 0021). Platform-only code (SAF,
KeyStore, camera QR, alarms) stays behind interfaces in the app layer, never in `core` (decision
0012). Libraries pinned in the catalog but not wired yet carry a `// TODO` at their use site.

## Build

- One version catalog: `gradle/libs.versions.toml`. Gradle plugins are dependencies of
  `build-logic` and are applied only through the convention plugins. Aliasing a plugin in a module
  would clash with the build-logic classpath. The one `[plugins]` entry, AGP, is declared
  `apply false` in the root `build.gradle.kts` only so Android Studio's AGP Upgrade Assistant can
  find the version (it doesn't read included builds); it shares the `agp` version with build-logic.
- `build-logic/` is an included build (`pluginManagement { includeBuild("build-logic") }`) that
  reads the same catalog. Shared levels are in `build-logic/src/main/kotlin/MsuiteBuild.kt`
  (decision 0022: `minSdk` 26, `compileSdk`/`targetSdk` 37, JDK 21 toolchain, Java 17 bytecode).
  Module build files hold only plugins, namespace and their own dependencies.
- Toolchain (2026-10-11): Gradle 9.8, AGP 9.4, Kotlin 2.4, Compose Multiplatform 1.12. The exact
  versions are in the catalog and the wrapper.
- KMP modules use AGP's `com.android.kotlin.multiplatform.library`: the namespace is set in
  `kotlin { android { namespace = "..." } }`, and there is no top-level `android {}` block. The
  application module uses AGP's built-in Kotlin, so `org.jetbrains.kotlin.android` is not applied.
- Compose dependencies come from the catalog (`libs.compose.*`), not the deprecated `compose.*`
  accessors.
- UI text (decision 0047): `src/commonMain/composeResources/values/strings.xml` and `values-de/`,
  read through the generated `Res` (`com.msuite.<app>.resources`). A KMP library only packages
  them into the APK with `androidResources.enable = true` in its `android {}` target.

| Convention plugin | Sets up | Used by |
|---|---|---|
| `msuite.kmp-library` | KMP + AGP KMP library, targets `android` and `jvm`, JUnit Platform | `core/{model,storage,sync,relay,s3,crypto}`, `apps/todo/domain` |
| `msuite.compose-library` | KMP + AGP KMP library + Compose Multiplatform, android target only (with a host-test compilation for `commonTest`) | `core/design`, `apps/todo/shared` |
| `msuite.android-app` | Android application with built-in Kotlin, Compose, `targetSdk` | `apps/todo/android` |
| `msuite.jvm-library` | Kotlin/JVM, JDK 21 toolchain, Java 17 bytecode, JUnit Platform | `core/sync-testing` |
| `msuite.jvm-app` | `msuite.jvm-library` plus `application` | `server` |
| `msuite.serialization` | the kotlinx.serialization compiler plugin | `core/model` |
| `msuite.sqldelight` | the SQLDelight plugin; the module declares its database | `core/storage` |
| `msuite.quality` | Spotless (ktlint, rules in `.editorconfig`) and detekt (`config/detekt/detekt.yml`), applied by all of the above and the root project | everything |

- `gradle/gradle-daemon-jvm.properties` pins the Gradle daemon to JDK 21, so a newer `JAVA_HOME`
  (e.g. Android Studio's JDK 25) works as long as a JDK 21 is installed where Gradle finds it. No
  toolchain download is configured. Gradle itself runs on JDK 25; the pin is needed because
  detekt 1.23 doesn't.
- `.gitattributes` forces LF (CRLF only for `*.bat`); Spotless fails on CRLF files.
- CI (decision 0025): `.github/workflows/ci.yml` runs lint, tests, then the debug APK and relay
  jar. `.github/workflows/relay-image.yml` packs `:server:installDist` into `server/Dockerfile`'s
  image, smoke-tests `/health` and a writable `/data` in the container and through
  `deploy/compose` (Caddy with its internal CA on `localhost`), and publishes
  `ghcr.io/mwiest/msuite-relay` (amd64 and arm64) from `main` and `v*` tags (decision 0081).
  Renovate (`renovate.json`) groups Kotlin and Compose Multiplatform updates.

## Sync

The design in short (decision 0028): backends store only E2E-encrypted batches; all merge logic is
in the client.

### Data and merge

- All synced state is one generic table in `core/storage`, the same for every app (decision 0035):

  ```
  field_state(record_id, field_id, value BLOB, hlc, device_id)   primary key (record_id, field_id)
  ```

  `value` is encoded with the batch encoder. The record type is an ordinary field with a reserved
  ID. Apps read typed models through their own projection code.
- Field IDs 1 to 9 are reserved for every app (code: `CoreFields` in `core/model`, decision 0054):
  `TYPE = 1` holds the app's `Int64` record type ID, `DELETED = 2` the tombstone. App fields start
  at 10.
- Storage (code: `LocalStore` in `core/storage`, schema in `src/commonMain/sqldelight`): SQLite
  tables `field_state`, `ingested_batch(plug, batch_key)`, `plug_watermark(plug, hlc)` and
  `unconfirmed_publish(plug, batch_key, previous_hlc, misses)`, keyed by `PlugId` (a stable name
  per configured plug); the plug tables sit behind `LocalStore.plugs` and `LocalStore.unconfirmed`. A
  one-row table `device` holds this device's ID (decision 0058). It
  knows no merge or HLC rules. HLCs are stored as the packed value with its sign bit flipped, so
  SQL compares them unsigned like `Hlc`. The platform creates the `SqlDriver` with
  `LocalStore.Schema`; JVM tests use sqlite-jdbc (decision 0046).
- `Replica` in `core/sync` (code) is the device's state: `Replica.open` takes the `SqlDriver`,
  owns the `LocalStore` on it, stamps with the stored device ID (created on first open), and holds the `HlcClock`, which starts from the store's highest HLC, so
  writes after a restart order after everything stored even if the wall clock went back. A local
  write stamps all its cells with one fresh HLC. Ingest skips a batch key already ingested from
  that plug, and writes the winners and marks the key in one transaction. A delta is built from
  the plug's watermark, which moves on `pushed`; a published key stays unconfirmed until a listing
  shows it, and one missing from `MAX_CONFIRM_MISSES` listings rewinds the watermark so its cells
  are sent again (decision 0077). A merge that changes cells moves every other plug's watermark
  below the oldest changed cell, and a restored backup moves every plug's, so cells that arrived
  from elsewhere reach each plug this device has pushed to (decision 0089). Every operation holds a coroutine `Mutex` and
  runs in one transaction, in the replica's coroutine context (default `Dispatchers.Default`, so
  the blocking driver stays off the UI thread, decision 0059). The app opens one replica per database and writes only through it;
  the mutex doesn't cover a second one. `changes`, a `StateFlow`, ticks after each committed write
  or ingest that changed state, from inside that same locked transaction: a committed write is
  never stored without its tick, and the UI re-reads on it (decision 0049).
- Deletes are an ordinary LWW `deleted` field (tombstone). Clearing a field writes its cell with
  an empty value, which decodes as absent (decision 0056). Malformed value bytes also decode as
  absent, so a bad cell can't crash a reader.
- `merge(local, remote)` in `core/sync` (code) is per-cell last-writer-wins on the total order
  `(pt, c, deviceId)` of the Hybrid Logical Clock (decision 0005), held in a `Stamp`. It is a pure
  function of state, so merge is convergent and order-independent, and it knows nothing about the
  app. It returns the remote cells that win, which is what storage writes. If a device ever reuses
  a stamp for two values, the higher value (bytes compared unsigned) wins, so devices still agree.
- HLC (code: `Hlc` in `core/model`, `HlcClock` in `core/sync`): 48-bit millisecond `pt`, 16-bit
  counter `c`, packed into 64 bits and ordered unsigned; a full counter carries into `pt`. Ingest
  defers batches whose `hlcHi.pt` is more than 24 h ahead of the local clock (`HlcClock.accepts`),
  so the local HLC never runs more than 24 h ahead of the wall clock (decision 0040). The wall
  clock is an injected `kotlin.time.Clock`.
- `deviceId` is a random 64-bit value, ordered unsigned; field IDs are `Int`s (decision 0043).
- No local op-log (decision 0036). An outgoing delta is every cell with an HLC newer than the
  plug's local watermark, so a peer's cells ingested with a higher HLC go out again under this
  device's key (the *echo*, kept for now: decision 0078). The device also keeps the set of batch
  names it has ingested. Code:
  `buildDelta` and `ingest` in `core/sync`; `ingest` defers a batch beyond the 24 h bound
  (`IngestResult.Deferred`), holds back one from a newer data-model version (`IngestResult.TooNew`,
  decision 0067), or merges it and advances the HLC. A fetched batch that won't decode is skipped
  and retried a bounded number of times, then kept and flagged corrupt (`decodeOrNull`,
  `Replica.unreadable`, decisions 0068, 0069).
- Unknown field IDs from newer app versions are rows the app doesn't read; they are merged and
  written out like any other (decisions 0006, 0035).
- Manual order is a `position` field holding a fractional-index string with a random suffix; lists
  sort by `(position, itemId)` (decision 0004). Code: `FractionalIndex.keyBetween` in `core/model`,
  base62 keys with a 2-character suffix (decision 0044). Keys compare bytewise.
- Records that exist once per app (the default list) have constant IDs in code (decision 0031).

### Read-time rules (ToDo)

Code: `projectTodos()` in `apps/todo/domain`, which reads cells into sorted lists and tasks. Edits
are `ListCommands` and `TaskCommands` there, each one `Replica.write`: a new list goes to the end,
a new task to the top of its list, and a move places the item at an index of the shown order. An
edit checks that its ID is a record of the right type (hidden ones included) and throws otherwise.

- A task whose list is deleted is hidden everywhere; deleting a list writes only the list's
  `deleted` field (decision 0032). This holds for "My Tasks" too (decision 0055).
- A record without a known `TYPE` is not shown (its creation may not have synced yet), nor is a
  task without a live list. A value of an unexpected type reads as absent.
- Lists and tasks sort by `(position, id)`; positions compare by code unit, which for base62 keys
  is bytewise (decision 0044). Within a list, open tasks come before done ones, and a task moves
  only among open tasks (decision 0065). Done tasks sort by `DONE_AT` (field 17, epoch ms),
  latest first, then by ID; at start, `TaskCommands.migrateDone` turns the legacy `DONE` flag
  (field 16) into `DONE_AT` from the flag cell's HLC and clears the flag (decision 0088).

### ToDo app wiring and UI

The shell's `TodoApplication` is the composition root: one `Replica` per process on `todo.db`
(decisions 0050, 0058), `TodoSettings` on `SharedPreferences` (decision 0064) and the identity's root as
a `StoredIdentity` over `KeyStoreRootStore` (decision 0039); `MainActivity`
passes all to `TodoApp` and sets the system bar style from the theme. In `shared`, `TodoContainer`
holds the commands and `todoStates()`; screens launch commands in their own scope, and the replica
moves the work off the UI thread (decision 0059). Navigation Compose routes: the tasks
screen (lists as tabs, decision 0061; the task editor sheet, decision 0062; list menu, dialogs and
drag to reorder, decision 0063) and the settings list (decision 0064), whose rows open the
Identity (it opens Add a device and Switch to another identity), Sync (it opens the folder, relay and S3 screens), Backup (save and restore, decision 0093; it opens Recovery), Design and About screens
(version from the shell); the Sync row's line comes from `syncSummary()`, whether the active method's Settings line is red from `syncSettingsProblem()`, and the Backup row's from `backupSummary()` in `domain`. The open list and whether done tasks are collapsed are remembered in `TodoSettings` (decision 0065). Icons are
Material vector drawables in the resources. Testable logic sits in `domain` (`TodoState.selected`,
`TodoList.deletable`, `toPickerMillis`, `TodoSettings`); `shared` has no test target (decision
0051), so screens are checked on an emulator.

### Batch encoding

kotlinx.serialization ProtoBuf behind the `BatchEncoder` interface in `core/model` (code:
`ProtoBatchEncoder`, decision 0016). Proto field numbers are the stable IDs. A batch body is its
cells sorted by `(recordId, fieldId)`, so encoding is deterministic; the data-model version rides in
the envelope header, not the body (decisions 0070, 0067). The plaintext transport Layers 1 and 2
keep decodes as the current version.
A cell's value is a typed one-field ProtoBuf message (`Value`, `ValueCodec`); a type the reader
doesn't know decodes as absent. Value types: `Text`, `Bool`, `Int64`, `Date` (a `LocalDate` as
epoch days, decision 0052) and `Ref` (a record's `Uuid`, decision 0053). Layout and field numbers: decision 0045.

### Batch envelope (encryption)

Code in `core/crypto` (decision 0010); the backup (`Backup`), the folder plug (`LiveSync`) and simulator
Layer 3 wire the AAD:

```
header:     format (1 byte) | salt (256 bit random) | data-model version | keyGen id   (41 bytes)
key:        K   = HKDF-SHA256(root, salt, "msuite-batch-v1")
aad:        header + context
ciphertext: AES-256-GCM(K, fixed zero nonce, encoded batch, aad)
```

The context is a plug object's key minus its `hash` (`{appId}/{groupId}/v{fmt}_{type}_{deviceId}_{hlcLo}_{hlcHi}`),
or the constant `SNAPSHOT_AAD_CONTEXT` for the snapshot inside a backup, which has no key. The header is cleartext and
authenticated, so a reader decides `TooNew` (0067) and an unknown `keyGen` before deriving any key,
and a reader that rebuilds the context from the key it fetched rejects a batch that was renamed,
moved or replayed elsewhere. `LiveSync` keeps the last sealed object in memory and re-sends it
while the rebuilt batch has exactly the same cells, so a put that half-landed is retried under the
same key instead of leaving a duplicate (a fresh key per salt rules out nonce
reuse; decision 0010).

### Backend plugs

One append-only interface (decision 0003): `put(key, bytes)` (create-only, atomic),
`list(prefix)` (keys only), `get(key)`. `delete` and a capability descriptor arrive with
snapshots and the relay.

Object keys (decision 0029; code: `ObjectKey`, `ObjectKeyPrefix` and `groupId` in `core/sync`):

```
{appId}/{groupId}/v{fmt}_{type}_{deviceId}_{hlcLo}_{hlcHi}_{hash}
```

- `appId`: the app's short lowercase name (`todo`). `groupId`: first 128 bits of
  `HKDF-SHA256(root, "msuite-group-v1")`, the same for all apps of a group. Together they are the
  namespace.
- `v{fmt}`: naming-scheme version. `type`: `d` (delta) or `s` (snapshot).
- `deviceId`: the single writer.
- `hlcLo`..`hlcHi`: the HLC span covered, 64 bits each.
- `hash`: SHA-256 over the ciphertext.
- Binary fields are unpadded uppercase base32hex (`0-9A-V`), fixed width, so they sort in value
  order. The name charset is `[A-Z0-9_]`. `ObjectKeyPrefix` is the key minus `hash`: the AAD context
  of 0071, which a publisher seals with and a reader rebuilds from the name it fetched.

Syncing is list-and-diff: `list({appId}/{groupId}/)` minus the keys already ingested, then `get`
the rest. A name that doesn't parse as a key (a sync client's conflict copy, `name (1)` or
`name_<n>`) is skipped, and deleted while its original key is still listed (Dropbox makes 0-byte
`(1)` copies on its own, seconds after some writes); an object that fails to open counts as
unreadable (decision 0069). The folder plug also adopts a twin of the namespace folder
(`{groupId}_<n>`, `{groupId} (N)`, made when two devices create it at once): it moves the twin's
files in, create-only, and deletes the twin.

The folder or bucket prefix the user chooses is the root of the whole suite: each app writes its
own `{appId}/` folder inside, so every app of a group can point at the same place. Picking a folder
on Android (`SafFolderPick`) stores the suite folder: the picked folder when it is named `msuite` or
already holds an app's folder (`todo`, `notes`, `contacts`, `calendar`, `common`), else an `msuite`
folder inside it, reused or created (`suiteFolderIn()` in `core/sync`). That folder is a document
URI inside the picked tree, so the tree's persisted permission covers it. If it can't be created,
the pick is `PickedFolder.Unusable`: the backend stays, and the folder screen says so, never
falling back to the picked folder. An S3 prefix is optional
and names the suite's folder in a bucket that holds other data too.

| Plug | One batch is | Namespace is | Atomic publish | Create-only | `list` |
|---|---|---|---|---|---|
| Synced folder (SAF) | a file | nested subfolders | write `.tmp_*` to local cache, then copy to cloud target | unique names; a retry re-sends the same sealed bytes | list children |
| WebDAV | a resource | nested collections | `PUT`, or `PUT` temp + `MOVE` | `If-None-Match: *` | `PROPFIND Depth:1` |
| Object storage (S3, R2, B2, MinIO) | an object | a key prefix | native | `If-None-Match: *` | `ListObjectsV2(prefix)` |
| Relay | a file on disk | nested directories | relay does temp + rename | relay rejects existing names and checks the hash | relay lists the namespace |

The manual plug (decision 0066) is gone; a backup (`Identity, linking and recovery`) is the one
snapshot file left, and restoring it merges `local ⊕ snapshot` through the same reducer. The live
plugs implement `BackendPlug`; the
multi-object keys are first used at runtime by the synced-folder plug, the v1 milestone (decision
0042). Its logic sits behind a small file-system interface, so the simulator runs it on `jvm` with
plain files. On Android, the documents provider behind a picked tree must stay visible even when
grant-derived package visibility decays — every app using the plug declares document providers in
its manifest (decision 0076). Dropbox's provider reports `rename` as supported but `renameTo()`
throws, so the atomic publish stages in local temp (decision 0075). A tree URI and its grant are
per device: a folder picked on one device means nothing on another, so each device picks its own
(decision 0072). SAF reports a provider it can't see, or a grant that's gone, as an *empty
folder*, not an error, so the plug can't tell that from a fresh folder (held, see Empty listing);
a write to it throws.
`LiveSync` catches every plug failure: `healthy` turns false (Settings says the folder can't be
reached), and a failed publish is retried after the next successful pull. Copies and twin
folders that the sync client makes are cleaned up as above (decision 0078).

### Compaction

The append-only contract grows three things without bound: backend objects, `list` enumeration and
the client's `ingested_batch` bookkeeping. All three are bounded by 0002's rule — a writer's
full-state snapshot subsumes its every earlier object — in three parts. The simulator has them
(Layer 2, invariants 18 and 19), and all three are production code in `LiveSync`: span skip,
snapshot publishing with writer-side pruning, and the recovery rule for a backend that lost a
writer's objects:

- **Span skip.** A reader that has ingested a writer's snapshot skips that writer's objects whose
  `hlcLo`..`hlcHi` span lies inside it: the key grammar (0029) carries the span, so no `delete` is
  needed and *fetching* stays bounded on every backend (enumeration is bounded by the delete
  below). Code: `isCoveredBySnapshot` in `core/sync`, used by `LiveSync`'s pull and the simulator's
  `Cluster`. `ingested_batch` and `unreadable_batch` are caches, not correctness (merge is
  state-based), so rows whose keys are no longer in `list` are pruned with it.
- **Writer-side pruning.** After [`SNAPSHOT_EVERY`] (20) of its own deltas are listed since its
  last snapshot, `LiveSync` publishes the whole state as a snapshot (type `s`). Once a listing
  shows that snapshot, it deletes this device's older deltas and snapshots whose `hlcHi` the
  snapshot covers, optionally keeping a short grace window (a key absent at `get` is a skip, not
  corruption — 0069). `delete` is capability-gated (0003). The namespace authenticates the group's
  shared root (0008), so "own objects" is a convention every member could break; the recovery rule
  covers that and a backend that lost data alike. A pending snapshot is not republished until a
  listing shows it (0077).
- **Recovery.** A device whose pull lists none of its own objects, while it has a watermark and no
  unconfirmed publish, publishes a fresh snapshot; the snapshot's `pushed` sets the watermark to
  its span, so a delta would not re-expose the old state but a snapshot does. Code:
  `Replica.canRecover` and `LiveSync.publishSnapshot`. Tests refill an emptied plug and converge a
  fresh peer from it.
- **Empty listing.** A listing that is empty although this device synced through the plug before
  (`Replica.hasSynced`) is held: the pull stops before ingest, pruning, recovery and confirm, and
  `LiveSync.emptyHeld` turns true until the user confirms the backend really is empty
  (`acceptEmpty`; decision 0082). A lost SAF grant reads exactly like that.

Steady state publishes deltas, coarsely batched (per idle period, not per edit); snapshots are for
links (0033) and the periodic compaction of 0002.

### Relay

`core/relay` owns the wire contract and the client plug (decision 0079): `RelayApi` builds and
parses `/v1/{appId}/{groupId}/{name}` (a 0029 key or a probe name, decision 0086) and the
`/v1/{appId}/{groupId}/` listing, `RelayStatus` names
the statuses, `relayToken` derives the bearer token, and `RelayPlug` is the `BackendPlug` over a
Ktor `HttpClient`. The client, and the engine behind it (OkHttp on Android), belongs to the shell
that builds it; `core/relay` never picks an engine. Reachability maps to `RelayRefused(refusal)` for
401/403/413/507 and to `IOException` otherwise.

`server/` is one Ktor CIO binary with filesystem blobs and manual wiring (decision 0017). It uses
the same `RelayApi` so the two sides cannot drift. `BlobStore` stores `{dataDir}/{appId}/{groupId}/
{name}` and links a complete temp file into place, so a listed name is always complete; the hash
in the name is checked against the body (a `ProbeKey` name, which has none, takes any body; 0086), and a temp file left by a crashed publish is deleted
when the relay starts. The first `put` to a namespace registers it by linking
`SHA-256(token)` into `.token` (decision 0030); later requests must present the same bearer token.
`RelayConfig` reads `MSUITE_RELAY_PORT` (falling back to a host's `PORT`, decision 0081), `_DATA`,
`_ALLOW_GROUPS` (registration allowlist, unset = open, blank = refuse to start) and both
`_MAX_*_BYTES` limits from the environment once in `main`. The relay speaks plain HTTP; a reverse
proxy or the host terminates TLS (0079). Hosting templates and their guide are in `deploy/` and
`render.yaml` (0081). Cloudflare users need no relay: R2 works with the object-storage plug.

### S3

`core/s3` holds the object-storage plug (decision 0087). `S3Plug` is the `BackendPlug` over a
caller's Ktor `HttpClient`, like the relay's. Each request is signed by `SigV4` (decision 0084),
with the payload hash in `x-amz-content-sha256`. `S3Config` holds the endpoint, region, bucket and an
optional key prefix that goes in front of every 0029 key. AWS endpoints (`*.amazonaws.com`) put the
bucket in the host name; every other store takes it in the path. `put` sends `If-None-Match: *`
and counts a 412 as success. If a store answers 501, or a 400 that maps to no refusal, to that
header (reported for B2), the put is sent again without it, and later puts skip it for the plug's lifetime (one
sync session, so each app start probes once); content-addressed keys keep the overwrite
harmless. `list` is `ListObjectsV2` across continuation tokens, read by `S3Xml`, which
extracts the few elements it needs (no XML dependency). Errors map to `S3Refused(refusal)` for bad
credentials, access denied, a missing bucket, a wrong region (`AuthorizationHeaderMalformed`,
`PermanentRedirect`, R2's `InvalidRegionName`) and clock skew (`RequestTimeTooSkewed`), and to
`IOException` otherwise. Tests run against `FakeS3`, an in-memory bucket behind Ktor's
`MockEngine` that re-checks each signature from the URL it received. `S3Section.toConfig()` turns a
link section into an `S3Config`, or `null` where the config's stricter check refuses it.

In the ToDo app, `connectRelay(url)` and `connectS3(...)` both check the new settings before saving
them (decision 0086): list the group's prefix, put a `ProbeKey` object there and delete it. A relay
lists an unregistered namespace as empty, and the probe's put registers it, so a new group passes.
`LiveSyncActions` takes `S3Options` (the shell's `S3PlugFactory`, the
`SecretStore`, and whether http is allowed). `connectS3(backend, secret)` checks the config, then
runs that check through a plug of its own: a refusal comes back as
`S3SetupError.Refused`, any other failure as `Unreachable`, and the current backend and secret stay.
Only then does it save the secret and choose the backend, so S3 is never chosen without one; a
blank secret keeps the stored one, and a connect always restarts the sync, so a new secret takes
effect.
Choosing another backend keeps the secret, and `TodoSettings.remembered` keeps each type's last
folder, relay or bucket, so Settings starts each form from it (decision 0090); `hasS3Secret()`
says whether the form may leave the secret field empty. Bookkeeping is kept per plug ID
(`SyncBackend.plugId()`: type plus folder URI, relay URL, or S3 endpoint, bucket and normalised
prefix), and `startSyncIfConfigured` (on app start and after every switch) runs
`Replica.forgetAllBut` with the remembered destinations' IDs, so a replaced destination's rows go
and a remembered one resumes where it left off. Without a readable secret (the KeyStore key was
lost) the backend stays chosen but doesn't sync, and `needsS3Secret()` lets Settings ask for it.
`linkBackend()` builds the device's QR descriptor, with the S3 section and its secret; S3
without a secret shows as `manual`. A scanned S3 code links or switches with the same checks but no listing (the code comes
from a working device, and a link must not need the network), and a code of the device's own identity naming another bucket is offered as a switch
(`LinkPreview.SwitchBackend(type, target)`). Refusals reach `SyncStatus.s3Refused`, which Settings
maps to one message each. The plug ID is `s3:{endpoint}/{bucket}/{prefix}`.

## Identity, linking and recovery

- Identity is one 256-bit symmetric root secret (decision 0008), sourced behind
  `IdentityProvider` / `SyncConfig`: local key generation in v1, a sibling app later (federation,
  decision 0001).
- The identity's name ("Marc", "Family") is the `CoreFields.NAME` cell of a record whose ID the
  root derives (`identityRecordId`, `HKDF-SHA256(root, "msuite-identity-record-v1")`, decision
  0095). It has no `TYPE`, syncs like any cell, and a device that links elsewhere leaves its old
  name under the old ID. Empty means unnamed.
- Linking: one QR code carrying the root, the identity's name and the identity's backend descriptor
  (decisions 0072, 0095; code: `LinkPayload`). Recovery: the root as BIP39 words, QR or file (decision 0011); the words are
  BIP39's English list, 24 of them for the 256-bit root (record 0073; code: `RecoveryWords`).

```
format (2) | keyGen | root (256 bit) | name length (1 byte) | name (UTF-8) | backend type (1 byte) | backend section | checksum
```

Format 1 had no name; it is still read, as an unnamed code.

The checksum is the first 4 bytes of SHA-256 over everything before it: it catches a misread code,
not an attacker, since whoever sees the QR has the root (0008). Identity sits at fixed offsets, so a
build that doesn't know the backend type still reads the root and the name, and pairs. The types are `manual`
(0, the snapshot file, nothing to carry), `folder` (1, no config: a folder is picked per device,
0072), `relay` (2, the section is the relay URL in UTF-8, record 0080) and `s3` (3, the section is
an `S3Section` in ProtoBuf: endpoint, region, bucket, prefix, access key ID and secret, record
0085). A linking device preselects the relay or bucket it reads; a release build ignores an
`http://` URL or endpoint (0079).
There is no salt — the same root and backend always produce the same QR.
- In the UI (code: `LinkScreens` and `QrCodes`): a device shows its code on demand and never
  stores it; the other scans it with zxing-android-embedded's camera in its own `LinkScanActivity`
  behind the domain seam (record 0074),
  reads the payload without adopting it, confirms that its lists and tasks will be shared, naming
  the identity (0033, 0095),
  and then adopts the root. The link message names the identity's transport in words. A code or word
  list that is already this device's own is reported as already linked to the identity, and changes nothing,
  unless the code names a relay other than this device's backend: then the UI offers to switch to
  it (`LinkPreview.SwitchBackend`); a URL this build refuses keeps the current backend. Folder and
  manual codes carry no setup, so they never offer a switch.
- A linking device keeps its data: it switches to the identity's root and keeps its `deviceId`
  (decision 0033; code: `StoredIdentity.adopt` and `LinkActions` in `apps/todo/domain`, the one
  place a scanned QR and typed words both end). Linking moves the key only; the data reaches the
  other devices through the chosen backend, or by hand as a backup file (decision 0094).
- Every adopt (a scanned QR, typed words, a backup that switches) ends in
  `LiveSyncActions.identityChanged()`: sync stops, every plug's bookkeeping is forgotten, and sync
  starts again under the new identity's namespace. Otherwise it would keep publishing under the old
  `groupId`, and the old namespace's bookkeeping would make the new one read as emptied (0082).
- Copying the recovery key marks the clip sensitive and clears it after 60 s unless something else
  was copied since (decision 0041; code: `SensitiveClipboard` in the domain, `AndroidSensitiveClipboard`
  in the shell, the 60 s timer on the application's scope so a rotation does not lose it). The
  recovery route shows the 24 words on demand and restores typed words through the same preview,
  confirmation and [adopt] path as a QR (code: `RecoveryScreen`).
- Backup (decisions 0093, 0094; code: `BackupFile` in `core/crypto`, `Backup` in `core/sync`): one file
  holding the root, wrapped under a password, and a snapshot of every cell, a `BatchEnvelope`
  under the root with `SNAPSHOT_AAD_CONTEXT`:

  ```
  "MSBK" | format (1 byte) | keyGen | iterations | salt (32) | wrapped root (32 + 16) | snapshot
  ```

  The wrapping key is PBKDF2-HMAC-SHA-256 over the UTF-8 password (600 000 iterations, read from
  the header), the root is sealed with `AesGcm`, and the AAD is the header plus the snapshot's
  SHA-256. `Backup.open` checks the whole file before anything changes; `restore` merges, or with
  "drop" replaces this device's cells and forgets every plug's bookkeeping in one transaction
  (`Replica.replaceWith`), so the next sync reads the whole namespace again. `BackupActions` picks
  the `RestoreMode`: `Merge` keeps this device's identity (a backup of it, or copying another
  identity's tasks), `Switch` and `SwitchAndDelete` adopt the backup's root. A backup the
  clock can't take yet (decision 0040) changes nothing: `BackupActions` checks `Backup.accepts`
  before adopting, and `Replica.replaceWith` checks again before deleting. Files that aren't
  backups, old manual exports included, are not read.
- Clients hold a set of roots keyed by `keyGen`, so rotation can come later without a format change.
- At rest (code: `StoredIdentity` + `RootStore` in `apps/todo/domain`, `KeyStoreRootStore` in the
  shell): a device has no root until `StoredIdentity.create` generates one or `adopt` takes one
  (linking, a backup, the recovery words); until then `StoredIdentity.start` says the app opens on
  onboarding. The root is wrapped with a non-exportable AES-256-GCM key in the
  Android KeyStore, and stored in a private file (decision 0039). The database sits under the OS
  sandbox and file-based encryption.
