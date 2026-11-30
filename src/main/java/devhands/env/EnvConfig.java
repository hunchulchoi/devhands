package devhands.env;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class EnvConfig {
  private final Path srcRoot;
  private final Path eclipseWorkspace;
  private final String password;
  private final String srid;

  public EnvConfig(Path srcRoot, Path eclipseWorkspace, String password, String srid) {
    this.srcRoot = srcRoot;
    this.eclipseWorkspace = eclipseWorkspace;
    this.password = password == null ? "" : password;
    this.srid = srid == null ? "" : srid;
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
    if (srcRoot == null || srcRoot.isEmpty() || workspace == null || workspace.isEmpty()) {
      throw new IllegalArgumentException(
          "Missing required .env keys: SRC_ROOT and/or ECLIPSE_WORKSPACE");
    }

    String password = values.containsKey("DEVEYE_PASSWORD") ? values.get("DEVEYE_PASSWORD") : "";
    String srid = values.containsKey("SRID") ? values.get("SRID") : "";
    return new EnvConfig(Paths.get(srcRoot), Paths.get(workspace), password, srid);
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
