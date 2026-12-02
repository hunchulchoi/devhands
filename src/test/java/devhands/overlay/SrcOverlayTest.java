package devhands.overlay;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SrcOverlayTest {

  @Test
  void overlaysIntoSrcRootAndOverwritesExisting(@TempDir Path root) throws Exception {
    Path patch = root.resolve("patch");
    Path srcRoot = root.resolve("srcroot");

    Path relA = Paths.get("twp", "main", "java", "A.java");
    Path relXml = Paths.get("twpadm", "main", "resources", "cfg.xml");
    Path relKeep = Paths.get("twp", "main", "java", "Keep.java");

    Path srcFileA = patch.resolve(Paths.get("1_src", "src")).resolve(relA);
    Path srcFileXml = patch.resolve(Paths.get("1_src", "src")).resolve(relXml);
    Files.createDirectories(srcFileA.getParent());
    Files.createDirectories(srcFileXml.getParent());
    Files.write(srcFileA, "class A {}".getBytes(StandardCharsets.UTF_8));
    Files.write(srcFileXml, "<cfg/>".getBytes(StandardCharsets.UTF_8));

    Path existingDestA = srcRoot.resolve("src").resolve(relA);
    Path existingKeep = srcRoot.resolve("src").resolve(relKeep);
    Files.createDirectories(existingDestA.getParent());
    Files.write(existingDestA, "old A".getBytes(StandardCharsets.UTF_8));
    Files.write(existingKeep, "class Keep {}".getBytes(StandardCharsets.UTF_8));

    List<Path> copied = SrcOverlay.copy(patch, srcRoot, false);

    assertEquals(Arrays.asList(relA, relXml), copied);
    assertEquals(
        "class A {}",
        new String(Files.readAllBytes(srcRoot.resolve("src").resolve(relA)), StandardCharsets.UTF_8));
    assertEquals(
        "<cfg/>",
        new String(Files.readAllBytes(srcRoot.resolve("src").resolve(relXml)), StandardCharsets.UTF_8));
    assertEquals(
        "class Keep {}",
        new String(Files.readAllBytes(existingKeep), StandardCharsets.UTF_8));
  }

  @Test
  void dryRunDoesNotWriteButReturnsRelativePaths(@TempDir Path root) throws Exception {
    Path patch = root.resolve("patch");
    Path srcRoot = root.resolve("srcroot");
    Path rel = Paths.get("twp", "main", "java", "A.java");
    Path srcFile = patch.resolve(Paths.get("1_src", "src")).resolve(rel);
    Files.createDirectories(srcFile.getParent());
    Files.write(srcFile, "x".getBytes(StandardCharsets.UTF_8));

    List<Path> copied = SrcOverlay.copy(patch, srcRoot, true);

    assertEquals(Arrays.asList(rel), copied);
    assertFalse(Files.exists(srcRoot.resolve("src").resolve(rel)));
    assertFalse(Files.exists(srcRoot));
  }

  @Test
  void missing1SrcReturnsEmptyList(@TempDir Path root) throws Exception {
    Path patch = root.resolve("patch");
    Path srcRoot = root.resolve("srcroot");
    Files.createDirectories(patch);

    List<Path> copied = SrcOverlay.copy(patch, srcRoot, false);

    assertTrue(copied.isEmpty());
  }

  @Test
  void filterCopiesOnlyActiveProjectsAndSkipsExcludedPaths(@TempDir Path root) throws Exception {
    Path patch = root.resolve("patch");
    Path srcRoot = root.resolve("srcroot");
    Path base = patch.resolve(Paths.get("1_src", "src"));
    for (String rel : new String[] {"twp/A.java", "twp/B.java", "twpadm/C.java"}) {
      Path f = base.resolve(rel);
      Files.createDirectories(f.getParent());
      Files.write(f, rel.getBytes(StandardCharsets.UTF_8));
    }

    List<Path> copied =
        SrcOverlay.copy(
            patch,
            srcRoot,
            false,
            java.util.Collections.singleton("twp"),
            java.util.Collections.singleton("twp/B.java"));

    assertEquals(Arrays.asList(Paths.get("twp", "A.java")), copied);
    assertTrue(Files.exists(srcRoot.resolve("src/twp/A.java")));
    assertFalse(Files.exists(srcRoot.resolve("src/twp/B.java")));
    assertFalse(Files.exists(srcRoot.resolve("src/twpadm/C.java")));
  }

  @Test
  void overlaysEachProjectIntoItsOwnDir(@TempDir Path root) throws Exception {
    Path patch = root.resolve("patch");
    Path twpDir = root.resolve("ws1/twp");
    Path admDir = root.resolve("ws2/twpadm");
    Path relA = Paths.get("twp", "main", "java", "A.java");
    Path relB = Paths.get("twpadm", "main", "java", "B.java");
    for (Path rel : Arrays.asList(relA, relB)) {
      Path f = patch.resolve(Paths.get("1_src", "src")).resolve(rel);
      Files.createDirectories(f.getParent());
      Files.write(f, rel.toString().getBytes(StandardCharsets.UTF_8));
    }
    java.util.Map<String, Path> dirs = new java.util.HashMap<String, Path>();
    dirs.put("twp", twpDir);
    dirs.put("twpadm", admDir);
    List<Path> copied = SrcOverlay.copyInto(patch, dirs::get, false, null, null);
    assertEquals(Arrays.asList(relA, relB), copied);
    assertTrue(Files.exists(twpDir.resolve("main/java/A.java")));
    assertTrue(Files.exists(admDir.resolve("main/java/B.java")));
  }
}
