package devhands.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class HealthCheckTest {
  private final SecretCrypto crypto = new SecretCrypto(new TestCryptoBackend());

  private static String esc(Path p) {
    return p.toString().replace("\\", "\\\\");
  }

  private Path write(Path dir, String content) throws IOException {
    Path f = dir.resolve("devhands.properties");
    Files.write(f, content.getBytes(StandardCharsets.UTF_8));
    return f;
  }

  private Path workspaceWithSettings(Path dir) throws IOException {
    Path ws = dir.resolve("ws");
    Path xml = ws.resolve(DialogSettingsReader.RELATIVE_SETTINGS_PATH);
    Files.createDirectories(xml.getParent());
    Files.write(xml, "<section name=\"Workbench\"/>".getBytes(StandardCharsets.UTF_8));
    return ws;
  }

  private static final HealthCheck.Ping OK_PING =
      (url, user, pw) -> {};

  private HealthReport run(Path f, HealthCheck.Ping ping) throws IOException {
    return HealthCheck.check(AppProperties.load(f), f, crypto, ping);
  }

  private String fullConfig(Path dir, Path ws) throws IOException {
    Path src = dir.resolve("src");
    Files.createDirectories(src);
    Path alzip = dir.resolve("ALZipCon.exe");
    Files.write(alzip, new byte[0]);
    return "ECLIPSE_WORKSPACE=" + esc(ws) + "\n"
        + "SRC_ROOT=" + esc(src) + "\n"
        + "ALZIP_PATH=" + esc(alzip) + "\n"
        + "DEVEYE_PASSWORD=" + crypto.encrypt("pw") + "\n"
        + "DB_DEV_URL=jdbc:oracle:thin:@//h:1521/D\n"
        + "DB_DEV_USER=dev\n"
        + "DB_DEV_PASSWORD=" + crypto.encrypt("dpw") + "\n"
        + "DB_PROD_URL=jdbc:oracle:thin:@//h:1521/P\n"
        + "DB_PROD_USER=prod\n"
        + "DB_PROD_PASSWORD=" + crypto.encrypt("ppw") + "\n";
  }

  @Test
  void allGoodIsOk(@TempDir Path dir) throws IOException {
    Path ws = workspaceWithSettings(dir);
    HealthReport r = run(write(dir, fullConfig(dir, ws)), OK_PING);
    for (HealthItem i : r.getItems()) {
      assertEquals(HealthGrade.OK, i.getGrade(), i.toString());
    }
    assertEquals(HealthGrade.OK, r.worst());
    assertFalse(r.hasError());
  }

  @Test
  void missingPropertiesFileIsError(@TempDir Path dir) {
    HealthReport r = HealthCheck.check(null, dir.resolve("nope.properties"), crypto, OK_PING);
    assertEquals(HealthGrade.ERROR, r.gradeOf("properties"));
    assertTrue(r.hasError());
  }

  @Test
  void missingWorkspaceIsError(@TempDir Path dir) throws IOException {
    Path ws = dir.resolve("nows");
    HealthReport r = run(write(dir, fullConfig(dir, ws)), OK_PING);
    assertEquals(HealthGrade.ERROR, r.gradeOf("workspace"));
    assertEquals(HealthGrade.ERROR, r.gradeOf("dialog_settings"));
    assertTrue(r.hasError());
  }

  @Test
  void workspaceIsFileIsError(@TempDir Path dir) throws IOException {
    Path ws = dir.resolve("wsfile");
    Files.write(ws, new byte[0]);
    HealthReport r = run(write(dir, fullConfig(dir, ws)), OK_PING);
    assertEquals(HealthGrade.ERROR, r.gradeOf("workspace"));
  }

  @Test
  void workspaceUnsetIsError(@TempDir Path dir) throws IOException {
    HealthReport r = run(write(dir, "SRC_ROOT=" + esc(dir) + "\n"), OK_PING);
    assertEquals(HealthGrade.ERROR, r.gradeOf("workspace"));
  }

  @Test
  void missingDialogSettingsIsError(@TempDir Path dir) throws IOException {
    Path ws = dir.resolve("ws");
    Files.createDirectories(ws);
    HealthReport r = run(write(dir, fullConfig(dir, ws)), OK_PING);
    assertEquals(HealthGrade.OK, r.gradeOf("workspace"));
    assertEquals(HealthGrade.ERROR, r.gradeOf("dialog_settings"));
  }

  @Test
  void missingAlzipIsWarn(@TempDir Path dir) throws IOException {
    Path ws = workspaceWithSettings(dir);
    String cfg = fullConfig(dir, ws).replace("ALZipCon.exe", "gone.exe");
    HealthReport r = run(write(dir, cfg), OK_PING);
    assertEquals(HealthGrade.WARN, r.gradeOf("alzip"));
    assertFalse(r.hasError());
    assertEquals(HealthGrade.WARN, r.worst());
  }

  @Test
  void alzipUnsetIsWarn(@TempDir Path dir) throws IOException {
    Path ws = workspaceWithSettings(dir);
    String cfg = fullConfig(dir, ws).replaceAll("ALZIP_PATH=.*\n", "");
    HealthReport r = run(write(dir, cfg), OK_PING);
    assertEquals(HealthGrade.WARN, r.gradeOf("alzip"));
  }

  @Test
  void missingSrcRootIsWarnPerKey(@TempDir Path dir) throws IOException {
    Path ws = workspaceWithSettings(dir);
    String cfg = fullConfig(dir, ws) + "SRC_ROOT_TWP=" + esc(dir.resolve("none")) + "\n";
    HealthReport r = run(write(dir, cfg), OK_PING);
    assertEquals(HealthGrade.OK, r.gradeOf("src_root"));
    assertEquals(HealthGrade.WARN, r.gradeOf("src_root_TWP"));
  }

  @Test
  void noSrcRootAtAllIsError(@TempDir Path dir) throws IOException {
    Path ws = workspaceWithSettings(dir);
    String cfg = fullConfig(dir, ws).replaceAll("SRC_ROOT=.*\n", "");
    HealthReport r = run(write(dir, cfg), OK_PING);
    assertEquals(HealthGrade.ERROR, r.gradeOf("src_root"));
  }

  @Test
  void pingFailIsWarn(@TempDir Path dir) throws IOException {
    Path ws = workspaceWithSettings(dir);
    final List<String> urls = new ArrayList<String>();
    HealthCheck.Ping ping =
        (url, user, pw) -> {
          urls.add(url + "|" + user + "|" + pw);
          if (url.endsWith("/D")) {
            throw new java.sql.SQLException("ORA-12541 no listener");
          }
        };
    HealthReport r = run(write(dir, fullConfig(dir, ws)), ping);
    assertEquals(HealthGrade.WARN, r.gradeOf("db_dev"));
    assertTrue(r.get("db_dev").getMessage().contains("ORA-12541"));
    assertEquals(HealthGrade.OK, r.gradeOf("db_prod"));
    assertFalse(r.hasError());
    assertTrue(urls.contains("jdbc:oracle:thin:@//h:1521/P|prod|ppw"));
  }

  @Test
  void passwordNeverInMessages(@TempDir Path dir) throws IOException {
    Path ws = workspaceWithSettings(dir);
    HealthCheck.Ping ping =
        (url, user, pw) -> {
          throw new java.sql.SQLException("bad login " + pw);
        };
    HealthReport r = run(write(dir, fullConfig(dir, ws)), ping);
    for (HealthItem i : r.getItems()) {
      assertFalse(i.getMessage().contains("dpw"), i.toString());
      assertFalse(i.getMessage().contains("ppw"), i.toString());
    }
  }

  @Test
  void dbNotConfiguredIsWarnAndNoPing(@TempDir Path dir) throws IOException {
    Path ws = workspaceWithSettings(dir);
    String cfg =
        fullConfig(dir, ws)
            .replaceAll("DB_PROD_[A-Z]+=.*\n", "")
            .replace("DB_DEV_URL=jdbc:oracle:thin:@//h:1521/D\n", "");
    final int[] calls = {0};
    HealthReport r = run(write(dir, cfg), (u, us, p) -> calls[0]++);
    assertEquals(HealthGrade.WARN, r.gradeOf("db_dev")); // password only, no url
    assertEquals(HealthGrade.WARN, r.gradeOf("db_prod")); // nothing set
    assertEquals(0, calls[0]);
  }

  @Test
  void undecryptableDbPasswordIsWarnNoPing(@TempDir Path dir) throws IOException {
    Path ws = workspaceWithSettings(dir);
    String cfg =
        fullConfig(dir, ws).replace("DB_PROD_PASSWORD=" + crypto.encrypt("ppw"), "DB_PROD_PASSWORD=ENC(!!!)");
    final int[] calls = {0};
    HealthReport r = run(write(dir, cfg), (u, us, p) -> calls[0]++);
    assertEquals(HealthGrade.WARN, r.gradeOf("db_prod"));
    assertEquals(HealthGrade.OK, r.gradeOf("db_dev"));
    assertEquals(1, calls[0]);
  }

  @Test
  void deveyePasswordMissingOrBadIsWarn(@TempDir Path dir) throws IOException {
    Path ws = workspaceWithSettings(dir);
    String base = fullConfig(dir, ws);
    HealthReport none = run(write(dir, base.replaceAll("DEVEYE_PASSWORD=.*\n", "")), OK_PING);
    assertEquals(HealthGrade.WARN, none.gradeOf("deveye_password"));
    HealthReport bad =
        run(write(dir, base.replaceAll("DEVEYE_PASSWORD=.*\n", "DEVEYE_PASSWORD=ENC(!!!)\n")), OK_PING);
    assertEquals(HealthGrade.WARN, bad.gradeOf("deveye_password"));
  }
}
