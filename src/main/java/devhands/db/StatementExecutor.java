package devhands.db;

import java.sql.SQLException;

/** Runs one SQL statement. Seam so tests need no real Oracle. */
public interface StatementExecutor {
  Result execute(String sql) throws SQLException;

  /** Result of one statement: query (with row count) or update/DDL. */
  final class Result {
    private final boolean query;
    private final int rows;

    private Result(boolean query, int rows) {
      this.query = query;
      this.rows = rows;
    }

    public static Result query(int rows) {
      return new Result(true, rows);
    }

    public static Result update() {
      return new Result(false, 0);
    }

    public boolean isQuery() {
      return query;
    }

    public int getRows() {
      return rows;
    }
  }
}
