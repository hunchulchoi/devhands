package devhands.parse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import devhands.model.ApplyMode;
import devhands.model.FileEntry;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FilesParserTest {

  @TempDir Path tempDir;

  @Test
  void parsesSampleFixture() throws Exception {
    URL resource = getClass().getResource("/fixtures/sample-FILES.txt");
    assertNotNull(resource, "sample-FILES.txt fixture must exist on test classpath");
    Path fixture = Paths.get(resource.toURI());

    FilesParser.ParseResult result = FilesParser.parse(fixture);

    assertTrue(result.hasPatchName());
    assertEquals("twp-patch-20261130-35", result.getPatchName());
    assertTrue(result.hasHeaderSrid());
    assertEquals("282", result.getHeaderSrid());

    List<FileEntry> entries = result.getEntries();
    assertEquals(2, entries.size());

    FileEntry first = entries.get(0);
    assertEquals("twp", first.getProjectKey());
    assertEquals("twp/main/java/geps/user/bbs/web/UserBbsCtrl.java", first.getPath());
    assertEquals("[282] System.out 삭제", first.getComment());

    FileEntry second = entries.get(1);
    assertEquals("twpadm", second.getProjectKey());
    assertEquals(
        "twpadm/main/resources/egovframework/sqlmap/sql-mapper-config.xml", second.getPath());
    assertEquals("[283] defaultFetchSize 100", second.getComment());
  }

  @Test
  void ignoresBlankAndCommentLinesWithoutHeaders() throws Exception {
    Path file = tempDir.resolve("FILES.txt");
    String content =
        "\n"
            + "   \n"
            + "# general comment line\n"
            + "# srid:   \n"
            + "twp/main/java/A.java\tfix A\n"
            + "\n"
            + "  # indented comment\n"
            + "twpadm/main/java/B.java\tfix B\n";
    Files.write(file, content.getBytes(StandardCharsets.UTF_8));

    FilesParser.ParseResult result = FilesParser.parse(file);

    assertFalse(result.hasHeaderSrid());
    assertEquals("", result.getHeaderSrid());
    assertFalse(result.hasPatchName());
    assertEquals("", result.getPatchName());
    assertEquals(2, result.getEntries().size());
    assertEquals(new FileEntry("twp", "twp/main/java/A.java", "fix A"), result.getEntries().get(0));
    assertEquals(
        new FileEntry("twpadm", "twpadm/main/java/B.java", "fix B"), result.getEntries().get(1));
  }

  @Test
  void splitsOnFirstTabPreservingExtraTabsInComment() throws Exception {
    Path file = tempDir.resolve("FILES.txt");
    Files.write(
        file,
        "twp/main/java/A.java\t[282]\tdetailed note\n".getBytes(StandardCharsets.UTF_8));

    FilesParser.ParseResult result = FilesParser.parse(file);

    assertEquals(1, result.getEntries().size());
    assertEquals("[282]\tdetailed note", result.getEntries().get(0).getComment());
  }

  @Test
  void handlesUtf8BomOnFirstLine() throws Exception {
    Path file = tempDir.resolve("FILES.txt");
    String content = "\uFEFF# srid: 999\ntwp/main/java/A.java\t[999] bom ok\n";
    Files.write(file, content.getBytes(StandardCharsets.UTF_8));

    FilesParser.ParseResult result = FilesParser.parse(file);

    assertEquals("999", result.getHeaderSrid());
    assertEquals(1, result.getEntries().size());
    assertEquals("twp", result.getEntries().get(0).getProjectKey());
  }

  @Test
  void rejectsMissingTabSeparator() throws Exception {
    Path file = tempDir.resolve("FILES.txt");
    Files.write(
        file,
        "twp/main/java/A.java    spaces instead of tab\n".getBytes(StandardCharsets.UTF_8));

    assertThrows(IllegalArgumentException.class, () -> FilesParser.parse(file));
  }

  @Test
  void rejectsEmptyComment() throws Exception {
    Path emptyAfterTab = tempDir.resolve("empty.txt");
    Files.write(emptyAfterTab, "twp/main/java/A.java\t\n".getBytes(StandardCharsets.UTF_8));
    assertThrows(IllegalArgumentException.class, () -> FilesParser.parse(emptyAfterTab));

    Path blankAfterTab = tempDir.resolve("blank.txt");
    Files.write(blankAfterTab, "twp/main/java/A.java\t   \n".getBytes(StandardCharsets.UTF_8));
    assertThrows(IllegalArgumentException.class, () -> FilesParser.parse(blankAfterTab));
  }

  @Test
  void rejectsEmptyOrMalformedPath() throws Exception {
    Path emptyPath = tempDir.resolve("empty-path.txt");
    Files.write(emptyPath, "\tcomment\n".getBytes(StandardCharsets.UTF_8));
    assertThrows(IllegalArgumentException.class, () -> FilesParser.parse(emptyPath));

    Path leadingSlash = tempDir.resolve("leading-slash.txt");
    Files.write(leadingSlash, "/twp/main/java/A.java\tcomment\n".getBytes(StandardCharsets.UTF_8));
    assertThrows(IllegalArgumentException.class, () -> FilesParser.parse(leadingSlash));

    Path traversal = tempDir.resolve("traversal.txt");
    Files.write(traversal, "twp/../etc/passwd\tcomment\n".getBytes(StandardCharsets.UTF_8));
    assertThrows(IllegalArgumentException.class, () -> FilesParser.parse(traversal));
  }

  @Test
  void entriesListIsUnmodifiable() throws Exception {
    Path file = tempDir.resolve("FILES.txt");
    Files.write(file, "twp/main/java/A.java\tok\n".getBytes(StandardCharsets.UTF_8));

    FilesParser.ParseResult result = FilesParser.parse(file);

    assertThrows(UnsupportedOperationException.class, () -> result.getEntries().clear());
  }

  @Test
  void fileEntryEqualsAndHashCode() {
    FileEntry a1 = new FileEntry("twp", "twp/A.java", "msg");
    FileEntry a2 = new FileEntry("twp", "twp/A.java", "msg");
    FileEntry b = new FileEntry("twpadm", "twpadm/A.java", "msg");

    assertEquals(a1, a2);
    assertEquals(a1.hashCode(), a2.hashCode());
    assertNotEquals(a1, b);
    assertTrue(a1.toString().contains("twp/A.java"));
  }

  @Test
  void applyModeFromCli() {
    assertEquals(ApplyMode.ALL, ApplyMode.fromCli("all"));
    assertEquals(ApplyMode.ALL, ApplyMode.fromCli("ALL"));
    assertEquals(ApplyMode.CHECKOUT, ApplyMode.fromCli(" checkout "));
    assertEquals(ApplyMode.CHECKIN, ApplyMode.fromCli("CheckIn"));

    assertThrows(IllegalArgumentException.class, () -> ApplyMode.fromCli(null));
    assertThrows(IllegalArgumentException.class, () -> ApplyMode.fromCli(""));
    assertThrows(IllegalArgumentException.class, () -> ApplyMode.fromCli("   "));
    assertThrows(IllegalArgumentException.class, () -> ApplyMode.fromCli("invalid"));
  }

  @Test
  void rejectsSingleSegmentPath() throws Exception {
    Path file = tempDir.resolve("single-seg-FILES.txt");
    Files.write(file, "twp\tok\n".getBytes(StandardCharsets.UTF_8));
    assertThrows(IllegalArgumentException.class, () -> FilesParser.parse(file));
  }

  @Test
  void parsesPerProjectSridHeaders() throws Exception {
    Path file = tempDir.resolve("proj-srid-FILES.txt");
    String content =
        "# srid.twp: 282\n"
            + "# SRID.twpadm:283\n"
            + "# srid: 111\n"
            + "twp/main/java/A.java\t[282] a\n";
    Files.write(file, content.getBytes(StandardCharsets.UTF_8));

    FilesParser.ParseResult result = FilesParser.parse(file);

    assertEquals("282", result.getProjectSrids().get("twp"));
    assertEquals("283", result.getProjectSrids().get("twpadm"));
    assertEquals(2, result.getProjectSrids().size());
    assertEquals("111", result.getHeaderSrid());
  }

  @Test
  void blankProjectSridHeaderIgnored() throws Exception {
    Path file = tempDir.resolve("blank-proj-srid-FILES.txt");
    Files.write(
        file,
        "# srid.twp:   \ntwp/main/java/A.java\tok\n".getBytes(StandardCharsets.UTF_8));

    FilesParser.ParseResult result = FilesParser.parse(file);

    assertTrue(result.getProjectSrids().isEmpty());
  }
}
