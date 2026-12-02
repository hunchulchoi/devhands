package devhands.cli;

import devhands.env.EnvConfig;
import devhands.testrun.TestKitRunner;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Callable;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

/**
 * Runs twp / twpadm tests from a test kit against the overlaid project sources, offline.
 *
 * <p>.env: MAVEN_HOME, MAVEN_REPO (offline repository), TEST_KIT (dir with twp/, twpadm/ each
 * holding pom.xml, test/, local/), TEST_WORK_DIR (default ./work), SRC_ROOT_<KEY> or SRC_ROOT,
 * ORACLE_JDBC_URL / ORACLE_OWNER_USER / ORACLE_OWNER_PASSWORD for integration tests.
 */
@Command(
    name = "test",
    mixinStandardHelpOptions = true,
    description = "Run app tests (test kit + project src/main) offline with Maven.")
public class TestCommand implements Callable<Integer> {

  @Option(names = "--env", description = "Env file (default: ./.env)")
  Path envFile;

  @Option(names = "--kit", description = "Test kit dir (default: TEST_KIT in env)")
  Path kit;

  @Option(names = "--patch", description = "Patch dir; test kit = {patch}/5_testkit")
  Path patch;

  @Option(names = "--project", description = "Comma separated keys, e.g. twpadm (default: all apps in kit)")
  String projects;

  @Option(names = "--it", description = "Also run DB integration tests (*IT)")
  boolean it;

  @Option(names = "--test", description = "Surefire -Dtest pattern (overrides --it)")
  String testPattern;

  private TestKitRunner.ProcessRunner runner = TestKitRunner.processRunner();
  private PrintStream out = System.out;

  void setRunner(TestKitRunner.ProcessRunner runner) {
    this.runner = runner;
  }

  void setOut(PrintStream out) {
    this.out = out;
  }

  @Override
  public Integer call() throws Exception {
    EnvConfig env;
    try {
      env = EnvConfig.load(envFile != null ? envFile : Paths.get(".env"));
    } catch (Exception ex) {
      out.println("ERROR env: " + ex.getMessage());
      return ApplyCommand.EXIT_USAGE;
    }
    Map<String, String> v = env.getValues();
    Path kitDir = kit != null ? kit : patch != null ? patch.resolve("5_testkit") : path(v.get("TEST_KIT"));
    Path maven = path(v.get("MAVEN_HOME"));
    Path repo = path(v.get("MAVEN_REPO"));
    if (kitDir == null || maven == null || repo == null) {
      out.println("ERROR need TEST_KIT (or --kit), MAVEN_HOME, MAVEN_REPO in .env");
      return ApplyCommand.EXIT_USAGE;
    }
    Path work = v.containsKey("TEST_WORK_DIR") && !v.get("TEST_WORK_DIR").isEmpty()
        ? Paths.get(v.get("TEST_WORK_DIR")) : Paths.get("work");
    List<String> keys = new ArrayList<String>();
    if (projects != null && !projects.trim().isEmpty()) {
      for (String k : projects.split(",")) {
        keys.add(k.trim().toLowerCase(Locale.ROOT));
      }
    } else {
      for (String k : Arrays.asList("twp", "twpadm")) {
        if (Files.isRegularFile(kitDir.resolve(k).resolve("pom.xml"))) {
          keys.add(k);
        }
      }
    }
    if (keys.isEmpty()) {
      out.println("ERROR no app (twp/pom.xml, twpadm/pom.xml) in kit " + kitDir);
      return ApplyCommand.EXIT_USAGE;
    }
    boolean windows = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows");
    TestKitRunner tr = new TestKitRunner(kitDir, work, maven, repo, v, windows);
    TestKitRunner.Scope scope = it ? TestKitRunner.Scope.ALL : TestKitRunner.Scope.UNIT;
    boolean allOk = true;
    for (String k : keys) {
      try {
        allOk &= tr.run(k, env.projectDir(k), scope, testPattern, runner, out).isOk();
      } catch (IllegalArgumentException ex) {
        out.println("[" + k + "] ERROR " + ex.getMessage());
        allOk = false;
      }
    }
    out.println("Summary: " + (allOk ? "all passed" : "FAILED"));
    return allOk ? ApplyCommand.EXIT_OK : ApplyCommand.EXIT_FAIL;
  }

  private static Path path(String s) {
    return s == null || s.trim().isEmpty() ? null : Paths.get(s.trim());
  }
}
