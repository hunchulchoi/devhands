package devhands.scm;

import com.deveye.client.vcs.VcsClient;
import com.deveye.core.data.SCMObjectItem;
import com.deveye.core.data.SRInfo;
import com.deveye.core.exception.SCMException;
import com.deveye.core.server.exception.ObjectAlreadyRegistError;
import com.deveye.core.server.exception.ObjectNotRegistError;
import devhands.model.ProjectConfig;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

public final class DevEyeSession implements DevEyeOps {

  public static final String DEFAULT_SRID = "0";
  private static final int CONNECT_TIMEOUT_MS = 30000;
  private static final int DEFAULT_TIMEOUT_MS = 120000;

  public interface ClientFactory {
    VcsClient create() throws IOException;
  }

  private static final ClientFactory DEFAULT_CLIENT_FACTORY =
      new ClientFactory() {
        @Override
        public VcsClient create() throws IOException {
          VcsClient client = new VcsClient(System.getProperty("java.io.tmpdir"));
          client.setConnectTimeout(CONNECT_TIMEOUT_MS);
          client.setDefaultTimeout(DEFAULT_TIMEOUT_MS);
          return client;
        }
      };

  private final ProjectConfig config;
  private final VcsClient client;
  private final String normalizedMountPoint;
  private final Set<String> knownRemoteDirs = new HashSet<String>();
  private boolean closed;

  private DevEyeSession(ProjectConfig config, VcsClient client) {
    this.config = config;
    this.client = client;
    this.normalizedMountPoint = normalizeMountPoint(config.getRemoteMountPoint());
  }

  public static DevEyeSession open(ProjectConfig config, String password) throws Exception {
    return open(config, password, DEFAULT_CLIENT_FACTORY);
  }

  public static DevEyeSession open(
      ProjectConfig config, String password, ClientFactory clientFactory) throws Exception {
    Objects.requireNonNull(config, "config must not be null");
    Objects.requireNonNull(password, "password must not be null");
    Objects.requireNonNull(clientFactory, "clientFactory must not be null");

    VcsClient client = clientFactory.create();
    try {
      client.connect(config.getServer(), config.getPort());
      client.LOGIN(config.getLoginId(), password);
      return new DevEyeSession(config, client);
    } catch (Exception e) {
      cleanupFailedOpen(client);
      throw e;
    }
  }

  public static boolean isNotRegistered(Throwable error) {
    return error instanceof SCMException
        && ((SCMException) error).getErrorCode() == ObjectNotRegistError.code;
  }

  public ProjectConfig getConfig() {
    return config;
  }

  @Override
  public void checkout(String vcsPath) throws Exception {
    ensureOpen();
    String targetPath = normalizeVcsFilePath(vcsPath);
    client.LOCK(config.getRepositoryId(), targetPath, DEFAULT_SRID);
  }

  @Override
  public void checkin(Path localFile, String vcsPath, String srid, String comment)
      throws Exception {
    ensureOpen();
    String srcFile = requireExistingLocalFile(localFile);
    String targetPath = normalizeVcsFilePath(vcsPath);
    String workSrid = normalizeSrid(srid);
    String safeComment = comment == null ? "" : comment;
    client.COMMIT(srcFile, config.getRepositoryId(), targetPath, workSrid, false, safeComment);
  }

  @Override
  public void add(Path localFile, String vcsPath, String srid, String comment) throws Exception {
    ensureOpen();
    String srcFile = requireExistingLocalFile(localFile);
    String targetPath = normalizeVcsFilePath(vcsPath);
    String workSrid = normalizeSrid(srid);
    String safeComment = comment == null ? "" : comment;
    ensureParentDirs(targetPath);
    client.ADDFILE(srcFile, config.getRepositoryId(), targetPath, workSrid, safeComment);
  }

  @Override
  public boolean exists(String vcsPath) throws Exception {
    ensureOpen();
    String targetPath = normalizeVcsObjectPath(vcsPath);
    try {
      SCMObjectItem item = client.getSCMObjectByPath(config.getRepositoryId(), targetPath);
      return item != null;
    } catch (SCMException e) {
      if (e.getErrorCode() == ObjectNotRegistError.code) {
        return false;
      }
      throw e;
    }
  }

  @Override
  public List<SrSummary> listMyDevSrs() throws Exception {
    ensureOpen();
    List<String> systemIds = systemIdsForRepository();
    List<SRInfo> raw;
    if (!systemIds.isEmpty()) {
      raw = new ArrayList<SRInfo>();
      for (String systemId : systemIds) {
        List<SRInfo> part = client.getSCMMySRList(systemId);
        if (part != null) {
          raw.addAll(part);
        }
      }
    } else {
      raw = client.getSCMMySRList();
    }

    List<SrSummary> result = new ArrayList<SrSummary>();
    if (raw == null) {
      return result;
    }
    for (SRInfo info : raw) {
      if (info != null && info.isDevStep()) {
        result.add(
            new SrSummary(info.getSRID(), info.getTitle(), info.getSystemID(), info.getSystemNM()));
      }
    }

    // Soft filter when repo→system mapping missing: keep SRs whose systemNm has "(projectKey)".
    // Avoids TWP matching TWPADM (paren token, not substring).
    if (systemIds.isEmpty()) {
      List<SrSummary> soft = filterByProjectKeyToken(result, config.getProjectName());
      if (!soft.isEmpty()) {
        return soft;
      }
    }
    return result;
  }

  private List<String> systemIdsForRepository() throws Exception {
    List<String> ids = new ArrayList<String>();
    ArrayList<com.deveye.core.data.SCMSystemItem> systems = client.getMySystemList();
    if (systems == null) {
      return ids;
    }
    String repoId = config.getRepositoryId();
    for (com.deveye.core.data.SCMSystemItem system : systems) {
      if (system == null) {
        continue;
      }
      String sysRepo = system.getRepoID();
      String sysId = system.getSystemID();
      if (sysId != null
          && !sysId.trim().isEmpty()
          && repoId != null
          && repoId.equals(sysRepo)) {
        ids.add(sysId.trim());
      }
    }
    return ids;
  }

  static List<SrSummary> filterByProjectKeyToken(List<SrSummary> srs, String projectKey) {
    if (srs == null || srs.isEmpty() || projectKey == null || projectKey.trim().isEmpty()) {
      return Collections.emptyList();
    }
    String token = "(" + projectKey.trim() + ")";
    List<SrSummary> matched = new ArrayList<SrSummary>();
    for (SrSummary sr : srs) {
      if (containsIgnoreCase(sr.getSystemNm(), token)) {
        matched.add(sr);
      }
    }
    return matched;
  }

  private static boolean containsIgnoreCase(String haystack, String needle) {
    if (haystack == null || needle == null || needle.isEmpty()) {
      return false;
    }
    return indexOfIgnoreCase(haystack, needle) >= 0;
  }

  private static int indexOfIgnoreCase(String haystack, String needle) {
    final int len = needle.length();
    final int max = haystack.length() - len;
    for (int i = 0; i <= max; i++) {
      if (haystack.regionMatches(true, i, needle, 0, len)) {
        return i;
      }
    }
    return -1;
  }

  @Override
  public void close() {
    if (closed) {
      return;
    }
    closed = true;
    try {
      client.LOGOUT();
    } catch (Exception ignored) {
      // Best-effort LOGOUT before socket disconnect
    } finally {
      try {
        client.disconnect();
      } catch (Exception ignored) {
        // Best-effort socket disconnect
      }
    }
  }

  private void ensureParentDirs(String normalizedFilePath) throws Exception {
    String current = parentVcsPath(normalizedFilePath);
    List<String> missingDirs = new ArrayList<String>();

    while (current != null
        && !"/".equals(current)
        && !current.equals(normalizedMountPoint)
        && !knownRemoteDirs.contains(current)) {
      if (exists(current)) {
        knownRemoteDirs.add(current);
        break;
      }
      missingDirs.add(current);
      current = parentVcsPath(current);
    }

    for (int i = missingDirs.size() - 1; i >= 0; i--) {
      String dirPath = missingDirs.get(i);
      try {
        client.ADDDIR(config.getRepositoryId(), dirPath);
      } catch (SCMException e) {
        if (e.getErrorCode() != ObjectAlreadyRegistError.code) {
          throw e;
        }
      }
      knownRemoteDirs.add(dirPath);
    }
  }

  private void ensureOpen() {
    if (closed) {
      throw new IllegalStateException("DevEyeSession is already closed");
    }
  }

  private static void cleanupFailedOpen(VcsClient client) {
    if (client == null) {
      return;
    }
    try {
      String loginId = client.getLoginID();
      if (loginId != null && !loginId.isEmpty()) {
        client.LOGOUT();
      }
    } catch (Exception ignored) {
      // Ignore logout failure during open cleanup
    } finally {
      try {
        client.disconnect();
      } catch (Exception ignored) {
        // Ignore disconnect failure during open cleanup
      }
    }
  }

  private static String requireExistingLocalFile(Path localFile) throws FileNotFoundException {
    if (localFile == null) {
      throw new IllegalArgumentException("localFile must not be null");
    }
    Path normalized = localFile.toAbsolutePath().normalize();
    if (!Files.isRegularFile(normalized)) {
      throw new FileNotFoundException("Local file not found: " + normalized);
    }
    return normalized.toString();
  }

  private static String normalizeSrid(String srid) {
    if (srid == null) {
      return DEFAULT_SRID;
    }
    String trimmed = srid.trim();
    return trimmed.isEmpty() ? DEFAULT_SRID : trimmed;
  }

  private static String normalizeVcsFilePath(String vcsPath) {
    String normalized = normalizeVcsObjectPath(vcsPath);
    if ("/".equals(normalized)) {
      throw new IllegalArgumentException("vcsPath must point to a file, not '/': " + vcsPath);
    }
    return normalized;
  }

  private static String normalizeVcsObjectPath(String vcsPath) {
    if (vcsPath == null || vcsPath.trim().isEmpty()) {
      throw new IllegalArgumentException("vcsPath must not be null or blank");
    }
    String collapsed = collapseSlashes(vcsPath.replace('\\', '/').trim());
    if (!collapsed.startsWith("/")) {
      collapsed = "/" + collapsed;
    }
    if (collapsed.length() > 1 && collapsed.endsWith("/")) {
      collapsed = collapsed.substring(0, collapsed.length() - 1);
    }
    return collapsed;
  }

  private static String normalizeMountPoint(String mountPoint) {
    if (mountPoint == null || mountPoint.trim().isEmpty()) {
      return "/";
    }
    return normalizeVcsObjectPath(mountPoint);
  }

  private static String parentVcsPath(String normalizedVcsPath) {
    int idx = normalizedVcsPath.lastIndexOf('/');
    if (idx <= 0) {
      return "/";
    }
    return normalizedVcsPath.substring(0, idx);
  }

  private static String collapseSlashes(String input) {
    if (input.indexOf("//") < 0) {
      return input;
    }
    StringBuilder sb = new StringBuilder(input.length());
    boolean prevSlash = false;
    for (int i = 0; i < input.length(); i++) {
      char c = input.charAt(i);
      if (c == '/') {
        if (!prevSlash) {
          sb.append(c);
          prevSlash = true;
        }
      } else {
        sb.append(c);
        prevSlash = false;
      }
    }
    return sb.toString();
  }
}
