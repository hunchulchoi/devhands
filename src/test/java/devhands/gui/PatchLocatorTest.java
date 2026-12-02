package devhands.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PatchLocatorTest {

  @Test
  void descendsIntoSingleWrapperDir(@TempDir Path tmp) throws Exception {
    Path inner = Files.createDirectories(tmp.resolve("wrap/patch"));
    Files.createFile(inner.resolve("x-FILES.txt"));
    assertEquals(inner, PatchLocator.resolveRoot(tmp));
  }

  @Test
  void keepsRootWithFilesTxtOr2Db(@TempDir Path tmp) throws Exception {
    Files.createDirectory(tmp.resolve("2_db"));
    Files.createDirectory(tmp.resolve("1_src"));
    assertEquals(tmp, PatchLocator.resolveRoot(tmp));
  }

  @Test
  void findFilesTxt(@TempDir Path tmp) throws Exception {
    assertNull(PatchLocator.findFilesTxt(tmp));
    Path f = Files.createFile(tmp.resolve("a-FILES.txt"));
    assertEquals(f, PatchLocator.findFilesTxt(tmp));
    Files.createFile(tmp.resolve("b-FILES.txt"));
    assertThrows(IOException.class, () -> PatchLocator.findFilesTxt(tmp));
  }

  @Test
  void patchNameStripsArchiveExt() {
    assertEquals("p1", PatchLocator.patchName(java.nio.file.Paths.get("/x/p1.egg")));
    assertEquals("p1", PatchLocator.patchName(java.nio.file.Paths.get("/x/p1.ZIP")));
    assertEquals("p1", PatchLocator.patchName(java.nio.file.Paths.get("/x/p1")));
  }
}
