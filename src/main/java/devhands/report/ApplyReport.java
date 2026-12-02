package devhands.report;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class ApplyReport {

  public enum Action {
    SETUP,
    LOCK,
    COMMIT,
    ADDFILE
  }

  public enum Status {
    OK,
    FAIL,
    SKIPPED,
    DRY_RUN
  }

  public static final class Row {
    private final String projectKey;
    private final String path;
    private final String vcsPath;
    private final Action action;
    private final Status status;
    private final String message;

    public Row(
        String projectKey,
        String path,
        String vcsPath,
        Action action,
        Status status,
        String message) {
      this.projectKey = projectKey == null ? "" : projectKey;
      this.path = path == null ? "" : path;
      this.vcsPath = vcsPath == null ? "" : vcsPath;
      this.action = action;
      this.status = status;
      this.message = message == null ? "" : message;
    }

    public String getProjectKey() {
      return projectKey;
    }

    public String getPath() {
      return path;
    }

    public String getVcsPath() {
      return vcsPath;
    }

    public Action getAction() {
      return action;
    }

    public Status getStatus() {
      return status;
    }

    public String getMessage() {
      return message;
    }

    @Override
    public String toString() {
      // VCS path shown so a dry-run reveals wrong mount/subdir before LOCK/COMMIT
      return "[" + status + "] " + action + " " + path + (vcsPath.isEmpty() ? "" : " -> " + vcsPath)
          + (message.isEmpty() ? "" : " - " + message);
    }
  }

  private final List<Row> rows = new ArrayList<Row>();
  private final List<String> messages = new ArrayList<String>();
  private final Map<String, String> resolvedSrids = new LinkedHashMap<String, String>();
  private boolean dbWarned;

  public void addRow(Row row) {
    rows.add(row);
  }

  public void addMessage(String message) {
    messages.add(message);
  }

  public void putResolvedSrid(String projectKey, String srid) {
    resolvedSrids.put(projectKey, srid);
  }

  public void setDbWarned(boolean dbWarned) {
    this.dbWarned = dbWarned;
  }

  public List<Row> getRows() {
    return Collections.unmodifiableList(rows);
  }

  public List<String> getMessages() {
    return Collections.unmodifiableList(messages);
  }

  public Map<String, String> getResolvedSrids() {
    return Collections.unmodifiableMap(resolvedSrids);
  }

  public boolean isDbWarned() {
    return dbWarned;
  }

  public boolean hasFailures() {
    for (Row row : rows) {
      if (row.getStatus() == Status.FAIL) {
        return true;
      }
    }
    return false;
  }

  public int count(Action action, Status status) {
    int n = 0;
    for (Row row : rows) {
      if (row.getAction() == action && row.getStatus() == status) {
        n++;
      }
    }
    return n;
  }
}
