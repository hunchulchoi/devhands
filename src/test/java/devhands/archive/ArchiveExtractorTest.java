package devhands.archive;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ArchiveExtractorTest {

  @TempDir Path tmp;

  @Test
  void directoryReturnedAsIs() throws IOException {
    Path dir = Files.createDirectory(tmp.resolve("patch"));
    assertEquals(dir, ArchiveExtractor.extractToTemp(dir, null));
  }

  @Test
  void zipRoundTrip() throws IOException {
    Path zip = tmp.resolve("p.zip");
    try (ZipOutputStream z = new ZipOutputStream(Files.newOutputStream(zip))) {
      z.putNextEntry(new ZipEntry("a/b.txt"));
      z.write("hello".getBytes(StandardCharsets.UTF_8));
      z.closeEntry();
    }
    Path out = ArchiveExtractor.extractToTemp(zip, null);
    assertEquals("hello", new String(Files.readAllBytes(out.resolve("a/b.txt")), StandardCharsets.UTF_8));
  }

  @Test
  void zipWithMs949NamesExtracts() throws IOException {
    Path zip = tmp.resolve("kr.zip");
    String name = "\uD55C\uAE00/\uD14C\uC2A4\uD2B8.txt";
    try (ZipOutputStream z =
        new ZipOutputStream(Files.newOutputStream(zip), java.nio.charset.Charset.forName("MS949"))) {
      z.putNextEntry(new ZipEntry(name));
      z.write("kr".getBytes(StandardCharsets.UTF_8));
      z.closeEntry();
    }
    Path out = ArchiveExtractor.extractToTemp(zip, null);
    assertEquals("kr", new String(Files.readAllBytes(out.resolve(name)), StandardCharsets.UTF_8));
  }

  @Test
  void zipSlipRejected() throws IOException {
    Path zip = tmp.resolve("evil.zip");
    try (ZipOutputStream z = new ZipOutputStream(Files.newOutputStream(zip))) {
      z.putNextEntry(new ZipEntry("../evil.txt"));
      z.write(1);
      z.closeEntry();
    }
    assertThrows(IOException.class, () -> ArchiveExtractor.extractToTemp(zip, null));
  }

  @Test
  void eggWithoutAlzipFailsClearly() throws IOException {
    Path egg = Files.write(tmp.resolve("p.egg"), new byte[] {1});
    IOException e = assertThrows(IOException.class, () -> ArchiveExtractor.extractToTemp(egg, null));
    assertTrue(e.getMessage().toLowerCase().contains("alzip"));
    Path missing = tmp.resolve("nope.exe");
    e = assertThrows(IOException.class, () -> ArchiveExtractor.extractToTemp(egg, missing));
    assertTrue(e.getMessage().toLowerCase().contains("alzip"));
  }

  @Test
  void eggInvokesRunner() throws IOException {
    Path egg = Files.write(tmp.resolve("p.egg"), new byte[] {1});
    Path exe = Files.write(tmp.resolve("ALZipCon.exe"), new byte[] {1});
    ArchiveExtractor.ProcessRunner runner =
        cmd -> {
          Path dest = java.nio.file.Paths.get(cmd.get(cmd.size() - 1));
          Files.write(dest.resolve("x.txt"), new byte[] {7});
          return 0;
        };
    Path out = ArchiveExtractor.extractToTemp(egg, exe, runner);
    assertTrue(Files.exists(out.resolve("x.txt")));
  }

  @Test
  void eggNonZeroExitFails() throws IOException {
    Path egg = Files.write(tmp.resolve("p.egg"), new byte[] {1});
    Path exe = Files.write(tmp.resolve("ALZipCon.exe"), new byte[] {1});
    assertThrows(IOException.class, () -> ArchiveExtractor.extractToTemp(egg, exe, cmd -> 1));
  }

  @Test
  void unsupportedExtension() throws IOException {
    Path f = Files.write(tmp.resolve("p.rar"), new byte[] {1});
    assertThrows(IOException.class, () -> ArchiveExtractor.extractToTemp(f, null));
  }
}
