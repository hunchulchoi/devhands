package devhands.overlay;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public final class DbWarn {

  private DbWarn() {}

  public static final class Result {
    private final boolean warned;
    private final List<String> sqlFiles;
    private final String message;

    public Result(boolean warned, List<String> sqlFiles, String message) {
      this.warned = warned;
      this.sqlFiles =
          sqlFiles == null
              ? Collections.<String>emptyList()
              : Collections.unmodifiableList(new ArrayList<String>(sqlFiles));
      this.message = message == null ? "" : message;
    }

    public boolean isWarned() {
      return warned;
    }

    public List<String> getSqlFiles() {
      return sqlFiles;
    }

    public String getMessage() {
      return message;
    }
  }

  public static Result warnIfPresent(Path patchDir) {
    if (patchDir == null) {
      return new Result(false, Collections.<String>emptyList(), "");
    }
    try {
      Path dbDir = patchDir.resolve("2_db");
      if (!Files.isDirectory(dbDir)) {
        return new Result(false, Collections.<String>emptyList(), "");
      }

      List<String> files;
      try (Stream<Path> walk = Files.walk(dbDir)) {
        files =
            walk.filter(Files::isRegularFile)
                .map(p -> dbDir.relativize(p).toString().replace('\\', '/'))
                .sorted()
                .collect(Collectors.toList());
      }

      if (files.isEmpty()) {
        return new Result(false, Collections.<String>emptyList(), "");
      }

      StringBuilder sb =
          new StringBuilder("[WARN] 2_db/ detected — run DB scripts BEFORE source checkin.");
      for (String file : files) {
        sb.append('\n').append("  - ").append(file);
      }
      return new Result(true, files, sb.toString());
    } catch (Exception e) {
      return new Result(
          true,
          Collections.<String>emptyList(),
          "[WARN] 2_db/ detected — unable to inspect directory: " + e.getMessage());
    }
  }
}
