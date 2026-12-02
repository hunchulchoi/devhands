package devhands.db;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Outcome of applying all SQL sets of a patch. */
public final class DbApplyReport {

  public enum Status {
    /** verify passed before ddl: already applied, ddl not run. */
    SKIPPED_ALREADY,
    /** ddl ran and verify passed. */
    APPLIED,
    /** ddl failed or post-ddl verify failed. */
    FAILED
  }

  /** Result for one SQL set. */
  public static final class SetResult {
    private final String setId;
    private final Status status;
    private final String message;
    private final boolean rollbackRan;
    private final ScriptResult rollbackResult;

    SetResult(
        String setId,
        Status status,
        String message,
        boolean rollbackRan,
        ScriptResult rollbackResult) {
      this.setId = setId;
      this.status = status;
      this.message = message;
      this.rollbackRan = rollbackRan;
      this.rollbackResult = rollbackResult;
    }

    public String getSetId() {
      return setId;
    }

    public Status getStatus() {
      return status;
    }

    public String getMessage() {
      return message;
    }

    /** True when rollback script was executed for this set. */
    public boolean isRollbackRan() {
      return rollbackRan;
    }

    /** Null when rollback not run. */
    public ScriptResult getRollbackResult() {
      return rollbackResult;
    }

    @Override
    public String toString() {
      return setId + ": " + status + (message == null ? "" : " (" + message + ")");
    }
  }

  private final List<SetResult> results = new ArrayList<SetResult>();

  void add(SetResult r) {
    results.add(r);
  }

  public List<SetResult> getResults() {
    return Collections.unmodifiableList(results);
  }

  /** True when no set failed. */
  public boolean isSuccess() {
    for (SetResult r : results) {
      if (r.getStatus() == Status.FAILED) {
        return false;
      }
    }
    return true;
  }

  public int count(Status s) {
    int n = 0;
    for (SetResult r : results) {
      if (r.getStatus() == s) {
        n++;
      }
    }
    return n;
  }

  @Override
  public String toString() {
    return "DbApplyReport" + results;
  }
}
