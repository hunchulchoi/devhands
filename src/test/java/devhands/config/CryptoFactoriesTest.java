package devhands.config;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class CryptoFactoriesTest {

  @Test
  void isWindowsDetectsOsName() {
    String os = System.getProperty("os.name", "");
    boolean expect = os.toLowerCase(java.util.Locale.ROOT).contains("win");
    assertEqualsWindows(expect, CryptoFactories.isWindows());
  }

  private static void assertEqualsWindows(boolean expect, boolean actual) {
    if (expect) {
      assertTrue(actual);
    } else {
      assertFalse(actual);
    }
  }
}
