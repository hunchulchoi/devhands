package devhands.scm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import devhands.env.EnvConfig;
import devhands.model.ApplyMode;
import devhands.model.ProjectConfig;
import devhands.report.ApplyReport;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ApplyServiceTest {

  private static final String A_VCS = "/vcs/root/twp/main/java/A.java";
  private static final String B_VCS = "/vcs/root/twp/main/java/B.java";
  private static final String ADM_VCS = "/vcs/root/twpadm/main/java/C.java";

  @TempDir Path tempDir;

  private Path patchDir;
  private Path srcRoot;
  private Path workspace;
  private Path filesTxt;
  private final List<String> log = new ArrayList<String>();
  private final Set<String> remoteExisting = new HashSet<String>();
  private final Map<String, List<SrSummary>> srsByProject = new HashMap<String, List<SrSummary>>();
  private final Set<String> failCheckout = new HashSet<String>();
  private final List<String> promptMessages = new ArrayList<String>();
  private final List<String> askMessages = new ArrayList<String>();
  private boolean promptAnswer = true;
  private String askAnswer = "";
  private final List<String> openedWith = new ArrayList<String>();

  @BeforeEach
  void setUp() throws Exception {
    patchDir = tempDir.resolve("patch");
    srcRoot = tempDir.resolve("srcroot");
    workspace = tempDir.resolve("ws");
    Files.createDirectories(workspace);
    filesTxt = patchDir.resolve("FILES.txt");
    remoteExisting.add(A_VCS);
    remoteExisting.add(B_VCS);
    remoteExisting.add(ADM_VCS);
    srsByProject.put("twp", Arrays.asList(sr("282", "twp work")));
    srsByProject.put("twpadm", Arrays.asList(sr("283", "adm work")));
  }

  // ---------- helpers ----------

  private static SrSummary sr(String id, String title) {
    return new SrSummary(id, title, "SYS", "System");
  }

  private void write(Path file, String content) throws IOException {
    Files.createDirectories(file.getParent());
    Files.write(file, content.getBytes(StandardCharsets.UTF_8));
  }

  private String read(Path file) throws IOException {
    return new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
  }

  private void patchFile(String relPath, String content) throws IOException {
    write(patchDir.resolve("1_src").resolve("src").resolve(relPath), content);
  }

  private void localFile(String relPath, String content) throws IOException {
    write(srcRoot.resolve("src").resolve(relPath), content);
  }

  private void files(String header, String... lines) throws IOException {
    StringBuilder sb = new StringBuilder(header);
    for (String line : lines) {
      sb.append(line).append('\n');
    }
    write(filesTxt, sb.toString());
  }

  private ApplyRequest request(ApplyMode mode) {
    ApplyRequest req = new ApplyRequest();
    req.setPatchDir(patchDir);
    req.setEnv(new EnvConfig(srcRoot, workspace, "", ""));
    req.setFilesPath(filesTxt);
    req.setMode(mode);
    req.setPassword("pw");
    req.setSessionFactory(
        new SessionFactory() {
          @Override
          public DevEyeOps open(ProjectConfig config, String password) {
            openedWith.add(config.getProjectName() + ":" + password);
            return new FakeOps(config.getProjectName());
          }
        });
    req.setConfigLoader(
        new ProjectConfigLoader() {
          @Override
          public ProjectConfig load(Path ws, String eclipseProject) {
            return new ProjectConfig(
                eclipseProject,
                "host",
                5231,
                "user",
                "REPO",
                "/vcs/root",
                "",
                Collections.<ProjectConfig.Mapping>emptyList());
          }
        });
    req.setConfirmPrompt(
        new ConfirmPrompt() {
          @Override
          public boolean confirm(String message) {
            promptMessages.add(message);
            return promptAnswer;
          }

          @Override
          public String ask(String message) {
            askMessages.add(message);
            return askAnswer;
          }
        });
    return req;
  }

  private List<String> mutations() {
    List<String> out = new ArrayList<String>();
    for (String entry : log) {
      if (entry.startsWith("LOCK:") || entry.startsWith("COMMIT:") || entry.startsWith("ADD:")) {
        out.add(entry);
      }
    }
    return out;
  }

  private boolean anyMutation() {
    return !mutations().isEmpty();
  }

  private boolean messagesContain(ApplyReport report, String needle) {
    for (String m : report.getMessages()) {
      if (m.contains(needle)) {
        return true;
      }
    }
    for (ApplyReport.Row row : report.getRows()) {
      if (row.getMessage().contains(needle)) {
        return true;
      }
    }
    return false;
  }

  private final class FakeOps implements DevEyeOps {
    private final String project;

    FakeOps(String project) {
      this.project = project;
    }

    @Override
    public void checkout(String vcsPath) throws Exception {
      if (failCheckout.contains(vcsPath)) {
        throw new IllegalStateException("lock denied");
      }
      log.add("LOCK:" + vcsPath + ":local=" + localContent(vcsPath));
    }

    @Override
    public void checkin(Path localFile, String vcsPath, String srid, String comment)
        throws Exception {
      log.add("COMMIT:" + vcsPath + ":" + srid + ":" + comment + ":content=" + read(localFile));
    }

    @Override
    public void add(Path localFile, String vcsPath, String srid, String comment)
        throws Exception {
      log.add("ADD:" + vcsPath + ":" + srid + ":" + comment + ":content=" + read(localFile));
    }

    @Override
    public boolean exists(String vcsPath) {
      log.add("EXISTS:" + vcsPath);
      return remoteExisting.contains(vcsPath);
    }

    @Override
    public List<SrSummary> listMyDevSrs() {
      log.add("LIST_SR:" + project);
      List<SrSummary> list = srsByProject.get(project);
      return list == null ? Collections.<SrSummary>emptyList() : list;
    }

    @Override
    public void close() {
      log.add("CLOSE:" + project);
    }

    private String localContent(String vcsPath) throws IOException {
      // /vcs/root/<rel> -> srcRoot/src/<rel>
      String rel = vcsPath.substring("/vcs/root/".length());
      Path local = srcRoot.resolve("src").resolve(rel);
      return Files.isRegularFile(local) ? read(local) : "MISSING";
    }
  }

  // ---------- tests ----------

  @Test
  void allMode_locksThenOverlaysThenCommits() throws Exception {
    files("# srid.twp: 282\n", "twp/main/java/A.java\t[282] fix A");
    patchFile("twp/main/java/A.java", "new");
    localFile("twp/main/java/A.java", "old");

    ApplyReport report = new ApplyService().apply(request(ApplyMode.ALL));

    assertEquals(
        Arrays.asList(
            "LOCK:" + A_VCS + ":local=old", "COMMIT:" + A_VCS + ":282:[282] fix A:content=new"),
        mutations());
    assertEquals("new", read(srcRoot.resolve("src/twp/main/java/A.java")));
    assertFalse(report.hasFailures());
    assertEquals(1, report.count(ApplyReport.Action.LOCK, ApplyReport.Status.OK));
    assertEquals(1, report.count(ApplyReport.Action.COMMIT, ApplyReport.Status.OK));
    assertEquals("282", report.getResolvedSrids().get("twp"));
    assertEquals(Arrays.asList("twp:pw"), openedWith);
    assertTrue(log.contains("CLOSE:twp"));
  }

  @Test
  void missingRemote_addsAfterOverlay_withoutLock() throws Exception {
    remoteExisting.remove(A_VCS);
    files("# srid.twp: 282\n", "twp/main/java/A.java\t[282] new file");
    patchFile("twp/main/java/A.java", "brand-new");

    ApplyReport report = new ApplyService().apply(request(ApplyMode.ALL));

    assertEquals(
        Arrays.asList("ADD:" + A_VCS + ":282:[282] new file:content=brand-new"), mutations());
    assertEquals(1, report.count(ApplyReport.Action.ADDFILE, ApplyReport.Status.OK));
    assertEquals(0, report.count(ApplyReport.Action.LOCK, ApplyReport.Status.OK));
    assertFalse(report.hasFailures());
  }

  @Test
  void lockAllFilesBeforeAnyCommit() throws Exception {
    files(
        "# srid.twp: 282\n",
        "twp/main/java/A.java\t[282] a",
        "twp/main/java/B.java\t[282] b");
    patchFile("twp/main/java/A.java", "newA");
    patchFile("twp/main/java/B.java", "newB");

    new ApplyService().apply(request(ApplyMode.ALL));

    List<String> m = mutations();
    assertEquals(4, m.size());
    assertTrue(m.get(0).startsWith("LOCK:" + A_VCS));
    assertTrue(m.get(1).startsWith("LOCK:" + B_VCS));
    assertTrue(m.get(2).startsWith("COMMIT:" + A_VCS));
    assertTrue(m.get(3).startsWith("COMMIT:" + B_VCS));
  }

  @Test
  void dryRun_zeroMutations_noOverlay() throws Exception {
    files("# srid.twp: 282\n", "twp/main/java/A.java\t[282] fix A");
    patchFile("twp/main/java/A.java", "new");
    localFile("twp/main/java/A.java", "old");

    ApplyRequest req = request(ApplyMode.ALL);
    req.setDryRun(true);
    ApplyReport report = new ApplyService().apply(req);

    assertFalse(anyMutation());
    assertEquals("old", read(srcRoot.resolve("src/twp/main/java/A.java")));
    assertTrue(log.contains("LIST_SR:twp"));
    assertFalse(report.hasFailures());
    assertEquals(1, report.count(ApplyReport.Action.LOCK, ApplyReport.Status.DRY_RUN));
    assertEquals(1, report.count(ApplyReport.Action.COMMIT, ApplyReport.Status.DRY_RUN));
  }

  @Test
  void dryRun_stillConfirmsSingleSr() throws Exception {
    files("", "twp/main/java/A.java\t[282] fix A");
    patchFile("twp/main/java/A.java", "new");

    ApplyRequest req = request(ApplyMode.ALL);
    req.setDryRun(true);
    new ApplyService().apply(req);

    assertEquals(1, promptMessages.size());
    assertFalse(anyMutation());
  }

  @Test
  void dbWarn_reportedAndApplyContinues() throws Exception {
    files("# srid.twp: 282\n", "twp/main/java/A.java\t[282] fix A");
    patchFile("twp/main/java/A.java", "new");
    write(patchDir.resolve("2_db").resolve("001.sql"), "select 1;");

    java.io.ByteArrayOutputStream errBuf = new java.io.ByteArrayOutputStream();
    ApplyReport report =
        new ApplyService(new java.io.PrintStream(errBuf, true)).apply(request(ApplyMode.ALL));

    assertTrue(report.isDbWarned());
    assertTrue(errBuf.toString().contains("2_db"));
    assertTrue(errBuf.toString().contains("001.sql"));
    // printed immediately, not duplicated in report messages
    assertFalse(messagesContain(report, "2_db"));
    assertEquals(2, mutations().size());
  }

  @Test
  void dbWarn_printedBeforeAnyScmWork() throws Exception {
    files("# srid.twp: 282\n", "twp/main/java/A.java\t[282] fix A");
    patchFile("twp/main/java/A.java", "new");
    write(patchDir.resolve("2_db").resolve("001.sql"), "select 1;");

    final java.io.ByteArrayOutputStream errBuf = new java.io.ByteArrayOutputStream();
    final boolean[] warnedBeforeOpen = new boolean[1];
    ApplyRequest req = request(ApplyMode.ALL);
    final SessionFactory inner = req.getSessionFactory();
    req.setSessionFactory(
        new SessionFactory() {
          @Override
          public DevEyeOps open(ProjectConfig config, String password) throws Exception {
            warnedBeforeOpen[0] = errBuf.toString().contains("2_db");
            return inner.open(config, password);
          }
        });
    new ApplyService(new java.io.PrintStream(errBuf, true)).apply(req);

    assertTrue(warnedBeforeOpen[0]);
  }

  @Test
  void patchSourceMissing_staleSrcRootFile_notLockedNorCommitted() throws Exception {
    files("# srid.twp: 282\n", "twp/main/java/A.java\t[282] fix A");
    localFile("twp/main/java/A.java", "stale");
    // no patch file

    ApplyReport report = new ApplyService().apply(request(ApplyMode.ALL));

    assertFalse(anyMutation());
    assertTrue(report.hasFailures());
    assertEquals(1, report.count(ApplyReport.Action.LOCK, ApplyReport.Status.FAIL));
    assertTrue(messagesContain(report, "patch"));
    assertEquals("stale", read(srcRoot.resolve("src/twp/main/java/A.java")));
  }

  @Test
  void patchSourceMissing_dryRun_isFailNotOk() throws Exception {
    files("# srid.twp: 282\n", "twp/main/java/A.java\t[282] fix A");
    localFile("twp/main/java/A.java", "stale");

    ApplyRequest req = request(ApplyMode.ALL);
    req.setDryRun(true);
    ApplyReport report = new ApplyService().apply(req);

    assertTrue(report.hasFailures());
    assertEquals(0, report.count(ApplyReport.Action.LOCK, ApplyReport.Status.DRY_RUN));
    assertEquals(0, report.count(ApplyReport.Action.COMMIT, ApplyReport.Status.DRY_RUN));
    assertFalse(anyMutation());
  }

  @Test
  void patchSourceMissing_onlyThatFileFails_otherProceeds() throws Exception {
    files(
        "# srid.twp: 282\n",
        "twp/main/java/A.java\t[282] a",
        "twp/main/java/B.java\t[282] b");
    localFile("twp/main/java/A.java", "stale");
    patchFile("twp/main/java/B.java", "newB");

    ApplyReport report = new ApplyService().apply(request(ApplyMode.ALL));

    assertTrue(report.hasFailures());
    assertEquals(
        Arrays.asList(
            "LOCK:" + B_VCS + ":local=MISSING", "COMMIT:" + B_VCS + ":282:[282] b:content=newB"),
        mutations());
    assertEquals("stale", read(srcRoot.resolve("src/twp/main/java/A.java")));
  }

  @Test
  void overlay_skipsAbortedProjectTree() throws Exception {
    files(
        "# srid.twp: 777\n# srid.twpadm: 283\n",
        "twp/main/java/A.java\t[777] a",
        "twpadm/main/java/C.java\t[283] c");
    patchFile("twp/main/java/A.java", "newA");
    patchFile("twpadm/main/java/C.java", "newC");

    new ApplyService().apply(request(ApplyMode.ALL));

    assertFalse(Files.exists(srcRoot.resolve("src/twp/main/java/A.java")));
    assertEquals("newC", read(srcRoot.resolve("src/twpadm/main/java/C.java")));
  }

  @Test
  void overlay_skipsFileWhoseLockFailed() throws Exception {
    failCheckout.add(A_VCS);
    files(
        "# srid.twp: 282\n",
        "twp/main/java/A.java\t[282] a",
        "twp/main/java/B.java\t[282] b");
    patchFile("twp/main/java/A.java", "newA");
    patchFile("twp/main/java/B.java", "newB");
    localFile("twp/main/java/A.java", "oldA");

    new ApplyService().apply(request(ApplyMode.ALL));

    assertEquals("oldA", read(srcRoot.resolve("src/twp/main/java/A.java")));
    assertEquals("newB", read(srcRoot.resolve("src/twp/main/java/B.java")));
  }

  @Test
  void overlay_allProjectsAborted_noOverlay() throws Exception {
    files("# srid.twp: 777\n", "twp/main/java/A.java\t[777] a");
    patchFile("twp/main/java/A.java", "newA");

    new ApplyService().apply(request(ApplyMode.ALL));

    assertFalse(Files.exists(srcRoot));
  }

  @Test
  void noDbDir_noWarn() throws Exception {
    files("# srid.twp: 282\n", "twp/main/java/A.java\t[282] fix A");
    patchFile("twp/main/java/A.java", "new");

    ApplyReport report = new ApplyService().apply(request(ApplyMode.ALL));

    assertFalse(report.isDbWarned());
  }

  @Test
  void cliSridMap_overridesHeader() throws Exception {
    srsByProject.put("twp", Arrays.asList(sr("282", "a"), sr("999", "b")));
    files("# srid.twp: 282\n", "twp/main/java/A.java\t[999] fix A");
    patchFile("twp/main/java/A.java", "new");

    ApplyRequest req = request(ApplyMode.ALL);
    Map<String, String> cli = new HashMap<String, String>();
    cli.put("twp", "999");
    req.setSridMap(cli);
    new ApplyService().apply(req);

    assertTrue(mutations().get(1).startsWith("COMMIT:" + A_VCS + ":999:"));
    assertTrue(promptMessages.isEmpty());
  }

  @Test
  void perProjectHeaders_usedPerProject() throws Exception {
    files(
        "# srid.twp: 282\n# srid.twpadm: 283\n",
        "twp/main/java/A.java\t[282] a",
        "twpadm/main/java/C.java\t[283] c");
    patchFile("twp/main/java/A.java", "newA");
    patchFile("twpadm/main/java/C.java", "newC");

    ApplyReport report = new ApplyService().apply(request(ApplyMode.ALL));

    assertEquals("282", report.getResolvedSrids().get("twp"));
    assertEquals("283", report.getResolvedSrids().get("twpadm"));
    assertTrue(mutations().contains("COMMIT:" + A_VCS + ":282:[282] a:content=newA"));
    assertTrue(mutations().contains("COMMIT:" + ADM_VCS + ":283:[283] c:content=newC"));
  }

  @Test
  void genericHeaderSrid_usedAsFallback() throws Exception {
    files("# srid: 282\n", "twp/main/java/A.java\t[282] a");
    patchFile("twp/main/java/A.java", "new");

    new ApplyService().apply(request(ApplyMode.ALL));

    assertTrue(mutations().get(1).startsWith("COMMIT:" + A_VCS + ":282:"));
    assertTrue(promptMessages.isEmpty());
  }

  @Test
  void projectHeaderBeatsGenericHeader() throws Exception {
    srsByProject.put("twp", Arrays.asList(sr("282", "a"), sr("555", "b")));
    files("# srid: 555\n# srid.twp: 282\n", "twp/main/java/A.java\t[282] a");
    patchFile("twp/main/java/A.java", "new");

    new ApplyService().apply(request(ApplyMode.ALL));

    assertTrue(mutations().get(1).startsWith("COMMIT:" + A_VCS + ":282:"));
  }

  @Test
  void singleSr_confirmYes_proceedsWithThatSrid() throws Exception {
    files("", "twp/main/java/A.java\t[282] fix A");
    patchFile("twp/main/java/A.java", "new");
    promptAnswer = true;

    ApplyReport report = new ApplyService().apply(request(ApplyMode.ALL));

    assertEquals(1, promptMessages.size());
    assertTrue(promptMessages.get(0).contains("282"));
    assertTrue(promptMessages.get(0).contains("[y/N]"));
    assertEquals(2, mutations().size());
    assertTrue(mutations().get(1).startsWith("COMMIT:" + A_VCS + ":282:"));
    assertFalse(report.hasFailures());
  }

  @Test
  void singleSr_confirmNo_abortsProject() throws Exception {
    files("", "twp/main/java/A.java\t[282] fix A");
    patchFile("twp/main/java/A.java", "new");
    localFile("twp/main/java/A.java", "old");
    promptAnswer = false;

    ApplyReport report = new ApplyService().apply(request(ApplyMode.ALL));

    assertFalse(anyMutation());
    assertTrue(report.hasFailures());
    assertEquals("old", read(srcRoot.resolve("src/twp/main/java/A.java")));
    assertTrue(log.contains("CLOSE:twp"));
  }

  @Test
  void singleSr_autoConfirm_skipsPrompt() throws Exception {
    files("", "twp/main/java/A.java\t[282] fix A");
    patchFile("twp/main/java/A.java", "new");

    ApplyRequest req = request(ApplyMode.ALL);
    req.setAutoConfirm(true);
    new ApplyService().apply(req);

    assertTrue(promptMessages.isEmpty());
    assertEquals(2, mutations().size());
    assertTrue(mutations().get(1).startsWith("COMMIT:" + A_VCS + ":282:"));
  }

  @Test
  void multipleSrs_asksForSridAndProceedsWhenValid() throws Exception {
    srsByProject.put("twp", Arrays.asList(sr("282", "first"), sr("290", "second")));
    files("", "twp/main/java/A.java\t[282] fix A");
    patchFile("twp/main/java/A.java", "new");
    askAnswer = "290";

    ApplyReport report = new ApplyService().apply(request(ApplyMode.ALL));

    assertEquals(1, askMessages.size());
    assertTrue(askMessages.get(0).contains("Enter SRID"));
    assertTrue(askMessages.get(0).contains("282"));
    assertTrue(askMessages.get(0).contains("290"));
    assertEquals(2, mutations().size());
    assertTrue(mutations().get(1).startsWith("COMMIT:" + A_VCS + ":290:"));
    assertFalse(report.hasFailures());
  }

  @Test
  void multipleSrs_autoConfirm_abortsWithoutGuessing() throws Exception {
    srsByProject.put("twp", Arrays.asList(sr("282", "first"), sr("290", "second")));
    files("", "twp/main/java/A.java\t[282] fix A");
    patchFile("twp/main/java/A.java", "new");

    ApplyRequest req = request(ApplyMode.ALL);
    req.setAutoConfirm(true);
    ApplyReport report = new ApplyService().apply(req);

    assertFalse(anyMutation());
    assertTrue(report.hasFailures());
    assertTrue(messagesContain(report, "282"));
    assertTrue(messagesContain(report, "290"));
    assertTrue(askMessages.isEmpty());
  }

  @Test
  void dbWarn_decline_abortsBeforeScm() throws Exception {
    files("# srid.twp: 282\n", "twp/main/java/A.java\t[282] fix A");
    patchFile("twp/main/java/A.java", "new");
    write(patchDir.resolve("2_db").resolve("001.sql"), "select 1;");
    promptAnswer = false;

    ApplyReport report = new ApplyService().apply(request(ApplyMode.ALL));

    assertTrue(report.isDbWarned());
    assertTrue(messagesContain(report, "2_db not confirmed"));
    assertFalse(anyMutation());
    assertTrue(promptMessages.get(0).contains("2_db"));
  }

  @Test
  void dbWarn_dbHandled_skipsDbConfirmPrompt() throws Exception {
    files("# srid.twp: 282\n", "twp/main/java/A.java\t[282] fix A");
    patchFile("twp/main/java/A.java", "new");
    write(patchDir.resolve("2_db").resolve("001.sql"), "select 1;");
    promptAnswer = false;

    ApplyReport report =
        new ApplyService().apply(request(ApplyMode.ALL).setDbHandled(true));

    assertTrue(report.isDbWarned());
    assertFalse(messagesContain(report, "2_db not confirmed"));
    for (String m : promptMessages) {
      assertFalse(m.contains("2_db"));
    }
  }

  @Test
  void zeroSrs_abortsWithRegisterGuide() throws Exception {
    srsByProject.put("twp", Collections.<SrSummary>emptyList());
    files("", "twp/main/java/A.java\t[282] fix A");
    patchFile("twp/main/java/A.java", "new");

    ApplyReport report = new ApplyService().apply(request(ApplyMode.ALL));

    assertFalse(anyMutation());
    assertTrue(report.hasFailures());
    assertTrue(messagesContain(report, "# srid.twp:"));
    assertTrue(promptMessages.isEmpty());
  }

  @Test
  void explicitSridNotInList_aborts() throws Exception {
    files("# srid.twp: 777\n", "twp/main/java/A.java\t[777] fix A");
    patchFile("twp/main/java/A.java", "new");

    ApplyReport report = new ApplyService().apply(request(ApplyMode.ALL));

    assertFalse(anyMutation());
    assertTrue(report.hasFailures());
    assertTrue(messagesContain(report, "777"));
    assertFalse(report.getResolvedSrids().containsKey("twp"));
  }

  @Test
  void abortedProject_doesNotBlockOtherProject() throws Exception {
    files(
        "# srid.twp: 777\n# srid.twpadm: 283\n",
        "twp/main/java/A.java\t[777] a",
        "twpadm/main/java/C.java\t[283] c");
    patchFile("twp/main/java/A.java", "newA");
    patchFile("twpadm/main/java/C.java", "newC");

    ApplyReport report = new ApplyService().apply(request(ApplyMode.ALL));

    assertTrue(report.hasFailures());
    assertEquals(
        Arrays.asList(
            "LOCK:" + ADM_VCS + ":local=MISSING",
            "COMMIT:" + ADM_VCS + ":283:[283] c:content=newC"),
        mutations());
  }

  @Test
  void checkoutMode_locksOnly_noOverlayNoCheckin() throws Exception {
    files("# srid.twp: 282\n", "twp/main/java/A.java\t[282] fix A");
    patchFile("twp/main/java/A.java", "new");
    localFile("twp/main/java/A.java", "old");

    ApplyReport report = new ApplyService().apply(request(ApplyMode.CHECKOUT));

    assertEquals(Arrays.asList("LOCK:" + A_VCS + ":local=old"), mutations());
    assertEquals("old", read(srcRoot.resolve("src/twp/main/java/A.java")));
    assertEquals(1, report.count(ApplyReport.Action.LOCK, ApplyReport.Status.OK));
    assertFalse(report.hasFailures());
  }

  @Test
  void checkinMode_skipsLock_overlaysAndCommits() throws Exception {
    files("# srid.twp: 282\n", "twp/main/java/A.java\t[282] fix A");
    patchFile("twp/main/java/A.java", "new");
    localFile("twp/main/java/A.java", "old");

    ApplyReport report = new ApplyService().apply(request(ApplyMode.CHECKIN));

    assertEquals(
        Arrays.asList("COMMIT:" + A_VCS + ":282:[282] fix A:content=new"), mutations());
    assertTrue(log.contains("LIST_SR:twp"));
    assertFalse(report.hasFailures());
  }

  @Test
  void checkinMode_missingRemote_adds() throws Exception {
    remoteExisting.remove(A_VCS);
    files("# srid.twp: 282\n", "twp/main/java/A.java\t[282] new");
    patchFile("twp/main/java/A.java", "x");

    new ApplyService().apply(request(ApplyMode.CHECKIN));

    assertEquals(Arrays.asList("ADD:" + A_VCS + ":282:[282] new:content=x"), mutations());
  }

  @Test
  void checkoutFailure_recordedAndContinues_failedFileNotCommitted() throws Exception {
    failCheckout.add(A_VCS);
    files(
        "# srid.twp: 282\n",
        "twp/main/java/A.java\t[282] a",
        "twp/main/java/B.java\t[282] b");
    patchFile("twp/main/java/A.java", "newA");
    patchFile("twp/main/java/B.java", "newB");

    ApplyReport report = new ApplyService().apply(request(ApplyMode.ALL));

    assertTrue(report.hasFailures());
    assertEquals(1, report.count(ApplyReport.Action.LOCK, ApplyReport.Status.FAIL));
    assertEquals(
        Arrays.asList(
            "LOCK:" + B_VCS + ":local=MISSING", "COMMIT:" + B_VCS + ":282:[282] b:content=newB"),
        mutations());
  }

  @Test
  void skipCopy_missingLocalAfterOverlay_isFailureRow() throws Exception {
    files("# srid.twp: 282\n", "twp/main/java/A.java\t[282] a");
    // no patch file, no local file

    ApplyRequest req = request(ApplyMode.ALL);
    req.setSkipCopy(true);
    ApplyReport report = new ApplyService().apply(req);

    assertTrue(report.hasFailures());
    assertEquals(1, report.count(ApplyReport.Action.COMMIT, ApplyReport.Status.FAIL));
    assertFalse(mutations().toString().contains("COMMIT:"));
  }

  @Test
  void skipCopy_doesNotOverlay_butCommitsExistingLocal() throws Exception {
    files("# srid.twp: 282\n", "twp/main/java/A.java\t[282] a");
    patchFile("twp/main/java/A.java", "fromPatch");
    localFile("twp/main/java/A.java", "alreadyThere");

    ApplyRequest req = request(ApplyMode.ALL);
    req.setSkipCopy(true);
    new ApplyService().apply(req);

    assertEquals("alreadyThere", read(srcRoot.resolve("src/twp/main/java/A.java")));
    assertTrue(mutations().get(1).endsWith("content=alreadyThere"));
  }

  @Test
  void passwordFallsBackToEnv() throws Exception {
    files("# srid.twp: 282\n", "twp/main/java/A.java\t[282] a");
    patchFile("twp/main/java/A.java", "new");

    ApplyRequest req = request(ApplyMode.ALL);
    req.setPassword(null);
    req.setEnv(new EnvConfig(srcRoot, workspace, "envpw", ""));
    new ApplyService().apply(req);

    assertEquals(Arrays.asList("twp:envpw"), openedWith);
  }

  @Test
  void sessionOpenFailure_recordedForProject() throws Exception {
    files("# srid.twp: 282\n", "twp/main/java/A.java\t[282] a");
    patchFile("twp/main/java/A.java", "new");

    ApplyRequest req = request(ApplyMode.ALL);
    req.setSessionFactory(
        new SessionFactory() {
          @Override
          public DevEyeOps open(ProjectConfig config, String password) throws Exception {
            throw new IllegalStateException("login failed");
          }
        });
    ApplyReport report = new ApplyService().apply(req);

    assertTrue(report.hasFailures());
    assertTrue(messagesContain(report, "login failed"));
  }

  @Test
  void twoProjects_defaultStdinPrompt_reusedAcrossProjects() throws Exception {
    files(
        "",
        "twp/main/java/A.java\t[282] a",
        "twpadm/main/java/C.java\t[283] c");
    patchFile("twp/main/java/A.java", "newA");
    patchFile("twpadm/main/java/C.java", "newC");

    java.io.InputStream origIn = System.in;
    java.io.PrintStream origOut = System.out;
    System.setIn(new java.io.ByteArrayInputStream("y\ny\n".getBytes(StandardCharsets.UTF_8)));
    System.setOut(new java.io.PrintStream(new java.io.ByteArrayOutputStream()));
    ApplyReport report;
    try {
      ApplyRequest req = request(ApplyMode.ALL);
      req.setConfirmPrompt(null); // default stdin prompt
      report = new ApplyService().apply(req);
    } finally {
      System.setIn(origIn);
      System.setOut(origOut);
    }

    assertFalse(report.hasFailures());
    assertEquals("282", report.getResolvedSrids().get("twp"));
    assertEquals("283", report.getResolvedSrids().get("twpadm"));
    assertEquals(4, mutations().size());
  }
}
