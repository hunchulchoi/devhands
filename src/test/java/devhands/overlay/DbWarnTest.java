package devhands.overlay;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DbWarnTest {

  @Test
  void warnsWhen2DbHasFiles(@TempDir Path patch) throws Exception {
    Path dbDir = patch.resolve("2_db");
    Files.createDirectories(dbDir);
    Files.write(dbDir.resolve("99_test_rollback.sql"), "drop table t;".getBytes(StandardCharsets.UTF_8));
    Files.write(dbDir.resolve("99_test.sql"), "select 1;".getBytes(StandardCharsets.UTF_8));

    DbWarn.Result r = DbWarn.warnIfPresent(patch);

    assertTrue(r.isWarned());
    assertTrue(r.getMessage().startsWith("[WARN] 2_db/ detected"));
    assertTrue(r.getMessage().contains("99_test.sql"));
    assertEquals(Arrays.asList("99_test.sql", "99_test_rollback.sql"), r.getSqlFiles());
  }

  @Test
  void noWarnWithout2Db(@TempDir Path patch) {
    DbWarn.Result r = DbWarn.warnIfPresent(patch);

    assertFalse(r.isWarned());
    assertTrue(r.getSqlFiles().isEmpty());
    assertEquals("", r.getMessage());
  }

  @Test
  void noWarnWhen2DbIsEmptyOrOnlySubdirs(@TempDir Path patch) throws Exception {
    Files.createDirectories(patch.resolve("2_db").resolve("empty_sub"));

    DbWarn.Result r = DbWarn.warnIfPresent(patch);

    assertFalse(r.isWarned());
    assertTrue(r.getSqlFiles().isEmpty());
    assertEquals("", r.getMessage());
  }

  @Test
  void neverThrowsOnNullOrNonDirectory(@TempDir Path patch) throws Exception {
    DbWarn.Result nullResult = assertDoesNotThrow(() -> DbWarn.warnIfPresent(null));
    assertFalse(nullResult.isWarned());

    Files.write(patch.resolve("2_db"), "not a dir".getBytes(StandardCharsets.UTF_8));
    DbWarn.Result fileResult = assertDoesNotThrow(() -> DbWarn.warnIfPresent(patch));
    assertFalse(fileResult.isWarned());
  }
}
