package devhands.cli;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/** Resolve encrypt/decrypt input from positional arg or one stdin line. */
final class EncIo {
  private EncIo() {}

  /**
   * @param positional non-null → use as-is; null → read one line from {@code in}
   * @return value, or null if missing/empty
   */
  static String readArgOrStdin(String positional, InputStream in) throws IOException {
    if (positional != null) {
      return positional;
    }
    if (in == null) {
      return null;
    }
    BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
    String line = r.readLine();
    if (line == null || line.isEmpty()) {
      return null;
    }
    return line;
  }
}
