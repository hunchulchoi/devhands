package devhands.model;

import java.util.Locale;

public enum ApplyMode {
  ALL,
  CHECKOUT,
  CHECKIN;

  public static ApplyMode fromCli(String raw) {
    if (raw == null) {
      throw new IllegalArgumentException("Apply mode must not be null (expected: all, checkout, checkin)");
    }
    String normalized = raw.trim().toUpperCase(Locale.ROOT);
    if ("ALL".equals(normalized)) {
      return ALL;
    }
    if ("CHECKOUT".equals(normalized)) {
      return CHECKOUT;
    }
    if ("CHECKIN".equals(normalized)) {
      return CHECKIN;
    }
    throw new IllegalArgumentException(
        "Unknown apply mode: '" + raw + "' (expected: all, checkout, checkin)");
  }
}
