package devhands.cli;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import devhands.testrun.TestKitRunner;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import picocli.CommandLine;

class TestCommandTest {

  @TempDir Path tmp;
  private Path env;
  private final List<List<String>> cmds = new ArrayList<List<String>>();
  private final List<Path> dirs = new ArrayList<Path>();
  private ByteArrayOutputStream out;

  private static void write(Path p, String s) throws Exception {
    Files.createDirectories(p.getParent());
    Files.write(p, s.getBytes(StandardCharsets.UTF_8));
  }

  @BeforeEach
  void setUp() throws Exception {
    for (String k : new String[] {"twp", "twpadm"}) {
      write(tmp.resolve("ws/" + k + "/src/main/java/A.java"), "class A {}");
      write(tmp.resolve("kit/" + k + "/pom.xml"), "<project/>");
    }
    env = tmp.resolve(".env");
    write(env,
        "ECLIPSE_WORKSPACE=" + tmp.resolve("ws") + "\n"
            + "SRC_ROOT_TWP=" + tmp.resolve("ws/twp/src") + "\n"
            + "SRC_ROOT_TWPADM=" + tmp.resolve("ws/twpadm/src") + "\n"
            + "MAVEN_HOME=" + tmp.resolve("maven") + "\n"
            + "MAVEN_REPO=" + tmp.resolve("repo") + "\n"
            + "TEST_KIT=" + tmp.resolve("kit") + "\n"
            + "TEST_WORK_DIR=" + tmp.resolve("work") + "\n"
            + "ORACLE_JDBC_URL=jdbc:x\n");
    out = new ByteArrayOutputStream();
  }

  private int run(int exit, String... args) {
    TestCommand c = new TestCommand();
    c.setRunner((cmd, envMap, dir, lines, echo) -> {
      cmds.add(cmd);
      dirs.add(dir);
      lines.add("[INFO] Tests run: 3, Failures: 0, Errors: 0, Skipped: 0");
      lines.add(exit == 0 ? "[INFO] BUILD SUCCESS" : "[INFO] BUILD FAILURE");
      return exit;
    });
    c.setOut(new PrintStream(out, true));
    return new CommandLine(c).execute(args);
  }

  /** 키트에 있는 앱(twp, twpadm)마다 작업 폴더에서 mvn 을 돌리고 모두 통과하면 0. */
  @Test
  void runsEachAppInKit() {
    assertEquals(0, run(0, "--env", env.toString()));
    assertEquals(2, cmds.size());
    assertEquals(tmp.resolve("work/twp"), dirs.get(0));
    assertEquals(tmp.resolve("work/twpadm"), dirs.get(1));
    assertTrue(out.toString().contains("[twpadm] OK"));
  }

  /** --project 로 하나만, --it 이면 통합 테스트 포함. 하나라도 실패하면 1. */
  @Test
  void projectFilterItAndFailure() {
    assertEquals(1, run(1, "--env", env.toString(), "--project", "twpadm", "--it"));
    assertEquals(1, cmds.size());
    assertEquals("-Dtest=*Test,*IT,!Local*Test", cmds.get(0).get(7));
  }

  /** MAVEN_HOME·MAVEN_REPO 가 없으면 사용법 오류(2). */
  @Test
  void missingMavenIsUsageError() throws Exception {
    write(env, "ECLIPSE_WORKSPACE=" + tmp.resolve("ws") + "\nSRC_ROOT_TWP=" + tmp.resolve("ws/twp/src") + "\n");
    assertEquals(2, run(0, "--env", env.toString(), "--kit", tmp.resolve("kit").toString()));
    assertEquals(0, cmds.size());
  }

  /** --patch 이면 키트는 {patch}/5_testkit. */
  @Test
  void patchKit() throws Exception {
    write(tmp.resolve("p/5_testkit/twp/pom.xml"), "<project/>");
    write(env,
        "ECLIPSE_WORKSPACE=" + tmp.resolve("ws") + "\nSRC_ROOT_TWP=" + tmp.resolve("ws/twp/src") + "\n"
            + "MAVEN_HOME=" + tmp.resolve("maven") + "\nMAVEN_REPO=" + tmp.resolve("repo") + "\n"
            + "TEST_WORK_DIR=" + tmp.resolve("work") + "\n");
    assertEquals(0, run(0, "--env", env.toString(), "--patch", tmp.resolve("p").toString()));
    assertEquals(1, cmds.size());
    assertEquals(tmp.resolve("work/twp"), dirs.get(0));
  }
}
