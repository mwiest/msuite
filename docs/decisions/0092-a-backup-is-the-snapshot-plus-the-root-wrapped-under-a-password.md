# 0092: A backup is the snapshot plus the root, wrapped under a password

Date: 2026-12-03. Status: replaced by 0093. Builds on 0011, 0066 and 0073.

## Context

The manual export (0066) only imports back on a device that holds the same root, so after losing
the only phone it is useless without the recovery words (0073): two secrets to keep, and users
don't keep the second. The settings plan wants one file that brings everything back with a password
the user picks. cryptography-kotlin 0.6.0 has PBKDF2 (RFC 8018), backed by the JDK provider on
Android 26+ and the JVM.

## Decision

- A backup file is a cleartext header, the root wrapped under the password, then today's manual
  snapshot (0066) unchanged:

  ```
  "MSBK" | format (1 byte, 1) | keyGen (int) | iterations (int) | salt (32) | wrapped root (32 + 16) | snapshot
  ```

  Integers are big-endian (0070). The key is `PBKDF2-HMAC-SHA-256(password as UTF-8, salt,
  iterations)`, 32 bytes; the root is sealed with `AesGcm` (0010) under it. The salt is fresh per
  file, so each key seals one root and the fixed nonce never repeats. The AAD is the header plus the
  SHA-256 of the snapshot, so changing any byte of the file fails the open.
- **600 000 iterations** (OWASP's figure for PBKDF2-HMAC-SHA-256), written in the header so a later
  build can raise it and still read older files. A file asking for more than 10 000 000 is refused
  as unreadable rather than run.
- A password has at least **10 characters**, typed twice when saving, with no rules about character
  classes (NIST SP 800-63B).
- Restoring adopts the backup's root, the way linking does (0033). If the root differs and this
  device has data of its own (a task, or a list besides "My Tasks"), the user chooses: merge it into
  the restored identity, or drop it. The file is opened and checked entirely before anything
  changes. The sync setup stays as it is, like a restore from the recovery words.
- An old export starts with format byte `1` where a backup starts with `M`; Restore still takes
  one and imports it as before, without a password.
- A wrong password and a damaged file can't be told apart (GCM fails the same way); the app says
  "Wrong password, or the file is damaged".

## Rejected

- Argon2id or scrypt: stronger against GPUs, but cryptography-kotlin offers neither, and 0010 rules
  out rolling our own or adding libsodium.
- The recovery words as the only way back: two secrets to keep, and 24 words are easy to lose.
- Encrypting the whole file under the password and dropping the root envelope: the snapshot would
  need a second format, and an old export couldn't share the restore path.
- Restore keeping this device's identity and only merging tasks: after a lost phone the user would
  land in a new identity their other devices don't share.
- Always dropping or always merging this device's data: dropping silently loses work, and merging
  is not always what someone restoring onto a test install wants. 0033's "don't ask" was for linking,
  where the device's data is plainly meant to be shared.

## Consequences

One file and one password bring an identity back on any device. The file's strength is the
password's: anyone with the file can guess offline at about one PBKDF2 per guess, so a weak password
in a shared cloud folder is the main risk. The password isn't Unicode-normalized; the same keyboard
types the same bytes, but a different input method might not. Saving and restoring take a moment
(PBKDF2 runs once each). Rotation (0008) would add a format with one wrapped root per generation. An
automatic backup would need the password stored, and so a decision of its own.
