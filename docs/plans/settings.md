# Plan: Settings that a non-techie understands, then onboarding

Status: **all 6 slices done; the device check (How to verify) is open.** Started 2026-11-25.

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
 [fingerprint] Identity            Marc · linked devices share your tasks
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

Taken over from `v1-todo.md` → Open items (removed there): the design screen, Sync into Backup &
Recovery, the recovery key into it, "Connected devices" (now Identity), About on its own screen,
the identity's name. The adaptive-colors setting is slice 2.

## Open questions

- Measure PBKDF2's 600 000 iterations (decision 0093) on a real low-end phone: a save took about
  8 to 10 s on a struggling emulator, about 0.75 s on the laptop's JVM.
- The backup card in the task list (deferred from slice 4): when it shows, and whether dismissing
  it is forever.
- Revise the Identity row's icon on the main list, and shorten its line ("verknüpfte Geräte
  teilen deine Aufgaben") and the Link to another identity row's line ("Einen Code scannen, um
  Aufgaben mit den Geräten dieser Identität zu teilen"), English likewise.
- Rework the Sync screen so a method's details sit next to it: each method has a check mark on
  the right instead of a radio button on the left; the chosen one becomes a raised card holding
  an extra "Details" row with a chevron that opens that method's settings screen, and a one-line
  summary of its setting, or "Not configured" in red.
- Clearer labels for the two linking rows. Candidates: "Add a device" (this device shows the code)
  and "Switch to another identity" (it scans one; names the consequence).
- Automatic backups (replace the file daily) would need the password stored, wrapped under the
  KeyStore. After v1, if at all.

## How to verify

On a fresh install: create an identity and name it, add tasks, save a backup with a password to
Google Drive through the picker. Wipe the app, onboard with "I already have an identity", restore
from the file and password: every task is back. Link a second device by QR from the Identity
screen; it shows the identity's name, and a rename crosses. Every settings screen works in English
and German.
