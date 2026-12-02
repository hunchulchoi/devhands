package devhands.env;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class EnvConfig {
  private final Path srcRoot;
  private final Path eclipseWorkspace;
  private final String password;
  private final String srid;
  /** project key (lower case) -> project dir (SRC_ROOT_<KEY>), the folder that holds main/ etc. */
  private final Map<String, Path> projectRoots;

  public EnvConfig(Path srcRoot, Path eclipseWorkspace, String password, String srid) {
    this(srcRoot, eclipseWorkspace, password, srid, null);
  }

  public EnvConfig(
      Path srcRoot, Path eclipseWorkspace, String password, String srid, Map<String, Path> projectRoots) {
    this.srcRoot = srcRoot;
    this.eclipseWorkspace = eclipseWorkspace;
    this.password = password == null ? "" : password;
    this.srid = srid == null ? "" : srid;
    this.projectRoots =
        projectRoots == null
            ? Collections.<String, Path>emptyMap()
            : Collections.unmodifiableMap(new HashMap<String, Path>(projectRoots));
  }

  /**
   * Local dir for a project key: SRC_ROOT_<KEY> if set, else SRC_ROOT/src/<key>.
   *
   * @throws IllegalArgumentException if neither is configured
   */
  public Path projectDir(String projectKey) {
    String key = projectKey == null ? "" : projectKey.trim().toLowerCase(Locale.ROOT);
    Path p = projectRoots.get(key);
    if (p != null) {
      return p;
    }
    if (srcRoot == null) {
      throw new IllegalArgumentException(
          "No local dir for project '" + projectKey + "': set SRC_ROOT_" + key.toUpperCase(Locale.ROOT) + " or SRC_ROOT");
    }
    return srcRoot.resolve("src").resolve(key);
  }

  /** Where files of these projects go (for messages). */
  public String describeDirs(java.util.Collection<String> keys) {
    StringBuilder b = new StringBuilder();
    for (String k : keys) {
      if (b.length() > 0) {
        b.append(", ");
      }
      b.append(k).append(" -> ").append(projectDir(k));
    }
    return b.toString();
  }

  public Path getSrcRoot() {
    return srcRoot;
  }

  public Path getEclipseWorkspace() {
    return eclipseWorkspace;
  }

  public String getPassword() {
    return password;
  }

  public String getSrid() {
    return srid;
  }

  public static EnvConfig load(Path envFile) throws IOException {
    List<String> lines = Files.readAllLines(envFile, StandardCharsets.UTF_8);
    Map<String, String> values = new HashMap<String, String>();
    for (String line : lines) {
      String trimmed = line.trim();
      if (trimmed.isEmpty() || trimmed.startsWith("#")) {
        continue;
      }
      int eq = trimmed.indexOf('=');
      if (eq <= 0) {
        continue;
      }
      String key = trimmed.substring(0, eq).trim();
      String value = stripQuotes(trimmed.substring(eq + 1).trim());
      values.put(key, value);
    }

    String srcRoot = values.get("SRC_ROOT");
    String workspace = values.get("ECLIPSE_WORKSPACE");
    Map<String, Path> roots = new HashMap<String, Path>();
    for (Map.Entry<String, String> e : values.entrySet()) {
      if (e.getKey().startsWith("SRC_ROOT_") && !e.getValue().isEmpty()) {
        roots.put(e.getKey().substring("SRC_ROOT_".length()).toLowerCase(Locale.ROOT), Paths.get(e.getValue()));
      }
    }
    boolean noCommon = srcRoot == null || srcRoot.isEmpty();
    if ((noCommon && roots.isEmpty()) || workspace == null || workspace.isEmpty()) {
      throw new IllegalArgumentException(
          "Missing required .env keys: SRC_ROOT (or SRC_ROOT_<PROJECT>) and/or ECLIPSE_WORKSPACE");
    }

    String password = values.containsKey("DEVEYE_PASSWORD") ? values.get("DEVEYE_PASSWORD") : "";
    String srid = values.containsKey("SRID") ? values.get("SRID") : "";
    return new EnvConfig(noCommon ? null : Paths.get(srcRoot), Paths.get(workspace), password, srid, roots);
  }

  private static String stripQuotes(String value) {
    if (value.length() >= 2) {
      char first = value.charAt(0);
      char last = value.charAt(value.length() - 1);
      if ((first == '"' && last == '"') || (first == '\'' && last == '\'')) {
        return value.substring(1, value.length() - 1);
      }
    }
    return value;
  }
}
