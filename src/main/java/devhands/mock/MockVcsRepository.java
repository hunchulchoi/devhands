package devhands.mock;

import com.deveye.core.data.RepoItem;
import com.deveye.core.data.SCMObjectItem;
import com.deveye.core.data.SCMObjectList;
import com.deveye.core.data.SCMRepository;
import com.deveye.core.data.SCMSystemItem;
import com.deveye.core.data.SRInfo;
import com.deveye.core.data.UserInfo;
import com.deveye.core.server.exception.ObjectAlreadyLockedError;
import com.deveye.core.server.exception.ObjectAlreadyRegistError;
import com.deveye.core.server.exception.ObjectNotLockedError;
import com.deveye.core.server.exception.ObjectNotRegistError;
import com.deveye.core.server.exception.ObjectOthersLockedError;
import com.deveye.core.server.exception.UserLoginInvalidError;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import java.util.zip.CRC32;

/** Thread-safe in-memory VCS repository backing MockDevEyeServer. */
public final class MockVcsRepository {

  public static final int OBJ_TYPE_FOLDER = 0;
  public static final int OBJ_TYPE_FILE = 1;

  private final Path storageDir;
  private final AtomicLong idSeq = new AtomicLong(1000);
  private final Map<String, UserRecord> usersByLogin = new LinkedHashMap<String, UserRecord>();
  private final Map<String, RepoItem> reposById = new LinkedHashMap<String, RepoItem>();
  private final List<SCMSystemItem> systems = new ArrayList<SCMSystemItem>();
  private final List<SRInfo> srs = new ArrayList<SRInfo>();
  private final Map<String, StoredObject> objectsByKey = new LinkedHashMap<String, StoredObject>();

  public MockVcsRepository(MockSeedConfig seed, Path storageDir) {
    this.storageDir = storageDir;
    loadSeed(seed == null ? MockSeedConfig.defaultGepsSeed() : seed);
  }

  private void loadSeed(MockSeedConfig seed) {
    for (MockSeedConfig.UserSeed u : seed.getUsers()) {
      UserInfo info = new UserInfo();
      info.setLoginID(u.getLoginId());
      info.setUserID(u.getUserId() != null ? u.getUserId() : u.getLoginId());
      info.setUserNM(u.getUserNm() != null ? u.getUserNm() : u.getLoginId());
      info.setStatusCode("ACTIVE");
      usersByLogin.put(u.getLoginId(), new UserRecord(info, u.getPassword()));
    }

    for (MockSeedConfig.RepoSeed r : seed.getRepositories()) {
      RepoItem repo = new RepoItem();
      repo.setRepoID(r.getRepoId());
      repo.setRepoName(r.getRepoName() != null ? r.getRepoName() : r.getRepoId());
      repo.setUse(true);
      reposById.put(r.getRepoId(), repo);
    }

    for (MockSeedConfig.SystemSeed s : seed.getSystems()) {
      SCMSystemItem sys = new SCMSystemItem();
      sys.setSystemID(s.getSystemId());
      sys.setSystemNM(s.getSystemNm());
      sys.setSystemNmKO(s.getSystemNm());
      sys.setRepoID(s.getRepoId());
      sys.setObjPath(normalizePath(s.getObjPath()));
      sys.setUse(true);
      systems.add(sys);
    }

    for (MockSeedConfig.SrSeed srSeed : seed.getSrs()) {
      SRInfo sr = new SRInfo();
      sr.setSRID(srSeed.getSrId());
      sr.setTitle(srSeed.getTitle());
      sr.setSystemID(srSeed.getSystemId());
      sr.setSystemNM(srSeed.getSystemNm());
      sr.setDevUserID(srSeed.getDevUserId());
      sr.setDevStep(srSeed.isDevStep());
      srs.add(sr);
    }

    UserInfo seedUser = new UserInfo();
    seedUser.setUserID("SEED");
    seedUser.setLoginID("seed");
    seedUser.setUserNM("Seed");

    for (MockSeedConfig.FileSeed f : seed.getFiles()) {
      String normPath = normalizePath(f.getVcsPath());
      ensureParentDirsInternal(f.getRepoId(), normPath, seedUser);
      byte[] bytes = f.getContent().getBytes(StandardCharsets.UTF_8);
      putFileInternal(f.getRepoId(), normPath, "0", crc32Hex(bytes), "seed", bytes, seedUser);
    }
  }

  public synchronized UserInfo authenticate(String loginId, String password) throws MockScmError {
    UserRecord record = usersByLogin.get(loginId);
    if (record == null || !safeEquals(record.password, password)) {
      throw new MockScmError(UserLoginInvalidError.code, "Invalid login credentials");
    }
    return copyUser(record.userInfo);
  }

  public synchronized ArrayList<SCMSystemItem> listSystems() {
    return new ArrayList<SCMSystemItem>(systems);
  }

  public synchronized ArrayList<SRInfo> listSrs(String systemIdFilter, UserInfo user) {
    ArrayList<SRInfo> out = new ArrayList<SRInfo>();
    boolean hasFilter = systemIdFilter != null && !systemIdFilter.trim().isEmpty();
    for (SRInfo sr : srs) {
      if (hasFilter && !systemIdFilter.trim().equals(sr.getSystemID())) {
        continue;
      }
      if (sr.getDevUserID() != null
          && !sr.getDevUserID().isEmpty()
          && user != null
          && !sr.getDevUserID().equals(user.getUserID())
          && !sr.getDevUserID().equals(user.getLoginID())) {
        continue;
      }
      out.add(sr);
    }
    return out;
  }

  public synchronized SCMRepository getRepository() {
    SCMRepository repo = new SCMRepository();
    repo.setRepoList(new ArrayList<RepoItem>(reposById.values()));
    return repo;
  }

  public synchronized SCMObjectItem getObject(String repoId, String vcsPath) throws MockScmError {
    StoredObject obj = objectsByKey.get(objectKey(repoId, vcsPath));
    if (obj == null) {
      throw new MockScmError(ObjectNotRegistError.code, "Object not registered: " + vcsPath);
    }
    return obj.item;
  }

  public synchronized SCMObjectItem addDir(String repoId, String vcsPath, UserInfo user)
      throws MockScmError {
    String normPath = normalizePath(vcsPath);
    String key = objectKey(repoId, normPath);
    if (objectsByKey.containsKey(key)) {
      throw new MockScmError(
          ObjectAlreadyRegistError.code, "Object already registered: " + normPath);
    }
    SCMObjectItem item = createDirItem(repoId, normPath, user);
    objectsByKey.put(key, new StoredObject(item, new byte[0]));
    return item;
  }

  public synchronized void validateCanAddFile(String repoId, String vcsPath) throws MockScmError {
    String normPath = normalizePath(vcsPath);
    if (objectsByKey.containsKey(objectKey(repoId, normPath))) {
      throw new MockScmError(
          ObjectAlreadyRegistError.code, "Object already registered: " + normPath);
    }
  }

  public synchronized SCMObjectItem addFile(
      String repoId,
      String vcsPath,
      String srid,
      String crc32,
      String comment,
      byte[] content,
      UserInfo user)
      throws MockScmError, IOException {
    String normPath = normalizePath(vcsPath);
    validateCanAddFile(repoId, normPath);
    ensureParentDirsInternal(repoId, normPath, user);
    String checksum =
        (crc32 == null || crc32.trim().isEmpty()) ? crc32Hex(content) : crc32.trim();
    StoredObject stored =
        putFileInternal(repoId, normPath, srid, checksum, comment, content, user);
    persistIfEnabled(repoId, normPath, content);
    return stored.item;
  }

  public synchronized SCMObjectItem lock(String repoId, String vcsPath, String srid, UserInfo user)
      throws MockScmError {
    String normPath = normalizePath(vcsPath);
    StoredObject stored = objectsByKey.get(objectKey(repoId, normPath));
    if (stored == null) {
      throw new MockScmError(ObjectNotRegistError.code, "Object not registered: " + normPath);
    }
    String existingLock = stored.item.getLockUserID();
    if (existingLock != null && !existingLock.isEmpty()) {
      if (existingLock.equals(user.getUserID())) {
        throw new MockScmError(ObjectAlreadyLockedError.code, "Object already locked: " + normPath);
      }
      throw new MockScmError(
          ObjectOthersLockedError.code, "Object locked by another user: " + existingLock);
    }
    stored.item.setLockUserID(user.getUserID());
    stored.item.setLockUserNM(user.getUserNM());
    stored.item.setLockDate(new Date());
    if (srid != null && !srid.trim().isEmpty() && !"0".equals(srid.trim())) {
      stored.item.setWorkSRID(srid.trim());
    }
    return stored.item;
  }

  public synchronized void validateCanCommit(String repoId, String vcsPath, UserInfo user)
      throws MockScmError {
    String normPath = normalizePath(vcsPath);
    StoredObject stored = objectsByKey.get(objectKey(repoId, normPath));
    if (stored == null) {
      throw new MockScmError(ObjectNotRegistError.code, "Object not registered: " + normPath);
    }
    String existingLock = stored.item.getLockUserID();
    if (existingLock == null || existingLock.isEmpty()) {
      throw new MockScmError(ObjectNotLockedError.code, "Object is not locked: " + normPath);
    }
    if (!existingLock.equals(user.getUserID())) {
      throw new MockScmError(
          ObjectOthersLockedError.code, "Object locked by another user: " + existingLock);
    }
  }

  public synchronized SCMObjectItem commit(
      String repoId,
      String vcsPath,
      String srid,
      String crc32,
      String comment,
      byte[] content,
      UserInfo user)
      throws MockScmError, IOException {
    String normPath = normalizePath(vcsPath);
    validateCanCommit(repoId, normPath, user);
    StoredObject stored = objectsByKey.get(objectKey(repoId, normPath));
    stored.content = content == null ? new byte[0] : content.clone();
    stored.lastComment = comment == null ? "" : comment;
    stored.commitCount++;

    SCMObjectItem item = stored.item;
    long nextVer = item.getVersion() + 1;
    item.setVersion(nextVer);
    item.setLastVerID(nextVer);
    item.setDevVerID(nextVer);
    item.setFileSize(stored.content.length);
    item.setCheckSum(
        (crc32 == null || crc32.trim().isEmpty()) ? crc32Hex(stored.content) : crc32.trim());
    item.setChangeDate(new Date());
    item.setChangeUserID(user.getUserID());
    item.setChangeUserNM(user.getUserNM());
    if (srid != null && !srid.trim().isEmpty()) {
      item.setWorkSRID(srid.trim());
    }
    persistIfEnabled(repoId, normPath, stored.content);
    return item;
  }

  public synchronized SCMObjectItem unlock(String repoId, String vcsPath, UserInfo user)
      throws MockScmError {
    String normPath = normalizePath(vcsPath);
    StoredObject stored = objectsByKey.get(objectKey(repoId, normPath));
    if (stored == null) {
      throw new MockScmError(ObjectNotRegistError.code, "Object not registered: " + normPath);
    }
    String existingLock = stored.item.getLockUserID();
    if (existingLock == null || existingLock.isEmpty()) {
      throw new MockScmError(ObjectNotLockedError.code, "Object is not locked: " + normPath);
    }
    if (!existingLock.equals(user.getUserID())) {
      throw new MockScmError(
          ObjectOthersLockedError.code, "Object locked by another user: " + existingLock);
    }
    stored.item.setLockUserID("");
    stored.item.setLockUserNM("");
    stored.item.setLockDate(null);
    return stored.item;
  }

  public synchronized SCMObjectList listObjects(
      String repoId, String basePath, boolean recursive) {
    String normBase = normalizePath(basePath);
    String prefix = "/".equals(normBase) ? "/" : normBase + "/";
    SCMObjectList list = new SCMObjectList();
    for (StoredObject stored : objectsByKey.values()) {
      if (!repoId.equals(stored.item.getRepoID())) {
        continue;
      }
      String p = stored.item.getObjPath();
      if (!p.startsWith(prefix) || p.equals(normBase)) {
        continue;
      }
      if (!recursive) {
        String rel = p.substring(prefix.length());
        if (rel.indexOf('/') >= 0) {
          continue;
        }
      }
      list.add(stored.item);
    }
    return list;
  }

  public synchronized byte[] getFileBytes(String repoId, String vcsPath) throws MockScmError {
    String normPath = normalizePath(vcsPath);
    StoredObject stored = objectsByKey.get(objectKey(repoId, normPath));
    if (stored == null || stored.item.isFolder()) {
      throw new MockScmError(ObjectNotRegistError.code, "File not registered: " + normPath);
    }
    return stored.content.clone();
  }

  // ---- Test & inspection helpers ----

  public synchronized String getFileContentUtf8(String repoId, String vcsPath) {
    StoredObject stored = objectsByKey.get(objectKey(repoId, vcsPath));
    if (stored == null) {
      return null;
    }
    return new String(stored.content, StandardCharsets.UTF_8);
  }

  public synchronized String getLastComment(String repoId, String vcsPath) {
    StoredObject stored = objectsByKey.get(objectKey(repoId, vcsPath));
    return stored == null ? null : stored.lastComment;
  }

  public synchronized int getCommitCount(String repoId, String vcsPath) {
    StoredObject stored = objectsByKey.get(objectKey(repoId, vcsPath));
    return stored == null ? 0 : stored.commitCount;
  }

  public synchronized boolean hasObject(String repoId, String vcsPath) {
    return objectsByKey.containsKey(objectKey(repoId, vcsPath));
  }

  public synchronized List<String> listAllPaths(String repoId) {
    List<String> paths = new ArrayList<String>();
    for (StoredObject stored : objectsByKey.values()) {
      if (repoId.equals(stored.item.getRepoID())) {
        paths.add(stored.item.getObjPath());
      }
    }
    Collections.sort(paths);
    return paths;
  }

  // ---- Internal helpers ----

  private void ensureParentDirsInternal(String repoId, String normFilePath, UserInfo user) {
    String parent = parentPath(normFilePath);
    List<String> missing = new ArrayList<String>();
    while (parent != null && !"/".equals(parent)) {
      String key = objectKey(repoId, parent);
      if (objectsByKey.containsKey(key)) {
        break;
      }
      missing.add(parent);
      parent = parentPath(parent);
    }
    for (int i = missing.size() - 1; i >= 0; i--) {
      String dir = missing.get(i);
      objectsByKey.put(
          objectKey(repoId, dir), new StoredObject(createDirItem(repoId, dir, user), new byte[0]));
    }
  }

  private StoredObject putFileInternal(
      String repoId,
      String normPath,
      String srid,
      String crc32,
      String comment,
      byte[] content,
      UserInfo user) {
    SCMObjectItem item = new SCMObjectItem();
    item.setObjID(String.valueOf(idSeq.incrementAndGet()));
    item.setRepoID(repoId);
    item.setObjPath(normPath);
    item.setObjName(fileName(normPath));
    item.setObjExt(fileExt(item.getObjName()));
    item.setObjType(OBJ_TYPE_FILE);
    item.setVersion(1L);
    item.setLastVerID(1L);
    item.setDevVerID(1L);
    item.setFileSize(content.length);
    item.setCheckSum(crc32);
    item.setCreateDate(new Date());
    item.setCreateUserID(user.getUserID());
    item.setChangeDate(new Date());
    item.setChangeUserID(user.getUserID());
    item.setChangeUserNM(user.getUserNM());
    item.setWorkSRID(srid == null ? "0" : srid);
    item.setLockUserID("");
    item.setLockUserNM("");

    StoredObject stored = new StoredObject(item, content.clone());
    stored.lastComment = comment == null ? "" : comment;
    stored.commitCount = 1;
    objectsByKey.put(objectKey(repoId, normPath), stored);
    return stored;
  }

  private SCMObjectItem createDirItem(String repoId, String normPath, UserInfo user) {
    SCMObjectItem item = new SCMObjectItem();
    item.setObjID(String.valueOf(idSeq.incrementAndGet()));
    item.setRepoID(repoId);
    item.setObjPath(normPath);
    item.setObjName(fileName(normPath));
    item.setObjExt("");
    item.setObjType(OBJ_TYPE_FOLDER);
    item.setVersion(1L);
    item.setLastVerID(1L);
    item.setCreateDate(new Date());
    item.setCreateUserID(user.getUserID());
    item.setChangeDate(new Date());
    item.setChangeUserID(user.getUserID());
    item.setChangeUserNM(user.getUserNM());
    item.setLockUserID("");
    item.setLockUserNM("");
    return item;
  }

  private void persistIfEnabled(String repoId, String normPath, byte[] content) throws IOException {
    if (storageDir == null) {
      return;
    }
    String rel = normPath.startsWith("/") ? normPath.substring(1) : normPath;
    Path target = storageDir.resolve(repoId).resolve(rel).normalize();
    Path parent = target.getParent();
    if (parent != null) {
      Files.createDirectories(parent);
    }
    Files.write(target, content);
  }

  static String normalizePath(String path) {
    if (path == null || path.trim().isEmpty()) {
      return "/";
    }
    String p = path.replace('\\', '/').trim();
    while (p.contains("//")) {
      p = p.replace("//", "/");
    }
    if (!p.startsWith("/")) {
      p = "/" + p;
    }
    if (p.length() > 1 && p.endsWith("/")) {
      p = p.substring(0, p.length() - 1);
    }
    return p;
  }

  private static String objectKey(String repoId, String vcsPath) {
    return (repoId == null ? "" : repoId.trim()) + ":" + normalizePath(vcsPath);
  }

  private static String parentPath(String normPath) {
    int idx = normPath.lastIndexOf('/');
    if (idx <= 0) {
      return "/";
    }
    return normPath.substring(0, idx);
  }

  private static String fileName(String normPath) {
    int idx = normPath.lastIndexOf('/');
    return idx < 0 ? normPath : normPath.substring(idx + 1);
  }

  private static String fileExt(String name) {
    int idx = name.lastIndexOf('.');
    return (idx <= 0 || idx == name.length() - 1) ? "" : name.substring(idx + 1);
  }

  private static String crc32Hex(byte[] bytes) {
    CRC32 crc = new CRC32();
    crc.update(bytes);
    return Long.toHexString(crc.getValue());
  }

  private static boolean safeEquals(String a, String b) {
    return a == null ? b == null : a.equals(b);
  }

  private static UserInfo copyUser(UserInfo src) {
    UserInfo copy = new UserInfo();
    copy.setUserID(src.getUserID());
    copy.setLoginID(src.getLoginID());
    copy.setUserNM(src.getUserNM());
    copy.setOrgnztID(src.getOrgnztID());
    copy.setStatusCode(src.getStatusCode());
    copy.setUserType(src.getUserType());
    return copy;
  }

  private static final class UserRecord {
    final UserInfo userInfo;
    final String password;

    UserRecord(UserInfo userInfo, String password) {
      this.userInfo = userInfo;
      this.password = password;
    }
  }

  private static final class StoredObject {
    final SCMObjectItem item;
    byte[] content;
    String lastComment = "";
    int commitCount;

    StoredObject(SCMObjectItem item, byte[] content) {
      this.item = item;
      this.content = content;
    }
  }
}
