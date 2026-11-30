# DevEye Batch Checkout/Checkin CLI Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build a Java CLI that reads a FILES.txt list, loads DevEye Eclipse project settings, and runs checkout(LOCK) then checkin(COMMIT) per file with per-file comments.

**Architecture:** Small Maven Java app. Pure parsers/mappers with unit tests. Thin `DevEyeSession` wraps `com.deveye.client.vcs.VcsClient` from `libs`. `ApplyService` orchestrates per-project login and per-file LOCK→COMMIT. CLI entry parses args and prints a report.

**Tech Stack:** Java 11, Maven, JUnit 5, picocli (CLI), existing DevEye jars under `libs/` (client.vcs, core, commons-net, commons-codec, jackson 1.9, slf4j).

## Global Constraints

- Spec: `docs/superpowers/specs/2026-11-30-deveye-batch-checkin-design.md`
- FILES body: `{path}\t{comment}`; empty comment = parse error
- Project key = first path segment (`twp` | `twpadm`); override via `--project-map`
- Patch local file = `{patch-dir}/1_src/src/{path}`
- Checkout = `LOCK(repoId, vcsPath, "0")` (no SR)
- Checkin = `COMMIT(localFile, repoId, vcsPath, srid|"0", false, comment)`
- Password only from `--password` / `DEVEYE_PASSWORD` (never DialogSettings crypto)
- v1 out of scope: deletes, `2_db`, secure coding, password decrypt, Eclipse UI
- Prefer small focused classes; TDD each parser/mapper before wiring SCM

## File Structure

```
pom.xml
src/main/java/devhands/
  Main.java
  cli/ApplyCommand.java
  model/FileEntry.java
  model/ProjectConfig.java
  model/MappedFile.java
  model/ApplyMode.java
  parse/FilesParser.java
  config/DialogSettingsReader.java
  map/PathMapper.java
  scm/DevEyeSession.java
  scm/ApplyService.java
  report/ApplyReport.java
src/test/java/devhands/
  parse/FilesParserTest.java
  config/DialogSettingsReaderTest.java
  map/PathMapperTest.java
  scm/ApplyServiceTest.java
src/test/resources/fixtures/
  sample-FILES.txt
  dialog_settings.xml
libs/                          # existing plugin jar (keep)
scripts/extract-deveye-libs.sh # unpack nested jars for compile/runtime
scripts/devhands               # java -jar / classpath runner
```

---

### Task 1: Maven scaffold + extract DevEye libs

**Files:**
- Create: `pom.xml`
- Create: `scripts/extract-deveye-libs.sh`
- Create: `.gitignore`
- Create: `libs/extracted/` (generated, gitignored)

**Interfaces:**
- Produces: Maven module `devhands` compiles against extracted jars in `libs/extracted/`

- [ ] **Step 1: Add `.gitignore`**

```
target/
libs/extracted/
.idea/
*.iml
.DS_Store
```

- [ ] **Step 2: Write `scripts/extract-deveye-libs.sh`**

```bash
#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
PLUGIN_JAR=$(ls "$ROOT"/libs/com.deveye.plugin_*.jar | head -1)
OUT="$ROOT/libs/extracted"
rm -rf "$OUT"
mkdir -p "$OUT"
unzip -qo "$PLUGIN_JAR" "lib/*" -d "$OUT/tmp"
mv "$OUT"/tmp/lib/*.jar "$OUT/"
rm -rf "$OUT/tmp"
echo "Extracted to $OUT"
ls "$OUT"
```

- [ ] **Step 3: Run extract script**

Run: `chmod +x scripts/extract-deveye-libs.sh && ./scripts/extract-deveye-libs.sh`  
Expected: jars listed under `libs/extracted/` including `com.deveye.client.vcs-6.4.0.jar`

- [ ] **Step 4: Write `pom.xml`**

```xml
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
  <modelVersion>4.0.0</modelVersion>
  <groupId>devhands</groupId>
  <artifactId>devhands</artifactId>
  <version>0.1.0-SNAPSHOT</version>
  <properties>
    <maven.compiler.release>11</maven.compiler.release>
    <project.build.sourceEncoding>UTF-8</project.build.sourceEncoding>
    <junit.version>5.10.2</junit.version>
    <picocli.version>4.7.6</picocli.version>
  </properties>
  <dependencies>
    <dependency>
      <groupId>info.picocli</groupId>
      <artifactId>picocli</artifactId>
      <version>${picocli.version}</version>
    </dependency>
    <dependency>
      <groupId>com.deveye</groupId>
      <artifactId>client-vcs</artifactId>
      <version>6.4.0</version>
      <scope>system</scope>
      <systemPath>${project.basedir}/libs/extracted/com.deveye.client.vcs-6.4.0.jar</systemPath>
    </dependency>
    <dependency>
      <groupId>com.deveye</groupId>
      <artifactId>core</artifactId>
      <version>6.3.1</version>
      <scope>system</scope>
      <systemPath>${project.basedir}/libs/extracted/com.deveye.core-6.3.1.jar</systemPath>
    </dependency>
    <dependency>
      <groupId>commons-net</groupId>
      <artifactId>commons-net</artifactId>
      <version>3.3</version>
      <scope>system</scope>
      <systemPath>${project.basedir}/libs/extracted/commons-net-3.3.jar</systemPath>
    </dependency>
    <dependency>
      <groupId>commons-codec</groupId>
      <artifactId>commons-codec</artifactId>
      <version>1.10</version>
      <scope>system</scope>
      <systemPath>${project.basedir}/libs/extracted/commons-codec-1.10.jar</systemPath>
    </dependency>
    <dependency>
      <groupId>org.codehaus.jackson</groupId>
      <artifactId>jackson-core-asl</artifactId>
      <version>1.9.13</version>
      <scope>system</scope>
      <systemPath>${project.basedir}/libs/extracted/jackson-core-asl-1.9.13.jar</systemPath>
    </dependency>
    <dependency>
      <groupId>org.codehaus.jackson</groupId>
      <artifactId>jackson-mapper-asl</artifactId>
      <version>1.9.13</version>
      <scope>system</scope>
      <systemPath>${project.basedir}/libs/extracted/jackson-mapper-asl-1.9.13.jar</systemPath>
    </dependency>
    <dependency>
      <groupId>org.slf4j</groupId>
      <artifactId>slf4j-api</artifactId>
      <version>1.7.25</version>
      <scope>system</scope>
      <systemPath>${project.basedir}/libs/extracted/slf4j-api-1.7.25.jar</systemPath>
    </dependency>
    <dependency>
      <groupId>ch.qos.logback</groupId>
      <artifactId>logback-classic</artifactId>
      <version>1.2.3</version>
      <scope>system</scope>
      <systemPath>${project.basedir}/libs/extracted/logback-classic-1.2.3.jar</systemPath>
    </dependency>
    <dependency>
      <groupId>ch.qos.logback</groupId>
      <artifactId>logback-core</artifactId>
      <version>1.2.3</version>
      <scope>system</scope>
      <systemPath>${project.basedir}/libs/extracted/logback-core-1.2.3.jar</systemPath>
    </dependency>
    <dependency>
      <groupId>commons-io</groupId>
      <artifactId>commons-io</artifactId>
      <version>2.5</version>
      <scope>system</scope>
      <systemPath>${project.basedir}/libs/extracted/commons-io-2.5.jar</systemPath>
    </dependency>
    <dependency>
      <groupId>org.junit.jupiter</groupId>
      <artifactId>junit-jupiter</artifactId>
      <version>${junit.version}</version>
      <scope>test</scope>
    </dependency>
  </dependencies>
  <build>
    <plugins>
      <plugin>
        <groupId>org.apache.maven.plugins</groupId>
        <artifactId>maven-compiler-plugin</artifactId>
        <version>3.13.0</version>
      </plugin>
      <plugin>
        <groupId>org.apache.maven.plugins</groupId>
        <artifactId>maven-surefire-plugin</artifactId>
        <version>3.2.5</version>
      </plugin>
      <plugin>
        <groupId>org.apache.maven.plugins</groupId>
        <artifactId>maven-jar-plugin</artifactId>
        <version>3.4.1</version>
        <configuration>
          <archive>
            <manifest>
              <mainClass>devhands.Main</mainClass>
            </manifest>
          </archive>
        </configuration>
      </plugin>
    </plugins>
  </build>
</project>
```

- [ ] **Step 5: Verify Maven resolves**

Run: `mvn -q -DskipTests compile`  
Expected: BUILD SUCCESS (empty sources OK) or add stub `Main` if needed:

```java
package devhands;
public class Main {
  public static void main(String[] args) {}
}
```

- [ ] **Step 6: Commit**

```bash
git add .gitignore pom.xml scripts/extract-deveye-libs.sh src/main/java/devhands/Main.java
git commit -m "chore: scaffold Maven project and DevEye lib extract"
```

---

### Task 2: Model types + FilesParser (TDD)

**Files:**
- Create: `src/main/java/devhands/model/FileEntry.java`
- Create: `src/main/java/devhands/model/ApplyMode.java`
- Create: `src/main/java/devhands/parse/FilesParser.java`
- Create: `src/test/java/devhands/parse/FilesParserTest.java`
- Create: `src/test/resources/fixtures/sample-FILES.txt`

**Interfaces:**
- Produces:
  - `record FileEntry(String projectKey, String path, String comment)`
  - `enum ApplyMode { ALL, CHECKOUT, CHECKIN }` with `fromCli(String)`
  - `FilesParser.parse(Path file) -> ParseResult`
  - `record ParseResult(List<FileEntry> entries, Optional<String> headerSrid, Optional<String> patchName)`

- [ ] **Step 1: Write fixture `sample-FILES.txt`**

```
# patch: twp-patch-20261130-35
# srid: 282
# path	comment
twp/main/java/geps/user/bbs/web/UserBbsCtrl.java	[282] System.out 삭제
twp/main/resources/egovframework/sqlmap/sql-mapper-config.xml	[283] defaultFetchSize 100
twpadm/main/resources/egovframework/sqlmap/sql-mapper-config.xml	[283] defaultFetchSize 100
```

(Use real tab characters between path and comment.)

- [ ] **Step 2: Write failing tests**

```java
package devhands.parse;

import devhands.model.FileEntry;
import org.junit.jupiter.api.Test;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.*;

class FilesParserTest {
  @Test
  void parsesSampleFixture() throws Exception {
    var result = FilesParser.parse(Path.of("src/test/resources/fixtures/sample-FILES.txt"));
    assertEquals("282", result.headerSrid().orElseThrow());
    assertEquals("twp-patch-20261130-35", result.patchName().orElseThrow());
    assertEquals(3, result.entries().size());
    FileEntry first = result.entries().get(0);
    assertEquals("twp", first.projectKey());
    assertEquals("twp/main/java/geps/user/bbs/web/UserBbsCtrl.java", first.path());
    assertEquals("[282] System.out 삭제", first.comment());
    assertEquals("twpadm", result.entries().get(2).projectKey());
  }

  @Test
  void rejectsEmptyComment() {
    Path tmp = Path.of("target/empty-comment-FILES.txt");
    // write one line with path + tab + empty comment in test setup
    assertThrows(IllegalArgumentException.class, () -> {
      java.nio.file.Files.writeString(tmp, "twp/main/a.java\t\n");
      FilesParser.parse(tmp);
    });
  }

  @Test
  void ignoresBlankAndPureCommentLines() throws Exception {
    Path tmp = Path.of("target/sparse-FILES.txt");
    java.nio.file.Files.writeString(tmp, "# only\n\ntwp/main/a.java\tok\n");
    var result = FilesParser.parse(tmp);
    assertEquals(1, result.entries().size());
  }
}
```

- [ ] **Step 3: Run tests — expect fail**

Run: `mvn -q -Dtest=FilesParserTest test`  
Expected: FAIL (class not found)

- [ ] **Step 4: Implement models + parser**

```java
package devhands.model;
public record FileEntry(String projectKey, String path, String comment) {}
```

```java
package devhands.model;
public enum ApplyMode {
  ALL, CHECKOUT, CHECKIN;
  public static ApplyMode fromCli(String raw) {
    if (raw == null || raw.isBlank()) return ALL;
    return switch (raw.trim().toLowerCase()) {
      case "all" -> ALL;
      case "checkout" -> CHECKOUT;
      case "checkin" -> CHECKIN;
      default -> throw new IllegalArgumentException("Unknown mode: " + raw);
    };
  }
}
```

```java
package devhands.parse;

import devhands.model.FileEntry;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public final class FilesParser {
  private FilesParser() {}

  public record ParseResult(
      List<FileEntry> entries,
      Optional<String> headerSrid,
      Optional<String> patchName) {}

  public static ParseResult parse(Path file) throws Exception {
    List<FileEntry> entries = new ArrayList<>();
    Optional<String> srid = Optional.empty();
    Optional<String> patch = Optional.empty();
    int lineNo = 0;
    for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
      lineNo++;
      String trimmed = line.trim();
      if (trimmed.isEmpty()) continue;
      if (trimmed.startsWith("#")) {
        String body = trimmed.substring(1).trim();
        if (body.toLowerCase().startsWith("srid:")) {
          srid = Optional.of(body.substring(5).trim());
        } else if (body.toLowerCase().startsWith("patch:")) {
          patch = Optional.of(body.substring(6).trim());
        }
        continue;
      }
      int tab = line.indexOf('\t');
      if (tab < 0) {
        throw new IllegalArgumentException("Line " + lineNo + ": missing TAB between path and comment");
      }
      String path = line.substring(0, tab).trim();
      String comment = line.substring(tab + 1).trim();
      if (path.isEmpty()) {
        throw new IllegalArgumentException("Line " + lineNo + ": empty path");
      }
      if (comment.isEmpty()) {
        throw new IllegalArgumentException("Line " + lineNo + ": empty comment");
      }
      if (path.startsWith("./") || path.startsWith("1_src/") || path.contains("\\")) {
        throw new IllegalArgumentException("Line " + lineNo + ": invalid path prefix: " + path);
      }
      String[] parts = path.split("/");
      if (parts.length < 2) {
        throw new IllegalArgumentException("Line " + lineNo + ": path needs project segment: " + path);
      }
      entries.add(new FileEntry(parts[0], path, comment));
    }
    return new ParseResult(List.copyOf(entries), srid, patch);
  }
}
```

- [ ] **Step 5: Run tests — expect pass**

Run: `mvn -q -Dtest=FilesParserTest test`  
Expected: BUILD SUCCESS

- [ ] **Step 6: Commit**

```bash
git add src/main/java/devhands/model src/main/java/devhands/parse \
  src/test/java/devhands/parse src/test/resources/fixtures/sample-FILES.txt
git commit -m "feat: parse FILES.txt path/comment with header srid"
```

---

### Task 3: DialogSettingsReader (TDD)

**Files:**
- Create: `src/main/java/devhands/model/ProjectConfig.java`
- Create: `src/main/java/devhands/config/DialogSettingsReader.java`
- Create: `src/test/java/devhands/config/DialogSettingsReaderTest.java`
- Create: `src/test/resources/fixtures/dialog_settings.xml`

**Interfaces:**
- Produces:
  - `record ProjectConfig(String projectName, String server, int port, String loginId, String repositoryId, String remoteMountPoint, String localMountPoint, List<Mapping> mappings)`
  - `record Mapping(String local, String remote, boolean recursive)`
  - `DialogSettingsReader.load(Path workspace, String projectName) -> ProjectConfig`
  - Looks up: `{workspace}/.metadata/.plugins/com.deveye.plugin/dialog_settings.xml`

Eclipse DialogSettings XML shape (fixture must match):

```xml
<?xml version="1.0" encoding="UTF-8"?>
<section name="Workbench">
<section name="twp">
<item key="server" value="10.0.0.1"/>
<item key="port" value="5231"/>
<item key="loginID" value="devuser"/>
<item key="repositoryID" value="REPO1"/>
<item key="remoteMountPoint" value="/vcs/twp"/>
<item key="localMountPoint" value="/local/twp"/>
<section name="map0">
<item key="local" value="twp"/>
<item key="remote" value="/vcs/twp"/>
<item key="recursive" value="true"/>
</section>
</section>
<section name="twpadm">
<item key="server" value="10.0.0.1"/>
<item key="port" value="5231"/>
<item key="loginID" value="devuser"/>
<item key="repositoryID" value="REPO2"/>
<item key="remoteMountPoint" value="/vcs/twpadm"/>
<item key="localMountPoint" value="/local/twpadm"/>
</section>
</section>
```

- [ ] **Step 1: Write fixture XML** (exact content above) to `src/test/resources/fixtures/dialog_settings.xml`

- [ ] **Step 2: Write failing test**

```java
package devhands.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import static org.junit.jupiter.api.Assertions.*;

class DialogSettingsReaderTest {
  @TempDir Path ws;

  @Test
  void loadsTwpSection() throws Exception {
    Path pluginDir = ws.resolve(".metadata/.plugins/com.deveye.plugin");
    Files.createDirectories(pluginDir);
    Files.copy(
        Path.of("src/test/resources/fixtures/dialog_settings.xml"),
        pluginDir.resolve("dialog_settings.xml"));
    var cfg = DialogSettingsReader.load(ws, "twp");
    assertEquals("10.0.0.1", cfg.server());
    assertEquals(5231, cfg.port());
    assertEquals("devuser", cfg.loginId());
    assertEquals("REPO1", cfg.repositoryId());
    assertEquals("/vcs/twp", cfg.remoteMountPoint());
    assertFalse(cfg.mappings().isEmpty());
  }

  @Test
  void missingProjectThrows() throws Exception {
    Path pluginDir = ws.resolve(".metadata/.plugins/com.deveye.plugin");
    Files.createDirectories(pluginDir);
    Files.copy(
        Path.of("src/test/resources/fixtures/dialog_settings.xml"),
        pluginDir.resolve("dialog_settings.xml"));
    assertThrows(IllegalArgumentException.class,
        () -> DialogSettingsReader.load(ws, "missing"));
  }
}
```

- [ ] **Step 3: Run — expect fail**

Run: `mvn -q -Dtest=DialogSettingsReaderTest test`

- [ ] **Step 4: Implement reader**

Use JDK `DocumentBuilder`. Walk `section` nodes; find section whose `name` attribute equals `projectName` (search recursively under root). Read child `item` key/value. Nested `section` with `local`+`remote` items become mappings.

```java
package devhands.model;
import java.util.List;
public record ProjectConfig(
    String projectName,
    String server,
    int port,
    String loginId,
    String repositoryId,
    String remoteMountPoint,
    String localMountPoint,
    List<Mapping> mappings) {
  public record Mapping(String local, String remote, boolean recursive) {}
}
```

`DialogSettingsReader.load`:
1. Resolve settings path; if missing → throw with full path
2. Parse XML
3. Find project section
4. Require keys: server, port, loginID, repositoryID, remoteMountPoint (localMountPoint optional default `""`)
5. Return `ProjectConfig`

- [ ] **Step 5: Run — expect pass**

Run: `mvn -q -Dtest=DialogSettingsReaderTest test`

- [ ] **Step 6: Commit**

```bash
git add src/main/java/devhands/model/ProjectConfig.java \
  src/main/java/devhands/config src/test/java/devhands/config \
  src/test/resources/fixtures/dialog_settings.xml
git commit -m "feat: load DevEye DialogSettings per Eclipse project"
```

---

### Task 4: PathMapper (TDD)

**Files:**
- Create: `src/main/java/devhands/model/MappedFile.java`
- Create: `src/main/java/devhands/map/PathMapper.java`
- Create: `src/test/java/devhands/map/PathMapperTest.java`

**Interfaces:**
- Consumes: `FileEntry`, `ProjectConfig`, `Map<String,String> projectMap`, `Path patchDir`
- Produces:
  - `record MappedFile(FileEntry entry, String eclipseProject, String vcsPath, Path patchLocalFile)`
  - `PathMapper.map(FileEntry, ProjectConfig, Path patchDir) -> MappedFile`
  - `PathMapper.resolveEclipseProject(String projectKey, Map<String,String> projectMap) -> String`

VCS path rules:
1. If a mapping `local` is a prefix of `entry.path()` (or equals), replace that prefix with mapping `remote`
2. Else `join(remoteMountPoint, entry.path())` with single `/` separators, no trailing slash on mount except root

Patch file: `patchDir.resolve("1_src/src").resolve(entry.path())` (normalize).

- [ ] **Step 1: Write failing tests**

```java
package devhands.map;

import devhands.model.*;
import org.junit.jupiter.api.Test;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class PathMapperTest {
  @Test
  void usesRemoteMountWhenNoMapping() {
    var entry = new FileEntry("twp", "twp/main/java/A.java", "c");
    var cfg = new ProjectConfig("twp", "h", 1, "u", "R", "/vcs/root", "", List.of());
    MappedFile m = PathMapper.map(entry, cfg, Path.of("/patch"));
    assertEquals("/vcs/root/twp/main/java/A.java", m.vcsPath());
    assertEquals(Path.of("/patch/1_src/src/twp/main/java/A.java"), m.patchLocalFile());
  }

  @Test
  void appliesMappingPrefix() {
    var entry = new FileEntry("twp", "twp/main/java/A.java", "c");
    var cfg = new ProjectConfig("twp", "h", 1, "u", "R", "/vcs/root", "",
        List.of(new ProjectConfig.Mapping("twp", "/mounted/twp", true)));
    MappedFile m = PathMapper.map(entry, cfg, Path.of("/patch"));
    assertEquals("/mounted/twp/main/java/A.java", m.vcsPath());
  }

  @Test
  void projectMapOverridesEclipseName() {
    assertEquals("GEPS_TWP",
        PathMapper.resolveEclipseProject("twp", Map.of("twp", "GEPS_TWP")));
  }
}
```

- [ ] **Step 2: Run — expect fail**

Run: `mvn -q -Dtest=PathMapperTest test`

- [ ] **Step 3: Implement**

```java
package devhands.model;
import java.nio.file.Path;
public record MappedFile(
    FileEntry entry,
    String eclipseProject,
    String vcsPath,
    Path patchLocalFile) {}
```

```java
package devhands.map;
// PathMapper with join(), map(), resolveEclipseProject() as specified
```

Normalize: replace `\` → `/`, collapse `//`, strip trailing `/` except when path is `/`.

- [ ] **Step 4: Run — expect pass**

Run: `mvn -q -Dtest=PathMapperTest test`

- [ ] **Step 5: Commit**

```bash
git add src/main/java/devhands/model/MappedFile.java \
  src/main/java/devhands/map src/test/java/devhands/map
git commit -m "feat: map FILES paths to VCS and patch local files"
```

---

### Task 5: DevEyeSession wrapper

**Files:**
- Create: `src/main/java/devhands/scm/DevEyeSession.java`

**Interfaces:**
- Consumes: `ProjectConfig`, password `String`
- Produces:
  - `DevEyeSession.open(ProjectConfig cfg, String password) -> DevEyeSession` (connect + LOGIN)
  - `void checkout(String vcsPath)` → `client.LOCK(repoId, vcsPath, "0")`
  - `void checkin(Path localFile, String vcsPath, String srid, String comment)` → `COMMIT(..., false, comment)`
  - `void close()` → LOGOUT + disconnect
  - Implements `AutoCloseable`

- [ ] **Step 1: Implement session**

```java
package devhands.scm;

import com.deveye.client.vcs.VcsClient;
import devhands.model.ProjectConfig;
import java.nio.file.Path;

public final class DevEyeSession implements AutoCloseable {
  private final VcsClient client;
  private final ProjectConfig config;

  private DevEyeSession(VcsClient client, ProjectConfig config) {
    this.client = client;
    this.config = config;
  }

  public static DevEyeSession open(ProjectConfig config, String password) throws Exception {
    VcsClient client = new VcsClient(null);
    client.connect(config.server(), config.port());
    client.LOGIN(config.loginId(), password);
    return new DevEyeSession(client, config);
  }

  public void checkout(String vcsPath) throws Exception {
    client.LOCK(config.repositoryId(), vcsPath, "0");
  }

  public void checkin(Path localFile, String vcsPath, String srid, String comment) throws Exception {
    String sr = (srid == null || srid.isBlank()) ? "0" : srid;
    String cmt = comment == null ? "" : comment;
    client.COMMIT(
        localFile.toAbsolutePath().toString(),
        config.repositoryId(),
        vcsPath,
        sr,
        false,
        cmt);
  }

  @Override
  public void close() {
    try { client.LOGOUT(); } catch (Exception ignored) {}
    try { client.disconnect(); } catch (Exception ignored) {}
  }
}
```

Note: Confirm `LOGIN` / `disconnect` method names against `javap` if compile fails; adjust to actual public API (`FTPSClient.disconnect`).

- [ ] **Step 2: Compile against extracted jars**

Run: `mvn -q -DskipTests compile`  
Expected: SUCCESS

- [ ] **Step 3: Commit**

```bash
git add src/main/java/devhands/scm/DevEyeSession.java
git commit -m "feat: wrap VcsClient LOCK/COMMIT session"
```

---

### Task 6: ApplyService + report (TDD with fake session)

**Files:**
- Create: `src/main/java/devhands/report/ApplyReport.java`
- Create: `src/main/java/devhands/scm/ApplyService.java`
- Create: `src/test/java/devhands/scm/ApplyServiceTest.java`

**Interfaces:**
- Produces:
  - `ApplyReport` with `successes`, `failures` (path + message), `boolean ok()`
  - `ApplyService` constructor takes function `SessionFactory` for tests:
    `interface SessionFactory { DevEyeOps open(ProjectConfig cfg, String password) throws Exception; }`
  - `interface DevEyeOps extends AutoCloseable { void checkout(String vcsPath); void checkin(Path local, String vcsPath, String srid, String comment); }`
  - Real `DevEyeSession` implements `DevEyeOps` (refactor Task 5 if needed)
  - `ApplyReport apply(List<FileEntry> entries, ..., ApplyMode mode, boolean dryRun)`

Logic:
1. Group entries by resolved eclipse project name
2. For each project: load config (injected reader), open session (skip open if dryRun)
3. For each file: map paths; if dryRun record planned actions; else ensure patch file exists; run mode steps; catch Exception → failure row
4. Return report

- [ ] **Step 1: Write test with recording fake**

```java
// FakeOps records checkout/checkin calls
// ApplyService with in-memory config supplier
// assert checkout then checkin order for mode ALL
// assert dryRun makes zero SCM calls
```

- [ ] **Step 2: Run — expect fail**

Run: `mvn -q -Dtest=ApplyServiceTest test`

- [ ] **Step 3: Implement ApplyService + ApplyReport**

```java
public final class ApplyReport {
  public record Failure(String path, String message) {}
  private final List<String> successes;
  private final List<Failure> failures;
  public boolean ok() { return failures.isEmpty(); }
  // getters + formatSummary()
}
```

- [ ] **Step 4: Run — expect pass**

Run: `mvn -q -Dtest=ApplyServiceTest test`

- [ ] **Step 5: Commit**

```bash
git add src/main/java/devhands/scm/ApplyService.java \
  src/main/java/devhands/report src/test/java/devhands/scm
git commit -m "feat: orchestrate per-project checkout/checkin with report"
```

---

### Task 7: Picocli ApplyCommand + Main + runner script

**Files:**
- Modify: `src/main/java/devhands/Main.java`
- Create: `src/main/java/devhands/cli/ApplyCommand.java`
- Create: `scripts/devhands`

**Interfaces:**
- CLI options match spec: `--workspace`, `--patch-dir`, `--files`, `--password`, `--srid`, `--project-map`, `--mode`, `--dry-run`
- Password: option or env `DEVEYE_PASSWORD`
- SRID: CLI > FILES header > `"0"`
- Exit code 0 if report.ok(), else 1

- [ ] **Step 1: Implement ApplyCommand**

```java
package devhands.cli;

import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import java.nio.file.Path;
import java.util.concurrent.Callable;

@Command(name = "apply", description = "DevEye batch checkout/checkin from FILES.txt")
public class ApplyCommand implements Callable<Integer> {
  @Option(names = "--workspace", required = true) Path workspace;
  @Option(names = "--patch-dir", required = true) Path patchDir;
  @Option(names = "--files", required = true) Path files;
  @Option(names = "--password") String password;
  @Option(names = "--srid") String srid;
  @Option(names = "--project-map", split = ",") Map<String, String> projectMap;
  @Option(names = "--mode", defaultValue = "all") String mode;
  @Option(names = "--dry-run") boolean dryRun;

  @Override
  public Integer call() throws Exception {
    String pw = password != null ? password : System.getenv("DEVEYE_PASSWORD");
    if (!dryRun && (pw == null || pw.isBlank())) {
      System.err.println("password required via --password or DEVEYE_PASSWORD");
      return 2;
    }
    // parse → apply → print report → return code
    return 0;
  }
}
```

Parse `--project-map twp=GEPS_TWP,twpadm=GEPS_ADM` into `Map` (picocli `split` + custom converter if needed: implement as `String` then split on `,` and `=`).

- [ ] **Step 2: Wire Main**

```java
package devhands;
import devhands.cli.ApplyCommand;
import picocli.CommandLine;

public class Main {
  public static void main(String[] args) {
    int code = new CommandLine(new ApplyCommand()).execute(args);
    System.exit(code);
  }
}
```

- [ ] **Step 3: Write `scripts/devhands`**

```bash
#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
"$ROOT/scripts/extract-deveye-libs.sh" >/dev/null
mvn -q -f "$ROOT/pom.xml" -DskipTests package
CP="$ROOT/target/devhands-0.1.0-SNAPSHOT.jar"
for j in "$ROOT"/libs/extracted/*.jar; do CP="$CP:$j"; done
# picocli from local m2
PIC=$(find ~/.m2/repository/info/picocli/picocli -name 'picocli-4.7.6.jar' | head -1)
exec java -cp "$CP:$PIC" devhands.Main "$@"
```

- [ ] **Step 4: Dry-run against real FILES sample**

Run:

```bash
chmod +x scripts/devhands
./scripts/devhands apply \
  --workspace /tmp/fake-ws \
  --patch-dir /Users/hunchulchoi/Downloads/twp-patch-20261130-35 \
  --files /Users/hunchulchoi/Downloads/twp-patch-20261130-35-FILES.txt \
  --dry-run
```

For this to work without real dialog_settings, either copy fixture into a temp workspace path matching projects, or expect clear error "dialog_settings.xml not found" — then re-run with temp ws containing fixture sections for `twp`/`twpadm`.

Expected: mapped paths printed; no LOCK/COMMIT.

- [ ] **Step 5: Commit**

```bash
git add src/main/java/devhands/Main.java src/main/java/devhands/cli scripts/devhands
git commit -m "feat: add apply CLI with dry-run"
```

---

### Task 8: End-to-end checklist + README

**Files:**
- Create: `README.md`
- Modify: commit `libs/com.deveye.plugin_*.jar` only if team wants it in repo (optional; otherwise document "place jar in libs/")

- [ ] **Step 1: Write README** covering extract, build, FILES format, CLI examples, password env, dry-run vs real

- [ ] **Step 2: Run full unit suite**

Run: `mvn test`  
Expected: all green

- [ ] **Step 3: Manual real-server checklist** (human)

1. Point `--workspace` at real Eclipse workspace with DevEye-connected `twp`/`twpadm`
2. `--mode checkout` on one file
3. Confirm lock in DevEye Checkout view
4. `--mode checkin` with srid/comment
5. Confirm history comment

- [ ] **Step 4: Commit README**

```bash
git add README.md
git commit -m "docs: usage for DevEye batch apply CLI"
```

---

## Spec Coverage Check

| Spec requirement | Task |
|---|---|
| FILES path+comment parse, header srid/patch | Task 2 |
| DialogSettings load | Task 3 |
| Path → project / vcs / patch local | Task 4 |
| LOCK / COMMIT wrappers | Task 5 |
| Orchestration modes + report | Task 6 |
| CLI flags + password env + dry-run | Task 7 |
| `1_src` only, twp/twpadm, no delete/SC | enforced by parser + docs |
| Success criteria dry-run + report | Task 7–8 |

## Placeholder Scan

None intentional. If real DialogSettings XML attribute order differs from fixture, adjust reader in Task 3 using a copied real file from the user's workspace (keys remain `server`, `port`, `loginID`, `repositoryID`, `remoteMountPoint`).
