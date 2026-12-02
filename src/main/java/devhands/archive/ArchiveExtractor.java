package devhands.archive;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.BufferedReader;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.FileVisitResult;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipInputStream;

/** Extracts dropped patch: directory (as-is), .zip, or ALZip .egg. */
public final class ArchiveExtractor {

  /** Runs external command; returns exit code. Injectable for tests. */
  public interface ProcessRunner {
    int run(List<String> command) throws IOException;
  }

  private ArchiveExtractor() {}

  public static Path extractToTemp(Path archiveOrDir, Path alzipExe) throws IOException {
    return extractToTemp(archiveOrDir, alzipExe, ArchiveExtractor::runProcess);
  }

  public static Path extractToTemp(Path archiveOrDir, Path alzipExe, ProcessRunner runner)
      throws IOException {
    if (archiveOrDir == null) {
      throw new IOException("Patch path is null");
    }
    if (Files.isDirectory(archiveOrDir)) {
      return archiveOrDir;
    }
    if (!Files.isRegularFile(archiveOrDir)) {
      throw new IOException("Patch not found: " + archiveOrDir);
    }
    String name = archiveOrDir.getFileName().toString().toLowerCase(Locale.ROOT);
    if (name.endsWith(".zip")) {
      return unzip(archiveOrDir);
    }
    if (name.endsWith(".egg")) {
      return extractEgg(archiveOrDir, alzipExe, runner);
    }
    throw new IOException("Unsupported patch type (use directory, .zip or .egg): " + archiveOrDir);
  }

  private static Path unzip(Path zip) throws IOException {
    try {
      return unzip(zip, Charset.forName("UTF-8"));
    } catch (IllegalArgumentException | ZipException e) {
      // Korean Windows zips use CP949 names; invalid UTF-8 -> retry
      // (older JDKs throw IAE, newer wrap as ZipException "bad entry name")
      return unzip(zip, Charset.forName("MS949"));
    }
  }

  private static Path unzip(Path zip, Charset cs) throws IOException {
    Path dest = Files.createTempDirectory("devhands-patch-");
    boolean ok = false;
    try {
      Path root = dest.toRealPath();
      try (InputStream in = Files.newInputStream(zip);
          ZipInputStream zis = new ZipInputStream(in, cs)) {
        ZipEntry e;
        while ((e = zis.getNextEntry()) != null) {
          Path target = root.resolve(e.getName()).normalize();
          if (!target.startsWith(root)) {
            throw new IOException("Illegal zip entry path: " + e.getName());
          }
          if (e.isDirectory()) {
            Files.createDirectories(target);
          } else {
            Files.createDirectories(target.getParent());
            Files.copy(zis, target, StandardCopyOption.REPLACE_EXISTING);
          }
        }
      }
      ok = true;
      return root;
    } finally {
      if (!ok) {
        deleteQuietly(dest);
      }
    }
  }

  private static void deleteQuietly(Path dir) {
    try {
      Files.walkFileTree(
          dir,
          new SimpleFileVisitor<Path>() {
            @Override
            public FileVisitResult visitFile(Path f, BasicFileAttributes a) {
              try {
                Files.delete(f);
              } catch (IOException ignore) {
                // best-effort
              }
              return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path d, IOException e) {
              try {
                Files.delete(d);
              } catch (IOException ignore) {
                // best-effort
              }
              return FileVisitResult.CONTINUE;
            }
          });
    } catch (IOException ignore) {
      // best-effort
    }
  }

  private static Path extractEgg(Path egg, Path alzipExe, ProcessRunner runner)
      throws IOException {
    if (alzipExe == null) {
      throw new IOException("ALZip executable not configured; cannot extract .egg: " + egg);
    }
    if (!Files.isRegularFile(alzipExe)) {
      throw new IOException("ALZip executable not found: " + alzipExe);
    }
    Path dest = Files.createTempDirectory("devhands-patch-");
    List<String> cmd = new ArrayList<String>();
    cmd.add(alzipExe.toString());
    cmd.add("-x");
    cmd.add(egg.toString());
    cmd.add(dest.toString());
    int code = runner.run(cmd);
    if (code != 0) {
      throw new IOException("ALZip failed (exit " + code + ") extracting " + egg);
    }
    return dest;
  }

  private static int runProcess(List<String> cmd) throws IOException {
    ProcessBuilder pb = new ProcessBuilder(cmd).redirectErrorStream(true);
    Process p = pb.start();
    StringBuilder out = new StringBuilder();
    try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
      String line;
      while ((line = r.readLine()) != null) {
        out.append(line).append('\n');
      }
    }
    try {
      return p.waitFor();
    } catch (InterruptedException ex) {
      Thread.currentThread().interrupt();
      p.destroy();
      throw new IOException("Interrupted while running ALZip", ex);
    }
  }
}
