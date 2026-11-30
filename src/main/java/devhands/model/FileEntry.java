package devhands.model;

import java.util.Objects;

public final class FileEntry {
  private final String projectKey;
  private final String path;
  private final String comment;

  public FileEntry(String projectKey, String path, String comment) {
    this.projectKey = Objects.requireNonNull(projectKey, "projectKey must not be null");
    this.path = Objects.requireNonNull(path, "path must not be null");
    this.comment = Objects.requireNonNull(comment, "comment must not be null");
  }

  public String getProjectKey() {
    return projectKey;
  }

  public String getPath() {
    return path;
  }

  public String getComment() {
    return comment;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof FileEntry)) {
      return false;
    }
    FileEntry that = (FileEntry) o;
    return projectKey.equals(that.projectKey)
        && path.equals(that.path)
        && comment.equals(that.comment);
  }

  @Override
  public int hashCode() {
    return Objects.hash(projectKey, path, comment);
  }

  @Override
  public String toString() {
    return "FileEntry{"
        + "projectKey='"
        + projectKey
        + '\''
        + ", path='"
        + path
        + '\''
        + ", comment='"
        + comment
        + '\''
        + '}';
  }
}
