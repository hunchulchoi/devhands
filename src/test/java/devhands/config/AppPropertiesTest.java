package devhands.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import devhands.db.DbTarget;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AppPropertiesTest {
  private final SecretCrypto crypto = new SecretCrypto(new TestCryptoBackend());

  private Path write(Path dir, String content) throws IOException {
    Path f = dir.resolve("devhands.properties");
    Files.write(f, content.getBytes(StandardCharsets.UTF_8));
    return f;
  }

  @Test
  void loadsValuesAndDecryptsEnc(@TempDir Path dir) throws IOException {
    String enc = crypto.encrypt("pw한글");
    Path f =
        write(
            dir,
            "ECLIPSE_WORKSPACE=/ws\n"
                + "SRC_ROOT=/root\n"
                + "SRC_ROOT_TWP=/twp\n"
                + "DEVEYE_PASSWORD="
                + enc
                + "\n"
                + "DB_DEV_URL=jdbc:oracle:thin:@//h:1521/S\n"
                + "DB_DEV_USER=dev\n"
                + "DB_DEV_PASSWORD=plainpw\n"
                + "DB_PROD_PASSWORD="
                + enc
                + "\n"
                + "ALZIP_PATH=/alzip\n");
    AppProperties p = AppProperties.load(f);
    assertEquals(Paths.get("/ws"), p.getEclipseWorkspace());
    assertEquals(Paths.get("/root"), p.getSrcRoot());
    assertEquals(Paths.get("/twp"), p.projectDir("twp"));
    assertEquals(Paths.get("/root").resolve("src").resolve("twpadm"), p.projectDir("TWPADM"));
    assertEquals("pw한글", p.getDeveyePasswordPlain(crypto));
    assertEquals("jdbc:oracle:thin:@//h:1521/S", p.getDbUrl(DbTarget.DEV));
    assertEquals("dev", p.getDbUser(DbTarget.DEV));
    assertEquals("plainpw", p.getDbPasswordPlain(DbTarget.DEV, crypto));
    assertEquals("pw한글", p.getDbPasswordPlain(DbTarget.PROD, crypto));
    assertNull(p.getDbUrl(DbTarget.PROD));
    assertEquals(Paths.get("/alzip"), p.getAlzipPath());
  }

  @Test
  void optionalMissingAreNull(@TempDir Path dir) throws IOException {
    AppProperties p = AppProperties.load(write(dir, "ECLIPSE_WORKSPACE=/ws\n"));
    assertNull(p.getSrcRoot());
    assertNull(p.getAlzipPath());
    assertNull(p.getDeveyePasswordPlain(crypto));
    assertThrows(IllegalArgumentException.class, () -> p.projectDir("twp"));
  }

  @Test
  void missingFileThrows(@TempDir Path dir) {
    assertThrows(IOException.class, () -> AppProperties.load(dir.resolve("nope.properties")));
  }

  @Test
  void setEncryptedPasswordStoreReload(@TempDir Path dir) throws IOException {
    Path f = write(dir, "ECLIPSE_WORKSPACE=C:\\\\ws\n");
    AppProperties p = AppProperties.load(f);
    p.setEncryptedPassword("DB_DEV_PASSWORD", "s3cret", crypto);
    p.store(f);
    String text = new String(Files.readAllBytes(f), StandardCharsets.UTF_8);
    assertTrue(text.contains("DB_DEV_PASSWORD=ENC("));
    AppProperties r = AppProperties.load(f);
    assertEquals("s3cret", r.getDbPasswordPlain(DbTarget.DEV, crypto));
    assertEquals(Paths.get("C:\\ws"), r.getEclipseWorkspace());
  }

  @Test
  void exampleFileLoads() throws IOException {
    AppProperties p = AppProperties.load(Paths.get("devhands.properties.example"));
    assertTrue(p.getDbUrl(DbTarget.DEV).startsWith("jdbc:oracle:thin:@"));
    assertTrue(p.getDbUrl(DbTarget.PROD).startsWith("jdbc:oracle:thin:@"));
  }
}
