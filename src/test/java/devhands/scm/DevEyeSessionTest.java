package devhands.scm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.deveye.client.vcs.VcsClient;
import com.deveye.core.data.SCMObjectItem;
import com.deveye.core.data.UserInfo;
import com.deveye.core.exception.SCMException;
import com.deveye.core.server.exception.ObjectNotRegistError;
import devhands.model.ProjectConfig;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DevEyeSessionTest {

  @TempDir Path tempDir;

  private static ProjectConfig sampleConfig() {
    return new ProjectConfig(
        "twp",
        "scm.example.local",
        5231,
        "devuser",
        "REPO_TWP",
        "/vcs/root",
        "",
        Collections.<ProjectConfig.Mapping>emptyList());
  }

  @Test
  void openCheckoutCheckinAndCloseLifecycle() throws Exception {
    final RecordingVcsClient fakeClient = new RecordingVcsClient();
    Path localFile = tempDir.resolve("UserBbsCtrl.java");
    Files.write(localFile, "class UserBbsCtrl {}".getBytes(StandardCharsets.UTF_8));

    DevEyeOps session =
        DevEyeSession.open(
            sampleConfig(),
            "s3cr3t",
            new DevEyeSession.ClientFactory() {
              @Override
              public VcsClient create() {
                return fakeClient;
              }
            });

    try {
      session.checkout("/vcs/root/twp/main/java/UserBbsCtrl.java");
      session.checkin(
          localFile,
          "/vcs/root/twp/main/java/UserBbsCtrl.java",
          "282",
          "[282] System.out 삭제");
    } finally {
      session.close();
      session.close(); // idempotent second close
    }

    String expectedLocal = localFile.toAbsolutePath().toString();
    assertEquals(
        Arrays.asList(
            "connect:scm.example.local:5231",
            "LOGIN:devuser:s3cr3t",
            "LOCK:REPO_TWP:/vcs/root/twp/main/java/UserBbsCtrl.java:0",
            "COMMIT:"
                + expectedLocal
                + ":REPO_TWP:/vcs/root/twp/main/java/UserBbsCtrl.java:282:false:[282] System.out 삭제",
            "LOGOUT",
            "disconnect"),
        fakeClient.calls);
  }

  @Test
  void checkinDefaultsBlankSridToZeroAndNullCommentToEmpty() throws Exception {
    final RecordingVcsClient fakeClient = new RecordingVcsClient();
    Path localFile = tempDir.resolve("A.java");
    Files.write(localFile, "class A {}".getBytes(StandardCharsets.UTF_8));

    try (DevEyeOps session =
        DevEyeSession.open(
            sampleConfig(),
            "pw",
            new DevEyeSession.ClientFactory() {
              @Override
              public VcsClient create() {
                return fakeClient;
              }
            })) {
      session.checkin(localFile, "/vcs/root/twp/A.java", "   ", null);
    }

    String expectedLocal = localFile.toAbsolutePath().toString();
    assertTrue(
        fakeClient.calls.contains(
            "COMMIT:" + expectedLocal + ":REPO_TWP:/vcs/root/twp/A.java:0:false:"));
  }

  @Test
  void addCreatesMissingParentDirsTopDownAndCachesKnownDirs() throws Exception {
    final RecordingVcsClient fakeClient = new RecordingVcsClient();
    fakeClient.existingPaths.add("/vcs/root/twp/main/java");

    Path file1 = tempDir.resolve("NewOne.java");
    Path file2 = tempDir.resolve("NewTwo.java");
    Files.write(file1, "class NewOne {}".getBytes(StandardCharsets.UTF_8));
    Files.write(file2, "class NewTwo {}".getBytes(StandardCharsets.UTF_8));

    try (DevEyeOps session =
        DevEyeSession.open(
            sampleConfig(),
            "pw",
            new DevEyeSession.ClientFactory() {
              @Override
              public VcsClient create() {
                return fakeClient;
              }
            })) {
      session.add(
          file1,
          "/vcs/root/twp/main/java/geps/newpkg/NewOne.java",
          "282",
          "[282] 신규 추가 1");
      session.add(
          file2,
          "/vcs/root/twp/main/java/geps/newpkg/NewTwo.java",
          "",
          "[282] 신규 추가 2");
    }

    assertEquals(
        Arrays.asList(
            "connect:scm.example.local:5231",
            "LOGIN:devuser:pw",
            "getSCMObjectByPath:REPO_TWP:/vcs/root/twp/main/java/geps/newpkg",
            "getSCMObjectByPath:REPO_TWP:/vcs/root/twp/main/java/geps",
            "getSCMObjectByPath:REPO_TWP:/vcs/root/twp/main/java",
            "ADDDIR:REPO_TWP:/vcs/root/twp/main/java/geps",
            "ADDDIR:REPO_TWP:/vcs/root/twp/main/java/geps/newpkg",
            "ADDFILE:"
                + file1.toAbsolutePath()
                + ":REPO_TWP:/vcs/root/twp/main/java/geps/newpkg/NewOne.java:282:[282] 신규 추가 1",
            "ADDFILE:"
                + file2.toAbsolutePath()
                + ":REPO_TWP:/vcs/root/twp/main/java/geps/newpkg/NewTwo.java:0:[282] 신규 추가 2",
            "LOGOUT",
            "disconnect"),
        fakeClient.calls);
  }

  @Test
  void existsReturnsTrueWhenFoundFalseWhen630AndRethrowsOtherScmErrors() throws Exception {
    final RecordingVcsClient fakeClient = new RecordingVcsClient();
    fakeClient.existingPaths.add("/vcs/root/twp/Existing.java");
    fakeClient.errorByPath.add("/vcs/root/twp/Forbidden.java");

    try (DevEyeOps session =
        DevEyeSession.open(
            sampleConfig(),
            "pw",
            new DevEyeSession.ClientFactory() {
              @Override
              public VcsClient create() {
                return fakeClient;
              }
            })) {
      assertTrue(session.exists("/vcs/root/twp/Existing.java"));
      assertFalse(session.exists("/vcs/root/twp/Missing.java"));
      SCMException ex =
          assertThrows(SCMException.class, () -> session.exists("/vcs/root/twp/Forbidden.java"));
      assertEquals(620, ex.getErrorCode());
    }

    assertTrue(
        DevEyeSession.isNotRegistered(
            new SCMException(ObjectNotRegistError.code, "Resource is not Registered.")));
    assertFalse(DevEyeSession.isNotRegistered(new SCMException(620, "No permission")));
    assertFalse(DevEyeSession.isNotRegistered(new IOException("net")));
  }

  @Test
  void missingLocalFileFailsBeforeRemoteCalls() throws Exception {
    final RecordingVcsClient fakeClient = new RecordingVcsClient();
    Path missing = tempDir.resolve("DoesNotExist.java");

    try (DevEyeOps session =
        DevEyeSession.open(
            sampleConfig(),
            "pw",
            new DevEyeSession.ClientFactory() {
              @Override
              public VcsClient create() {
                return fakeClient;
              }
            })) {
      assertThrows(
          FileNotFoundException.class,
          () -> session.checkin(missing, "/vcs/root/twp/DoesNotExist.java", "0", "msg"));
      assertThrows(
          FileNotFoundException.class,
          () -> session.add(missing, "/vcs/root/twp/DoesNotExist.java", "0", "msg"));
    }

    assertEquals(
        Arrays.asList("connect:scm.example.local:5231", "LOGIN:devuser:pw", "LOGOUT", "disconnect"),
        fakeClient.calls);
  }

  @Test
  void openDisconnectsWhenLoginFails() throws Exception {
    final RecordingVcsClient fakeClient = new RecordingVcsClient();
    final SCMException loginError = new SCMException(530, "LoginID or Password is Invalid.");
    fakeClient.loginFailure = loginError;

    SCMException thrown =
        assertThrows(
            SCMException.class,
            () ->
                DevEyeSession.open(
                    sampleConfig(),
                    "badpw",
                    new DevEyeSession.ClientFactory() {
                      @Override
                      public VcsClient create() {
                        return fakeClient;
                      }
                    }));

    assertSame(loginError, thrown);
    assertEquals(
        Arrays.asList("connect:scm.example.local:5231", "LOGIN:devuser:badpw", "disconnect"),
        fakeClient.calls);
  }

  @Test
  void operationsAfterCloseThrowIllegalStateException() throws Exception {
    final RecordingVcsClient fakeClient = new RecordingVcsClient();
    DevEyeOps session =
        DevEyeSession.open(
            sampleConfig(),
            "pw",
            new DevEyeSession.ClientFactory() {
              @Override
              public VcsClient create() {
                return fakeClient;
              }
            });
    session.close();

    assertThrows(IllegalStateException.class, () -> session.checkout("/vcs/root/twp/A.java"));
  }

  @Test
  void listMyDevSrsFiltersDevStepOnly() throws Exception {
    final RecordingVcsClient fakeClient = new RecordingVcsClient();
    fakeClient.mySrs.add(sr("282", "dev one", true, "SYS1", "System One"));
    fakeClient.mySrs.add(sr("283", "not dev", false, "SYS1", "System One"));
    fakeClient.mySrs.add(sr("284", "dev two", true, "SYS2", "System Two"));

    DevEyeOps session =
        DevEyeSession.open(
            sampleConfig(),
            "pw",
            new DevEyeSession.ClientFactory() {
              @Override
              public VcsClient create() {
                return fakeClient;
              }
            });

    List<SrSummary> srs = session.listMyDevSrs();
    session.close();

    assertEquals(2, srs.size());
    assertEquals("282", srs.get(0).getSrid());
    assertEquals("dev one", srs.get(0).getTitle());
    assertEquals("SYS1", srs.get(0).getSystemId());
    assertEquals("System One", srs.get(0).getSystemNm());
    assertEquals("284", srs.get(1).getSrid());
  }

  @Test
  void listMyDevSrsFiltersByRepoSystemId() throws Exception {
    final RecordingVcsClient fakeClient = new RecordingVcsClient();
    fakeClient.mySystems.add(system("SYS_TWP", "종합복지포털(TWP)", "REPO_TWP"));
    fakeClient.mySystems.add(system("SYS_ADM", "종합복지포털관리자(TWPADM)", "REPO_ADM"));
    fakeClient.srsBySystemId.put(
        "SYS_TWP",
        new ArrayList<com.deveye.core.data.SRInfo>(
            Arrays.asList(sr("SCM2612-00024", "스키캠프", true, "SYS_TWP", "종합복지포털(TWP)"))));
    fakeClient.srsBySystemId.put(
        "SYS_ADM",
        new ArrayList<com.deveye.core.data.SRInfo>(
            Arrays.asList(
                sr("SCM2612-00025", "스키캠프", true, "SYS_ADM", "종합복지포털관리자(TWPADM)"))));
    // unfiltered dump still has both — must not use this when system match exists
    fakeClient.mySrs.addAll(fakeClient.srsBySystemId.get("SYS_TWP"));
    fakeClient.mySrs.addAll(fakeClient.srsBySystemId.get("SYS_ADM"));

    DevEyeOps session =
        DevEyeSession.open(
            sampleConfig(),
            "pw",
            new DevEyeSession.ClientFactory() {
              @Override
              public VcsClient create() {
                return fakeClient;
              }
            });

    List<SrSummary> srs = session.listMyDevSrs();
    session.close();

    assertEquals(1, srs.size());
    assertEquals("SCM2612-00024", srs.get(0).getSrid());
    assertTrue(fakeClient.calls.contains("getSCMMySRList:SYS_TWP"));
    assertFalse(fakeClient.calls.contains("getSCMMySRList:SYS_ADM"));
  }

  @Test
  void listMyDevSrsSoftFiltersByProjectKeyInSystemNmWhenNoRepoMatch() throws Exception {
    final RecordingVcsClient fakeClient = new RecordingVcsClient();
    // systems exist but none match REPO_TWP
    fakeClient.mySystems.add(system("SYS_OTHER", "Other", "REPO_OTHER"));
    fakeClient.mySrs.add(sr("SCM2612-00024", "스키캠프", true, "SYS_TWP", "종합복지포털(TWP)"));
    fakeClient.mySrs.add(sr("SCM2612-00025", "스키캠프", true, "SYS_ADM", "종합복지포털관리자(TWPADM)"));

    DevEyeOps session =
        DevEyeSession.open(
            sampleConfig(),
            "pw",
            new DevEyeSession.ClientFactory() {
              @Override
              public VcsClient create() {
                return fakeClient;
              }
            });

    List<SrSummary> srs = session.listMyDevSrs();
    session.close();

    assertEquals(1, srs.size());
    assertEquals("SCM2612-00024", srs.get(0).getSrid());
  }

  private static com.deveye.core.data.SRInfo sr(
      String id, String title, boolean dev, String sysId, String sysNm) {
    com.deveye.core.data.SRInfo info = new com.deveye.core.data.SRInfo();
    info.setSRID(id);
    info.setTitle(title);
    info.setDevStep(dev);
    info.setSystemID(sysId);
    info.setSystemNM(sysNm);
    return info;
  }

  private static com.deveye.core.data.SCMSystemItem system(
      String systemId, String systemNm, String repoId) {
    com.deveye.core.data.SCMSystemItem item = new com.deveye.core.data.SCMSystemItem();
    item.setSystemID(systemId);
    item.setSystemNM(systemNm);
    item.setRepoID(repoId);
    return item;
  }

  private static final class RecordingVcsClient extends VcsClient {
    final List<String> calls = new ArrayList<String>();
    final Set<String> existingPaths = new HashSet<String>();
    final Set<String> errorByPath = new HashSet<String>();
    Exception loginFailure;
    final ArrayList<com.deveye.core.data.SRInfo> mySrs =
        new ArrayList<com.deveye.core.data.SRInfo>();
    final ArrayList<com.deveye.core.data.SCMSystemItem> mySystems =
        new ArrayList<com.deveye.core.data.SCMSystemItem>();
    final java.util.Map<String, ArrayList<com.deveye.core.data.SRInfo>> srsBySystemId =
        new java.util.HashMap<String, ArrayList<com.deveye.core.data.SRInfo>>();

    @Override
    public ArrayList<com.deveye.core.data.SRInfo> getSCMMySRList() {
      calls.add("getSCMMySRList");
      return mySrs;
    }

    @Override
    public ArrayList<com.deveye.core.data.SRInfo> getSCMMySRList(String systemId) {
      calls.add("getSCMMySRList:" + systemId);
      ArrayList<com.deveye.core.data.SRInfo> bySys = srsBySystemId.get(systemId);
      return bySys != null ? bySys : new ArrayList<com.deveye.core.data.SRInfo>();
    }

    @Override
    public ArrayList<com.deveye.core.data.SCMSystemItem> getMySystemList() {
      calls.add("getMySystemList");
      return mySystems;
    }

    RecordingVcsClient() throws IOException {
      super(System.getProperty("java.io.tmpdir"));
    }

    @Override
    public void connect(String hostname, int port) {
      calls.add("connect:" + hostname + ":" + port);
    }

    @Override
    public UserInfo LOGIN(String username, String password) throws Exception {
      calls.add("LOGIN:" + username + ":" + password);
      if (loginFailure != null) {
        throw loginFailure;
      }
      UserInfo info = new UserInfo();
      info.setUserID(username);
      return info;
    }

    @Override
    public void LOGOUT() {
      calls.add("LOGOUT");
    }

    @Override
    public void disconnect() {
      calls.add("disconnect");
    }

    @Override
    public SCMObjectItem LOCK(String repoID, String objPath, String srid) {
      calls.add("LOCK:" + repoID + ":" + objPath + ":" + srid);
      return new SCMObjectItem();
    }

    @Override
    public SCMObjectItem COMMIT(
        String srcFile,
        String repoID,
        String targetFile,
        String srID,
        boolean isKeepLocked,
        String comment) {
      calls.add(
          "COMMIT:"
              + srcFile
              + ":"
              + repoID
              + ":"
              + targetFile
              + ":"
              + srID
              + ":"
              + isKeepLocked
              + ":"
              + comment);
      return new SCMObjectItem();
    }

    @Override
    public SCMObjectItem ADDDIR(String repoID, String objPath) {
      calls.add("ADDDIR:" + repoID + ":" + objPath);
      existingPaths.add(objPath);
      return new SCMObjectItem();
    }

    @Override
    public SCMObjectItem ADDFILE(
        String srcFile, String repoID, String targetFile, String srID, String comment) {
      calls.add(
          "ADDFILE:"
              + srcFile
              + ":"
              + repoID
              + ":"
              + targetFile
              + ":"
              + srID
              + ":"
              + comment);
      existingPaths.add(targetFile);
      return new SCMObjectItem();
    }

    @Override
    public SCMObjectItem getSCMObjectByPath(String repoID, String objPath) throws Exception {
      calls.add("getSCMObjectByPath:" + repoID + ":" + objPath);
      if (errorByPath.contains(objPath)) {
        throw new SCMException(620, "Don't have Read Permissions.");
      }
      if (!existingPaths.contains(objPath)) {
        throw new SCMException(ObjectNotRegistError.code, "Resource is not Registered.");
      }
      SCMObjectItem item = new SCMObjectItem();
      item.setObjPath(objPath);
      return item;
    }
  }
}
