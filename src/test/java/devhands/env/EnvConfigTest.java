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

  @Test
  void loadsProjectNamesAndVcsSubdir() throws Exception {
    Path env = dir.resolve(".env");
    Files.write(
        env,
        ("SRC_ROOT_TWP=/ws/twp/src\n" + "SRC_ROOT_TWPADM=/ws/twp_admin/src\n" + "ECLIPSE_WORKSPACE=/ws\n"
                + "PROJECT_TWPADM=twp_admin\n" + "VCS_SUBDIR=src\n" + "VCS_SUBDIR_OTHER=\n")
            .getBytes("UTF-8"));
    EnvConfig c = EnvConfig.load(env);
    assertEquals("twp_admin", c.getProjectNames().get("twpadm"));
    assertEquals(null, c.getProjectNames().get("twp"));
    assertEquals("src", c.vcsSubdir("twp"));
    assertEquals("", c.vcsSubdir("other"));
  }

  @Test
  void vcsSubdirNullWhenNotSet() throws Exception {
    Path env = dir.resolve(".env");
    Files.write(env, ("SRC_ROOT=/r\n" + "ECLIPSE_WORKSPACE=/ws\n").getBytes("UTF-8"));
    assertEquals(null, EnvConfig.load(env).vcsSubdir("twp"));
  }
}
