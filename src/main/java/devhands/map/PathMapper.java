package devhands.map;

import devhands.model.FileEntry;
import devhands.model.MappedFile;
import devhands.model.ProjectConfig;
import devhands.model.ProjectConfig.Mapping;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

public final class PathMapper {

  private PathMapper() {}

  public static MappedFile map(FileEntry entry, ProjectConfig cfg, Path srcRoot) {
    if (entry == null) {
      throw new IllegalArgumentException("entry must not be null");
    }
    if (cfg == null) {
      throw new IllegalArgumentException("cfg must not be null");
    }
    if (srcRoot == null) {
      throw new IllegalArgumentException("srcRoot must not be null");
    }

    String relPath = validateAndNormalizeRelativePath(entry.getPath());
    Path srcBase = srcRoot.resolve("src");
    Path workspaceLocalFile = srcBase.resolve(relPath).normalize();
    if (!workspaceLocalFile.toAbsolutePath().normalize().startsWith(srcBase.toAbsolutePath().normalize())) {
      throw new IllegalArgumentException(
          "Entry path escapes SRC_ROOT/src: " + entry.getPath());
    }

    String vcsPath = resolveVcsPath(relPath, cfg.getRemoteMountPoint(), cfg.getMappings());
    return new MappedFile(entry, cfg.getProjectName(), vcsPath, workspaceLocalFile);
  }

  /**
   * Like {@link #map} but the local file is {@code projectDir/<path without project key>}
   * (twp and twpadm checked out in separate folders). VCS path is unchanged.
   */
  public static MappedFile mapInto(FileEntry entry, ProjectConfig cfg, Path projectDir) {
    return mapInto(entry, cfg, projectDir, null);
  }

  /**
   * @param vcsSubdir if non-null, VCS path = remoteMountPoint/vcsSubdir/<path without project key>
   *     (mappings ignored); null keeps the old rule
   */
  public static MappedFile mapInto(FileEntry entry, ProjectConfig cfg, Path projectDir, String vcsSubdir) {
    if (entry == null || cfg == null || projectDir == null) {
      throw new IllegalArgumentException("entry, cfg and projectDir must not be null");
    }
    String relPath = validateAndNormalizeRelativePath(entry.getPath());
    int slash = relPath.indexOf('/');
    String rest = slash < 0 ? "" : relPath.substring(slash + 1);
    Path base = projectDir.toAbsolutePath().normalize();
    Path local = projectDir.resolve(rest).normalize();
    if (rest.isEmpty() || !local.toAbsolutePath().normalize().startsWith(base)) {
      throw new IllegalArgumentException("Entry path escapes project dir: " + entry.getPath());
    }
    String vcsPath =
        vcsSubdir == null
            ? resolveVcsPath(relPath, cfg.getRemoteMountPoint(), cfg.getMappings())
            : join(cfg.getRemoteMountPoint(), vcsSubdir.trim().isEmpty() ? rest : vcsSubdir.trim() + "/" + rest);
    return new MappedFile(entry, cfg.getProjectName(), vcsPath, local);
  }

  /** CLI map first, then env map (PROJECT_<KEY>), else the key itself. */
  public static String resolveEclipseProject(
      String projectKey, Map<String, String> cliMap, Map<String, String> envMap) {
    if (cliMap != null && projectKey != null && cliMap.containsKey(projectKey.trim())) {
      return resolveEclipseProject(projectKey, cliMap);
    }
    return resolveEclipseProject(projectKey, envMap);
  }

  public static String resolveEclipseProject(String projectKey, Map<String, String> projectMap) {
    if (projectKey == null || projectKey.trim().isEmpty()) {
      throw new IllegalArgumentException("projectKey must not be null or blank");
    }
    String key = projectKey.trim();
    if (projectMap != null && projectMap.containsKey(key)) {
      String mapped = projectMap.get(key);
      if (mapped == null || mapped.trim().isEmpty()) {
        throw new IllegalArgumentException(
            "Mapped Eclipse project name must not be null or blank for key: " + key);
      }
      return mapped.trim();
    }
    return key;
  }

  public static String join(String base, String path) {
    if (base == null) {
      throw new IllegalArgumentException("base must not be null");
    }
    if (path == null) {
      throw new IllegalArgumentException("path must not be null");
    }

    String normalizedBase = collapseSlashes(base.replace('\\', '/').trim());
    if (normalizedBase.length() > 1 && normalizedBase.endsWith("/")) {
      normalizedBase = normalizedBase.substring(0, normalizedBase.length() - 1);
    }

    String normalizedPath =
        stripLeadingAndTrailingSlashes(collapseSlashes(path.replace('\\', '/').trim()));

    if (normalizedBase.isEmpty()) {
      return normalizedPath.isEmpty() ? "/" : "/" + normalizedPath;
    }
    if (normalizedPath.isEmpty()) {
      return normalizedBase.startsWith("/") ? normalizedBase : "/" + normalizedBase;
    }
    if ("/".equals(normalizedBase)) {
      return "/" + normalizedPath;
    }

    String combined = normalizedBase + "/" + normalizedPath;
    return combined.startsWith("/") ? combined : "/" + combined;
  }

  private static String resolveVcsPath(
      String relPath, String remoteMountPoint, List<Mapping> mappings) {
    int bestMatchLen = -1;
    String bestRemote = null;
    String bestRemainder = null;

    if (mappings != null) {
      for (Mapping mapping : mappings) {
        String rawLocal = collapseSlashes(mapping.getLocal().replace('\\', '/').trim());
        if (rawLocal.isEmpty()) {
          continue;
        }
        if ("/".equals(rawLocal)) {
          if (0 > bestMatchLen) {
            bestMatchLen = 0;
            bestRemote = mapping.getRemote();
            bestRemainder = relPath;
          }
          continue;
        }

        String localPrefix = stripLeadingAndTrailingSlashes(rawLocal);
        if (localPrefix.isEmpty()) {
          continue;
        }

        if (relPath.equals(localPrefix)) {
          int len = localPrefix.length();
          if (len > bestMatchLen) {
            bestMatchLen = len;
            bestRemote = mapping.getRemote();
            bestRemainder = "";
          }
        } else if (relPath.startsWith(localPrefix + "/")) {
          int len = localPrefix.length();
          if (len > bestMatchLen) {
            bestMatchLen = len;
            bestRemote = mapping.getRemote();
            bestRemainder = relPath.substring(len + 1);
          }
        }
      }
    }

    if (bestRemote != null) {
      return join(bestRemote, bestRemainder);
    }
    return join(remoteMountPoint, relPath);
  }

  private static String validateAndNormalizeRelativePath(String rawPath) {
    if (rawPath == null || rawPath.trim().isEmpty()) {
      throw new IllegalArgumentException("entry path must not be null or blank");
    }
    String trimmed = rawPath.trim();
    if (trimmed.startsWith("/") || trimmed.startsWith("\\") || trimmed.endsWith("/") || trimmed.endsWith("\\")) {
      throw new IllegalArgumentException("entry path must be a clean relative path: " + rawPath);
    }
    String slashNormalized = collapseSlashes(trimmed.replace('\\', '/'));
    String[] segments = slashNormalized.split("/", -1);
    for (String seg : segments) {
      if (seg.isEmpty() || ".".equals(seg) || "..".equals(seg)) {
        throw new IllegalArgumentException("Invalid segment in entry path: " + rawPath);
      }
    }
    return slashNormalized;
  }

  private static String collapseSlashes(String input) {
    if (input.indexOf("//") < 0) {
      return input;
    }
    StringBuilder sb = new StringBuilder(input.length());
    boolean prevSlash = false;
    for (int i = 0; i < input.length(); i++) {
      char c = input.charAt(i);
      if (c == '/') {
        if (!prevSlash) {
          sb.append(c);
          prevSlash = true;
        }
      } else {
        sb.append(c);
        prevSlash = false;
      }
    }
    return sb.toString();
  }

  private static String stripLeadingAndTrailingSlashes(String input) {
    int start = 0;
    int end = input.length();
    while (start < end && input.charAt(start) == '/') {
      start++;
    }
    while (end > start && input.charAt(end - 1) == '/') {
      end--;
    }
    return input.substring(start, end);
  }
}
