# DevHands GUI + Oracle DB + properties Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Swing GUI that loads `devhands.properties` with startup health checks, drops egg/zip/folder patches, runs Oracle DEV SQL (verify→ddl→verify), then DevEye apply; optional PROD SQL via explicit button.

**Architecture:** Keep existing `ApplyService` for SCM. Add `config` (properties + ENC), `db` (Oracle JDBC runner + SqlSet), `gui` (Swing drop zone + dialogs + health panel). CLI keeps working; prefer properties over `.env` with short fallback.

**Tech Stack:** Java 8, Swing, Maven, existing DevEye jars, **Oracle JDBC (ojdbc)** as `system` scope under `libs/extracted/`, ALZip CLI for `.egg` on Windows.

**Specs:**
- `docs/superpowers/specs/2026-12-02-devhands-gui-design.md`
- `docs/superpowers/specs/2026-12-02-patch-2db-sql-convention.md`

## Global Constraints

- Java **1.8** only: no `record`, `var`, text blocks, `Path.of`, switch expressions
- DB dialect: **Oracle only** (`jdbc:oracle:thin:...`); no PostgreSQL
- DEV SQL auto on apply; PROD SQL **only** via 「운영 DB 반영」 button + double confirm
- Per SQL set: **verify → (if fail) ddl → verify**; first verify pass = already applied = success skip
- Passwords in properties as `ENC(...)` (Windows DPAPI when available; testable AES fallback with fixed test key in unit tests)
- Paths: `Paths.get`, classic classes with getters

---

## File map

| Path | Role |
|---|---|
| `src/main/java/devhands/config/AppProperties.java` | Load/save `devhands.properties` |
| `src/main/java/devhands/config/SecretCrypto.java` | ENC encode/decode |
| `src/main/java/devhands/config/HealthCheck.java` | Path + DB ping + grades |
| `src/main/java/devhands/config/HealthReport.java` | List of HealthItem (OK/WARN/ERROR) |
| `src/main/java/devhands/db/DbTarget.java` | DEV / PROD enum |
| `src/main/java/devhands/db/SqlSet.java` | One id: ddl/verify/rollback paths |
| `src/main/java/devhands/db/SqlSetScanner.java` | Scan `2_db/` |
| `src/main/java/devhands/db/OracleSqlRunner.java` | Split/execute SQL; verify row rules |
| `src/main/java/devhands/db/DbApplyService.java` | verify→ddl→verify orchestration |
| `src/main/java/devhands/gui/DevHandsFrame.java` | Main window |
| `src/main/java/devhands/gui/DropPanel.java` | File drop |
| `src/main/java/devhands/gui/HealthPanel.java` | Startup checklist UI |
| `src/main/java/devhands/gui/GuiMain.java` | `main` entry for GUI |
| `src/main/java/devhands/archive/ArchiveExtractor.java` | zip + ALZip egg |
| Modify: `EnvConfig` / `ApplyCommand` | Prefer properties; `.env` fallback |
| Modify: `pom.xml` | ojdbc systemPath optional note |
| `devhands.properties.example` | Sample keys (Oracle URLs) |

---

### Task 1: AppProperties + SecretCrypto (TDD)

**Files:**
- Create: `src/main/java/devhands/config/AppProperties.java`
- Create: `src/main/java/devhands/config/SecretCrypto.java`
- Create: `src/main/java/devhands/config/CryptoBackend.java` (interface: `byte[] protect(byte[])` / `unprotect`)
- Create: `src/test/java/devhands/config/AppPropertiesTest.java`
- Create: `src/test/java/devhands/config/SecretCryptoTest.java`
- Create: `devhands.properties.example`

**Interfaces:**
```java
public final class AppProperties {
  public static AppProperties load(Path file) throws IOException;
  public Path getEclipseWorkspace();
  public Path getSrcRoot(); // nullable
  public Path projectDir(String projectKey); // SRC_ROOT_<KEY> or SRC_ROOT/src/key
  public String getDeveyePasswordPlain(SecretCrypto crypto); // decrypt ENC or plain
  public String getDbUrl(DbTarget t);
  public String getDbUser(DbTarget t);
  public String getDbPasswordPlain(DbTarget t, SecretCrypto crypto);
  public Path getAlzipPath(); // nullable
  public void setEncryptedPassword(String key, String plain, SecretCrypto crypto);
  public void store(Path file) throws IOException;
}
```

- [ ] **Step 1: Test** — load sample properties; `ENC` round-trip with test CryptoBackend; missing file throws

- [ ] **Step 2: Implement** — Java `Properties` load UTF-8; values `ENC(...)` strip and decrypt

- [ ] **Step 3: `mvn -q -Dtest=AppPropertiesTest,SecretCryptoTest test`** green

- [ ] **Step 4: Commit** — `feat: load devhands.properties with ENC secrets`

---

### Task 2: HealthCheck (TDD)

**Files:**
- Create: `src/main/java/devhands/config/HealthGrade.java` (OK, WARN, ERROR)
- Create: `src/main/java/devhands/config/HealthItem.java`
- Create: `src/main/java/devhands/config/HealthReport.java`
- Create: `src/main/java/devhands/config/HealthCheck.java`
- Create: `src/test/java/devhands/config/HealthCheckTest.java`

**Interfaces:**
```java
public final class HealthCheck {
  public static HealthReport check(AppProperties props, Path propsFile, SecretCrypto crypto);
  // Optional injectable ConnectionFactory for DB ping tests without Oracle
}
```

Checks (per GUI spec §3): properties exists, workspace dir, dialog_settings.xml, SRC roots, ALZIP, ENC decrypt, DEV/PROD ping via `SELECT 1 FROM DUAL` (mockable).

- [ ] **Step 1: Test** — temp dirs: missing workspace → ERROR; missing ALZIP → WARN; fake ping fail → WARN

- [ ] **Step 2: Implement**

- [ ] **Step 3: Commit** — `feat: startup health check for paths and Oracle ping`

---

### Task 3: SqlSet scanner + OracleSqlRunner (TDD)

**Files:**
- Create: `src/main/java/devhands/db/*.java` (SqlSet, SqlSetScanner, OracleSqlRunner, ScriptResult)
- Create: `src/test/java/devhands/db/SqlSetScannerTest.java`
- Create: `src/test/java/devhands/db/OracleSqlRunnerTest.java` (H2 **not** used — use mock Connection/Statement or extract StatementExecutor interface)

**Interfaces:**
```java
public final class SqlSet {
  String getId(); // e.g. 65_tcamp_add_rsvt
  Path getDdl(); Path getVerify(); Path getRollback();
}
public final class SqlSetScanner {
  public static List<SqlSet> scan(Path dbDir); // sorted by id; require all 3 files
}
public final class OracleSqlRunner {
  public ScriptResult runScript(Connection c, Path sqlFile, boolean verifyMode);
  // verifyMode: each SELECT must return >=1 row or fail
}
```

- [ ] **Step 1: Test** — scanner finds triples; incomplete set skipped or error; runner splits on `;` and runs; verify 0-row fails

- [ ] **Step 2: Implement** — simple splitter (ignore `;` inside quotes/strings best-effort); PL/SQL `BEGIN...END;` as one statement if needed v1: document limitation

- [ ] **Step 3: Commit** — `feat: scan 2_db SQL sets and run Oracle scripts`

---

### Task 4: DbApplyService verify→ddl→verify (TDD)

**Files:**
- Create: `src/main/java/devhands/db/DbApplyService.java`
- Create: `src/main/java/devhands/db/DbApplyReport.java`
- Create: `src/test/java/devhands/db/DbApplyServiceTest.java`

**Interfaces:**
```java
public final class DbApplyService {
  public DbApplyReport apply(Path patchDir, Connection conn, boolean runRollbackOnFail);
}
```

Per set: verify; if pass → SKIPPED_ALREADY; else ddl then verify; fail → optional rollback.

- [ ] **Step 1: Test** — fake runner: already verified skips ddl; fail then ddl then ok; ddl then verify fail triggers rollback flag

- [ ] **Step 2: Implement**

- [ ] **Step 3: Commit** — `feat: Oracle db apply with verify-before-ddl`

---

### Task 5: ArchiveExtractor (zip + ALZip egg)

**Files:**
- Create: `src/main/java/devhands/archive/ArchiveExtractor.java`
- Create: `src/test/java/devhands/archive/ArchiveExtractorTest.java`

**Interfaces:**
```java
public final class ArchiveExtractor {
  public static Path extractToTemp(Path archiveOrDir, Path alzipExe) throws IOException;
  // dir → return as-is; zip → unzip; egg → ProcessBuilder alzip; else error
}
```

- [ ] **Step 1: Test** — zip round-trip; plain dir identity; egg without alzip → clear IOException

- [ ] **Step 2: Implement**

- [ ] **Step 3: Commit** — `feat: extract patch zip/egg for GUI drop`

---

### Task 6: Swing GUI shell + health panel

**Files:**
- Create: `src/main/java/devhands/gui/GuiMain.java`
- Create: `src/main/java/devhands/gui/DevHandsFrame.java`
- Create: `src/main/java/devhands/gui/HealthPanel.java`
- Create: `src/main/java/devhands/gui/DropPanel.java`
- Modify: `src/main/java/devhands/Main.java` — if args empty or `gui` subcommand → GuiMain; else picocli

**Behavior:**
- On show: load properties, run HealthCheck on SwingWorker, fill HealthPanel, warn dialog if WARN/ERROR
- Drop zone accepts egg/zip/dir
- Log JTextArea
- Buttons: Reload config, Apply (disabled until drop + health OK enough), 「운영 DB 반영」 disabled until DEV apply success this session

- [ ] **Step 1: Implement frame + drop + health (manual smoke OK; unit-test DropPanel accept list if easy)**

- [ ] **Step 2: Wire DEV DbApplyService then existing ApplyService (reuse ApplyRequest)**

- [ ] **Step 3: PROD button — JOptionPane confirm twice (patch name + type "운영") then DbApplyService on PROD connection**

- [ ] **Step 4: Commit** — `feat: Swing GUI drop apply with Oracle DEV/PROD SQL`

---

### Task 7: CLI properties migration + example + README

**Files:**
- Modify: `ApplyCommand` / config load to try `devhands.properties` then `.env`
- Create/update: `devhands.properties.example`
- Modify: `README.md` — Oracle, properties, GUI launch `scripts/devhands gui` or `java ... GuiMain`

- [ ] **Step 1: Document** Oracle URL examples, ENC, health check, 2_db Oracle conventions link

- [ ] **Step 2: `mvn test` all green**

- [ ] **Step 3: Commit** — `docs: GUI Oracle properties and launch`

---

## Spec coverage

| Spec item | Task |
|---|---|
| `devhands.properties` + ENC | 1 |
| Startup health check warnings | 2, 6 |
| Oracle JDBC ping / SQL | 2, 3, 4 |
| verify before ddl skip | 4 |
| egg/zip/folder drop | 5, 6 |
| DEV auto SQL | 4, 6 |
| PROD button double confirm | 6 |
| `.env` fallback | 7 |

## ojdbc note

Place `ojdbc8.jar` (or team-standard) at `libs/extracted/ojdbc8.jar` and add `system` dependency in `pom.xml`. Do not commit proprietary jar if license forbids — document download step in README.
