package devhands.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

public final class ProjectConfig {

  public static final class Mapping {
    private final String local;
    private final String remote;
    private final boolean recursive;

    public Mapping(String local, String remote, boolean recursive) {
      this.local = Objects.requireNonNull(local, "local must not be null");
      this.remote = Objects.requireNonNull(remote, "remote must not be null");
      this.recursive = recursive;
    }

    public Mapping(String local, String remote) {
      this(local, remote, true);
    }

    public String getLocal() {
      return local;
    }

    public String getRemote() {
      return remote;
    }

    public boolean isRecursive() {
      return recursive;
    }

    @Override
    public boolean equals(Object o) {
      if (this == o) {
        return true;
      }
      if (!(o instanceof Mapping)) {
        return false;
      }
      Mapping that = (Mapping) o;
      return recursive == that.recursive
          && local.equals(that.local)
          && remote.equals(that.remote);
    }

    @Override
    public int hashCode() {
      return Objects.hash(local, remote, recursive);
    }

    @Override
    public String toString() {
      return "Mapping{"
          + "local='"
          + local
          + '\''
          + ", remote='"
          + remote
          + '\''
          + ", recursive="
          + recursive
          + '}';
    }
  }

  private final String projectName;
  private final String server;
  private final int port;
  private final String loginId;
  private final String repositoryId;
  private final String remoteMountPoint;
  private final String localMountPoint;
  private final List<Mapping> mappings;

  public ProjectConfig(
      String projectName,
      String server,
      int port,
      String loginId,
      String repositoryId,
      String remoteMountPoint,
      String localMountPoint,
      List<Mapping> mappings) {
    this.projectName = Objects.requireNonNull(projectName, "projectName must not be null");
    this.server = Objects.requireNonNull(server, "server must not be null");
    if (port <= 0 || port > 65535) {
      throw new IllegalArgumentException("port must be between 1 and 65535: " + port);
    }
    this.port = port;
    this.loginId = Objects.requireNonNull(loginId, "loginId must not be null");
    this.repositoryId = Objects.requireNonNull(repositoryId, "repositoryId must not be null");
    this.remoteMountPoint =
        Objects.requireNonNull(remoteMountPoint, "remoteMountPoint must not be null");
    this.localMountPoint = localMountPoint == null ? "" : localMountPoint;
    if (mappings == null || mappings.isEmpty()) {
      this.mappings = Collections.emptyList();
    } else {
      List<Mapping> copy = new ArrayList<Mapping>(mappings.size());
      for (Mapping m : mappings) {
        copy.add(Objects.requireNonNull(m, "mapping element must not be null"));
      }
      this.mappings = Collections.unmodifiableList(copy);
    }
  }

  public String getProjectName() {
    return projectName;
  }

  public String getServer() {
    return server;
  }

  public int getPort() {
    return port;
  }

  public String getLoginId() {
    return loginId;
  }

  public String getRepositoryId() {
    return repositoryId;
  }

  public String getRemoteMountPoint() {
    return remoteMountPoint;
  }

  public String getLocalMountPoint() {
    return localMountPoint;
  }

  public List<Mapping> getMappings() {
    return mappings;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof ProjectConfig)) {
      return false;
    }
    ProjectConfig that = (ProjectConfig) o;
    return port == that.port
        && projectName.equals(that.projectName)
        && server.equals(that.server)
        && loginId.equals(that.loginId)
        && repositoryId.equals(that.repositoryId)
        && remoteMountPoint.equals(that.remoteMountPoint)
        && localMountPoint.equals(that.localMountPoint)
        && mappings.equals(that.mappings);
  }

  @Override
  public int hashCode() {
    return Objects.hash(
        projectName,
        server,
        port,
        loginId,
        repositoryId,
        remoteMountPoint,
        localMountPoint,
        mappings);
  }

  @Override
  public String toString() {
    return "ProjectConfig{"
        + "projectName='"
        + projectName
        + '\''
        + ", server='"
        + server
        + '\''
        + ", port="
        + port
        + ", loginId='"
        + loginId
        + '\''
        + ", repositoryId='"
        + repositoryId
        + '\''
        + ", remoteMountPoint='"
        + remoteMountPoint
        + '\''
        + ", localMountPoint='"
        + localMountPoint
        + '\''
        + ", mappings="
        + mappings
        + '}';
  }
}
