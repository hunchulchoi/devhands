package devhands.db;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DbApplyServiceTest {

  @TempDir Path patch;

  /** Fake runner: scripted results keyed by file name; records calls in order. */
  static class FakeRunner extends OracleSqlRunner {
    final List<String> calls = new ArrayList<String>();
    final Map<String, LinkedList<ScriptResult>> script =
        new HashMap<String, LinkedList<ScriptResult>>();

    void will(String fileName, ScriptResult... results) {
      script.put(fileName, new LinkedList<ScriptResult>(Arrays.asList(results)));
    }

    @Override
    public ScriptResult runScript(Connection c, Path sqlFile, boolean verifyMode) {
      String name = sqlFile.getFileName().toString();
      calls.add(name);
      LinkedList<ScriptResult> q = script.get(name);
      if (q == null || q.isEmpty()) {
        return ScriptResult.ok(1);
      }
      return q.size() == 1 ? q.peek() : q.poll();
    }
  }

  private static ScriptResult fail(String msg) {
    return ScriptResult.failed(1, 1, "select 1 from dual", msg);
  }

  private void set(String id) throws IOException {
    Path db = patch.resolve("2_db");
    Files.createDirectories(db);
    for (String k : new String[] {"ddl", "verify", "rollback"}) {
      Files.write(db.resolve(id + "." + k + ".sql"), "select 1 from dual;".getBytes("UTF-8"));
    }
  }

  private FakeRunner runner;

  @BeforeEach
  void init() {
    runner = new FakeRunner();
  }

  @Test
  void noDbDirYieldsEmptySuccess() {
    DbApplyReport r = new DbApplyService(runner).apply(patch, null, false);
    assertTrue(r.getResults().isEmpty());
    assertTrue(r.isSuccess());
  }

  @Test
  void alreadyVerifiedSkipsDdl() throws Exception {
    set("01_a");
    DbApplyReport r = new DbApplyService(runner).apply(patch, null, true);
    assertEquals(Arrays.asList("01_a.verify.sql"), runner.calls);
    assertEquals(DbApplyReport.Status.SKIPPED_ALREADY, r.getResults().get(0).getStatus());
    assertTrue(r.isSuccess());
  }

  @Test
  void verifyFailThenDdlThenVerifyOkApplies() throws Exception {
    set("01_a");
    runner.will("01_a.verify.sql", fail("0 rows"), ScriptResult.ok(1));
    DbApplyReport r = new DbApplyService(runner).apply(patch, null, true);
    assertEquals(Arrays.asList("01_a.verify.sql", "01_a.ddl.sql", "01_a.verify.sql"), runner.calls);
    DbApplyReport.SetResult s = r.getResults().get(0);
    assertEquals(DbApplyReport.Status.APPLIED, s.getStatus());
    assertFalse(s.isRollbackRan());
    assertTrue(r.isSuccess());
  }

  @Test
  void postVerifyFailRunsRollbackWhenEnabled() throws Exception {
    set("01_a");
    runner.will("01_a.verify.sql", fail("0 rows"));
    DbApplyReport r = new DbApplyService(runner).apply(patch, null, true);
    assertEquals(
        Arrays.asList("01_a.verify.sql", "01_a.ddl.sql", "01_a.verify.sql", "01_a.rollback.sql"),
        runner.calls);
    DbApplyReport.SetResult s = r.getResults().get(0);
    assertEquals(DbApplyReport.Status.FAILED, s.getStatus());
    assertTrue(s.isRollbackRan());
    assertTrue(s.getRollbackResult().isSuccess());
    assertFalse(r.isSuccess());
  }

  @Test
  void postVerifyFailNoRollbackWhenDisabled() throws Exception {
    set("01_a");
    runner.will("01_a.verify.sql", fail("0 rows"));
    DbApplyReport r = new DbApplyService(runner).apply(patch, null, false);
    assertEquals(
        Arrays.asList("01_a.verify.sql", "01_a.ddl.sql", "01_a.verify.sql"), runner.calls);
    DbApplyReport.SetResult s = r.getResults().get(0);
    assertEquals(DbApplyReport.Status.FAILED, s.getStatus());
    assertFalse(s.isRollbackRan());
    assertNull(s.getRollbackResult());
  }

  @Test
  void ddlFailSkipsPostVerifyAndRollsBack() throws Exception {
    set("01_a");
    runner.will("01_a.verify.sql", fail("0 rows"));
    runner.will("01_a.ddl.sql", fail("ORA-00955"));
    DbApplyReport r = new DbApplyService(runner).apply(patch, null, true);
    assertEquals(
        Arrays.asList("01_a.verify.sql", "01_a.ddl.sql", "01_a.rollback.sql"), runner.calls);
    assertEquals(DbApplyReport.Status.FAILED, r.getResults().get(0).getStatus());
    assertTrue(r.getResults().get(0).getMessage().contains("ORA-00955"));
  }

  @Test
  void stopsAtFirstFailedSet() throws Exception {
    set("01_a");
    set("02_b");
    runner.will("01_a.verify.sql", fail("0 rows"));
    runner.will("01_a.ddl.sql", fail("boom"));
    DbApplyReport r = new DbApplyService(runner).apply(patch, null, false);
    assertEquals(1, r.getResults().size());
    assertFalse(runner.calls.contains("02_b.verify.sql"));
  }

  @Test
  void setsRunInIdOrder() throws Exception {
    set("02_b");
    set("01_a");
    DbApplyReport r = new DbApplyService(runner).apply(patch, null, false);
    assertEquals("01_a", r.getResults().get(0).getSetId());
    assertEquals("02_b", r.getResults().get(1).getSetId());
    assertEquals(2, r.count(DbApplyReport.Status.SKIPPED_ALREADY));
  }
}
