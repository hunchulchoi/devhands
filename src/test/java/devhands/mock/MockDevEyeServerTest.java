package devhands.mock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.deveye.client.vcs.VcsClient;
import com.deveye.core.data.SCMObjectItem;
import com.deveye.core.data.SCMObjectList;
import com.deveye.core.data.SCMRepository;
import com.deveye.core.exception.SCMException;
import com.deveye.core.server.exception.ObjectAlreadyLockedError;
import com.deveye.core.server.exception.ObjectAlreadyRegistError;
import com.deveye.core.server.exception.ObjectOthersLockedError;
import com.deveye.core.server.exception.UserLoginInvalidError;
import devhands.env.EnvConfig;
import devhands.model.ApplyMode;
import devhands.model.ProjectConfig;
import devhands.report.ApplyReport;
import devhands.scm.ApplyRequest;
import devhands.scm.ApplyService;
import devhands.scm.DevEyeOps;
import devhands.scm.DevEyeSession;
import devhands.scm.ProjectConfigLoader;
import devhands.scm.SessionFactory;
import devhands.scm.SrSummary;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MockDevEyeServerTest {

  private static final String EXISTING_PATH =
      "/geps-twp/src/main/java/geps/user/bbs/web/UserBbsCtrl.java";

  @TempDir Path tempDir;

  private Path storageDir;
  private MockDevEyeServer server;

  @BeforeEach
  void setUp() throws Exception {
    storageDir = tempDir.resolve("mock-storage");
    server =
        new MockDevEyeServer(
            "127.0.0.1",
            0,
            MockSeedConfig.loadDefault(),
            storageDir,
            MockTlsContext.loadDefault());
    server.start();
  }

  @AfterEach
  void tearDown() {
    if (server != null) {
      server.close();
    }
  }

  private ProjectConfig twpConfig(String loginId) {
    return new ProjectConfig(
        "twp",
        server.getHost(),
        server.getPort(),
        loginId,
        "REPO_TWP",
        "/geps-twp",
        "/src",
        Collections.<ProjectConfig.Mapping>emptyList());
  }

  private Path writeFile(Path path, String content) throws IOException {
    Files.createDirectories(path.getParent());
    Files.write(path, content.getBytes(StandardCharsets.UTF_8));
    return path;
  }

  @Test
  void loginFailureThrows530() {
    SCMException ex =
        assertThrows(
            SCMException.class,
            () -> {
              try (DevEyeSession ignored = DevEyeSession.open(twpConfig("dev01"), "wrong-pw")) {
                // should fail
              }
            });
    assertEquals(UserLoginInvalidError.code, ex.getErrorCode());
  }

  @Test
  void listMyDevSrsAndExistsWorkOverImplicitFtps() throws Exception {
    try (DevEyeSession session = DevEyeSession.open(twpConfig("dev01"), "secret")) {
      List<SrSummary> srs = session.listMyDevSrs();
      assertEquals(1, srs.size());
      assertEquals("282", srs.get(0).getSrid());
      assertEquals("SYS_TWP", srs.get(0).getSystemId());

      assertTrue(session.exists(EXISTING_PATH));
      assertFalse(session.exists("/geps-twp/src/main/java/geps/user/bbs/web/NoSuchFile.java"));
    }
  }

  @Test
  void checkoutCheckinUpdatesContentVersionCommentAndStorage() throws Exception {
    Path localFile =
        writeFile(
            tempDir.resolve("UserBbsCtrl.java"),
            "package geps.user.bbs.web;\npublic class UserBbsCtrl { int v = 2; }\n");

    try (DevEyeSession session = DevEyeSession.open(twpConfig("dev01"), "secret")) {
      session.checkout(EXISTING_PATH);
      session.checkin(localFile, EXISTING_PATH, "282", "[282] 한글 커멘트 테스트");
    }

    assertEquals(
        "package geps.user.bbs.web;\npublic class UserBbsCtrl { int v = 2; }\n",
        server.getRepository().getFileContentUtf8("REPO_TWP", EXISTING_PATH));
    assertEquals("[282] 한글 커멘트 테스트", server.getRepository().getLastComment("REPO_TWP", EXISTING_PATH));
    assertEquals(2, server.getRepository().getCommitCount("REPO_TWP", EXISTING_PATH));

    SCMObjectItem item = server.getRepository().getObject("REPO_TWP", EXISTING_PATH);
    assertEquals(2L, item.getVersion());
    assertTrue(item.getLockUserID() == null || item.getLockUserID().isEmpty());

    Path persisted = storageDir.resolve("REPO_TWP/geps-twp/src/main/java/geps/user/bbs/web/UserBbsCtrl.java");
    assertTrue(Files.isRegularFile(persisted));
    assertEquals(
        "package geps.user.bbs.web;\npublic class UserBbsCtrl { int v = 2; }\n",
        new String(Files.readAllBytes(persisted), StandardCharsets.UTF_8));
  }

  @Test
  void addCreatesMissingParentDirsAndRejectsDuplicateAdd() throws Exception {
    String newPath = "/geps-twp/src/main/java/geps/newpkg/sub/NewCtrl.java";
    Path localFile = writeFile(tempDir.resolve("NewCtrl.java"), "public class NewCtrl {}\n");

    try (DevEyeSession session = DevEyeSession.open(twpConfig("dev01"), "secret")) {
      assertFalse(session.exists(newPath));
      session.add(localFile, newPath, "282", "[282] 신규 파일 추가");
      assertTrue(session.exists(newPath));
      assertTrue(session.exists("/geps-twp/src/main/java/geps/newpkg/sub"));

      SCMException dup =
          assertThrows(
              SCMException.class, () -> session.add(localFile, newPath, "282", "duplicate"));
      assertEquals(ObjectAlreadyRegistError.code, dup.getErrorCode());
    }
  }

  @Test
  void lockConflictsReturn632And634() throws Exception {
    try (DevEyeSession s1 = DevEyeSession.open(twpConfig("dev01"), "secret");
        DevEyeSession s2 = DevEyeSession.open(twpConfig("dev02"), "secret")) {
      s1.checkout(EXISTING_PATH);

      SCMException selfLock =
          assertThrows(SCMException.class, () -> s1.checkout(EXISTING_PATH));
      assertEquals(ObjectAlreadyLockedError.code, selfLock.getErrorCode());

      SCMException otherLock =
          assertThrows(SCMException.class, () -> s2.checkout(EXISTING_PATH));
      assertEquals(ObjectOthersLockedError.code, otherLock.getErrorCode());
    }
  }

  @Test
  void repoInfoResListAndGetFileWorkViaRawVcsClient() throws Exception {
    VcsClient client = new VcsClient(tempDir.resolve("vcs-tmp").toString());
    try {
      client.connect(server.getHost(), server.getPort());
      client.LOGIN("dev01", "secret");

      SCMRepository repo = client.getSCMRepository();
      assertNotNull(repo);
      assertEquals(2, repo.getRepoList().size());

      SCMObjectList list = client.getSCMObjectListByPath("REPO_TWP", "/geps-twp", true, "");
      assertNotNull(list);
      assertTrue(list.size() >= 1);

      Path downloaded = tempDir.resolve("downloaded-UserBbsCtrl.java");
      assertTrue(client.GET_FILE(downloaded.toString(), "REPO_TWP", EXISTING_PATH, -1L));
      String body = new String(Files.readAllBytes(downloaded), StandardCharsets.UTF_8);
      assertTrue(body.contains("class UserBbsCtrl"));
    } finally {
      try {
        client.LOGOUT();
      } catch (Exception ignored) {
        // ignore
      }
      client.disconnect();
    }
  }

  @Test
  void applyServiceEndToEndWithRealDevEyeSession() throws Exception {
    Path patchDir = tempDir.resolve("patch");
    Path srcRoot = tempDir.resolve("srcroot");
    Path ws = tempDir.resolve("ws");
    Files.createDirectories(ws);

    writeFile(
        patchDir.resolve("1_src/src/twp/main/java/geps/user/bbs/web/UserBbsCtrl.java"),
        "package geps.user.bbs.web;\npublic class UserBbsCtrl { /* patched */ }\n");
    writeFile(
        patchDir.resolve("1_src/src/twp/main/java/geps/user/bbs/web/AddedCtrl.java"),
        "package geps.user.bbs.web;\npublic class AddedCtrl {}\n");
    Path filesTxt =
        writeFile(
            patchDir.resolve("test-FILES.txt"),
            "# srid.twp: 282\n"
                + "twp/main/java/geps/user/bbs/web/UserBbsCtrl.java\t[282] update existing\n"
                + "twp/main/java/geps/user/bbs/web/AddedCtrl.java\t[282] add new\n");

    EnvConfig env = new EnvConfig(srcRoot, ws, "secret", "").withMappings(null, "src", null);

    ApplyRequest req = new ApplyRequest();
    req.setPatchDir(patchDir);
    req.setEnv(env);
    req.setFilesPath(filesTxt);
    req.setMode(ApplyMode.ALL);
    req.setPassword("secret");
    req.setAutoConfirm(true);
    req.setConfigLoader(
        new ProjectConfigLoader() {
          @Override
          public ProjectConfig load(Path workspace, String eclipseProject) {
            return twpConfig("dev01");
          }
        });
    req.setSessionFactory(
        new SessionFactory() {
          @Override
          public DevEyeOps open(ProjectConfig config, String password) throws Exception {
            return DevEyeSession.open(config, password);
          }
        });

    ApplyReport report = new ApplyService().apply(req);
    assertFalse(report.hasFailures(), "Expected no failures but got: " + report.getRows());
    assertTrue(
        server
            .getRepository()
            .getFileContentUtf8("REPO_TWP", EXISTING_PATH)
            .contains("/* patched */"));
    assertTrue(
        server
            .getRepository()
            .hasObject("REPO_TWP", "/geps-twp/src/main/java/geps/user/bbs/web/AddedCtrl.java"));
  }
}
