package devhands.env;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import devhands.config.AppProperties;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class EnvAdapterTest {

  @Test
  void mapsPropsToEnvConfig(@TempDir Path tmp) throws Exception {
    Path f = tmp.resolve("devhands.properties");
    Files.write(
        f,
        ("ECLIPSE_WORKSPACE=/ws\nSRC_ROOT=/src\nSRC_ROOT_TWP=/twp\nPROJECT_TWP=GepsTwp\n"
                + "VCS_SUBDIR=src\nVCS_SUBDIR_TWPADM=\n")
            .getBytes("UTF-8"));
    EnvConfig e = EnvAdapter.fromProps(AppProperties.load(f), "pw");
    assertEquals(Paths.get("/ws"), e.getEclipseWorkspace());
    assertEquals(Paths.get("/src"), e.getSrcRoot());
    assertEquals("pw", e.getPassword());
    assertEquals(Paths.get("/twp"), e.projectDir("twp"));
    assertEquals(Paths.get("/src/src/other"), e.projectDir("other"));
    assertEquals("GepsTwp", e.getProjectNames().get("twp"));
    assertEquals("src", e.vcsSubdir("twp"));
    assertEquals("", e.vcsSubdir("twpadm"));
  }

  @Test
  void noSrcRootIsNull(@TempDir Path tmp) throws Exception {
    Path f = tmp.resolve("p.properties");
    Files.write(f, "ECLIPSE_WORKSPACE=/ws\nSRC_ROOT_TWP=/twp\n".getBytes("UTF-8"));
    EnvConfig e = EnvAdapter.fromProps(AppProperties.load(f), "");
    assertNull(e.getSrcRoot());
    assertNull(e.vcsSubdir("twp"));
  }
}
