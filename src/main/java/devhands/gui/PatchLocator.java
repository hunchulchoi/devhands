package devhands.gui;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Finds the real patch root inside an extracted archive and its FILES.txt. */
final class PatchLocator {
  private static final int MAX_DEPTH = 3;

  private PatchLocator() {}

  static boolean looksLikePatch(Path dir) throws IOException {
    return Files.isDirectory(dir.resolve("2_db")) || !filesTxt(dir).isEmpty();
  }

  /** Descends into a single wrapper directory (archives often have one top folder). */
  static Path resolveRoot(Path extracted) throws IOException {
    Path cur = extracted;
    for (int i = 0; i < MAX_DEPTH; i++) {
      if (looksLikePatch(cur)) {
        return cur;
      }
      List<Path> dirs = new ArrayList<Path>();
      try (DirectoryStream<Path> ds = Files.newDirectoryStream(cur)) {
        for (Path p : ds) {
          if (Files.isDirectory(p)) {
            dirs.add(p);
          }
        }
      }
      if (dirs.size() != 1) {
        return cur;
      }
      cur = dirs.get(0);
    }
    return cur;
  }

  /** @return the single *-FILES.txt, or null when none; throws when more than one */
  static Path findFilesTxt(Path patch) throws IOException {
    List<Path> found = filesTxt(patch);
    if (found.isEmpty()) {
      return null;
    }
    if (found.size() > 1) {
      throw new IOException("*-FILES.txt 가 여러 개: " + found);
    }
    return found.get(0);
  }

  private static List<Path> filesTxt(Path dir) throws IOException {
    List<Path> found = new ArrayList<Path>();
    try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir, "*-FILES.txt")) {
      for (Path p : ds) {
        if (Files.isRegularFile(p)) {
          found.add(p);
        }
      }
    }
    Collections.sort(found);
    return found;
  }

  /** Dropped name without .egg/.zip extension (display + PROD confirm). */
  static String patchName(Path dropped) {
    String n = dropped.getFileName() == null ? dropped.toString() : dropped.getFileName().toString();
    String lower = n.toLowerCase(java.util.Locale.ROOT);
    if (lower.endsWith(".egg") || lower.endsWith(".zip")) {
      return n.substring(0, n.length() - 4);
    }
    return n;
  }
}
