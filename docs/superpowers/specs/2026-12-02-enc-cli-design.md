# ENC CLI design

**Date:** 2026-12-02  
**Status:** approved  
**Scope:** AES `ENC(...)` encrypt/decrypt CLI only. No Windows DPAPI.

## Goal

Make `ENC(...)` values for `devhands.properties` without hand-rolling Base64. Reuse existing `AesCryptoBackend` + `SecretCrypto`. Vanilla Java only (no JNA/JNI).

## Non-goals

- Windows DPAPI backend
- GUI password picker
- Writing properties file for the user (stdout only; paste into properties)

## Approaches considered

| | Shape | Pros | Cons |
|---|---|---|---|
| A | Positional args only | Simple | Shell history may keep secrets |
| B | `--plain` / `--value` flags | Explicit | Verbose |
| **C (chosen)** | **Positional if present, else stdin** | History optional; scripts friendly | Slightly more code |

Chosen: **A+C** — `encrypt`/`decrypt` take optional positional; if missing, read one line from stdin (trim trailing newline only).

## CLI

Subcommands on existing `devhands` (picocli), registered next to `apply`:

```text
devhands encrypt [PLAIN]
devhands decrypt [ENC_VALUE]
```

Examples:

```bash
# args
./scripts/devhands encrypt 'my-secret'
# → ENC(base64...)

./scripts/devhands decrypt 'ENC(...)'
# → my-secret

# stdin (prefer for secrets)
printf '%s' 'my-secret' | ./scripts/devhands encrypt
echo 'ENC(...)' | ./scripts/devhands decrypt
```

Windows: `scripts\devhands.cmd encrypt ...` same args.

## Key source

- Require env `DEVHANDS_SECRET_KEY` via `AesCryptoBackend.fromEnv()`.
- Missing/empty key → stderr message, exit **2** (usage), same family as other CLI usage errors.
- No `--key` flag (avoid argv leakage; env only).

## Behavior

| Command | Success stdout | Fail |
|---|---|---|
| `encrypt` | single line `ENC(...)` + newline | empty plain allowed (encrypts empty string); missing key → 2; crypto error → 1 |
| `decrypt` | plaintext + newline | not `ENC(...)` form → treat as usage error 2 (or print as-is? **reject**: must look like ENC); bad base64 / wrong key → 1 |

**Decrypt strictness:** input must match `SecretCrypto.isEncrypted`; otherwise exit 2 with message. Do not pass-through plain (CLI is for secrets, not identity).

**Input empty:**
- No positional and stdin EOF/empty → exit 2.

## Exit codes

Align with `ApplyCommand`: `0` ok, `1` fail, `2` usage.

## Files

| Path | Role |
|---|---|
| `src/main/java/devhands/cli/EncryptCommand.java` | `encrypt` subcommand |
| `src/main/java/devhands/cli/DecryptCommand.java` | `decrypt` subcommand |
| `src/main/java/devhands/Main.java` | register subcommands |
| `src/test/java/devhands/cli/EncCommandTest.java` | unit tests (inject `SecretCrypto` / backend; no real env required in tests) |
| `README.md` | short “ENC 도구” section pointing at commands |

Optional shared helper (if duplication hurts): `cli/EncIo.java` for “arg or stdin” + exit wiring. Prefer inject `SecretCrypto` via package-visible ctor for tests; default ctor uses `AesCryptoBackend.fromEnv()`.

## Test plan

1. encrypt known plain with test backend → `ENC(...)` round-trip decrypt equals plain.
2. decrypt invalid (not ENC) → exit 2.
3. decrypt bad payload → exit 1.
4. no arg + empty stdin → exit 2.
5. (manual) missing `DEVHANDS_SECRET_KEY` → exit 2.

## Out of scope follow-ups

- DPAPI `CryptoBackend`
- `devhands properties set-password KEY` that edits the file in place
