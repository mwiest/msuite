# Plan: Settings that a non-techie understands, then onboarding

Status: **slices 1 to 6 done and checked on a device (2026-12-05), slices 7, 8 and 10 done (2026-12-06); slice 9 is open, slice 11 is to be discussed.** Started 2026-11-25.

## Goal

Settings becomes a short, grouped list where every item has an icon, a one-line summary of its
state, and leads to its own screen or popup. The user meets three ideas only: an **identity** that
linked devices share, **sync** between them, and **backup** to get the tasks back after losing a
phone. Backup is one password-protected file, not two separate secrets. A first-run onboarding then
creates or restores the identity deliberately instead of silently.

## Decisions

- The group root and its name are called **Identity** in the UI (German: Identität), since one
  identity will later open every app of the suite. Devices are **linked**: "Link a device" shows
  the code, "Link to an identity" scans it (German: "Gerät verknüpfen", "Mit einer Identität
  verknüpfen"). Signal and WhatsApp taught "linked devices"; "join" reads awkwardly.
- An identity's name describes a person or household ("Marc", "Family"), not the app. Onboarding
  prefills nothing and shows a placeholder.
- No list of linked devices for now: without a server we can't know them. Each device syncing its
  own name would add it later.
- Backup is one file holding the encrypted tasks and the root wrapped under a password the user
  picks. Restoring needs the file and the password; the recovery words stay as an advanced way
  back. Gets a decision record in slice 4, after checking cryptography-kotlin's PBKDF2.
- Appearance gets its own Design screen (theme, colors from wallpaper), not a popup on the main
  list.
- Data first: the "Identity & data" group comes above Design and About.
- Slice 1 already moves the theme to the Design screen, so every row works, and puts today's
  Export/Import on Backup & restore, which slice 4 replaces in place.
- Dynamic colors (from the wallpaper) are off by default: the suite keeps one look, and the window background in
  `themes.xml` matches what Compose then draws.
- No backup prompt in onboarding (an empty app has nothing to back up); a dismissible card in the
  task list and a hint on the Backup row once tasks exist and neither backup nor sync does.

## Concept

Main screen:

```
←  Settings

IDENTITY & DATA
 [badge]       Identity            Marc · your devices
 [cloud]       Sync                Dropbox folder · synced 5 min ago  (or: Off, only this device)
 [shield]      Backup & restore    Last backup 3 days ago  (or: No backup yet)

APP
 [palette]     Design              System default
 [info]        About ToDo          Version 1.0
```

- **Identity:** the name, editable (a rename dialog). Below, two action rows, each opening its own
  screen (Material 3 has no accordion, and a QR inside one scrolls awkwardly): **Link a device**
  (a warning first, then "Show code" reveals the QR: it carries the root and the sync settings, an
  S3 secret included) and **Link this device to another identity** (the confirm says this
  device's tasks move into that identity and are shared with its devices, then the scanner). At
  the bottom: "No other device at hand? Restore from a backup →". The two labels are a first try.
- **Sync:** a status card (last sync, Sync now), then the method in plain words: Off (only this
  device); Shared folder (Syncthing, Dropbox, Nextcloud…); Your own relay server; Cloud storage
  bucket (S3: R2, B2, AWS…). The chosen method's form below, today's `SyncBackendSection` moved.
- **Backup & restore:** **Save backup** (picks a place, asks for a password) and **Restore from a
  backup** (file and password; merges with this device's tasks). Below, a section **Recovery
  words**: show them (with a warning) or restore from them. When sync is on, a line says the tasks
  are also copied there automatically.
- **Design:** theme (System, Light, Dark) and colors from wallpaper (Android 12+).
- **About:** today's About section on its own screen, like Voclet.

Onboarding, on a first start without a root:

```
Welcome to ToDo
Your tasks stay on your device. No account needed.

  [ Create a new identity ]      → name it → done
  [ I already have an identity ] → ┬ Scan the code of a linked device
                                   └ Restore from a backup file (file + password)
                                     (link: "Use recovery words instead")
```

## Slices

1. [x] **Main list and About.** The grouped list with icons and summaries; About moves to its own
   screen; Sync, pairing and recovery keep today's content, each on its own screen. Check: the
   summaries come from tested functions in `apps/todo/domain` where they hold logic (the sync
   summary); an emulator check of every route, English and German. After it landed: `76a1da6`.
2. [x] **Design screen.** The theme is there already (slice 1); a "Dynamic colors" setting (the wallpaper's colors on
   Android 12+, hidden below). Test: the setting persists. After it landed: `9760c93`.
3. [x] **Sync screen.** The status card on top and the methods in plain words. Text and layout;
   the logic is tested already. After it landed: `ff9893e`.
4. [x] **Password-protected backup.** The file format (the snapshot as today, plus the root
   wrapped by a key from PBKDF2-SHA-256 over the password, version in the header), save and
   restore, the Backup & restore screen with the recovery words inside. Decision record first.
   Tests: round trip, a wrong password, a tampered file. Restore merges a backup of the same
   identity, and for another identity's switches (keeping or deleting this device's data) or only
   copies its tasks; old exports are dropped (0093). After it landed: `33c70e9` (format),
   `a17c3f4` (screen), `7e8827a` (restore choices).
5. [x] **Identity screen and name.** The name as a synced field (rename reaches every linked
   device) and in the QR (the confirm asks "Link to *Marc*?"); the two action rows; wording changes from
   "pair/group" to "link/identity" everywhere. Decision record for the name. Tests in
   `apps/todo/domain`. After it landed: `73e0e54` (record and QR, decision 0095), `b57dce0`
   (name), `948a6d4` (screen).
6. [x] **Onboarding.** The root is created by "Create a new identity", not on first use; linking
   or restoring before any local data exists. Tests for the start-up decision (no root →
   onboarding). After it landed: `593c0bc` (start-up decision), `af68a8b` (create),
   `6a4aef6` (link and restore).
7. [x] **Identity texts and labels.** The Identity row gets a badge icon and the line "Marc · your
   devices" ("Marc · deine Geräte"; unnamed: "Shared by your linked devices"); the linking rows
   become **Add a device** and **Switch to another identity** under "Devices", the scan line "Scan
   the code of one of its devices". Text and icons only, so no test. After it landed: `4865513`.
8. [x] **Sync screen layout.** Each method is its name and an icon, with a filled check mark on
   the right instead of a radio button on the left; the active one is a raised card with a
   "Settings" row (the method's description, red with an error icon when its settings need the
   user) and a chevron that opens that method's own screen. Tapping a method with remembered
   settings switches to it, one without opens its screen, so the check mark always shows the method
   that syncs. Test: `syncSettingsProblem()` in `apps/todo/domain`. After it landed: `6d7b885`,
   `54dd056` (icons, Settings row).
9. [ ] **Backup card.** The dismissible card in the task list from the decisions above, shown once
   tasks exist and neither backup nor sync does, and the hint on the Backup row. Decide first: when
   exactly it shows, and whether dismissing it is forever. Test: the show condition in
   `apps/todo/domain`. After it lands: `<commit>`.

10. [x] **One folder for the suite.** The folder or bucket prefix the user chooses is the root of
   the whole suite; each app keeps its data in its own folder inside (`todo/`, later `notes/` and
   `common/`), as the object keys already do. Choosing a folder: the user picks the folder the sync
   tool shares, and the app uses `msuite/` inside it, created if missing, unless the picked folder
   is named `msuite` or already holds app folders, so today's setups keep working. The folder
   screen shows the resulting path; the S3 prefix is optional, with a hint that it is one folder
   for all msuite apps in a bucket shared with other things. Test: the choice in `core/sync`.
   After it landed: `2b7d842`, `5f9f15f` (an unusable folder says so; a shorter hint).
11. [ ] **Sharing identity and sync settings between the apps. To be discussed, nothing decided.**
   Two kinds of data: what a new app needs to start (the identity's key, its sync settings) and
   what changes later (the name, later device names, a changed backend). Decision 0001 (import from
   a sibling after the user confirms; no hub, no shared store) may be revisited. Options:
   - **Import from a sibling with the user's OK** (0001): an explicit Intent, a consent screen, the
     link code returned. Seen in Nextcloud's single sign-on and OpenKeychain. Open: whether the
     folder's SAF grant can be passed along; Android 11 package visibility (`<queries>`).
   - **Content provider behind a `signature` permission:** live, but F-Droid signs each app with
     its own key, so only with reproducible builds signed by us or our own repo.
   - **Android account (AccountManager):** the identity as a system account ("msuite: Marc"),
     shown to named siblings; needs certificate pinning against look-alike packages, and stores
     data less protected than our KeyStore-wrapped root.
   - **Shared user ID:** deprecated and not addable to installed apps.
   - **A hub app:** one source of truth, but every app must work alone (0001).
   - **Through the backend, a `common` namespace** (see the roadmap): fits changing data and
     reaches other devices too; can't bootstrap the sync settings it depends on, and doesn't share
     between apps on one device without sync.

Taken over from `v1-todo.md` → Open items (removed there): the design screen, Sync into Backup &
Recovery, the recovery key into it, "Connected devices" (now Identity), About on its own screen,
the identity's name. The adaptive-colors setting is slice 2.

## Open questions

Slice 11: how the apps share the identity and sync settings. Measured 2026-12-05: saving or restoring a backup (PBKDF2, 600 000 iterations, decision
0093) takes about 3 s on a Motorola phone, against 8 to 10 s on a struggling emulator and about
0.75 s on the laptop's JVM.

## How to verify

On a phone, then a second device, in English and German. All passed on 2026-12-05 (after
`265b973`):

1. **Update over an install with tasks:** the tasks open directly, no welcome screen.
2. **Fresh start** (clear the app's data): the welcome screen. Back leaves the app. "Create a new
   identity": Done stays disabled until a name is typed; turn the phone on the name page and the
   name stays; Done opens "My Tasks", and Settings → Identity shows the name.
3. **Backup:** add tasks, save a backup with a password to Google Drive through the picker; time
   the save (the PBKDF2 question above).
4. **Restore in onboarding:** clear the data, "I already have an identity" → Restore from a backup:
   a cancelled pick changes nothing, a wrong password says so, the right one opens the tasks with
   every task and the identity's name back, and no switch-or-copy question.
5. **Recovery key in onboarding:** copy the words from Settings → Backup & restore → Recovery key
   first; clear the data, restore from the words: the tasks open, and sync or a backup brings the
   tasks themselves.
6. **Link in onboarding:** on the second device, clear the data, scan the first device's code from
   Settings → Identity → Link a device: "Link to *name*?", then the tasks; the name and the sync
   method came along, and the tasks arrive with the next sync. A rename on one device reaches the
   other.
7. **Every settings screen** opens and returns, in both languages.
