package devhands.config;

import devhands.db.DbTarget;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.Map;

/** Startup checks per GUI spec section 3. Never throws for bad config; reports instead. */
public final class HealthCheck {

  /** Oracle connectivity probe ({@code SELECT 1 FROM DUAL}). Injectable for tests. */
  public interface Ping {
    void ping(String url, String user, String password) throws Exception;
  }

  static final int PING_TIMEOUT_SECONDS = 5;

  private HealthCheck() {}

  /** Real JDBC ping via DriverManager. Blocking: do not call on UI thread. */
  public static final Ping JDBC_PING =
      new Ping() {
        @Override
        public void ping(String url, String user, String password) throws Exception {
          DriverManager.setLoginTimeout(PING_TIMEOUT_SECONDS);
          try (Connection c = DriverManager.getConnection(url, user, password);
              Statement st = c.createStatement()) {
            st.setQueryTimeout(PING_TIMEOUT_SECONDS);
            try (ResultSet rs = st.executeQuery("SELECT 1 FROM DUAL")) {
              rs.next();
            }
          }
        }
      };

  public static HealthReport check(AppProperties props, Path propsFile, SecretCrypto crypto) {
    return check(props, propsFile, crypto, JDBC_PING);
  }

  public static HealthReport check(
      AppProperties props, Path propsFile, SecretCrypto crypto, Ping ping) {
    HealthReport r = new HealthReport();

    if (propsFile == null || !Files.isRegularFile(propsFile) || props == null) {
      r.add(
          "properties",
          HealthGrade.ERROR,
          "properties 파일 없음: " + propsFile + " (샘플 생성/설정 마법사 필요)");
      return r;
    }
    r.add("properties", HealthGrade.OK, propsFile.toString());

    checkWorkspace(props, r);
    checkSrcRoots(props, r);
    checkAlzip(props, r);
    checkDeveyePassword(props, crypto, r);
    checkDb(props, crypto, ping, DbTarget.DEV, "db_dev", "개발 DDL 비활성", r);
    checkDb(props, crypto, ping, DbTarget.PROD, "db_prod", "운영 DB 반영 비활성", r);
    return r;
  }

  private static void checkWorkspace(AppProperties props, HealthReport r) {
    Path ws = props.getEclipseWorkspace();
    if (ws == null) {
      r.add("workspace", HealthGrade.ERROR, "ECLIPSE_WORKSPACE 미설정");
      r.add("dialog_settings", HealthGrade.ERROR, "workspace 미설정으로 점검 불가");
      return;
    }
    Path abs = ws.toAbsolutePath();
    if (!Files.exists(abs)) {
      r.add("workspace", HealthGrade.ERROR, "경로 없음: " + abs);
      r.add("dialog_settings", HealthGrade.ERROR, "workspace 없음으로 점검 불가");
      return;
    }
    if (!Files.isDirectory(abs)) {
      r.add("workspace", HealthGrade.ERROR, "디렉터리 아님: " + abs);
      r.add("dialog_settings", HealthGrade.ERROR, "workspace 가 디렉터리 아님");
      return;
    }
    r.add("workspace", HealthGrade.OK, abs.toString());
    Path xml = abs.resolve(DialogSettingsReader.RELATIVE_SETTINGS_PATH);
    if (Files.isRegularFile(xml)) {
      r.add("dialog_settings", HealthGrade.OK, xml.toString());
    } else {
      r.add("dialog_settings", HealthGrade.ERROR, "dialog_settings.xml 없음: " + xml);
    }
  }

  private static void checkSrcRoots(AppProperties props, HealthReport r) {
    Path root = props.getSrcRoot();
    Map<String, Path> overrides = props.getSrcRootOverrides();
    if (root == null && overrides.isEmpty()) {
      r.add("src_root", HealthGrade.ERROR, "SRC_ROOT / SRC_ROOT_<KEY> 미설정 (overlay 불가)");
      return;
    }
    if (root != null) {
      dirItem(r, "src_root", root, "SRC_ROOT");
    }
    for (Map.Entry<String, Path> e : overrides.entrySet()) {
      dirItem(r, "src_root_" + e.getKey(), e.getValue(), "SRC_ROOT_" + e.getKey());
    }
  }

  private static void dirItem(HealthReport r, String id, Path p, String label) {
    Path abs = p.toAbsolutePath();
    if (Files.isDirectory(abs)) {
      r.add(id, HealthGrade.OK, abs.toString());
    } else {
      r.add(id, HealthGrade.WARN, label + " 경로 없음/디렉터리 아님: " + abs);
    }
  }

  private static void checkAlzip(AppProperties props, HealthReport r) {
    Path p = props.getAlzipPath();
    if (p == null) {
      r.add("alzip", HealthGrade.WARN, "ALZIP_PATH 미설정 (egg 드롭 불가)");
      return;
    }
    Path abs = p.toAbsolutePath();
    if (Files.isRegularFile(abs)) {
      r.add("alzip", HealthGrade.OK, abs.toString());
    } else {
      r.add("alzip", HealthGrade.WARN, "ALZip 실행파일 없음: " + abs + " (egg 드롭 불가)");
    }
  }

  private static void checkDeveyePassword(AppProperties props, SecretCrypto crypto, HealthReport r) {
    try {
      String pw = props.getDeveyePasswordPlain(crypto);
      if (pw == null || pw.isEmpty()) {
        r.add("deveye_password", HealthGrade.WARN, "DEVEYE_PASSWORD 없음 (apply 시 입력)");
      } else {
        r.add("deveye_password", HealthGrade.OK, "설정됨");
      }
    } catch (RuntimeException e) {
      r.add("deveye_password", HealthGrade.WARN, "DEVEYE_PASSWORD 복호화 실패 (apply 시 입력)");
    }
  }

  private static void checkDb(
      AppProperties props,
      SecretCrypto crypto,
      Ping ping,
      DbTarget t,
      String id,
      String consequence,
      HealthReport r) {
    String name = "DB_" + t.name();
    String url = props.getDbUrl(t);
    String user = props.getDbUser(t);
    String pw;
    try {
      pw = props.getDbPasswordPlain(t, crypto);
    } catch (RuntimeException e) {
      r.add(id, HealthGrade.WARN, name + "_PASSWORD 복호화 실패 - " + consequence);
      return;
    }
    if (url == null && user == null && pw == null) {
      r.add(id, HealthGrade.WARN, name + " 미설정 - " + consequence);
      return;
    }
    if (url == null || user == null || pw == null) {
      r.add(id, HealthGrade.WARN, name + " 미설정(URL/USER/PASSWORD 일부 누락) - " + consequence);
      return;
    }
    try {
      ping.ping(url, user, pw);
      r.add(id, HealthGrade.OK, "접속 OK: " + url);
    } catch (Exception e) {
      r.add(id, HealthGrade.WARN, name + " 접속 실패 - " + consequence + ": " + sanitize(e, pw));
    }
  }

  private static String sanitize(Exception e, String secret) {
    String m = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
    if (secret != null && !secret.isEmpty()) {
      m = m.replace(secret, "***");
    }
    return m;
  }
}
