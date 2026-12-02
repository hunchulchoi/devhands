package devhands.mock;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Parses FTPS control channel command lines respecting double-quoted arguments. */
public final class FtpsCommandParser {

  public static final class ParsedCommand {
    private final String command;
    private final List<String> args;

    public ParsedCommand(String command, List<String> args) {
      this.command = command;
      this.args = Collections.unmodifiableList(args);
    }

    public String getCommand() {
      return command;
    }

    public List<String> getArgs() {
      return args;
    }

    public String arg(int index) {
      return index >= 0 && index < args.size() ? args.get(index) : "";
    }
  }

  private FtpsCommandParser() {}

  public static ParsedCommand parse(String rawLine) {
    if (rawLine == null) {
      return new ParsedCommand("", Collections.<String>emptyList());
    }
    String line = rawLine.trim();
    if (line.isEmpty()) {
      return new ParsedCommand("", Collections.<String>emptyList());
    }

    int spaceIdx = line.indexOf(' ');
    if (spaceIdx < 0) {
      return new ParsedCommand(line.toUpperCase(), Collections.<String>emptyList());
    }

    String cmd = line.substring(0, spaceIdx).trim().toUpperCase();
    String rest = line.substring(spaceIdx + 1).trim();
    List<String> args = splitArgs(rest);
    return new ParsedCommand(cmd, args);
  }

  static List<String> splitArgs(String input) {
    List<String> result = new ArrayList<String>();
    if (input == null || input.isEmpty()) {
      return result;
    }

    StringBuilder current = new StringBuilder();
    boolean inQuotes = false;
    boolean tokenStarted = false;

    for (int i = 0; i < input.length(); i++) {
      char c = input.charAt(i);
      if (c == '"') {
        inQuotes = !inQuotes;
        tokenStarted = true;
      } else if (c == ' ' && !inQuotes) {
        if (tokenStarted) {
          result.add(current.toString());
          current.setLength(0);
          tokenStarted = false;
        }
      } else {
        current.append(c);
        tokenStarted = true;
      }
    }
    if (tokenStarted) {
      result.add(current.toString());
    }
    return result;
  }
}
