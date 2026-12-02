package devhands.archive;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipInputStream;

/** Extracts dropped patch: directory (as-is), .zip, or ALZip .egg. */
public final class ArchiveExtractor {

  /** Default ALZip process timeout. */
  public static final long ALZIP_TIMEOUT_SEC = 120L;

  /** Exit code + merged stdout/stderr from an external process. */
  public static final class RunResult {
    public final int exitCode;
    public final String output;

    public RunResult(int exitCode, String output) {
      this.exitCode = exitCode;
      this.output = output == null ? "" : output;
    }
  }

  /** Runs external command; returns exit code + output. Injectable for tests. */
  public interface ProcessRunner {
    RunResult run(List<String> command) throws IOException;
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
      return unzip(zip, Charset.forName("MS949"));
    }
  }

  private static Path unzip(Path zip, Charset cs) throws IOException {
    Path dest = Files.createTempDirectory("devhands-patch-");
    boolean ok = false;
    try {
      Path root = dest.toRealPath();
      try (java.io.InputStream in = Files.newInputStream(zip);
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

  /** Candidate argv forms for ALZipCon / UnEgg-style CLIs (exe + args). */
  static List<List<String>> alzipArgCandidates(Path alzipExe, Path egg, Path dest) {
    String exe = alzipExe.toString();
    String eggPath = egg.toString();
    String destPath = dest.toString();
    List<List<String>> out = new ArrayList<List<String>>();
    out.add(Arrays.asList(exe, "-x", eggPath, destPath));
    out.add(Arrays.asList(exe, "-x", "-o", destPath, eggPath));
    out.add(Arrays.asList(exe, "x", eggPath, destPath));
    out.add(Arrays.asList(exe, "-e", eggPath, destPath));
    out.add(Arrays.asList(exe, eggPath, destPath));
    return out;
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
    boolean ok = false;
    StringBuilder failures = new StringBuilder();
    try {
      for (List<String> cmd : alzipArgCandidates(alzipExe, egg, dest)) {
        RunResult r = runner.run(cmd);
        if (r.exitCode == 0) {
          ok = true;
          return dest;
        }
        if (failures.length() > 0) {
          failures.append(" | ");
        }
        failures
            .append(summarizeCmd(cmd))
            .append(" -> exit ")
            .append(r.exitCode);
        if (r.output.length() > 0) {
          failures.append(": ").append(trimForMsg(r.output, 200));
        }
      }
      throw new IOException(
          "ALZip failed extracting " + egg + " (tried " + alzipArgCandidates(alzipExe, egg, dest).size()
              + " arg forms): " + failures);
    } finally {
      if (!ok) {
        deleteQuietly(dest);
      }
    }
  }

  private static String summarizeCmd(List<String> cmd) {
    if (cmd.size() <= 1) {
      return String.valueOf(cmd);
    }
    StringBuilder sb = new StringBuilder();
    for (int i = 1; i < cmd.size(); i++) {
      if (i > 1) {
        sb.append(' ');
      }
      sb.append(cmd.get(i));
    }
    return sb.toString();
  }

  private static String trimForMsg(String s, int max) {
    String t = s.replace('\n', ' ').trim();
    if (t.length() <= max) {
      return t;
    }
    return t.substring(0, max) + "...";
  }

  private static RunResult runProcess(List<String> cmd) throws IOException {
    ProcessBuilder pb = new ProcessBuilder(cmd).redirectErrorStream(true);
    Process p = pb.start();
    StringBuilder out = new StringBuilder();
    try (BufferedReader r =
        new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
      String line;
      while ((line = r.readLine()) != null) {
        out.append(line).append('\n');
      }
    }
    try {
      if (!p.waitFor(ALZIP_TIMEOUT_SEC, TimeUnit.SECONDS)) {
        p.destroyForcibly();
        throw new IOException(
            "ALZip timed out after " + ALZIP_TIMEOUT_SEC + "s: " + summarizeCmd(cmd));
      }
      return new RunResult(p.exitValue(), out.toString());
    } catch (InterruptedException ex) {
      Thread.currentThread().interrupt();
      p.destroyForcibly();
      throw new IOException("Interrupted while running ALZip", ex);
    }
  }
}
