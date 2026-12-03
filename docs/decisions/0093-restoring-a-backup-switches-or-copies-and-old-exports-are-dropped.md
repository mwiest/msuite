# 0093: Restoring a backup switches identity or only copies tasks; old exports are dropped

Date: 2026-12-03. Status: accepted; its line on `ManualSync` is replaced by 0094. Replaces 0092, whose file format, iteration count and password
rules it keeps unchanged.

## Context

0092 made a backup one file holding the snapshot and the root, wrapped under a password, and kept
restoring old manual exports (0066). It switched to the backup's identity on every restore and
asked "keep or drop" only when this device had data of its own. Three things came up:

- No one has taken real backups yet and the app isn't published, so the old-export path was only
  carrying code, results and strings.
- A user may want to move tasks from one identity to another without leaving their own.
- Within one identity, a restore can't roll anything back: newer edits win any merge (0005), on this
  device and on every linked one. And a "drop" kept the plugs' bookkeeping, so batches already read
  were never fetched again: a device returning to an identity it once belonged to would have stayed
  behind it for good.

## Decision

- The backup file is 0092's, unchanged: `"MSBK" | format | keyGen | iterations | salt | wrapped
  root | snapshot`, PBKDF2-HMAC-SHA-256 over the UTF-8 password with 600 000 iterations (stored in
  the header, more than 10 000 000 refused), the root sealed with `AesGcm` under the header plus the
  snapshot's SHA-256. A password has at least 10 characters, typed twice, no character-class rules.
  A wrong password and a damaged file read the same: "Wrong password, or the file is damaged".
- Restore opens and checks the whole file before anything changes, then always asks, with Cancel:
  - a backup of this device's identity: **Merge**;
  - another identity's backup: **Switch identity** or **Copy tasks only**. Copying merges the
    backup's tasks into this device's identity and leaves the identity as it is. Switching adopts
    the backup's root (0033's one adopt path); if this device has tasks, or lists besides "My
    Tasks", a second question asks to **keep** them, merged into the new identity, or **delete**
    them.
- Deleting also forgets every plug's bookkeeping (read batches, watermarks, unconfirmed publishes),
  in the same transaction, so the next sync reads the identity's whole namespace afresh.
- Old manual exports are no longer read: a file that isn't a backup is "not a backup this app can
  read". `ManualSync` stays in `core` as the snapshot sealing a backup carries.

## Rejected

- Keeping old exports: no one depends on them, and each restore outcome they add needs a string.
- Offering "delete" within one identity: the backup's older edits would lose to the newer ones
  still on the linked devices and the backend, so it would only look like a rollback until the next
  sync.
- One dialog with all four choices for another identity's backup: two short questions read better
  than a list in which two options differ by a clause.
- Argon2id or scrypt, and restore that never switches identity: as in 0092.

## Consequences

One file and one password bring an identity back on any device, and the same file can feed tasks
into another identity. The file's strength is the password's (offline guessing at one PBKDF2 per
guess). The first-start onboarding (settings plan, slice 6) has no identity of its own yet, so
there it only switches. A crash between adopting the root and merging leaves the device in the new
identity without the backup's tasks; restoring again completes it.
