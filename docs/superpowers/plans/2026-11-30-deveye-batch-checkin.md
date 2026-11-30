# DevEye Batch Checkout/Checkin CLI Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** CLI accepts a patch directory, warns on `2_db`, overlays `1_src/src` onto `.env` `SRC_ROOT`, then DevEye checkout(LOCK)→checkin(COMMIT) per FILES.txt with per-file comments.

**Architecture:** Maven Java 11 app. Env + overlay + parsers are pure/unit-tested. `DevEyeSession` wraps `VcsClient`. `ApplyService` runs: DbWarn → SrcOverlay → parse → per-project LOCK/COMMIT. Checkin uploads files from `{SRC_ROOT}/src/{path}` after overlay.

**Tech Stack:** Java 8 (`1.8`), Maven, JUnit 5, picocli, DevEye jars under `libs/`.

## Global Constraints

- **Java 8 only:** `maven.compiler.source/target=1.8`. No `record`, no text blocks, no switch expressions, no `var`.
- Spec: `docs/superpowers/specs/2026-11-30-deveye-batch-checkin-design.md`
- Primary input: `--patch <twp-patch-...>`
- `.env`: `SRC_ROOT`, `ECLIPSE_WORKSPACE`, `DEVEYE_PASSWORD`, optional `SRID`
- Overlay: `{patch}/1_src/src/` → `{SRC_ROOT}/src/`
- `2_db` present: **warn only, continue** (list SQL files)
- FILES: `{path}\t{comment}`; project key = first path segment
- Checkout `LOCK(repo, path, "0")`; Checkin `COMMIT(srcRootFile, repo, vcsPath, srid, false, comment)`
- Password from `--password` or `DEVEYE_PASSWORD` only
- v1 out: auto-run SQL, deletes, secure coding, password decrypt

## File Structure

```
pom.xml
.env.example
.gitignore
scripts/extract-deveye-libs.sh
scripts/devhands
src/main/java/devhands/
  Main.java
  cli/ApplyCommand.java
  env/EnvConfig.java
  overlay/DbWarn.java
  overlay/SrcOverlay.java
  model/{FileEntry,ProjectConfig,MappedFile,ApplyMode}.java
  parse/FilesParser.java
  config/DialogSettingsReader.java
  map/PathMapper.java
  scm/{DevEyeSession,ApplyService,DevEyeOps}.java
  report/ApplyReport.java
src/test/java/devhands/...
src/test/resources/fixtures/{sample-FILES.txt,dialog_settings.xml}
libs/
```

---

### Task 1: Maven scaffold + extract DevEye libs

**Files:**
- Create: `pom.xml`, `.gitignore`, `scripts/extract-deveye-libs.sh`, stub `Main.java`

**Interfaces:**
- Produces: project compiles with system-scope jars in `libs/extracted/`

- [ ] **Step 1: Write `.gitignore`**

```
target/
libs/extracted/
.idea/
*.iml
.DS_Store
.env
```

- [ ] **Step 2: Write `scripts/extract-deveye-libs.sh`**

```bash
#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
PLUGIN_JAR=$(ls "$ROOT"/libs/com.deveye.plugin_*.jar | head -1)
OUT="$ROOT/libs/extracted"
rm -rf "$OUT"
mkdir -p "$OUT/tmp"
unzip -qo "$PLUGIN_JAR" "lib/*" -d "$OUT/tmp"
mv "$OUT"/tmp/lib/*.jar "$OUT/"
rm -rf "$OUT/tmp"
ls "$OUT"
```

- [ ] **Step 3: Run extract**

Run: `chmod +x scripts/extract-deveye-libs.sh && ./scripts/extract-deveye-libs.sh`  
Expected: `com.deveye.client.vcs-6.4.0.jar` listed

- [ ] **Step 4: Write `pom.xml`**

Same as prior plan: Java 11, picocli 4.7.6, junit 5.10.2, systemPath deps for extracted client.vcs, core, commons-net, commons-codec, jackson-*, slf4j-api, logback-*, commons-io. Main-class `devhands.Main`.

- [ ] **Step 5: Stub Main + compile**

```java
package devhands;
public class Main {
  public static void main(String[] args) {}
}
```

Run: `mvn -q -DskipTests compile` → BUILD SUCCESS

- [ ] **Step 6: Commit**

```bash
git add .gitignore pom.xml scripts/extract-deveye-libs.sh src/main/java/devhands/Main.java
git commit -m "chore: scaffold Maven project and DevEye lib extract"
```

---

### Task 2: EnvConfig (TDD)

**Files:**
- Create: `src/main/java/devhands/env/EnvConfig.java`
- Create: `src/test/java/devhands/env/EnvConfigTest.java`
- Create: `.env.example`

**Interfaces:**
- Produces: `record EnvConfig(Path srcRoot, Path eclipseWorkspace, String password, String srid)`
- `EnvConfig.load(Path envFile)` — KEY=VALUE lines, ignore `#` and blanks
- Missing required keys → `IllegalArgumentException` listing key names
- `password` / `srid` may be empty string if absent (CLI fills later)

- [ ] **Step 1: Write failing test**

```java
package devhands.env;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import static org.junit.jupiter.api.Assertions.*;

class EnvConfigTest {
  @TempDir Path dir;

  @Test
  void loadsRequiredKeys() throws Exception {
    Path env = dir.resolve(".env");
    Files.writeString(env, """
        SRC_ROOT=/data/srcroot
        ECLIPSE_WORKSPACE=/data/ws
        DEVEYE_PASSWORD=secret
        SRID=282
        """);
    EnvConfig c = EnvConfig.load(env);
    assertEquals(Path.of("/data/srcroot"), c.srcRoot());
    assertEquals(Path.of("/data/ws"), c.eclipseWorkspace());
    assertEquals("secret", c.password());
    assertEquals("282", c.srid());
  }

  @Test
  void missingSrcRootFails() throws Exception {
    Path env = dir.resolve(".env");
    Files.writeString(env, "ECLIPSE_WORKSPACE=/ws\nDEVEYE_PASSWORD=x\n");
    assertThrows(IllegalArgumentException.class, () -> EnvConfig.load(env));
  }
}
```

- [ ] **Step 2: Run — expect fail** — `mvn -q -Dtest=EnvConfigTest test`

- [ ] **Step 3: Implement `EnvConfig`**

Parse lines; strip optional surrounding quotes; require `SRC_ROOT`, `ECLIPSE_WORKSPACE`; `DEVEYE_PASSWORD` and `SRID` optional default `""`.

- [ ] **Step 4: Write `.env.example`**

```
ECLIPSE_WORKSPACE=/path/to/eclipse-ws
SRC_ROOT=/path/to/source-root
DEVEYE_PASSWORD=
# SRID=
```

- [ ] **Step 5: Run — expect pass** — `mvn -q -Dtest=EnvConfigTest test`

- [ ] **Step 6: Commit**

```bash
git add src/main/java/devhands/env src/test/java/devhands/env .env.example
git commit -m "feat: load SRC_ROOT and workspace from .env"
```

---

### Task 3: DbWarn + SrcOverlay (TDD)

**Files:**
- Create: `src/main/java/devhands/overlay/DbWarn.java`
- Create: `src/main/java/devhands/overlay/SrcOverlay.java`
- Create: `src/test/java/devhands/overlay/DbWarnTest.java`
- Create: `src/test/java/devhands/overlay/SrcOverlayTest.java`

**Interfaces:**
- `DbWarn.Result warnIfPresent(Path patchDir)` → `record Result(boolean warned, List<String> sqlFiles, String message)`
  - If `{patch}/2_db` missing or empty → `warned=false`
  - Else list regular files (non-recursive or shallow), build message starting with `[WARN] 2_db/ detected`
  - **Never throws to stop apply**
- `SrcOverlay.copy(Path patchDir, Path srcRoot, boolean dryRun) -> List<Path> copiedRelative`
  - Source: `patchDir.resolve("1_src/src")`
  - Dest: `srcRoot.resolve("src")`
  - Walk files under source; copy to dest keeping relative path; create parents; overwrite
  - `dryRun=true`: do not write; still return would-be relative paths

- [ ] **Step 1: DbWarn failing test**

```java
@Test
void warnsWhen2DbHasFiles(@TempDir Path patch) throws Exception {
  Files.createDirectories(patch.resolve("2_db"));
  Files.writeString(patch.resolve("2_db/99_test.sql"), "select 1;");
  var r = DbWarn.warnIfPresent(patch);
  assertTrue(r.warned());
  assertTrue(r.message().contains("2_db"));
  assertTrue(r.sqlFiles().stream().anyMatch(s -> s.contains("99_test.sql")));
}

@Test
void noWarnWithout2Db(@TempDir Path patch) {
  var r = DbWarn.warnIfPresent(patch);
  assertFalse(r.warned());
}
```

- [ ] **Step 2: SrcOverlay failing test**

```java
@Test
void overlaysIntoSrcRoot(@TempDir Path root) throws Exception {
  Path patch = root.resolve("patch");
  Path srcRoot = root.resolve("srcroot");
  Path rel = Path.of("twp/main/java/A.java");
  Path srcFile = patch.resolve("1_src/src").resolve(rel);
  Files.createDirectories(srcFile.getParent());
  Files.writeString(srcFile, "class A {}");
  SrcOverlay.copy(patch, srcRoot, false);
  assertEquals("class A {}", Files.readString(srcRoot.resolve("src").resolve(rel)));
}

@Test
void dryRunDoesNotWrite(@TempDir Path root) throws Exception {
  Path patch = root.resolve("patch");
  Path srcRoot = root.resolve("srcroot");
  Path rel = Path.of("twp/main/java/A.java");
  Path srcFile = patch.resolve("1_src/src").resolve(rel);
  Files.createDirectories(srcFile.getParent());
  Files.writeString(srcFile, "x");
  SrcOverlay.copy(patch, srcRoot, true);
  assertFalse(Files.exists(srcRoot.resolve("src").resolve(rel)));
}
```

- [ ] **Step 3: Run — expect fail** — `mvn -q -Dtest=DbWarnTest,SrcOverlayTest test`

- [ ] **Step 4: Implement DbWarn + SrcOverlay**

Use `Files.walk` for overlay; skip directories in copy list; copy with `StandardCopyOption.REPLACE_EXISTING`.

- [ ] **Step 5: Run — expect pass**

- [ ] **Step 6: Commit**

```bash
git add src/main/java/devhands/overlay src/test/java/devhands/overlay
git commit -m "feat: warn on 2_db and overlay 1_src onto SRC_ROOT"
```

---

### Task 4: FilesParser (TDD)

**Files:**
- Create: `model/FileEntry.java`, `model/ApplyMode.java`, `parse/FilesParser.java`
- Create: `FilesParserTest.java`, `fixtures/sample-FILES.txt`

**Interfaces:**
- `record FileEntry(String projectKey, String path, String comment)`
- `FilesParser.ParseResult parse(Path)` with `entries`, `headerSrid`, `patchName`
- Empty comment / missing TAB → `IllegalArgumentException`

- [ ] **Step 1: Fixture** (tabs between path and comment)

```
# patch: twp-patch-20261130-35
# srid: 282
# path	comment
twp/main/java/geps/user/bbs/web/UserBbsCtrl.java	[282] System.out 삭제
twpadm/main/resources/egovframework/sqlmap/sql-mapper-config.xml	[283] defaultFetchSize 100
```

- [ ] **Step 2: Tests** — parse fixture; reject empty comment; ignore blank/# lines

- [ ] **Step 3: Run fail → implement → pass**

Parser rules: `# srid:` / `# patch:` headers; body split on first `\t`; `projectKey = path.split("/")[0]`.

- [ ] **Step 4: Commit** — `feat: parse FILES.txt path/comment with header srid`

---

### Task 5: DialogSettingsReader (TDD)

**Files:**
- `model/ProjectConfig.java`, `config/DialogSettingsReader.java`
- tests + `fixtures/dialog_settings.xml`

**Interfaces:**
- `ProjectConfig(projectName, server, port, loginId, repositoryId, remoteMountPoint, localMountPoint, List<Mapping>)`
- `Mapping(local, remote, recursive)`
- `DialogSettingsReader.load(Path workspace, String projectName)`
- Path: `{ws}/.metadata/.plugins/com.deveye.plugin/dialog_settings.xml`

- [ ] **Step 1: Fixture XML** with sections `twp` and `twpadm` (keys: server, port, loginID, repositoryID, remoteMountPoint, localMountPoint; optional nested map section)

- [ ] **Step 2: Tests** — load twp; missing project throws

- [ ] **Step 3: Implement DOM parse → pass**

- [ ] **Step 4: Commit** — `feat: load DevEye DialogSettings per Eclipse project`

---

### Task 6: PathMapper (TDD) — local file under SRC_ROOT

**Files:**
- `model/MappedFile.java`, `map/PathMapper.java`, `PathMapperTest.java`

**Interfaces:**
- `record MappedFile(FileEntry entry, String eclipseProject, String vcsPath, Path workspaceLocalFile)`
- `PathMapper.map(FileEntry entry, ProjectConfig cfg, Path srcRoot) -> MappedFile`
- `workspaceLocalFile = srcRoot.resolve("src").resolve(entry.path())`
- VCS: mapping prefix replace, else `join(remoteMountPoint, entry.path())`
- `resolveEclipseProject(projectKey, projectMap)`

- [ ] **Step 1: Tests**

```java
@Test
void localFileUnderSrcRoot() {
  var entry = new FileEntry("twp", "twp/main/java/A.java", "c");
  var cfg = new ProjectConfig("twp","h",1,"u","R","/vcs/root","", List.of());
  MappedFile m = PathMapper.map(entry, cfg, Path.of("/data/root"));
  assertEquals(Path.of("/data/root/src/twp/main/java/A.java"), m.workspaceLocalFile());
  assertEquals("/vcs/root/twp/main/java/A.java", m.vcsPath());
}
```

- [ ] **Step 2: Implement → pass → commit** — `feat: map FILES paths to VCS and SRC_ROOT locals`

---

### Task 7: DevEyeSession

**Files:**
- `scm/DevEyeOps.java`, `scm/DevEyeSession.java`

**Interfaces:**
```java
public interface DevEyeOps extends AutoCloseable {
  void checkout(String vcsPath) throws Exception;
  void checkin(Path localFile, String vcsPath, String srid, String comment) throws Exception;
}
```

`DevEyeSession.open(ProjectConfig, password)` → connect + LOGIN; `LOCK(...,"0")`; `COMMIT(..., false, comment)`; close → LOGOUT + disconnect.

- [ ] **Step 1: Implement + `mvn -q -DskipTests compile`**
- [ ] **Step 2: Commit** — `feat: wrap VcsClient LOCK/COMMIT session`

---

### Task 8: ApplyService (TDD with fake ops)

**Files:**
- `report/ApplyReport.java`, `scm/ApplyService.java`, `ApplyServiceTest.java`

**Interfaces:**
- `ApplyService.apply(ApplyRequest) -> ApplyReport`
- Request includes: patchDir, env, files path, mode, dryRun, skipCopy, password override, srid override, projectMap, sessionFactory, configLoader
- Order: DbWarn (print message) → SrcOverlay (unless skipCopy/dryRun write) → parse FILES → group by project → open session → per file checkout/checkin per mode
- Missing workspace local file → failure row
- `dryRun`: no SCM calls; overlay dry; still run DbWarn

- [ ] **Step 1: Test** — fake ops records LOCK then COMMIT; dryRun zero SCM; 2_db warn flag true when present

- [ ] **Step 2: Implement → pass → commit** — `feat: orchestrate overlay warn and checkout/checkin`

---

### Task 9: Picocli CLI + runner

**Files:**
- `cli/ApplyCommand.java`, update `Main.java`, `scripts/devhands`

**Interfaces:**
```
apply --patch <dir>
  [--env .env]
  [--workspace]
  [--files]
  [--password]
  [--srid]
  [--project-map]
  [--mode all|checkout|checkin]
  [--skip-copy]
  [--dry-run]
```

Resolve FILES: if `--files` absent, glob `{patch}/*-FILES.txt` — must be exactly one match.

Print DbWarn message to stderr. Print overlay count. Print ApplyReport. Exit 0/1/2 (2=usage/config).

- [ ] **Step 1: Implement ApplyCommand + Main**
- [ ] **Step 2: `scripts/devhands`** — extract libs, `mvn package`, java -cp with extracted + picocli + main jar
- [ ] **Step 3: Dry-run smoke** with real patch path + temp `.env` pointing at temp SRC_ROOT and fixture workspace settings
- [ ] **Step 4: Commit** — `feat: add apply CLI for patch dir workflow`

---

### Task 10: README + full test

**Files:**
- `README.md`

- [ ] **Step 1: Document** patch layout, `.env`, `2_db` warn, overlay, FILES format, CLI examples
- [ ] **Step 2: `mvn test`** all green
- [ ] **Step 3: Commit** — `docs: usage for patch apply workflow`

---

## Spec Coverage

| Spec item | Task |
|---|---|
| `--patch` entry | Task 9 |
| `.env` SRC_ROOT/workspace/password | Task 2, 9 |
| `2_db` warn continue | Task 3, 8 |
| overlay `1_src/src` → `SRC_ROOT/src` | Task 3, 8 |
| FILES parse | Task 4 |
| DialogSettings | Task 5 |
| Path map to SRC_ROOT local | Task 6 |
| LOCK/COMMIT | Task 7–8 |
| CLI dry-run / skip-copy | Task 9 |

## Placeholder Scan

None. If real `dialog_settings.xml` structure differs, adjust Task 5 using a user-provided sample while keeping the same key names.
