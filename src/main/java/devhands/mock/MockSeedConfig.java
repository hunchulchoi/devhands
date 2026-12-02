package devhands.mock;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.codehaus.jackson.map.DeserializationConfig;
import org.codehaus.jackson.map.ObjectMapper;

/** Seed configuration for initializing MockDevEyeServer in-memory state. */
public class MockSeedConfig {

  public static final String DEFAULT_SEED_RESOURCE = "/devhands/mock/default-seed.json";

  private List<UserSeed> users = new ArrayList<UserSeed>();
  private List<RepoSeed> repositories = new ArrayList<RepoSeed>();
  private List<SystemSeed> systems = new ArrayList<SystemSeed>();
  private List<SrSeed> srs = new ArrayList<SrSeed>();
  private List<FileSeed> files = new ArrayList<FileSeed>();

  public static MockSeedConfig load(Path path) throws IOException {
    ObjectMapper mapper = newMapper();
    try (InputStream in = Files.newInputStream(path)) {
      return mapper.readValue(in, MockSeedConfig.class);
    }
  }

  public static MockSeedConfig loadDefault() throws IOException {
    try (InputStream in = MockSeedConfig.class.getResourceAsStream(DEFAULT_SEED_RESOURCE)) {
      if (in == null) {
        return defaultGepsSeed();
      }
      return newMapper().readValue(in, MockSeedConfig.class);
    }
  }

  public static MockSeedConfig defaultGepsSeed() {
    MockSeedConfig cfg = new MockSeedConfig();

    UserSeed dev01 = new UserSeed();
    dev01.setLoginId("dev01");
    dev01.setPassword("secret");
    dev01.setUserId("U001");
    dev01.setUserNm("Developer 01");
    cfg.getUsers().add(dev01);

    UserSeed dev02 = new UserSeed();
    dev02.setLoginId("dev02");
    dev02.setPassword("secret");
    dev02.setUserId("U002");
    dev02.setUserNm("Developer 02");
    cfg.getUsers().add(dev02);

    RepoSeed repoTwp = new RepoSeed();
    repoTwp.setRepoId("REPO_TWP");
    repoTwp.setRepoName("GEPS64_TWP");
    cfg.getRepositories().add(repoTwp);

    RepoSeed repoTwpAdm = new RepoSeed();
    repoTwpAdm.setRepoId("REPO_TWPADM");
    repoTwpAdm.setRepoName("GEPS64_TWPADM");
    cfg.getRepositories().add(repoTwpAdm);

    SystemSeed sysTwp = new SystemSeed();
    sysTwp.setSystemId("SYS_TWP");
    sysTwp.setSystemNm("종합복지포털(TWP)");
    sysTwp.setRepoId("REPO_TWP");
    sysTwp.setObjPath("/geps-twp");
    cfg.getSystems().add(sysTwp);

    SystemSeed sysTwpAdm = new SystemSeed();
    sysTwpAdm.setSystemId("SYS_TWPADM");
    sysTwpAdm.setSystemNm("종합복지포털관리자(TWPADM)");
    sysTwpAdm.setRepoId("REPO_TWPADM");
    sysTwpAdm.setObjPath("/geps-twpadm");
    cfg.getSystems().add(sysTwpAdm);

    SrSeed srTwp = new SrSeed();
    srTwp.setSrId("282");
    srTwp.setTitle("[TWP] Mock 개발 SR");
    srTwp.setSystemId("SYS_TWP");
    srTwp.setSystemNm("종합복지포털(TWP)");
    srTwp.setDevUserId("U001");
    srTwp.setDevStep(true);
    cfg.getSrs().add(srTwp);

    SrSeed srTwpAdm = new SrSeed();
    srTwpAdm.setSrId("283");
    srTwpAdm.setTitle("[TWPADM] Mock 개발 SR");
    srTwpAdm.setSystemId("SYS_TWPADM");
    srTwpAdm.setSystemNm("종합복지포털관리자(TWPADM)");
    srTwpAdm.setDevUserId("U001");
    srTwpAdm.setDevStep(true);
    cfg.getSrs().add(srTwpAdm);

    FileSeed sampleFile = new FileSeed();
    sampleFile.setRepoId("REPO_TWP");
    sampleFile.setVcsPath("/geps-twp/src/main/java/geps/user/bbs/web/UserBbsCtrl.java");
    sampleFile.setContent("package geps.user.bbs.web;\npublic class UserBbsCtrl {}\n");
    cfg.getFiles().add(sampleFile);

    return cfg;
  }

  private static ObjectMapper newMapper() {
    ObjectMapper mapper = new ObjectMapper();
    mapper.configure(DeserializationConfig.Feature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    return mapper;
  }

  public List<UserSeed> getUsers() {
    return users;
  }

  public void setUsers(List<UserSeed> users) {
    this.users = users == null ? new ArrayList<UserSeed>() : users;
  }

  public List<RepoSeed> getRepositories() {
    return repositories;
  }

  public void setRepositories(List<RepoSeed> repositories) {
    this.repositories = repositories == null ? new ArrayList<RepoSeed>() : repositories;
  }

  public List<SystemSeed> getSystems() {
    return systems;
  }

  public void setSystems(List<SystemSeed> systems) {
    this.systems = systems == null ? new ArrayList<SystemSeed>() : systems;
  }

  public List<SrSeed> getSrs() {
    return srs;
  }

  public void setSrs(List<SrSeed> srs) {
    this.srs = srs == null ? new ArrayList<SrSeed>() : srs;
  }

  public List<FileSeed> getFiles() {
    return files;
  }

  public void setFiles(List<FileSeed> files) {
    this.files = files == null ? new ArrayList<FileSeed>() : files;
  }

  public static class UserSeed {
    private String loginId;
    private String password;
    private String userId;
    private String userNm;

    public String getLoginId() {
      return loginId;
    }

    public void setLoginId(String loginId) {
      this.loginId = loginId;
    }

    public String getPassword() {
      return password;
    }

    public void setPassword(String password) {
      this.password = password;
    }

    public String getUserId() {
      return userId;
    }

    public void setUserId(String userId) {
      this.userId = userId;
    }

    public String getUserNm() {
      return userNm;
    }

    public void setUserNm(String userNm) {
      this.userNm = userNm;
    }
  }

  public static class RepoSeed {
    private String repoId;
    private String repoName;

    public String getRepoId() {
      return repoId;
    }

    public void setRepoId(String repoId) {
      this.repoId = repoId;
    }

    public String getRepoName() {
      return repoName;
    }

    public void setRepoName(String repoName) {
      this.repoName = repoName;
    }
  }

  public static class SystemSeed {
    private String systemId;
    private String systemNm;
    private String repoId;
    private String objPath;

    public String getSystemId() {
      return systemId;
    }

    public void setSystemId(String systemId) {
      this.systemId = systemId;
    }

    public String getSystemNm() {
      return systemNm;
    }

    public void setSystemNm(String systemNm) {
      this.systemNm = systemNm;
    }

    public String getRepoId() {
      return repoId;
    }

    public void setRepoId(String repoId) {
      this.repoId = repoId;
    }

    public String getObjPath() {
      return objPath;
    }

    public void setObjPath(String objPath) {
      this.objPath = objPath;
    }
  }

  public static class SrSeed {
    private String srId;
    private String title;
    private String systemId;
    private String systemNm;
    private String devUserId;
    private boolean devStep = true;

    public String getSrId() {
      return srId;
    }

    public void setSrId(String srId) {
      this.srId = srId;
    }

    public String getTitle() {
      return title;
    }

    public void setTitle(String title) {
      this.title = title;
    }

    public String getSystemId() {
      return systemId;
    }

    public void setSystemId(String systemId) {
      this.systemId = systemId;
    }

    public String getSystemNm() {
      return systemNm;
    }

    public void setSystemNm(String systemNm) {
      this.systemNm = systemNm;
    }

    public String getDevUserId() {
      return devUserId;
    }

    public void setDevUserId(String devUserId) {
      this.devUserId = devUserId;
    }

    public boolean isDevStep() {
      return devStep;
    }

    public void setDevStep(boolean devStep) {
      this.devStep = devStep;
    }
  }

  public static class FileSeed {
    private String repoId;
    private String vcsPath;
    private String content = "";

    public String getRepoId() {
      return repoId;
    }

    public void setRepoId(String repoId) {
      this.repoId = repoId;
    }

    public String getVcsPath() {
      return vcsPath;
    }

    public void setVcsPath(String vcsPath) {
      this.vcsPath = vcsPath;
    }

    public String getContent() {
      return content;
    }

    public void setContent(String content) {
      this.content = content == null ? "" : content;
    }
  }
}
