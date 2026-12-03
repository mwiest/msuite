# 0094: The manual plug is removed; a backup is the only snapshot file

Date: 2026-12-03. Status: accepted. Replaces 0066's manual plug (its live-plug half stands) and
0093's line keeping `ManualSync`.

## Context

0066 made the manual plug an export and import of one snapshot file under the root. 0093 stopped
reading those files, which left `ManualSync.import` used only by its own tests, and `ManualSync`
only sealing the snapshot inside a backup. Removing the import also showed that a restore ignored
`IngestResult.Deferred`: a backup from a device whose clock ran far ahead (0040) merged nothing,
yet with "delete" it had already wiped this device's data, and the app said "Restored".

## Decision

- `ManualSync` and its tests go. `Backup` seals the snapshot itself: a `BatchEnvelope` of every
  cell under the root, with the constant `SNAPSHOT_AAD_CONTEXT`, whose value stays
  `"msuite-manual-v1"` so the format of 0093 is unchanged.
- A restore the clock can't take yet changes nothing: the app checks before adopting the root, and
  `Replica.replaceWith` checks again before deleting. The user is told to restore later.
- The pairing QR keeps backend type `manual` (0, record 0072) as "no sync set up"; joining such a
  code now says the identity has no sync yet, not that it syncs by file transfer.

## Rejected

- Keeping `ManualSync` for its export alone: one caller, and a name for a plug that no longer
  exists.
- Renaming the QR's `manual` type: a change to 0072's wire format for a name only.
- Clamping a far-ahead backup's stamps to the local clock: it would rewrite the order of edits,
  which the merge (0005) must never do.

## Consequences

Moving tasks by hand between devices is the backup's job now, and needs its password. The
simulator's snapshot path (testing invariant 11) still covers what a restore does.
