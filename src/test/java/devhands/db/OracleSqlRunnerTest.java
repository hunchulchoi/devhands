package devhands.db;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class OracleSqlRunnerTest {

  @TempDir Path dir;

  /** Fake executor: records SQL; rows per SELECT keyed by substring. */
  static class FakeExecutor implements StatementExecutor {
    final List<String> executed = new ArrayList<String>();
    final Map<String, Integer> rowsBySubstring = new HashMap<String, Integer>();
    String failOn;

    @Override
    public StatementExecutor.Result execute(String sql) throws SQLException {
      executed.add(sql);
      if (failOn != null && sql.contains(failOn)) {
        throw new SQLException("ORA-00942: table or view does not exist");
      }
      String head = sql.trim().toUpperCase();
      if (head.startsWith("SELECT") || head.startsWith("WITH")) {
        int rows = 1;
        for (Map.Entry<String, Integer> e : rowsBySubstring.entrySet()) {
          if (sql.contains(e.getKey())) {
            rows = e.getValue();
          }
        }
        return StatementExecutor.Result.query(rows);
      }
      return StatementExecutor.Result.update();
    }
  }

  private Path sql(String content) throws IOException {
    Path f = dir.resolve("t.sql");
    Files.write(f, content.getBytes("UTF-8"));
    return f;
  }

  @Test
  void splitsOnSemicolonAndRunsEach() throws IOException {
    FakeExecutor ex = new FakeExecutor();
    ScriptResult r =
        new OracleSqlRunner()
            .runScript(ex, sql("ALTER TABLE T ADD (C NUMBER);\nCREATE INDEX I ON T(C);\n"), false);
    assertTrue(r.isSuccess(), r.getMessage());
    assertEquals(2, r.getStatementCount());
    assertEquals(
        Arrays.asList("ALTER TABLE T ADD (C NUMBER)", "CREATE INDEX I ON T(C)"), ex.executed);
  }

  @Test
  void semicolonInsideStringNotSplit() throws IOException {
    FakeExecutor ex = new FakeExecutor();
    new OracleSqlRunner()
        .runScript(ex, sql("INSERT INTO T VALUES ('a;b');\nINSERT INTO T VALUES ('it''s;x');"), false);
    assertEquals(
        Arrays.asList("INSERT INTO T VALUES ('a;b')", "INSERT INTO T VALUES ('it''s;x')"),
        ex.executed);
  }

  @Test
  void commentsIgnoredSemicolonInCommentNotSplit() throws IOException {
    FakeExecutor ex = new FakeExecutor();
    new OracleSqlRunner()
        .runScript(
            ex,
            sql("-- purpose; one\n/* block; comment */\nDELETE FROM T WHERE ID = 1; -- tail;\n"),
            false);
    assertEquals(1, ex.executed.size());
    assertEquals("DELETE FROM T WHERE ID = 1", ex.executed.get(0));
  }

  @Test
  void commentOnlyScriptRunsNothing() throws IOException {
    FakeExecutor ex = new FakeExecutor();
    ScriptResult r = new OracleSqlRunner().runScript(ex, sql("-- nothing\n"), false);
    assertTrue(r.isSuccess());
    assertEquals(0, r.getStatementCount());
  }

  @Test
  void plsqlBlockKeptAsOneStatement() throws IOException {
    FakeExecutor ex = new FakeExecutor();
    String block =
        "BEGIN\n"
            + "  EXECUTE IMMEDIATE 'ALTER TABLE T ADD (C NUMBER)';\n"
            + "EXCEPTION WHEN OTHERS THEN\n"
            + "  IF SQLCODE != -1430 THEN RAISE; END IF;\n"
            + "END;\n";
    ScriptResult r =
        new OracleSqlRunner().runScript(ex, sql(block + "\nUPDATE T SET C = 1 WHERE ID = 1;\n"), false);
    assertTrue(r.isSuccess(), r.getMessage());
    assertEquals(2, ex.executed.size());
    assertTrue(ex.executed.get(0).startsWith("BEGIN"));
    assertTrue(ex.executed.get(0).trim().endsWith("END;"), ex.executed.get(0));
    assertEquals("UPDATE T SET C = 1 WHERE ID = 1", ex.executed.get(1));
  }

  @Test
  void oneLinePlsqlBlockEndsAtEnd() throws IOException {
    FakeExecutor ex = new FakeExecutor();
    new OracleSqlRunner().runScript(ex, sql("BEGIN NULL; END;\nUPDATE T SET C = 1 WHERE ID = 1;"), false);
    assertEquals(Arrays.asList("BEGIN NULL; END;", "UPDATE T SET C = 1 WHERE ID = 1"), ex.executed);
  }

  @Test
  void slashLineAfterUnindentedEndIsDiscarded() throws IOException {
    FakeExecutor ex = new FakeExecutor();
    new OracleSqlRunner()
        .runScript(
            ex, sql("BEGIN\n  NULL;\nEND;\n/\nSELECT 1 FROM DUAL;\n"), false);
    assertEquals(2, ex.executed.size());
    assertEquals("BEGIN\n  NULL;\nEND;", ex.executed.get(0));
    assertEquals("SELECT 1 FROM DUAL", ex.executed.get(1));
  }

  @Test
  void oneLineBlockAfterPrecedingStatementEndsAtEnd() throws IOException {
    FakeExecutor ex = new FakeExecutor();
    new OracleSqlRunner()
        .runScript(
            ex,
            sql("ALTER TABLE T ADD (C NUMBER);\nBEGIN NULL; END;\nUPDATE T SET C = 1 WHERE ID = 1;\n"),
            false);
    assertEquals(
        Arrays.asList(
            "ALTER TABLE T ADD (C NUMBER)", "BEGIN NULL; END;", "UPDATE T SET C = 1 WHERE ID = 1"),
        ex.executed);
  }

  @Test
  void oneLineBlockInsideProcedureBodyEndsAtEnd() throws IOException {
    FakeExecutor ex = new FakeExecutor();
    new OracleSqlRunner()
        .runScript(ex, sql("CREATE OR REPLACE PROCEDURE p AS\nBEGIN NULL; END;\nSELECT 1 FROM DUAL;"), false);
    assertEquals(2, ex.executed.size());
    assertEquals("SELECT 1 FROM DUAL", ex.executed.get(1));
  }

  @Test
  void unindentedEndIfDoesNotCloseBlock() throws IOException {
    FakeExecutor ex = new FakeExecutor();
    new OracleSqlRunner()
        .runScript(ex, sql("BEGIN\nIF 1 = 1 THEN\n  NULL;\nEND IF;\nNULL;\nEND;\nSELECT 1 FROM DUAL;"), false);
    assertEquals(2, ex.executed.size());
    assertTrue(ex.executed.get(0).contains("END IF;"));
    assertTrue(ex.executed.get(0).trim().endsWith("END;"));
  }

  @Test
  void optimizerHintKept() throws IOException {
    FakeExecutor ex = new FakeExecutor();
    new OracleSqlRunner().runScript(ex, sql("SELECT /*+ INDEX(t i) */ 1 FROM T t;"), false);
    assertEquals("SELECT /*+ INDEX(t i) */ 1 FROM T t", ex.executed.get(0));
  }

  @Test
  void plsqlBlockTerminatedBySlashLine() throws IOException {
    FakeExecutor ex = new FakeExecutor();
    new OracleSqlRunner()
        .runScript(ex, sql("DECLARE\n  x NUMBER;\nBEGIN\n  x := 1;\n  NULL;\nEND;\n/\nSELECT 1 FROM DUAL;"), false);
    assertEquals(2, ex.executed.size());
    assertFalse(ex.executed.get(0).contains("\n/"), ex.executed.get(0));
    assertTrue(ex.executed.get(0).trim().endsWith("END;"));
  }

  @Test
  void failureStopsAndReportsStatement() throws IOException {
    FakeExecutor ex = new FakeExecutor();
    ex.failOn = "BAD";
    ScriptResult r =
        new OracleSqlRunner().runScript(ex, sql("SELECT 1 FROM DUAL;\nDROP TABLE BAD;\nSELECT 2 FROM DUAL;"), false);
    assertFalse(r.isSuccess());
    assertEquals(2, ex.executed.size());
    assertEquals(2, r.getFailedIndex());
    assertEquals("DROP TABLE BAD", r.getFailedStatement());
    assertTrue(r.getMessage().contains("ORA-00942"), r.getMessage());
  }

  @Test
  void verifyModeZeroRowSelectFails() throws IOException {
    FakeExecutor ex = new FakeExecutor();
    ex.rowsBySubstring.put("ADD_RSVT_YN", 0);
    ScriptResult r =
        new OracleSqlRunner()
            .runScript(
                ex,
                sql(
                    "SELECT 1 FROM user_tab_columns WHERE table_name = 'TCAMP_RSVT' AND column_name = 'ADD_RSVT_YN';"),
                true);
    assertFalse(r.isSuccess());
    assertEquals(1, r.getFailedIndex());
    assertTrue(r.getMessage().contains("0 rows"), r.getMessage());
  }

  @Test
  void verifyModeOneRowPasses() throws IOException {
    FakeExecutor ex = new FakeExecutor();
    ScriptResult r =
        new OracleSqlRunner()
            .runScript(ex, sql("SELECT 1 FROM user_tab_columns WHERE column_name = 'A';\nSELECT 1 FROM DUAL;"), true);
    assertTrue(r.isSuccess(), r.getMessage());
    assertEquals(2, r.getStatementCount());
  }

  @Test
  void verifyModeWithClauseAlsoChecked() throws IOException {
    FakeExecutor ex = new FakeExecutor();
    ex.rowsBySubstring.put("c AS", 0);
    ScriptResult r =
        new OracleSqlRunner().runScript(ex, sql("WITH c AS (SELECT 1 FROM DUAL WHERE 1=0) SELECT * FROM c;"), true);
    assertFalse(r.isSuccess());
  }

  @Test
  void nonVerifyModeZeroRowSelectOk() throws IOException {
    FakeExecutor ex = new FakeExecutor();
    ex.rowsBySubstring.put("X", 0);
    ScriptResult r = new OracleSqlRunner().runScript(ex, sql("SELECT X FROM DUAL;"), false);
    assertTrue(r.isSuccess());
  }

  @Test
  void verifyModeSqlExceptionFails() throws IOException {
    FakeExecutor ex = new FakeExecutor();
    ex.failOn = "MISSING";
    ScriptResult r = new OracleSqlRunner().runScript(ex, sql("SELECT 1 FROM MISSING;"), true);
    assertFalse(r.isSuccess());
    assertTrue(r.getMessage().contains("ORA-00942"));
  }

  // ---- JDBC path with proxy Connection ----

  private static Connection mockConnection(final List<String> log, final int rowsForSelect) {
    final InvocationHandler rsHandler =
        new InvocationHandler() {
          int left = rowsForSelect;

          @Override
          public Object invoke(Object p, Method m, Object[] a) {
            if (m.getName().equals("next")) {
              return left-- > 0;
            }
            if (m.getName().equals("close")) {
              return null;
            }
            return null;
          }
        };
    final ResultSet rs =
        (ResultSet)
            Proxy.newProxyInstance(
                OracleSqlRunnerTest.class.getClassLoader(), new Class<?>[] {ResultSet.class}, rsHandler);
    final Statement st =
        (Statement)
            Proxy.newProxyInstance(
                OracleSqlRunnerTest.class.getClassLoader(),
                new Class<?>[] {Statement.class},
                new InvocationHandler() {
                  @Override
                  public Object invoke(Object p, Method m, Object[] a) {
                    if (m.getName().equals("execute")) {
                      String sql = (String) a[0];
                      log.add(sql);
                      return sql.trim().toUpperCase().startsWith("SELECT");
                    }
                    if (m.getName().equals("getResultSet")) {
                      return rs;
                    }
                    return null;
                  }
                });
    return (Connection)
        Proxy.newProxyInstance(
            OracleSqlRunnerTest.class.getClassLoader(),
            new Class<?>[] {Connection.class},
            new InvocationHandler() {
              @Override
              public Object invoke(Object p, Method m, Object[] a) {
                if (m.getName().equals("createStatement")) {
                  return st;
                }
                return null;
              }
            });
  }

  @Test
  void jdbcPathRunsStatementsOnConnection() throws IOException {
    List<String> log = new ArrayList<String>();
    Connection c = mockConnection(log, 1);
    ScriptResult r =
        new OracleSqlRunner().runScript(c, sql("CREATE TABLE T (A NUMBER);\nSELECT 1 FROM T;"), true);
    assertTrue(r.isSuccess(), r.getMessage());
    assertEquals(Arrays.asList("CREATE TABLE T (A NUMBER)", "SELECT 1 FROM T"), log);
  }

  @Test
  void jdbcPathVerifyZeroRowsFails() throws IOException {
    Connection c = mockConnection(new ArrayList<String>(), 0);
    ScriptResult r = new OracleSqlRunner().runScript(c, sql("SELECT 1 FROM T;"), true);
    assertFalse(r.isSuccess());
  }

  @Test
  void missingFileFails() {
    ScriptResult r =
        new OracleSqlRunner().runScript(new FakeExecutor(), dir.resolve("none.sql"), false);
    assertFalse(r.isSuccess());
  }
}
