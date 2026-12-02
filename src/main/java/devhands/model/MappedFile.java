package devhands.model;

import java.nio.file.Path;
import java.util.Objects;

public final class MappedFile {
  private final FileEntry entry;
  private final String eclipseProject;
  private final String vcsPath;
  private final Path workspaceLocalFile;

  public MappedFile(
      FileEntry entry, String eclipseProject, String vcsPath, Path workspaceLocalFile) {
    this.entry = Objects.requireNonNull(entry, "entry must not be null");
    this.eclipseProject = Objects.requireNonNull(eclipseProject, "eclipseProject must not be null");
    this.vcsPath = Objects.requireNonNull(vcsPath, "vcsPath must not be null");
    this.workspaceLocalFile =
        Objects.requireNonNull(workspaceLocalFile, "workspaceLocalFile must not be null");
  }

  public FileEntry getEntry() {
    return entry;
  }

  public String getEclipseProject() {
    return eclipseProject;
  }

  public String getVcsPath() {
    return vcsPath;
  }

  public Path getWorkspaceLocalFile() {
    return workspaceLocalFile;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof MappedFile)) {
      return false;
    }
    MappedFile that = (MappedFile) o;
    return entry.equals(that.entry)
        && eclipseProject.equals(that.eclipseProject)
        && vcsPath.equals(that.vcsPath)
        && workspaceLocalFile.equals(that.workspaceLocalFile);
  }

  @Override
  public int hashCode() {
    return Objects.hash(entry, eclipseProject, vcsPath, workspaceLocalFile);
  }

  @Override
  public String toString() {
    return "MappedFile{"
        + "entry="
        + entry
        + ", eclipseProject='"
        + eclipseProject
        + '\''
        + ", vcsPath='"
        + vcsPath
        + '\''
        + ", workspaceLocalFile="
        + workspaceLocalFile
        + '}';
  }
}
