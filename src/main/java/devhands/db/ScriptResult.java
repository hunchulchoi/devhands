package devhands.db;

/** Outcome of running one SQL script. */
public final class ScriptResult {
  private final boolean success;
  private final int statementCount;
  private final int failedIndex;
  private final String failedStatement;
  private final String message;

  private ScriptResult(
      boolean success, int statementCount, int failedIndex, String failedStatement, String message) {
    this.success = success;
    this.statementCount = statementCount;
    this.failedIndex = failedIndex;
    this.failedStatement = failedStatement;
    this.message = message;
  }

  public static ScriptResult ok(int statementCount) {
    return new ScriptResult(true, statementCount, 0, null, "OK");
  }

  /** @param failedIndex 1-based statement index; 0 when not tied to a statement */
  public static ScriptResult failed(
      int statementCount, int failedIndex, String failedStatement, String message) {
    return new ScriptResult(false, statementCount, failedIndex, failedStatement, message);
  }

  public boolean isSuccess() {
    return success;
  }

  /** Statements executed (including the failed one). */
  public int getStatementCount() {
    return statementCount;
  }

  /** 1-based index of failed statement, or 0. */
  public int getFailedIndex() {
    return failedIndex;
  }

  public String getFailedStatement() {
    return failedStatement;
  }

  public String getMessage() {
    return message;
  }

  @Override
  public String toString() {
    return success ? "ScriptResult[OK, " + statementCount + " stmts]" : "ScriptResult[FAIL: " + message + "]";
  }
}
