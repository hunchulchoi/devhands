package devhands.overlay;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public final class SrcOverlay {

  private SrcOverlay() {}

  public static List<Path> copy(Path patchDir, Path srcRoot, boolean dryRun) throws IOException {
    return copy(patchDir, srcRoot, dryRun, null, null);
  }

  /**
   * @param activeProjectKeys if non-null, only files whose first path segment is in this set
   * @param excludedPaths if non-null, relative paths ('/' separated) never copied
   */
  public static List<Path> copy(
      Path patchDir,
      Path srcRoot,
      boolean dryRun,
      Collection<String> activeProjectKeys,
      Collection<String> excludedPaths)
      throws IOException {
    Objects.requireNonNull(patchDir, "patchDir must not be null");
    Objects.requireNonNull(srcRoot, "srcRoot must not be null");

    Path sourceDir = patchDir.resolve(Paths.get("1_src", "src"));
    if (!Files.isDirectory(sourceDir)) {
      return Collections.emptyList();
    }

    Path destDir = srcRoot.resolve("src");
    List<Path> srcFiles;
    try (Stream<Path> walk = Files.walk(sourceDir)) {
      srcFiles = walk.filter(Files::isRegularFile).sorted().collect(Collectors.toList());
    }

    List<Path> copiedRelative = new ArrayList<Path>(srcFiles.size());
    for (Path srcFile : srcFiles) {
      Path rel = sourceDir.relativize(srcFile);
      if (!allowed(rel, activeProjectKeys, excludedPaths)) {
        continue;
      }
      if (!dryRun) {
        Path destFile = destDir.resolve(rel);
        Path parent = destFile.getParent();
        if (parent != null) {
          Files.createDirectories(parent);
        }
        Files.copy(srcFile, destFile, StandardCopyOption.REPLACE_EXISTING);
      }
      copiedRelative.add(rel);
    }

    return Collections.unmodifiableList(copiedRelative);
  }

  /**
   * Copies {@code 1_src/src/<key>/**} into {@code projectDir.apply(key)/**} (per-project folders).
   *
   * @param projectDir project key -> local project dir
   */
  public static List<Path> copyInto(
      Path patchDir,
      java.util.function.Function<String, Path> projectDir,
      boolean dryRun,
      Collection<String> activeProjectKeys,
      Collection<String> excludedPaths)
      throws IOException {
    Objects.requireNonNull(patchDir, "patchDir must not be null");
    Objects.requireNonNull(projectDir, "projectDir must not be null");
    Path sourceDir = patchDir.resolve(Paths.get("1_src", "src"));
    if (!Files.isDirectory(sourceDir)) {
      return Collections.emptyList();
    }
    List<Path> srcFiles;
    try (Stream<Path> walk = Files.walk(sourceDir)) {
      srcFiles = walk.filter(Files::isRegularFile).sorted().collect(Collectors.toList());
    }
    List<Path> copiedRelative = new ArrayList<Path>(srcFiles.size());
    for (Path srcFile : srcFiles) {
      Path rel = sourceDir.relativize(srcFile);
      if (rel.getNameCount() < 2 || !allowed(rel, activeProjectKeys, excludedPaths)) {
        continue;
      }
      if (!dryRun) {
        Path destFile = projectDir.apply(rel.getName(0).toString()).resolve(rel.subpath(1, rel.getNameCount()));
        Path parent = destFile.getParent();
        if (parent != null) {
          Files.createDirectories(parent);
        }
        Files.copy(srcFile, destFile, StandardCopyOption.REPLACE_EXISTING);
      }
      copiedRelative.add(rel);
    }
    return Collections.unmodifiableList(copiedRelative);
  }

  private static boolean allowed(
      Path rel, Collection<String> activeProjectKeys, Collection<String> excludedPaths) {
    if (activeProjectKeys != null && !activeProjectKeys.contains(rel.getName(0).toString())) {
      return false;
    }
    if (excludedPaths != null && excludedPaths.contains(rel.toString().replace('\\', '/'))) {
      return false;
    }
    return true;
  }
}
