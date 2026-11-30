package devhands.overlay;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public final class SrcOverlay {

  private SrcOverlay() {}

  public static List<Path> copy(Path patchDir, Path srcRoot, boolean dryRun) throws IOException {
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
}
