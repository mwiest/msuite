# msuite: product

What msuite is and what its apps do today. When behaviour changes, this file changes in the same
commit. What is intended but not built is in `roadmap.md` and the plans.

Checked against the code on 2026-12-04: **the ToDo app works offline on one device, syncs live
with linked devices through a folder the user already syncs (Dropbox, Syncthing, Nextcloud), a
self-hosted relay or an S3-compatible bucket, saves
and restores a password-protected backup file, links a second device by QR, and shows or restores the identity's
key as 24 recovery words.** A device without an identity (a first start) opens on a welcome
screen ("Your tasks stay on your device. No account needed.") whose "Create a new identity" asks
for its name (required, a placeholder but nothing prefilled) and then opens the tasks. "I already
have an identity" offers scanning the code of a linked device (the same confirm as in settings) or
restoring a backup file with its password, which takes the backup's identity without asking
whether to switch or copy (there is nothing to copy into), and from there the recovery key; once
the device holds the identity, the tasks open. On first
start it
creates "My Tasks" (in the device language). The lists are tabs at the top, after a small square star tab at the very left, and the app reopens on
the tab last shown. The star tab is no list but all starred tasks: the open ones list by list in tab order,
each list's in its own order, then the done ones; it can't be reordered, and its add button adds a starred task to
"My Tasks". The selected list shows its open tasks, newest first, then its done tasks
under a "Done (n)" header that collapses them, the latest done first, grayed out and struck through. An open task has a circle to tick it: the circle fills, the title is struck through, the row pales, and then it moves down to the done ones, which show a check mark instead. Each task has a star (an empty one paler), and its notes' first line and due date
below the title. The add button opens a sheet to type a new task's title, with icons below it to add details, a due date or a star before saving; the list scrolls to the new task. Tapping a task opens its
editor in a sheet: title, notes, star, a due date picked from a calendar (display only, no reminder),
mark done or not done, and delete in the overflow menu. Title and notes are saved when you leave the
field or close the sheet. A long press drags an open task to a new place. With a sync method chosen, pulling the list down syncs now. The "+" tab creates a list;
the top bar's menu renames the selected list, moves it left or right, or deletes it after confirming
how many tasks go with it ("My Tasks" can't be deleted). The gear opens the settings: a list in two groups, Identity & data
(Identity, Sync, Backup & restore) and App (Design, About ToDo), where each row has an icon and a
line on its state (the sync line names the method and says when it last synced, that it has not
synced yet, or that it needs attention; Design names the theme and whether the colors come from the wallpaper; About the version) and opens its
own screen; the Identity line starts with the identity's name. Identity shows the name with an edit pen (tap to
rename; at most 40 characters, and a rename reaches every linked device), then, under "Devices", two rows: Add a
device warns that the code holds the identity's key and sync settings and shows this device's QR
code, with the name above it, only once asked; Switch to another identity scans another device's code
with the camera, asks "Link to *name*?" and says this device's tasks move into that identity and
are shared (a link or switch that worked returns and says so in a snackbar). A last section, Restore,
opens Backup & restore. Sync starts with a card for the active method: its name, the last sync (local date and time, on
the device's 12- or 24-hour clock) or why it is failing, and Sync now; with sync off, it says the
tasks stay on this device. Below it the methods, each a name with an icon (Off; Shared folder;
Your own relay server; Cloud storage bucket (S3)). The active method carries a filled check mark and
is a raised card with a Settings row whose line says in plain words what the method is (Syncthing,
Dropbox, Nextcloud…; A small server you run yourself; Cloudflare R2, Backblaze B2, AWS…); it turns
red with an error icon when the settings need the user (something missing, such as a bucket secret
this device lost, or the relay or bucket refusing them). Tapping a method with remembered settings
switches to it; one without opens its screen. Settings opens the method's own screen, which shows
the chosen folder's path and picks another, takes the relay's https address, or takes a bucket's endpoint,
region, bucket name, optional folder and access key pair (the secret is never shown again: the form
says it is stored on the device and offers Change to replace it; Test and connect first checks, saying so below the button, that it can read, write and
delete on the relay or bucket and, if not, says why and keeps the current method; if so, it syncs at once, says the connection works and returns), shows the group ID an operator's allowlist needs. The reasons for failing are: folder, relay or bucket unreachable, key refused, registration refused,
namespace full, access key rejected or not allowed, no such bucket, wrong region, device clock
off, or a bucket secret this device no longer has. Backup & restore saves
the tasks and the identity to one file the user picks, protected by a password of at least 10
characters typed twice, and restores such a file with its password. Restore always asks first, with Cancel: a
backup of this device's identity is merged; another identity's backup is either switched to (the
device takes that identity and, if it has tasks or lists of its own, asks whether to keep them next
to the restored ones or delete them) or only has its tasks copied into this device's identity. A
wrong password says "Wrong password, or the file is damaged"; a file that isn't a backup, such as
an export from an older version, is "not a backup this app can read". A backup from a device whose clock ran far ahead changes nothing
and says to restore it later. Its row says when the last backup was saved
("No backup yet" before the first), and when sync is on the screen says the tasks are also copied
there. It opens the Recovery key screen, which shows this
device's 24 words, copies them as a sensitive clipboard entry that
clears after 60 seconds, or restores the key from typed words (after the same confirmation). Design
picks the theme (system default, light or dark) and, on Android 12 and later, Dynamic colors: whether the colors
come from the wallpaper instead of ToDo's teal (off until turned on). About ToDo shows the version, author, licence
(GPL v3 or later), a link to the source code and the
open-source libraries used. Everything is kept on the device; Android backup is off. Its intended
features are in [`plans/v1-todo.md`](plans/v1-todo.md).

## What msuite is

A coherent set of FOSS, local-first mobile apps: small "handy helper" utilities that share design,
principles, and an optional serverless sync layer, so a user of one feels at home in the others.

It is a **proof of concept, not a product** (decision 0013). The thesis: a solo developer can build
a coherent, privacy-first FOSS suite with good UX and a shared, serverless, end-to-end-encrypted
sync layer. Success is a working demonstration of the architecture and UX, not adoption.

## Principles

| Principle | Meaning |
|---|---|
| FOSS | Open source (GPLv3, decision 0023), F-Droid-friendly. |
| Local-first | Data lives on the device; everything works offline. |
| No registration | No accounts. Identity is a shared symmetric secret (decision 0008). |
| No mandatory backend | The developer hosts nothing; sync is optional and goes through a backend the user picks. |
| No telemetry | No analytics, no crash-reporting SDKs (decision 0024). |
| Good UX | Simple, low-friction, opinionated defaults. Material 3 across all apps. |
| No proprietary Google dependencies | No GMS, FCM, ML Kit or Maps, so F-Droid publishing stays clean. |

## Coherence across apps

- Shared design language, UX patterns, and one identity and sync engine.
- Each app is useful on its own; the suite is additive.
- Each app keeps its own data (decision 0001). Apps link to each other by URI
  (`msuite://notes/<id>`) where natural, e.g. task to note, contact to calendar.
- Pair once per device: a newly installed app can import the identity and sync settings from an
  installed sibling, after the user confirms.

## Sync, as the user sees it

Partly built. Backup & restore writes the device's whole state and its identity to one file,
encrypted under a password (decision 0093), and brings both back on any device; a backend or anyone
who finds it sees only opaque bytes and can only guess the password. Live sync runs through one backend at a
time, chosen in Settings: a synced folder, where each device writes its edits 10 seconds after the
last one as encrypted files into the folder (an `msuite` folder inside the one picked, created if
missing, unless the picked one is named msuite or already holds msuite data; ToDo's files sit in
`todo` within it; if it can't be created, the folder screen says so and nothing changes) and reads the others' every 10 seconds while
the app is open, or a self-hosted relay, where each device stores the same encrypted objects over
HTTP and authenticates with a token derived from the root, or an S3-compatible bucket (Cloudflare
R2, Backblaze B2, AWS, MinIO), where each device stores the same encrypted objects and signs its
requests with the bucket's access key. The bucket's secret key is kept wrapped under the Android
KeyStore, like the group's root, never in the plain settings. Each method keeps its last folder,
address or bucket (and the bucket's secret) while another is chosen, so choosing it again starts
from there. A folder, relay or bucket that can't be reached never closes the app;
Settings says so and the edits wait on the device until it can. A relay speaks plain HTTP behind a
TLS reverse proxy; the app only accepts https addresses for a relay or bucket (a debug build also
accepts http for a LAN or emulator). A device periodically folds its own edits into one
snapshot and removes what the snapshot covers, so a backend stays bounded; if a folder or
namespace is emptied, a device that has synced before says it looks empty and, once the user
confirms that it is, refills it. Architecture in
`architecture.md`.

- Sync is optional. The user picks a backend: none (a backup file moves the tasks by hand), a synced folder
  (Syncthing, Nextcloud, Dropbox), WebDAV, an S3-compatible bucket, or the self-hostable msuite
  relay. All of them see only ciphertext.
- A new device links by scanning one QR code from a linked device, and takes the identity's name
  unless it already has one for that identity. If it already holds lists and
  tasks, they are kept and shared with the other devices. A code from an identity on a relay selects that
  relay on the linking device; a code from one on S3 selects that bucket, access key included, so
  whoever sees the code can also use the bucket; a folder is picked per device. Scanning a code of
  the device's own identity that names another relay or bucket offers to switch to it. A recovery key
  (words, QR or file) is the fallback when no device is left. There is no password reset.
- When two devices edit the same field while apart, the later edit wins and the other is lost
  (decision 0005).

## App roster

First four, in rough order of complexity: **ToDo, Notes, Contacts, Calendar** (Calendar is
hardest: recurrence, CalDAV-like). Further ideas are in `roadmap.md`.

## Non-goals

- Replicating heavyweight apps (Docs, Photos).
- Running or maintaining any backend or hosted service for users.
- Accounts, logins, proprietary SDKs.
- Monetization. Solo hobby project, unfunded; donations optional, never required.
- Adoption or user growth as a success metric. Features that prove nothing about the shared layer
  (e.g. reminders, decision 0014) wait.
