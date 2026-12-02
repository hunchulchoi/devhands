package devhands.env;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class EnvConfigTest {
  @TempDir Path dir;

  @Test
  void loadsRequiredKeys() throws Exception {
    Path env = dir.resolve(".env");
    Files.write(
        env,
        ("SRC_ROOT=/data/srcroot\n"
                + "ECLIPSE_WORKSPACE=/data/ws\n"
                + "DEVEYE_PASSWORD=secret\n"
                + "SRID=282\n")
            .getBytes("UTF-8"));
    EnvConfig c = EnvConfig.load(env);
    assertEquals(Paths.get("/data/srcroot"), c.getSrcRoot());
    assertEquals(Paths.get("/data/ws"), c.getEclipseWorkspace());
    assertEquals("secret", c.getPassword());
    assertEquals("282", c.getSrid());
  }

  @Test
  void missingSrcRootFails() throws Exception {
    Path env = dir.resolve(".env");
    Files.write(
        env, ("ECLIPSE_WORKSPACE=/ws\n" + "DEVEYE_PASSWORD=x\n").getBytes("UTF-8"));
    assertThrows(IllegalArgumentException.class, () -> EnvConfig.load(env));
  }

  @Test
  void loadsPerProjectRootsWithoutCommonRoot() throws Exception {
    Path env = dir.resolve(".env");
    Files.write(
        env,
        ("SRC_ROOT_TWP=/ws/twp\n" + "SRC_ROOT_TWPADM=/ws/twpadm\n" + "ECLIPSE_WORKSPACE=/ws\n")
            .getBytes("UTF-8"));
    EnvConfig c = EnvConfig.load(env);
    assertEquals(Paths.get("/ws/twp"), c.projectDir("twp"));
    assertEquals(Paths.get("/ws/twpadm"), c.projectDir("twpadm"));
    assertThrows(IllegalArgumentException.class, () -> c.projectDir("other"));
  }

  @Test
  void perProjectRootOverridesCommonRoot() throws Exception {
    Path env = dir.resolve(".env");
    Files.write(
        env,
        ("SRC_ROOT=/data/srcroot\n" + "SRC_ROOT_TWPADM=/ws/twpadm\n" + "ECLIPSE_WORKSPACE=/ws\n")
            .getBytes("UTF-8"));
    EnvConfig c = EnvConfig.load(env);
    assertEquals(Paths.get("/data/srcroot/src/twp"), c.projectDir("twp"));
    assertEquals(Paths.get("/ws/twpadm"), c.projectDir("twpadm"));
  }
}
