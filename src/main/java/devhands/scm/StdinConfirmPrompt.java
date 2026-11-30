package devhands.scm;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.charset.Charset;

public final class StdinConfirmPrompt implements ConfirmPrompt {

  private final BufferedReader reader;
  private final PrintStream out;

  public StdinConfirmPrompt() {
    this(System.in, System.out);
  }

  public StdinConfirmPrompt(java.io.InputStream in, PrintStream out) {
    this.reader = new BufferedReader(new InputStreamReader(in, Charset.defaultCharset()));
    this.out = out;
  }

  @Override
  public boolean confirm(String message) {
    out.print(message + " ");
    out.flush();
    try {
      String line = reader.readLine();
      if (line == null) {
        return false;
      }
      String answer = line.trim();
      return "y".equalsIgnoreCase(answer) || "yes".equalsIgnoreCase(answer);
    } catch (IOException e) {
      return false;
    }
  }
}
