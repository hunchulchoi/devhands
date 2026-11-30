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
}
