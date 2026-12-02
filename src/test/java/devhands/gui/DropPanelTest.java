package devhands.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DropPanelTest {

  @Test
  void acceptsDirEggZipOnly(@TempDir Path tmp) throws Exception {
    Path egg = Files.createFile(tmp.resolve("a.EGG"));
    Path zip = Files.createFile(tmp.resolve("b.zip"));
    Path txt = Files.createFile(tmp.resolve("c.txt"));
    Path dir = Files.createDirectory(tmp.resolve("d"));
    assertTrue(DropPanel.isAcceptable(egg));
    assertTrue(DropPanel.isAcceptable(zip));
    assertTrue(DropPanel.isAcceptable(dir));
    assertFalse(DropPanel.isAcceptable(txt));
    assertFalse(DropPanel.isAcceptable(tmp.resolve("missing.zip")));
  }

  @Test
  void firstAcceptableSkipsUnsupported(@TempDir Path tmp) throws Exception {
    Path txt = Files.createFile(tmp.resolve("c.txt"));
    Path zip = Files.createFile(tmp.resolve("b.zip"));
    assertEquals(zip, DropPanel.firstAcceptable(Arrays.asList(txt.toFile(), zip.toFile())));
    assertNull(DropPanel.firstAcceptable(Arrays.asList(new File[] {txt.toFile()})));
    assertNull(DropPanel.firstAcceptable(null));
  }
}
