package devhands.db;

import java.nio.file.Path;
import java.sql.Connection;
import java.util.List;

/**
 * Applies {@code <patch>/2_db} SQL sets in id order. Per set: verify first; if it passes the set is
 * already applied (ddl skipped). Otherwise run ddl, then verify again. Failure (ddl error or
 * post-verify failure) stops the run and optionally runs the set's rollback script.
 *
 * <p>Oracle note: unquoted identifiers are UPPERCASE in dictionary views; verify scripts must
 * filter accordingly.
 */
public final class DbApplyService {

  private static final String DB_DIR = "2_db";

  private final OracleSqlRunner runner;

  public DbApplyService() {
    this(new OracleSqlRunner());
  }

  /** Test seam. */
  DbApplyService(OracleSqlRunner runner) {
    this.runner = runner;
  }

  public DbApplyReport apply(Path patchDir, Connection conn, boolean runRollbackOnFail) {
    DbApplyReport report = new DbApplyReport();
    List<SqlSet> sets = SqlSetScanner.scan(patchDir.resolve(DB_DIR));
    for (SqlSet set : sets) {
      DbApplyReport.SetResult r = applySet(set, conn, runRollbackOnFail);
      report.add(r);
      if (r.getStatus() == DbApplyReport.Status.FAILED) {
        break;
      }
    }
    return report;
  }

  private DbApplyReport.SetResult applySet(SqlSet set, Connection conn, boolean rollbackOnFail) {
    ScriptResult pre = runner.runScript(conn, set.getVerify(), true);
    if (pre.isSuccess()) {
      return new DbApplyReport.SetResult(
          set.getId(), DbApplyReport.Status.SKIPPED_ALREADY, "verify passed, ddl skipped", false, null);
    }
    ScriptResult ddl = runner.runScript(conn, set.getDdl(), false);
    if (!ddl.isSuccess()) {
      return failed(set, conn, rollbackOnFail, "ddl failed: " + ddl.getMessage());
    }
    ScriptResult post = runner.runScript(conn, set.getVerify(), true);
    if (!post.isSuccess()) {
      return failed(set, conn, rollbackOnFail, "verify after ddl failed: " + post.getMessage());
    }
    return new DbApplyReport.SetResult(set.getId(), DbApplyReport.Status.APPLIED, "ddl applied, verify ok", false, null);
  }

  private DbApplyReport.SetResult failed(
      SqlSet set, Connection conn, boolean rollbackOnFail, String message) {
    if (!rollbackOnFail) {
      return new DbApplyReport.SetResult(set.getId(), DbApplyReport.Status.FAILED, message, false, null);
    }
    ScriptResult rb = runner.runScript(conn, set.getRollback(), false);
    String msg = message + "; rollback " + (rb.isSuccess() ? "ok" : "failed: " + rb.getMessage());
    return new DbApplyReport.SetResult(set.getId(), DbApplyReport.Status.FAILED, msg, true, rb);
  }
}
