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
    assertThrows(
        IllegalArgumentException.class,
        new org.junit.jupiter.api.function.Executable() {
          @Override
          public void execute() throws Throwable {
            EnvConfig.load(env);
          }
        });
  }
}
