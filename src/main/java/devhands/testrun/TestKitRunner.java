package devhands.testrun;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Runs an app's unit / integration tests outside the Eclipse project.
 *
 * <p>Work dir {@code <work>/<key>} = project {@code src/main} (after overlay) + test kit {@code
 * <kit>/<key>/{pom.xml,test,local}}, then {@code mvn -o -Plocal test} with an offline repository.
 * DB settings for local/resources (ORACLE_JDBC_URL ...) come from .env.
 */
public final class TestKitRunner {

  /** Which tests to run. */
  public enum Scope {
    /** unit tests only (*Test) */
    UNIT,
    /** unit + DB integration tests (*IT) */
    ALL
  }

  /** .env keys passed to mvn (local/resources filtering, surefire argLine). */
  static final List<String> PASS_ENV =
      Collections.unmodifiableList(
          Arrays.asList(
              "ORACLE_JDBC_URL", "ORACLE_OWNER_USER", "ORACLE_OWNER_PASSWORD", "APP_KEY",
              "LOCAL_STORAGE_PATH", "JAVA_HOME"));

  /** Runs a process. Seam for tests. */
  public interface ProcessRunner {
    int run(List<String> cmd, Map<String, String> env, Path dir, List<String> outLines, PrintStream echo)
        throws IOException, InterruptedException;
  }

  private final Path kitDir;
  private final Path workDir;
  private final Path mavenHome;
  private final Path repo;
  private final Map<String, String> envValues;
  private final boolean windows;

  public TestKitRunner(
      Path kitDir, Path workDir, Path mavenHome, Path repo, Map<String, String> envValues, boolean windows) {
    this.kitDir = kitDir;
    this.workDir = workDir;
    this.mavenHome = mavenHome;
    this.repo = repo;
    this.envValues = envValues == null ? Collections.<String, String>emptyMap() : envValues;
    this.windows = windows;
  }

  /**
   * Builds {@code <work>/<key>} fresh.
   *
   * @param key project key (twp, twpadm)
   * @param projectDir project source dir that holds main/ (SRC_ROOT_<KEY>)
   * @return work dir
   */
  public Path prepare(String key, Path projectDir) throws IOException {
    Path kit = kitDir.resolve(key);
    if (!Files.isRegularFile(kit.resolve("pom.xml"))) {
      throw new IllegalArgumentException("kit has no " + key + "/pom.xml: " + kit.resolve("pom.xml"));
    }
    if (!Files.isDirectory(projectDir.resolve("main"))) {
      throw new IllegalArgumentException("project has no main/: " + projectDir.resolve("main"));
    }
    Path work = workDir.resolve(key);
    deleteTree(work);
    Files.createDirectories(work);
    copyTree(projectDir.resolve("main"), work.resolve("main"));
    Files.copy(kit.resolve("pom.xml"), work.resolve("pom.xml"));
    for (String d : new String[] {"test", "local"}) {
      if (Files.isDirectory(kit.resolve(d))) {
        copyTree(kit.resolve(d), work.resolve(d));
      }
    }
    return work;
  }

  /** mvn command line. */
  public List<String> command(Scope scope, String testPattern) {
    String pattern =
        testPattern != null && !testPattern.trim().isEmpty()
            ? testPattern.trim()
            : scope == Scope.ALL ? "*Test,*IT,!Local*Test" : "*Test,!Local*Test";
    return Arrays.asList(
        mavenHome.resolve("bin").resolve(windows ? "mvn.cmd" : "mvn").toString(),
        "-o",
        "-B",
        "-Plocal",
        "-Dmaven.repo.local=" + repo,
        "clean",
        "test",
        "-Dtest=" + pattern,
        "-DfailIfNoTests=false",
        "-Dsurefire.failIfNoSpecifiedTests=false");
  }

  /** Process env: base env + DB/APP_KEY values from .env. */
  public Map<String, String> processEnv(Map<String, String> base) {
    Map<String, String> env = new HashMap<String, String>(base);
    for (String k : PASS_ENV) {
      String v = envValues.get(k);
      if (v != null && !v.isEmpty()) {
        env.put(k, v);
      }
    }
    return env;
  }

  /** Prepares and runs one app. Full mvn output goes to {@code <work>/<key>-mvn.log}. */
  public Summary run(String key, Path projectDir, Scope scope, String testPattern, ProcessRunner runner, PrintStream out)
      throws IOException, InterruptedException {
    Path work = prepare(key, projectDir);
    List<String> cmd = command(scope, testPattern);
    out.println("[" + key + "] " + work + " : " + String.join(" ", cmd));
    List<String> lines = new ArrayList<String>();
    int code = runner.run(cmd, processEnv(System.getenv()), work, lines, out);
    Path log = workDir.resolve(key + "-mvn.log");
    Files.write(log, lines, StandardCharsets.UTF_8);
    Summary s = summarize(code, lines);
    out.println("[" + key + "] " + (s.isOk() ? "OK " : "FAIL ") + s + "  (log: " + log + ")");
    for (String f : s.getFailures()) {
      out.println("[" + key + "]   " + f);
    }
    return s;
  }

  /** Default runner: ProcessBuilder, stdout+stderr merged, test lines echoed. */
  public static ProcessRunner processRunner() {
    return new ProcessRunner() {
      @Override
      public int run(List<String> cmd, Map<String, String> env, Path dir, List<String> outLines, PrintStream echo)
          throws IOException, InterruptedException {
        ProcessBuilder pb = new ProcessBuilder(cmd).directory(dir.toFile()).redirectErrorStream(true);
        pb.environment().clear();
        pb.environment().putAll(env);
        Process p = pb.start();
        try (BufferedReader r =
            new BufferedReader(new InputStreamReader(p.getInputStream(), Charset.defaultCharset()))) {
          String line;
          while ((line = r.readLine()) != null) {
            outLines.add(line);
            if (line.contains("Tests run:") || line.contains("BUILD ") || line.startsWith("[ERROR]")) {
              echo.println("  " + line);
            }
          }
        }
        return p.waitFor();
      }
    };
  }

  /** Result of one mvn run. */
  public static final class Summary {
    private final boolean ok;
    private final String tests;
    private final String build;
    private final List<String> failures;

    Summary(boolean ok, String tests, String build, List<String> failures) {
      this.ok = ok;
      this.tests = tests;
      this.build = build;
      this.failures = Collections.unmodifiableList(failures);
    }

    public boolean isOk() {
      return ok;
    }

    public List<String> getFailures() {
      return failures;
    }

    @Override
    public String toString() {
      return (tests == null ? "no test summary" : tests) + " / " + (build == null ? "no build result" : build);
    }
  }

  /** Last overall "Tests run" line (without " - in" class suffix), BUILD line, failed test lines. */
  public static Summary summarize(int exitCode, List<String> lines) {
    String tests = null;
    String build = null;
    List<String> failures = new ArrayList<String>();
    for (String raw : lines) {
      String l = raw.replaceFirst("^\\[(INFO|ERROR|WARNING)\\]\\s*", "");
      if (l.startsWith("Tests run:") && !l.contains(" - in ") && !l.contains("<<<")) {
        tests = l;
      } else if (l.startsWith("BUILD ")) {
        build = l;
      } else if (raw.startsWith("[ERROR]   ") && !l.isEmpty()) {
        failures.add(l.trim());
      }
    }
    boolean ok = exitCode == 0 && "BUILD SUCCESS".equals(build);
    return new Summary(ok, tests, build, failures);
  }

  private static void copyTree(final Path src, final Path dst) throws IOException {
    Files.walkFileTree(
        src,
        new SimpleFileVisitor<Path>() {
          @Override
          public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) throws IOException {
            Files.createDirectories(dst.resolve(src.relativize(dir).toString()));
            return FileVisitResult.CONTINUE;
          }

          @Override
          public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
            Files.copy(file, dst.resolve(src.relativize(file).toString()), StandardCopyOption.REPLACE_EXISTING);
            return FileVisitResult.CONTINUE;
          }
        });
  }

  private static void deleteTree(Path p) throws IOException {
    if (!Files.exists(p)) {
      return;
    }
    Files.walkFileTree(
        p,
        new SimpleFileVisitor<Path>() {
          @Override
          public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
            Files.delete(file);
            return FileVisitResult.CONTINUE;
          }

          @Override
          public FileVisitResult postVisitDirectory(Path dir, IOException exc) throws IOException {
            Files.delete(dir);
            return FileVisitResult.CONTINUE;
          }
        });
  }

}
