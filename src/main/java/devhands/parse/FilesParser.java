package devhands.parse;

import devhands.model.FileEntry;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class FilesParser {

  private FilesParser() {}

  public static final class ParseResult {
    private final List<FileEntry> entries;
    private final String headerSrid;
    private final String patchName;
    private final Map<String, String> projectSrids;

    public ParseResult(List<FileEntry> entries, String headerSrid, String patchName) {
      this(entries, headerSrid, patchName, null);
    }

    public ParseResult(
        List<FileEntry> entries,
        String headerSrid,
        String patchName,
        Map<String, String> projectSrids) {
      this.projectSrids =
          projectSrids == null
              ? Collections.<String, String>emptyMap()
              : Collections.unmodifiableMap(new LinkedHashMap<String, String>(projectSrids));
      this.entries =
          entries == null
              ? Collections.<FileEntry>emptyList()
              : Collections.unmodifiableList(new ArrayList<FileEntry>(entries));
      this.headerSrid = headerSrid == null ? "" : headerSrid;
      this.patchName = patchName == null ? "" : patchName;
    }

    public List<FileEntry> getEntries() {
      return entries;
    }

    public String getHeaderSrid() {
      return headerSrid;
    }

    public boolean hasHeaderSrid() {
      return !headerSrid.isEmpty();
    }

    /** Per-project SRIDs from {@code # srid.<project>: N} headers. */
    public Map<String, String> getProjectSrids() {
      return projectSrids;
    }

    public String getPatchName() {
      return patchName;
    }

    public boolean hasPatchName() {
      return !patchName.isEmpty();
    }
  }

  public static ParseResult parse(Path filesPath) throws IOException {
    if (filesPath == null) {
      throw new IllegalArgumentException("filesPath must not be null");
    }

    List<String> lines = Files.readAllLines(filesPath, StandardCharsets.UTF_8);
    List<FileEntry> entries = new ArrayList<FileEntry>();
    String headerSrid = "";
    String patchName = "";
    Map<String, String> projectSrids = new LinkedHashMap<String, String>();

    for (int i = 0; i < lines.size(); i++) {
      int lineNo = i + 1;
      String line = lines.get(i);
      if (i == 0 && line.startsWith("\uFEFF")) {
        line = line.substring(1);
      }

      String trimmed = line.trim();
      if (trimmed.isEmpty()) {
        continue;
      }

      if (trimmed.startsWith("#")) {
        String afterHash = trimmed.substring(1).trim();
        if (startsWithIgnoreCase(afterHash, "srid.")) {
          int colon = afterHash.indexOf(':');
          if (colon > 5) {
            String project = afterHash.substring(5, colon).trim();
            String value = afterHash.substring(colon + 1).trim();
            if (!project.isEmpty() && !value.isEmpty()) {
              projectSrids.put(project, value);
            }
          }
        } else if (startsWithIgnoreCase(afterHash, "srid:")) {
          String value = afterHash.substring(5).trim();
          if (!value.isEmpty()) {
            headerSrid = value;
          }
        } else if (startsWithIgnoreCase(afterHash, "patch:")) {
          String value = afterHash.substring(6).trim();
          if (!value.isEmpty()) {
            patchName = value;
          }
        }
        continue;
      }

      int tabIndex = line.indexOf('\t');
      if (tabIndex < 0) {
        throw new IllegalArgumentException(
            "Line " + lineNo + ": missing TAB separator between path and comment: " + line);
      }

      String path = line.substring(0, tabIndex).trim();
      String comment = line.substring(tabIndex + 1).trim();

      validatePath(path, lineNo);
      if (comment.isEmpty()) {
        throw new IllegalArgumentException(
            "Line " + lineNo + ": empty comment for path: " + path);
      }

      String projectKey = path.split("/")[0];
      entries.add(new FileEntry(projectKey, path, comment));
    }

    return new ParseResult(entries, headerSrid, patchName, projectSrids);
  }

  private static void validatePath(String path, int lineNo) {
    if (path.isEmpty()) {
      throw new IllegalArgumentException("Line " + lineNo + ": empty path");
    }
    if (path.startsWith("/") || path.startsWith("\\") || path.endsWith("/")) {
      throw new IllegalArgumentException("Line " + lineNo + ": invalid relative path: " + path);
    }
    if (path.indexOf('\\') >= 0) {
      throw new IllegalArgumentException(
          "Line " + lineNo + ": backslashes not allowed in path: " + path);
    }
    String[] segments = path.split("/", -1);
    if (segments.length < 2) {
      throw new IllegalArgumentException(
          "Line " + lineNo + ": path needs project segment: " + path);
    }
    for (String seg : segments) {
      if (seg.isEmpty() || ".".equals(seg) || "..".equals(seg)) {
        throw new IllegalArgumentException("Line " + lineNo + ": invalid path segment in: " + path);
      }
    }
  }

  private static boolean startsWithIgnoreCase(String text, String prefix) {
    return text.regionMatches(true, 0, prefix, 0, prefix.length());
  }
}
