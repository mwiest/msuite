# 0095: The identity's name is a synced record keyed by the root, and the QR carries it

Date: 2026-12-04. Status: accepted. For `plans/settings.md` slice 5.

## Context

Settings now presents the group root as an **identity** that linked devices share, and users tell
identities apart by a name ("Marc", "Family"). A rename has to reach every linked device, so the
name is synced data, not a setting. Linking (QR, recovery words, a backup switch) moves a device
from one identity to another. If the name record were the same record in every identity, a device
that had named its own identity would carry that name into the new one, and last-writer-wins would
let the newer of the two rename the whole identity. A device linking by QR also wants the name
before its first sync, and without sync it would never get one.

## Decision

- The name is one cell: `CoreFields.NAME` (`Value.Text`) on a record whose ID is the first 128 bits
  of `HKDF-SHA256(root, "msuite-identity-record-v1")` (`identityRecordId` in `core/sync`). The
  record has no `TYPE`, so no app projection shows it. It syncs and merges like any other cell.
- A device reads the name from the record its current root names. After linking, its old name
  sits under another ID and is ignored; a "copy tasks only" restore of another identity's backup
  brings that identity's name record along, and it is ignored too.
- The pairing QR moves to payload format 2, which adds the name after the root:
  `format (2) | keyGen | root | name length (1 byte) | name (UTF-8) | backend type | section | checksum`.
  The name is at most 255 UTF-8 bytes; the app limits it to 40 characters. Builds still read
  format 1 as an unnamed code and write only format 2.
- The confirm before linking shows the name. After a QR link, the device writes the code's name
  only when its record for the new root has none yet, so it never overwrites a newer rename that
  arrived first.
- An empty name means unnamed: identities that existed before this decision, and links by recovery
  words before the first sync.

## Rejected

- One record with a fixed ID, like "My Tasks": simplest, but linking or copying tasks from another
  identity can rename the whole identity through last-writer-wins, unless special cases drop the
  local name cell.
- A local setting per device: a rename wouldn't reach the other devices.
- Keeping payload format 1 and leaving the name out of the QR: the confirm can't name what the user
  links to, and a device without sync never learns the name.
- Appending the name after the backend section: a type fixes its section up to the checksum
  (record 0072), so the name would need a length anyway and old builds still couldn't read it; at a
  fixed place after the root it stays with the identity fields, before what only some types carry.

## Consequences

Renaming is one write and needs no merge rule of its own. Each identity a device has passed through
leaves one small name record behind; it syncs but nothing reads it. Older builds can't read
format-2 codes and report them as unreadable, which a proof of concept with every device on the
same build accepts. Another app of the suite can read the same name from its own replica the same
way, though each app's replica holds its own copy until a shared identity store exists.
