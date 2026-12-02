package devhands.cli;

import devhands.config.AesCryptoBackend;
import devhands.config.CryptoFactories;
import devhands.config.AppProperties;
import devhands.config.CryptoBackend;
import devhands.config.SecretCrypto;
import devhands.env.EnvAdapter;
import devhands.env.EnvConfig;
import devhands.model.ApplyMode;
import devhands.report.ApplyReport;
import devhands.report.ApplyReport.Action;
import devhands.report.ApplyReport.Status;
import devhands.scm.ApplyRequest;
import devhands.scm.ApplyService;
import devhands.scm.ConfirmPrompt;
import devhands.scm.StdinConfirmPrompt;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

@Command(
    name = "apply",
    mixinStandardHelpOptions = true,
    description = "Checkout, overlay and checkin a patch directory via DevEye.")
public class ApplyCommand implements Callable<Integer> {

  public static final int EXIT_OK = 0;
  public static final int EXIT_FAIL = 1;
  public static final int EXIT_USAGE = 2;
  static final String DEFAULT_PROPERTIES = "devhands.properties";
  static final String DEFAULT_ENV = ".env";

  /** Seam so tests can run without a DevEye server. */
  public interface Applier {
    ApplyReport apply(ApplyRequest request) throws IOException;
  }

  @Option(
      names = "--patch",
      description = "Patch directory (contains 1_src/src/ and *-FILES.txt). Asked interactively if omitted.")
  Path patch;

  @Option(
      names = "--env",
      description =
          "Config file: devhands.properties or .env (default: ./devhands.properties, else ./.env)")
  Path envFile;

  @Option(names = "--workspace", description = "Eclipse workspace (overrides ECLIPSE_WORKSPACE)")
  Path workspace;

  @Option(names = "--files", description = "FILES.txt (default: single {patch}/*-FILES.txt)")
  Path files;

  @Option(names = "--password", description = "DevEye password (default: DEVEYE_PASSWORD in env)")
  String password;

  @Option(names = "--srid-map", description = "Per-project SRID, e.g. twp=282,twpadm=283")
  String sridMap;

  @Option(names = "--project-map", description = "Project key -> Eclipse project, e.g. twp=Name1")
  String projectMap;

  @Option(names = "--mode", defaultValue = "all", description = "all | checkout | checkin")
  String mode;

  @Option(names = "--skip-copy", description = "Skip overlay copy into SRC_ROOT")
  boolean skipCopy;

  @Option(names = "--dry-run", description = "Do not modify anything")
  boolean dryRun;

  @Option(names = {"--yes", "-y"}, description = "Auto-confirm prompts")
  boolean yes;

  private Applier applier =
      new Applier() {
        @Override
        public ApplyReport apply(ApplyRequest request) throws IOException {
          return new ApplyService(err).apply(request);
        }
      };
  /** Where default config files are looked up (cwd). Tests override. */
  private Path baseDir = Paths.get("");
  private PrintStream out = System.out;
  private PrintStream err = System.err;
  private ConfirmPrompt prompt;

  ApplyCommand setBaseDir(Path baseDir) {
    this.baseDir = baseDir;
    return this;
  }

  public ApplyCommand setApplier(Applier applier) {
    this.applier = applier;
    return this;
  }

  public ApplyCommand setStreams(PrintStream out, PrintStream err) {
    this.out = out;
    this.err = err;
    return this;
  }

  public ApplyCommand setConfirmPrompt(ConfirmPrompt prompt) {
    this.prompt = prompt;
    return this;
  }

  private ConfirmPrompt prompt() {
    if (prompt != null) {
      return prompt;
    }
    return new StdinConfirmPrompt(System.in, out);
  }

  @Override
  public Integer call() {
    ApplyRequest req;
    try {
      req = buildRequest();
    } catch (IllegalArgumentException | IOException e) {
      err.println("ERROR: " + e.getMessage());
      return EXIT_USAGE;
    }

    ApplyReport report;
    try {
      report = applier.apply(req);
    } catch (IllegalArgumentException e) {
      err.println("ERROR: " + e.getMessage());
      return EXIT_USAGE;
    } catch (IOException e) {
      err.println("ERROR: " + e.getMessage());
      return EXIT_FAIL;
    }
    return print(report);
  }

  ApplyRequest buildRequest() throws IOException {
    Path patchDir = resolvePatchDir();
    Path envPath = resolveConfigFile();
    boolean haveCliPassword = password != null && !password.isEmpty();
    EnvConfig loaded = loadConfig(envPath, haveCliPassword);
    EnvConfig env = workspace == null ? loaded : loaded.withWorkspace(workspace);

    ApplyMode applyMode = ApplyMode.fromCli(mode);
    Path filesPath = resolveFiles(patchDir);

    String pw = password != null && !password.isEmpty() ? password : env.getPassword();
    if (pw == null || pw.isEmpty()) {
      throw new IllegalArgumentException(
          "DevEye password required: use --password or set DEVEYE_PASSWORD in " + envPath);
    }

    return new ApplyRequest()
        .setPatchDir(patchDir)
        .setEnv(env)
        .setFilesPath(filesPath)
        .setMode(applyMode)
        .setDryRun(dryRun)
        .setSkipCopy(skipCopy)
        .setPassword(pw)
        .setSridMap(parseMap("--srid-map", sridMap))
        .setProjectMap(parseMap("--project-map", projectMap))
        .setAutoConfirm(yes)
        .setConfirmPrompt(prompt());
  }

  /** --env, else ./devhands.properties, else ./.env. */
  private Path resolveConfigFile() {
    if (envFile != null) {
      if (!Files.isRegularFile(envFile)) {
        throw new IllegalArgumentException("Env file not found: " + envFile);
      }
      return envFile;
    }
    Path props = baseDir.resolve(DEFAULT_PROPERTIES);
    if (Files.isRegularFile(props)) {
      return props;
    }
    Path env = baseDir.resolve(DEFAULT_ENV);
    if (Files.isRegularFile(env)) {
      return env;
    }
    throw new IllegalArgumentException(
        "Config not found: ./" + DEFAULT_PROPERTIES + " or ./" + DEFAULT_ENV + " (or use --env)");
  }

  private static EnvConfig loadConfig(Path file, boolean haveCliPassword) throws IOException {
    String name = file.getFileName() == null ? "" : file.getFileName().toString();
    if (!name.endsWith(".properties")) {
      return EnvConfig.load(file);
    }
    AppProperties props = AppProperties.load(file);
    if (props.getEclipseWorkspace() == null
        || (props.getSrcRoot() == null && props.getSrcRootOverrides().isEmpty())) {
      throw new IllegalArgumentException(
          "Missing required keys in " + file
              + ": SRC_ROOT (or SRC_ROOT_<PROJECT>) and ECLIPSE_WORKSPACE");
    }
    String pw = "";
    if (!haveCliPassword) {
      try {
        String plain = props.getDeveyePasswordPlain(cryptoFromEnv());
        pw = plain == null ? "" : plain;
      } catch (RuntimeException e) {
        throw new IllegalArgumentException(
            "Cannot decrypt DEVEYE_PASSWORD in " + file + " (" + e.getMessage()
                + "): set " + AesCryptoBackend.ENV_KEY + " (non-Windows) or use --password");
      }
    }
    return EnvAdapter.fromProps(props, pw);
  }

  private static SecretCrypto cryptoFromEnv() {
    try {
      return new SecretCrypto(CryptoFactories.bestAvailable());
    } catch (final RuntimeException e) {
      return new SecretCrypto(
          new CryptoBackend() {
            @Override
            public byte[] protect(byte[] plain) {
              throw e;
            }

            @Override
            public byte[] unprotect(byte[] data) {
              throw e;
            }
          });
    }
  }

  private Path resolvePatchDir() {
    if (patch != null) {
      if (!Files.isDirectory(patch)) {
        throw new IllegalArgumentException("Patch directory not found: " + patch);
      }
      return patch;
    }
    if (yes) {
      throw new IllegalArgumentException("--patch required when using --yes/-y");
    }
    String entered = prompt().ask("Patch directory: ");
    if (entered == null || entered.trim().isEmpty()) {
      throw new IllegalArgumentException("Patch directory is required");
    }
    Path dir = Paths.get(entered.trim());
    if (!Files.isDirectory(dir)) {
      throw new IllegalArgumentException("Patch directory not found: " + dir);
    }
    return dir;
  }

  private Path resolveFiles(Path patchDir) throws IOException {
    if (files != null) {
      if (!Files.isRegularFile(files)) {
        throw new IllegalArgumentException("FILES not found: " + files);
      }
      return files;
    }
    List<Path> found = new ArrayList<Path>();
    DirectoryStream<Path> ds = Files.newDirectoryStream(patchDir, "*-FILES.txt");
    try {
      for (Path p : ds) {
        if (Files.isRegularFile(p)) {
          found.add(p);
        }
      }
    } finally {
      ds.close();
    }
    Collections.sort(found);
    if (found.size() != 1) {
      throw new IllegalArgumentException(
          "Expected exactly one *-FILES.txt in "
              + patchDir
              + " (found "
              + found.size()
              + "); use --files");
    }
    return found.get(0);
  }

  static Map<String, String> parseMap(String option, String raw) {
    Map<String, String> map = new LinkedHashMap<String, String>();
    if (raw == null || raw.trim().isEmpty()) {
      return map;
    }
    for (String pair : raw.split(",")) {
      String p = pair.trim();
      if (p.isEmpty()) {
        continue;
      }
      int eq = p.indexOf('=');
      if (eq <= 0 || eq == p.length() - 1) {
        throw new IllegalArgumentException(option + ": expected key=value, got '" + p + "'");
      }
      map.put(p.substring(0, eq).trim(), p.substring(eq + 1).trim());
    }
    return map;
  }

  private int print(ApplyReport report) {
    for (String m : report.getMessages()) {
      err.println(m);
    }
    for (ApplyReport.Row row : report.getRows()) {
      out.println(row.getProjectKey() + " " + row);
    }
    for (Map.Entry<String, String> e : report.getResolvedSrids().entrySet()) {
      out.println("SRID " + e.getKey() + "=" + e.getValue());
    }
    int fail = 0;
    for (ApplyReport.Row row : report.getRows()) {
      if (row.getStatus() == Status.FAIL) {
        fail++;
      }
    }
    out.println(
        "Summary: LOCK ok="
            + report.count(Action.LOCK, Status.OK)
            + " COMMIT ok="
            + report.count(Action.COMMIT, Status.OK)
            + " ADDFILE ok="
            + report.count(Action.ADDFILE, Status.OK)
            + " dry-run="
            + dryRunCount(report)
            + " fail="
            + fail);
    boolean aborted = false;
    for (String m : report.getMessages()) {
      if (m != null && m.startsWith("ERROR")) {
        aborted = true;
      }
    }
    return report.hasFailures() || aborted ? EXIT_FAIL : EXIT_OK;
  }

  private static int dryRunCount(ApplyReport report) {
    int n = 0;
    for (ApplyReport.Row row : report.getRows()) {
      if (row.getStatus() == Status.DRY_RUN) {
        n++;
      }
    }
    return n;
  }
}
