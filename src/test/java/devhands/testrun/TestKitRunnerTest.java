package devhands.testrun;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class TestKitRunnerTest {

  @TempDir Path tmp;

  private static void write(Path p, String s) throws Exception {
    Files.createDirectories(p.getParent());
    Files.write(p, s.getBytes(StandardCharsets.UTF_8));
  }

  private TestKitRunner runner(boolean windows) {
    Map<String, String> env = new HashMap<String, String>();
    env.put("ORACLE_JDBC_URL", "jdbc:oracle:thin:@db:1521/T");
    env.put("ORACLE_OWNER_USER", "TWPOWN");
    env.put("ORACLE_OWNER_PASSWORD", "pw");
    env.put("SRC_ROOT_TWP", "/ignored");
    return new TestKitRunner(tmp.resolve("kit"), tmp.resolve("work"), tmp.resolve("maven"), tmp.resolve("repo"), env, windows);
  }

  /** 작업 폴더 = 프로젝트 src/main + 키트의 pom·test·local. 프로젝트의 test 는 쓰지 않고, 예전 작업 폴더는 지운다. */
  @Test
  void prepareCopiesMainFromProjectAndKitFiles() throws Exception {
    Path proj = tmp.resolve("ws/twp/src");
    write(proj.resolve("main/java/A.java"), "class A {}");
    write(proj.resolve("test/java/Old.java"), "old");
    write(tmp.resolve("kit/twp/pom.xml"), "<project/>");
    write(tmp.resolve("kit/twp/test/java/ATest.java"), "class ATest {}");
    write(tmp.resolve("kit/twp/local/resources/db.properties"), "x");
    write(tmp.resolve("work/twp/stale.txt"), "stale");

    Path work = runner(false).prepare("twp", proj);

    assertEquals(tmp.resolve("work/twp"), work);
    assertTrue(Files.exists(work.resolve("main/java/A.java")));
    assertTrue(Files.exists(work.resolve("pom.xml")));
    assertTrue(Files.exists(work.resolve("test/java/ATest.java")));
    assertTrue(Files.exists(work.resolve("local/resources/db.properties")));
    assertFalse(Files.exists(work.resolve("test/java/Old.java")));
    assertFalse(Files.exists(work.resolve("stale.txt")));
  }

  @Test
  void prepareFailsWithoutKitPomOrProjectMain() throws Exception {
    Path proj = tmp.resolve("ws/twp/src");
    write(proj.resolve("main/java/A.java"), "class A {}");
    assertEquals(
        "kit has no twp/pom.xml: " + tmp.resolve("kit/twp/pom.xml"),
        assertThrows(IllegalArgumentException.class, () -> runner(false).prepare("twp", proj)).getMessage());
    write(tmp.resolve("kit/twp/pom.xml"), "<project/>");
    assertEquals(
        "project has no main/: " + tmp.resolve("ws/nope/main"),
        assertThrows(IllegalArgumentException.class, () -> runner(false).prepare("twp", tmp.resolve("ws/nope"))).getMessage());
  }

  /** 오프라인·local 프로필·로컬 저장소, 단위만(기본) 또는 통합 포함, 직접 지정. Windows 는 mvn.cmd. */
  @Test
  void commandLine() {
    List<String> unit = runner(false).command(TestKitRunner.Scope.UNIT, null);
    assertEquals(
        Arrays.asList(
            tmp.resolve("maven/bin/mvn").toString(), "-o", "-B", "-Plocal",
            "-Dmaven.repo.local=" + tmp.resolve("repo"), "clean", "test",
            "-Dtest=*Test,!Local*Test", "-DfailIfNoTests=false", "-Dsurefire.failIfNoSpecifiedTests=false"),
        unit);
    assertEquals("-Dtest=*Test,*IT,!Local*Test", runner(false).command(TestKitRunner.Scope.ALL, null).get(7));
    assertEquals("-Dtest=SkiCamp*", runner(false).command(TestKitRunner.Scope.UNIT, "SkiCamp*").get(7));
    assertEquals(tmp.resolve("maven/bin/mvn.cmd").toString(), runner(true).command(TestKitRunner.Scope.UNIT, null).get(0));
  }

  /** DB 접속·APP_KEY 등 .env 값을 mvn 환경으로 넘긴다 (local/resources 치환용). */
  @Test
  void processEnvCarriesDbSettings() {
    Map<String, String> env = runner(false).processEnv(new HashMap<String, String>());
    assertEquals("jdbc:oracle:thin:@db:1521/T", env.get("ORACLE_JDBC_URL"));
    assertEquals("TWPOWN", env.get("ORACLE_OWNER_USER"));
    assertEquals("pw", env.get("ORACLE_OWNER_PASSWORD"));
    assertFalse(env.containsKey("SRC_ROOT_TWP"));
  }

  /** mvn 출력에서 마지막 'Tests run' 합계와 BUILD 결과, 실패한 테스트 줄을 뽑는다. */
  @Test
  void summarizeOutput() {
    List<String> lines = new ArrayList<String>(Arrays.asList(
        "[INFO] Tests run: 5, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 1 s - in a.BTest",
        "[INFO] Tests run: 293, Failures: 0, Errors: 0, Skipped: 0",
        "[INFO] BUILD SUCCESS"));
    TestKitRunner.Summary ok = TestKitRunner.summarize(0, lines);
    assertTrue(ok.isOk());
    assertEquals("Tests run: 293, Failures: 0, Errors: 0, Skipped: 0 / BUILD SUCCESS", ok.toString());
    lines.set(2, "[INFO] BUILD FAILURE");
    lines.add("[ERROR]   ATest.x:12 expected:<1> but was:<2>");
    TestKitRunner.Summary bad = TestKitRunner.summarize(1, lines);
    assertFalse(bad.isOk());
    assertEquals(Arrays.asList("ATest.x:12 expected:<1> but was:<2>"), bad.getFailures());
  }
}
