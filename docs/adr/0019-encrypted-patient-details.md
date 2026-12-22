# 0019. Patient details are encrypted in the database

**Status:** Accepted, extends [0004](0004-flyway-schema-migrations.md) · **Date:** 2026-12-22

## Context

Whoever gets hold of a backup, a disk or a read-only database account could read why somebody saw a doctor. Encrypted disks
don't help against the first and the last.

## Decision

- The application encrypts single columns with AES-256-GCM and the key from `NIVA_ENCRYPTION_KEY`, which already protects
  the second login step. The column's name is part of the encryption, so a value can't be moved to another column.
- Encrypted: `patients` e-mail, date of birth, gender and notes; `appointments` reason and reason for cancelling;
  transcripts, questions for call-backs and reasons for a handoff; `notifications` recipient and contents.
- **Not encrypted: name and phone number**, in `patients`, and phone numbers of conversations. The front desk searches for
  parts of both, which the database can't do with encrypted values. Appointment times, doctors and departments aren't
  encrypted either. Use encrypted disks and encrypted backups in addition.
- Migration `V21` is written in Java, because the key isn't in the database. It encrypts existing rows in one transaction.

## Alternatives

- **Encrypting everything, with hashes for the search.** Only finds whole phone numbers and whole words. Hashes of phone
  numbers are quickly reversed by trying all of them unless they use a key, too.
- **Encryption by MySQL** (`InnoDB` data-at-rest). Doesn't protect against a stolen database account or SQL dumps.

## Consequences

- **Losing the key loses these values.** It needs its own backup, apart from the database's.
- New columns can't be searched or sorted when they are encrypted.
- Versions before and after `V21` can't run at the same time: the older one would show encrypted text and store plain text.
  Stop the old version first.
- After replacing the key, old values stay readable through `NIVA_ENCRYPTION_PREVIOUS_KEYS` until they are saved again.
- Someone with access to the running application's memory or environment has the key.
