package devhands.db;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SqlSetScannerTest {

  @TempDir Path dir;

  private void touch(String name) throws IOException {
    Files.write(dir.resolve(name), "-- x\n".getBytes("UTF-8"));
  }

  private void triple(String id) throws IOException {
    touch(id + ".ddl.sql");
    touch(id + ".verify.sql");
    touch(id + ".rollback.sql");
  }

  @Test
  void findsTriplesSortedById() throws IOException {
    triple("66_foo_bar");
    triple("65_tcamp_add_rsvt");
    List<SqlSet> sets = SqlSetScanner.scan(dir);
    assertEquals(2, sets.size());
    assertEquals("65_tcamp_add_rsvt", sets.get(0).getId());
    assertEquals("66_foo_bar", sets.get(1).getId());
    assertEquals(dir.resolve("65_tcamp_add_rsvt.ddl.sql"), sets.get(0).getDdl());
    assertEquals(dir.resolve("65_tcamp_add_rsvt.verify.sql"), sets.get(0).getVerify());
    assertEquals(dir.resolve("65_tcamp_add_rsvt.rollback.sql"), sets.get(0).getRollback());
  }

  @Test
  void missingDirYieldsEmpty() {
    assertTrue(SqlSetScanner.scan(dir.resolve("nope")).isEmpty());
  }

  @Test
  void emptyDirYieldsEmpty() {
    assertTrue(SqlSetScanner.scan(dir).isEmpty());
  }

  @Test
  void ignoresUnrelatedFiles() throws IOException {
    triple("65_a");
    touch("readme.txt");
    touch("notes.sql");
    assertEquals(1, SqlSetScanner.scan(dir).size());
  }

  @Test
  void incompleteSetIsError() throws IOException {
    touch("65_a.ddl.sql");
    touch("65_a.verify.sql");
    IllegalStateException e =
        assertThrows(IllegalStateException.class, () -> SqlSetScanner.scan(dir));
    assertTrue(e.getMessage().contains("65_a"), e.getMessage());
    assertTrue(e.getMessage().contains("rollback"), e.getMessage());
  }

  @Test
  void orphanVerifyWithoutDdlIsError() throws IOException {
    touch("70_x.verify.sql");
    touch("70_x.rollback.sql");
    IllegalStateException e =
        assertThrows(IllegalStateException.class, () -> SqlSetScanner.scan(dir));
    assertTrue(e.getMessage().contains("70_x"), e.getMessage());
    assertTrue(e.getMessage().contains("ddl"), e.getMessage());
  }
}
