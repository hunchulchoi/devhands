package devhands.scm;

import devhands.config.DialogSettingsReader;
import devhands.map.PathMapper;
import devhands.model.ApplyMode;
import devhands.model.FileEntry;
import devhands.model.MappedFile;
import devhands.model.ProjectConfig;
import devhands.overlay.DbWarn;
import devhands.overlay.SrcOverlay;
import devhands.parse.FilesParser;
import devhands.report.ApplyReport;
import devhands.report.ApplyReport.Action;
import devhands.report.ApplyReport.Row;
import devhands.report.ApplyReport.Status;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Orchestrates: DbWarn -> parse -> per project (login, SRID resolve, LOCK / mark ADD) -> overlay ->
 * COMMIT / ADDFILE -> report. Overlay never runs before checkout.
 */
public final class ApplyService {

  private enum Plan {
    LOCKED,
    EXISTING,
    ADD,
    FAILED
  }

  private static final class Item {
    final MappedFile file;
    Plan plan;

    Item(MappedFile file) {
      this.file = file;
    }
  }

  private static final class ProjectRun {
    final String projectKey;
    final String srid;
    final DevEyeOps ops;
    final List<Item> items = new ArrayList<Item>();

    ProjectRun(String projectKey, String srid, DevEyeOps ops) {
      this.projectKey = projectKey;
      this.srid = srid;
      this.ops = ops;
    }
  }

  private static final class AbortException extends Exception {
    private static final long serialVersionUID = 1L;

    AbortException(String message) {
      super(message);
    }
  }

  private final PrintStream warnOut;

  public ApplyService() {
    this(System.err);
  }

  /** @param warnOut where DbWarn is printed immediately (before any SCM work) */
  public ApplyService(PrintStream warnOut) {
    this.warnOut = warnOut == null ? System.err : warnOut;
  }

  public ApplyReport apply(ApplyRequest req) throws IOException {
    if (req == null) {
      throw new IllegalArgumentException("request must not be null");
    }
    if (req.getPatchDir() == null || req.getEnv() == null || req.getFilesPath() == null) {
      throw new IllegalArgumentException("patchDir, env and filesPath are required");
    }

    ApplyReport report = new ApplyReport();
    ApplyMode mode = req.getMode();

    // One prompt for whole apply(): per-project stdin readers would swallow buffered input.
    ConfirmPrompt prompt =
        req.getConfirmPrompt() != null ? req.getConfirmPrompt() : new StdinConfirmPrompt();

    // 1. DbWarn (print immediately; ask continue unless --yes)
    DbWarn.Result db = DbWarn.warnIfPresent(req.getPatchDir());
    if (db.isWarned()) {
      report.setDbWarned(true);
      warnOut.println(db.getMessage());
      warnOut.flush();
      if (!req.isAutoConfirm() && !req.isDbHandled()) {
        boolean cont =
            prompt.confirm(
                "[CONFIRM] 2_db/ present. DB scripts already run? Continue? [y/N]");
        if (!cont) {
          report.addMessage("ERROR Aborted: 2_db not confirmed");
          return report;
        }
      }
    }

    // 2. Parse + group by project
    FilesParser.ParseResult parsed = FilesParser.parse(req.getFilesPath());
    Map<String, List<FileEntry>> byProject = new LinkedHashMap<String, List<FileEntry>>();
    for (FileEntry entry : parsed.getEntries()) {
      List<FileEntry> list = byProject.get(entry.getProjectKey());
      if (list == null) {
        list = new ArrayList<FileEntry>();
        byProject.put(entry.getProjectKey(), list);
      }
      list.add(entry);
    }

    List<ProjectRun> runs = new ArrayList<ProjectRun>();
    try {
      // 3. Per project: session, SRID, LOCK / ADD candidate
      for (Map.Entry<String, List<FileEntry>> e : byProject.entrySet()) {
        ProjectRun run = prepareProject(req, parsed, prompt, e.getKey(), e.getValue(), report);
        if (run != null) {
          runs.add(run);
        }
      }

      if (mode == ApplyMode.CHECKOUT) {
        return report;
      }

      // 4. Overlay (only after LOCK, never before)
      boolean overlayOk = true;
      if (!req.isSkipCopy() && hasActiveItems(runs)) {
        try {
          List<Path> copied =
              SrcOverlay.copyInto(
                  req.getPatchDir(),
                  req.getEnv()::projectDir,
                  req.isDryRun(),
                  activeProjectKeys(runs),
                  failedPaths(runs));
          report.addMessage(
              (req.isDryRun() ? "[dry-run] overlay would copy " : "Overlay copied ")
                  + copied.size()
                  + " file(s) to "
                  + req.getEnv().describeDirs(activeProjectKeys(runs)));
        } catch (IOException ex) {
          overlayOk = false;
          report.addMessage("ERROR overlay failed: " + ex.getMessage());
        }
      }

      // 5. COMMIT / ADDFILE
      for (ProjectRun run : runs) {
        for (Item item : run.items) {
          if (item.plan == Plan.FAILED) {
            continue;
          }
          finish(req, run, item, overlayOk, report);
        }
      }
      return report;
    } finally {
      for (ProjectRun run : runs) {
        closeQuietly(run.ops, report);
      }
    }
  }

  // ---------- step 3 ----------

  private ProjectRun prepareProject(
      ApplyRequest req,
      FilesParser.ParseResult parsed,
      ConfirmPrompt prompt,
      String projectKey,
      List<FileEntry> entries,
      ApplyReport report) {
    ApplyMode mode = req.getMode();
    DevEyeOps ops = null;
    Set<FileEntry> alreadyFailed = new HashSet<FileEntry>();
    try {
      String eclipseProject =
          PathMapper.resolveEclipseProject(projectKey, req.getProjectMap(), req.getEnv().getProjectNames());
      ProjectConfigLoader loader =
          req.getConfigLoader() != null ? req.getConfigLoader() : defaultLoader();
      ProjectConfig cfg = loader.load(req.getEnv().getEclipseWorkspace(), eclipseProject);

      List<Item> items = new ArrayList<Item>();
      for (FileEntry entry : entries) {
        try {
          items.add(new Item(PathMapper.mapInto(
              entry, cfg, req.getEnv().projectDir(projectKey), req.getEnv().vcsSubdir(projectKey))));
        } catch (IllegalArgumentException ex) {
          alreadyFailed.add(entry);
          report.addRow(
              new Row(projectKey, entry.getPath(), "", Action.SETUP, Status.FAIL, ex.getMessage()));
        }
      }
      if (items.isEmpty()) {
        return null;
      }

      SessionFactory factory =
          req.getSessionFactory() != null ? req.getSessionFactory() : defaultFactory();
      ops = factory.open(cfg, resolvePassword(req));

      String srid = resolveSrid(req, parsed, prompt, projectKey, ops);
      report.putResolvedSrid(projectKey, srid);

      ProjectRun run = new ProjectRun(projectKey, srid, ops);
      for (Item item : items) {
        run.items.add(item);
        lockOrMarkAdd(req, mode, run, item, report);
      }
      return run;
    } catch (AbortException ex) {
      abortProject(projectKey, entries, alreadyFailed, ex.getMessage(), report);
    } catch (Exception ex) {
      abortProject(projectKey, entries, alreadyFailed, describe(ex), report);
    }
    closeQuietly(ops, report);
    return null;
  }

  private void lockOrMarkAdd(
      ApplyRequest req, ApplyMode mode, ProjectRun run, Item item, ApplyReport report) {
    MappedFile mf = item.file;
    String key = run.projectKey;
    String path = mf.getEntry().getPath();
    Action failAction = mode == ApplyMode.CHECKIN ? Action.COMMIT : Action.LOCK;

    if (!req.isSkipCopy() && !Files.isRegularFile(patchSource(req, mf))) {
      item.plan = Plan.FAILED;
      report.addRow(
          new Row(
              key,
              path,
              mf.getVcsPath(),
              failAction,
              Status.FAIL,
              "file missing in patch: " + patchSource(req, mf)));
      return;
    }

    boolean exists;
    try {
      exists = run.ops.exists(mf.getVcsPath());
    } catch (Exception ex) {
      item.plan = Plan.FAILED;
      report.addRow(
          new Row(key, path, mf.getVcsPath(), failAction, Status.FAIL, "exists check: " + describe(ex)));
      return;
    }

    if (!exists) {
      item.plan = Plan.ADD;
      if (mode == ApplyMode.CHECKOUT) {
        report.addRow(
            new Row(
                key,
                path,
                mf.getVcsPath(),
                Action.ADDFILE,
                Status.SKIPPED,
                "not in VCS; will be added at checkin"));
      }
      return;
    }

    if (mode == ApplyMode.CHECKIN) {
      item.plan = Plan.EXISTING;
      return;
    }

    item.plan = Plan.LOCKED;
    if (req.isDryRun()) {
      report.addRow(new Row(key, path, mf.getVcsPath(), Action.LOCK, Status.DRY_RUN, ""));
      return;
    }
    try {
      run.ops.checkout(mf.getVcsPath());
      report.addRow(new Row(key, path, mf.getVcsPath(), Action.LOCK, Status.OK, ""));
    } catch (Exception ex) {
      item.plan = Plan.FAILED;
      report.addRow(
          new Row(key, path, mf.getVcsPath(), Action.LOCK, Status.FAIL, describe(ex)));
    }
  }

  // ---------- step 5 ----------

  private void finish(
      ApplyRequest req, ProjectRun run, Item item, boolean overlayOk, ApplyReport report) {
    MappedFile mf = item.file;
    String key = run.projectKey;
    String path = mf.getEntry().getPath();
    String comment = mf.getEntry().getComment();
    Action action = item.plan == Plan.ADD ? Action.ADDFILE : Action.COMMIT;
    Path local = mf.getWorkspaceLocalFile();

    if (!overlayOk) {
      report.addRow(
          new Row(key, path, mf.getVcsPath(), action, Status.FAIL, "overlay failed; not applied"));
      return;
    }

    if (req.isDryRun()) {
      // !skipCopy: patch source already verified before LOCK; skipCopy: local file must exist.
      boolean present = !req.isSkipCopy() || Files.isRegularFile(local);
      if (present) {
        report.addRow(new Row(key, path, mf.getVcsPath(), action, Status.DRY_RUN, ""));
      } else {
        report.addRow(
            new Row(key, path, mf.getVcsPath(), action, Status.FAIL, "local file missing: " + local));
      }
      return;
    }

    if (!Files.isRegularFile(local)) {
      report.addRow(
          new Row(
              key,
              path,
              mf.getVcsPath(),
              action,
              Status.FAIL,
              "local file missing after overlay: " + local));
      return;
    }

    try {
      if (item.plan == Plan.ADD) {
        run.ops.add(local, mf.getVcsPath(), run.srid, comment);
      } else {
        run.ops.checkin(local, mf.getVcsPath(), run.srid, comment);
      }
      report.addRow(new Row(key, path, mf.getVcsPath(), action, Status.OK, ""));
    } catch (Exception ex) {
      report.addRow(new Row(key, path, mf.getVcsPath(), action, Status.FAIL, describe(ex)));
    }
  }

  private static Path patchSource(ApplyRequest req, MappedFile mf) {
    return req.getPatchDir()
        .resolve(Paths.get("1_src", "src"))
        .resolve(mf.getEntry().getPath())
        .normalize();
  }

  // ---------- SRID ----------

  private String resolveSrid(
      ApplyRequest req,
      FilesParser.ParseResult parsed,
      ConfirmPrompt prompt,
      String projectKey,
      DevEyeOps ops)
      throws Exception {
    List<SrSummary> candidates = ops.listMyDevSrs();
    String explicit = explicitSrid(req, parsed, projectKey);

    if (!explicit.isEmpty()) {
      for (SrSummary sr : candidates) {
        if (explicit.equals(sr.getSrid().trim())) {
          return explicit;
        }
      }
      throw new AbortException(
          "SRID "
              + explicit
              + " for project '"
              + projectKey
              + "' is not in my MySRList or not in dev step."
              + candidateList(candidates));
    }

    String guide = "# srid." + projectKey + ": <SRID>";
    if (candidates.isEmpty()) {
      throw new AbortException(
          "No dev-step SR found for project '"
              + projectKey
              + "'. Register an SR in DevEye, then add '"
              + guide
              + "' to FILES.txt (or --srid-map "
              + projectKey
              + "=<SRID>).");
    }
    if (candidates.size() > 1) {
      if (req.isAutoConfirm()) {
        throw new AbortException(
            "Multiple dev-step SRs for project '"
                + projectKey
                + "' and --yes set; refuse to guess. Add '"
                + guide
                + "' to FILES.txt (or --srid-map "
                + projectKey
                + "=<SRID>)."
                + candidateList(candidates));
      }
      String entered =
          prompt.ask(
              "Project '"
                  + projectKey
                  + "': multiple dev-step SRs."
                  + candidateList(candidates)
                  + "\nEnter SRID: ");
      entered = entered == null ? "" : entered.trim();
      if (entered.isEmpty()) {
        throw new AbortException("Empty SRID entered for project '" + projectKey + "'. Aborted.");
      }
      for (SrSummary sr : candidates) {
        if (entered.equals(sr.getSrid().trim())) {
          return entered;
        }
      }
      throw new AbortException(
          "Entered SRID "
              + entered
              + " is not in MySRList candidates for '"
              + projectKey
              + "'."
              + candidateList(candidates));
    }

    SrSummary only = candidates.get(0);
    if (req.isAutoConfirm()) {
      return only.getSrid().trim();
    }
    boolean yes =
        prompt.confirm(
            "Project '" + projectKey + "': no SRID in FILES header. SR " + only
                + "\nUse this SRID? [y/N]");
    if (!yes) {
      throw new AbortException(
          "SRID " + only.getSrid() + " not confirmed for project '" + projectKey + "'. Aborted.");
    }
    return only.getSrid().trim();
  }

  private static String explicitSrid(
      ApplyRequest req, FilesParser.ParseResult parsed, String projectKey) {
    String v = trimToEmpty(req.getSridMap().get(projectKey));
    if (!v.isEmpty()) {
      return v;
    }
    v = trimToEmpty(parsed.getProjectSrids().get(projectKey));
    if (!v.isEmpty()) {
      return v;
    }
    return trimToEmpty(parsed.getHeaderSrid());
  }

  private static String candidateList(List<SrSummary> candidates) {
    if (candidates.isEmpty()) {
      return " No dev-step SR candidates.";
    }
    StringBuilder sb = new StringBuilder(" Candidates:");
    for (SrSummary sr : candidates) {
      sb.append("\n  - ").append(sr);
    }
    return sb.toString();
  }

  // ---------- helpers ----------

  private static void abortProject(
      String projectKey,
      List<FileEntry> entries,
      Set<FileEntry> alreadyFailed,
      String message,
      ApplyReport report) {
    report.addMessage("ERROR [" + projectKey + "] " + message);
    for (FileEntry entry : entries) {
      if (alreadyFailed.contains(entry)) {
        continue;
      }
      report.addRow(new Row(projectKey, entry.getPath(), "", Action.SETUP, Status.FAIL, message));
    }
  }

  private static Set<String> activeProjectKeys(List<ProjectRun> runs) {
    Set<String> keys = new HashSet<String>();
    for (ProjectRun run : runs) {
      for (Item item : run.items) {
        if (item.plan != Plan.FAILED) {
          keys.add(run.projectKey);
          break;
        }
      }
    }
    return keys;
  }

  private static Set<String> failedPaths(List<ProjectRun> runs) {
    Set<String> paths = new HashSet<String>();
    for (ProjectRun run : runs) {
      for (Item item : run.items) {
        if (item.plan == Plan.FAILED) {
          paths.add(item.file.getEntry().getPath().replace('\\', '/'));
        }
      }
    }
    return paths;
  }

  private static boolean hasActiveItems(List<ProjectRun> runs) {
    for (ProjectRun run : runs) {
      for (Item item : run.items) {
        if (item.plan != Plan.FAILED) {
          return true;
        }
      }
    }
    return false;
  }

  private static void closeQuietly(DevEyeOps ops, ApplyReport report) {
    if (ops == null) {
      return;
    }
    try {
      ops.close();
    } catch (Exception ex) {
      report.addMessage("WARN close failed: " + describe(ex));
    }
  }

  private static String resolvePassword(ApplyRequest req) {
    String pw = req.getPassword();
    if (pw != null && !pw.isEmpty()) {
      return pw;
    }
    return req.getEnv().getPassword();
  }

  private static String trimToEmpty(String s) {
    return s == null ? "" : s.trim();
  }

  private static String describe(Throwable t) {
    String msg = t.getMessage();
    return msg == null || msg.isEmpty() ? t.getClass().getSimpleName() : msg;
  }

  private static SessionFactory defaultFactory() {
    return new SessionFactory() {
      @Override
      public DevEyeOps open(ProjectConfig config, String password) throws Exception {
        return DevEyeSession.open(config, password);
      }
    };
  }

  private static ProjectConfigLoader defaultLoader() {
    return new ProjectConfigLoader() {
      @Override
      public ProjectConfig load(Path workspace, String eclipseProject) throws Exception {
        return DialogSettingsReader.load(workspace, eclipseProject);
      }
    };
  }
}
