package devhands.db;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Scans a {@code 2_db/} directory for SQL sets. Apply order = id ascending (file name sort).
 * Incomplete sets (missing ddl/verify/rollback) raise {@link IllegalStateException}.
 */
public final class SqlSetScanner {
  private static final String[] KINDS = {"ddl", "verify", "rollback"};

  private SqlSetScanner() {}

  public static List<SqlSet> scan(Path dbDir) {
    if (dbDir == null || !Files.isDirectory(dbDir)) {
      return Collections.emptyList();
    }
    // id -> kind -> path
    TreeMap<String, TreeMap<String, Path>> found = new TreeMap<String, TreeMap<String, Path>>();
    try (DirectoryStream<Path> ds = Files.newDirectoryStream(dbDir)) {
      for (Path p : ds) {
        if (!Files.isRegularFile(p)) {
          continue;
        }
        String name = p.getFileName().toString();
        for (String kind : KINDS) {
          String suffix = "." + kind + ".sql";
          if (name.endsWith(suffix) && name.length() > suffix.length()) {
            String id = name.substring(0, name.length() - suffix.length());
            TreeMap<String, Path> m = found.get(id);
            if (m == null) {
              m = new TreeMap<String, Path>();
              found.put(id, m);
            }
            m.put(kind, p);
          }
        }
      }
    } catch (IOException e) {
      throw new java.io.UncheckedIOException(e);
    }
    List<SqlSet> out = new ArrayList<SqlSet>();
    for (java.util.Map.Entry<String, TreeMap<String, Path>> e : found.entrySet()) {
      TreeSet<String> missing = new TreeSet<String>();
      for (String kind : KINDS) {
        if (!e.getValue().containsKey(kind)) {
          missing.add(kind);
        }
      }
      if (!missing.isEmpty()) {
        throw new IllegalStateException(
            "Incomplete SQL set '" + e.getKey() + "' in " + dbDir + ": missing " + missing);
      }
      out.add(
          new SqlSet(
              e.getKey(),
              e.getValue().get("ddl"),
              e.getValue().get("verify"),
              e.getValue().get("rollback")));
    }
    return out;
  }
}
