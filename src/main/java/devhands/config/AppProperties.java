package devhands.config;

import devhands.db.DbTarget;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Locale;
import java.util.Properties;

/** devhands.properties (UTF-8). Secret values may be {@code ENC(...)}. */
public final class AppProperties {
  private final Properties props;

  private AppProperties(Properties props) {
    this.props = props;
  }

  /** @throws java.nio.file.NoSuchFileException (IOException) if file missing */
  public static AppProperties load(Path file) throws IOException {
    Properties p = new Properties();
    Reader r = new InputStreamReader(Files.newInputStream(file), StandardCharsets.UTF_8);
    try {
      p.load(r);
    } finally {
      r.close();
    }
    return new AppProperties(p);
  }

  private String get(String key) {
    String v = props.getProperty(key);
    if (v == null) {
      return null;
    }
    v = v.trim();
    return v.isEmpty() ? null : v;
  }

  private Path path(String key) {
    String v = get(key);
    return v == null ? null : Paths.get(v);
  }

  public Path getEclipseWorkspace() {
    return path("ECLIPSE_WORKSPACE");
  }

  /** @return SRC_ROOT or null */
  public Path getSrcRoot() {
    return path("SRC_ROOT");
  }

  /** @return SRC_ROOT_&lt;KEY&gt; entries keyed by upper-case KEY (empty values skipped) */
  public java.util.Map<String, Path> getSrcRootOverrides() {
    java.util.Map<String, Path> out = new java.util.TreeMap<String, Path>();
    for (String name : props.stringPropertyNames()) {
      if (name.startsWith("SRC_ROOT_") && name.length() > "SRC_ROOT_".length()) {
        Path p = path(name);
        if (p != null) {
          out.put(name.substring("SRC_ROOT_".length()), p);
        }
      }
    }
    return out;
  }

  /** @return PROJECT_&lt;KEY&gt; Eclipse project names keyed by lower-case KEY (empty skipped) */
  public java.util.Map<String, String> getProjectNames() {
    java.util.Map<String, String> out = new java.util.TreeMap<String, String>();
    for (String name : props.stringPropertyNames()) {
      if (name.startsWith("PROJECT_") && name.length() > "PROJECT_".length()) {
        String v = get(name);
        if (v != null) {
          out.put(name.substring("PROJECT_".length()).toLowerCase(Locale.ROOT), v);
        }
      }
    }
    return out;
  }

  /** @return VCS_SUBDIR or null */
  public String getVcsSubdirAll() {
    return get("VCS_SUBDIR");
  }

  /** @return VCS_SUBDIR_&lt;KEY&gt; keyed by lower-case KEY (empty value kept: means no subdir) */
  public java.util.Map<String, String> getVcsSubdirs() {
    java.util.Map<String, String> out = new java.util.TreeMap<String, String>();
    for (String name : props.stringPropertyNames()) {
      if (name.startsWith("VCS_SUBDIR_") && name.length() > "VCS_SUBDIR_".length()) {
        String v = props.getProperty(name);
        out.put(name.substring("VCS_SUBDIR_".length()).toLowerCase(Locale.ROOT), v == null ? "" : v.trim());
      }
    }
    return out;
  }

  /**
   * Local dir for project: SRC_ROOT_&lt;KEY&gt; else SRC_ROOT/src/key.
   *
   * @throws IllegalArgumentException if neither configured
   */
  public Path projectDir(String projectKey) {
    String key = projectKey == null ? "" : projectKey.trim().toLowerCase(Locale.ROOT);
    Path p = path("SRC_ROOT_" + key.toUpperCase(Locale.ROOT));
    if (p != null) {
      return p;
    }
    Path root = getSrcRoot();
    if (root == null) {
      throw new IllegalArgumentException(
          "No local dir for project '" + projectKey + "': set SRC_ROOT_" + key.toUpperCase(Locale.ROOT) + " or SRC_ROOT");
    }
    return root.resolve("src").resolve(key);
  }

  /** @return decrypted DEVEYE_PASSWORD, or null if unset */
  public String getDeveyePasswordPlain(SecretCrypto crypto) {
    return decryptOrNull("DEVEYE_PASSWORD", crypto);
  }

  public String getDbUrl(DbTarget t) {
    return get("DB_" + t.name() + "_URL");
  }

  public String getDbUser(DbTarget t) {
    return get("DB_" + t.name() + "_USER");
  }

  public String getDbPasswordPlain(DbTarget t, SecretCrypto crypto) {
    return decryptOrNull("DB_" + t.name() + "_PASSWORD", crypto);
  }

  /** @return ALZIP_PATH or null */
  public Path getAlzipPath() {
    return path("ALZIP_PATH");
  }

  /** Stores key as ENC(...) in memory; call {@link #store(Path)} to persist. */
  public void setEncryptedPassword(String key, String plain, SecretCrypto crypto) {
    props.setProperty(key, crypto.encrypt(plain));
  }

  public void store(Path file) throws IOException {
    Writer w = new OutputStreamWriter(Files.newOutputStream(file), StandardCharsets.UTF_8);
    try {
      props.store(w, null);
    } finally {
      w.close();
    }
  }

  private String decryptOrNull(String key, SecretCrypto crypto) {
    String v = get(key);
    if (v == null) {
      return null;
    }
    return SecretCrypto.isEncrypted(v) ? crypto.decrypt(v) : v;
  }
}
