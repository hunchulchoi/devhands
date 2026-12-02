package devhands.db;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Runs an Oracle SQL script over JDBC: split into statements, execute one by one, stop at first
 * failure.
 *
 * <p>Oracle note: unquoted identifiers are stored UPPERCASE (e.g. {@code user_tab_columns} filters
 * must use {@code 'TCAMP_RSVT'}, {@code 'ADD_RSVT_YN'}).
 *
 * <p>verifyMode: every SELECT/WITH statement must return at least 1 row, else failure.
 *
 * <p>Splitter limitations (v1, best-effort):
 *
 * <ul>
 *   <li>Splits on {@code ;} outside '...' strings, "..." identifiers, {@code --} and block
 *       comments. Trailing {@code ;} removed (Oracle JDBC rejects it).
 *   <li>PL/SQL: statement starting with BEGIN / DECLARE / CREATE [OR REPLACE] PROCEDURE|FUNCTION|
 *       PACKAGE|TRIGGER|TYPE is one unit, ended by a line containing only {@code /}, or by an
 *       unindented {@code END[ name];} line, or by EOF. Keep inner END lines indented. Trailing
 *       {@code END;} is kept (required by Oracle).
 *   <li>Inner {@code END IF;} / {@code END LOOP;} / {@code END CASE;} never end a block, but a
 *       nested plain {@code END;} at column 0 would end it early: indent nested blocks. A {@code /}
 *       line right after a closed block is discarded.
 *   <li>Optimizer hints ({@code /*+ ... *}{@code /}) are kept; other comments are stripped.
 *   <li>No SQL*Plus commands (SET, WHENEVER, ...). q-quote literals {@code q'[..]'} unsupported.
 * </ul>
 */
public class OracleSqlRunner {

  private static final Pattern PLSQL_START =
      Pattern.compile(
          "^(BEGIN|DECLARE|CREATE\\s+(OR\\s+REPLACE\\s+)?(EDITIONABLE\\s+|NONEDITIONABLE\\s+)?"
              + "(PROCEDURE|FUNCTION|PACKAGE|TRIGGER|TYPE)\\b).*",
          Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
  /** END[ label]; but not END IF / END LOOP / END CASE. */
  private static final String END_TAIL =
      "END(?!\\s+(IF|LOOP|CASE)\\b)(\\s+[A-Za-z_][\\w$#]*)?\\s*;";
  private static final Pattern ONE_LINE_END =
      Pattern.compile("\\b" + END_TAIL + "$", Pattern.CASE_INSENSITIVE);
  private static final Pattern BLOCK_END_LINE =
      Pattern.compile("^" + END_TAIL + "$", Pattern.CASE_INSENSITIVE);
  private static final Pattern ONE_LINE_BLOCK =
      Pattern.compile("^(BEGIN|DECLARE)\\b.*\\b" + END_TAIL + "$", Pattern.CASE_INSENSITIVE);

  public ScriptResult runScript(Connection c, Path sqlFile, boolean verifyMode) {
    return runScript(new JdbcStatementExecutor(c), sqlFile, verifyMode);
  }

  public ScriptResult runScript(StatementExecutor exec, Path sqlFile, boolean verifyMode) {
    String text;
    try {
      text = new String(Files.readAllBytes(sqlFile), StandardCharsets.UTF_8);
    } catch (IOException e) {
      return ScriptResult.failed(0, 0, null, "Cannot read " + sqlFile + ": " + e.getMessage());
    }
    List<String> statements = split(text);
    int n = 0;
    for (String sql : statements) {
      n++;
      try {
        StatementExecutor.Result r = exec.execute(sql);
        if (verifyMode && isSelectLike(sql) && (!r.isQuery() || r.getRows() < 1)) {
          return ScriptResult.failed(
              n, n, sql, "verify failed: statement " + n + " returned 0 rows: " + abbreviate(sql));
        }
      } catch (SQLException e) {
        return ScriptResult.failed(
            n, n, sql, "statement " + n + " failed: " + e.getMessage() + ": " + abbreviate(sql));
      }
    }
    return ScriptResult.ok(n);
  }

  static boolean isSelectLike(String sql) {
    String head = sql.trim().toUpperCase(Locale.ROOT);
    return head.startsWith("SELECT") || head.startsWith("WITH");
  }

  private static String abbreviate(String sql) {
    String s = sql.replaceAll("\\s+", " ").trim();
    return s.length() > 120 ? s.substring(0, 117) + "..." : s;
  }

  /** Split script into executable statements (see class doc for limits). */
  static List<String> split(String text) {
    List<String> out = new ArrayList<String>();
    StringBuilder cur = new StringBuilder();
    boolean plsql = false;
    int len = text.length();
    int i = 0;
    while (i < len) {
      char ch = text.charAt(i);
      // line comment
      if (ch == '-' && i + 1 < len && text.charAt(i + 1) == '-') {
        while (i < len && text.charAt(i) != '\n') {
          i++;
        }
        continue;
      }
      // block comment
      if (ch == '/' && i + 1 < len && text.charAt(i + 1) == '*') {
        int end = text.indexOf("*/", i + 2);
        int stop = end < 0 ? len : end + 2;
        if (i + 2 < len && text.charAt(i + 2) == '+') {
          cur.append(text, i, stop); // optimizer hint
        } else {
          cur.append(' ');
        }
        i = stop;
        continue;
      }
      // quoted string / identifier
      if (ch == '\'' || ch == '"') {
        int j = i + 1;
        while (j < len) {
          if (text.charAt(j) == ch) {
            if (j + 1 < len && text.charAt(j + 1) == ch) {
              j += 2;
              continue;
            }
            break;
          }
          j++;
        }
        int end = Math.min(j + 1, len);
        cur.append(text, i, end);
        i = end;
        continue;
      }
      if (ch == ';' && !plsql) {
        String stmt = cur.toString().trim();
        cur.setLength(0);
        if (!stmt.isEmpty()) {
          out.add(stmt);
        }
        i++;
        continue;
      }
      if (ch == ';' && plsql) {
        cur.append(ch);
        // end of PL/SQL block if the current line is an unindented END[ name];
        if (endsWithBlockEndLine(cur)) {
          out.add(cur.toString().trim());
          cur.setLength(0);
          plsql = false;
        }
        i++;
        continue;
      }
      if (ch == '/' && !plsql && cur.toString().trim().isEmpty() && isSlashLine(text, i)) {
        i++; // stray terminator after an already-closed block
        continue;
      }
      if (ch == '/' && plsql && isSlashLine(text, i)) {
        String stmt = cur.toString().trim();
        cur.setLength(0);
        if (!stmt.isEmpty()) {
          out.add(stmt);
        }
        plsql = false;
        i++;
        continue;
      }
      cur.append(ch);
      i++;
      if (!plsql && isWordBoundary(cur) && PLSQL_START.matcher(cur.toString().trim()).matches()) {
        plsql = true;
      }
    }
    String rest = cur.toString().trim();
    if (!rest.isEmpty()) {
      out.add(rest);
    }
    return out;
  }

  /** PL/SQL start is checked only right after whitespace, while statement head is still short. */
  private static boolean isWordBoundary(StringBuilder cur) {
    int n = cur.length();
    return n > 0 && n < 200 && Character.isWhitespace(cur.charAt(n - 1));
  }

  private static boolean endsWithBlockEndLine(StringBuilder cur) {
    String all = cur.toString();
    String trimmed = all.trim();
    if (trimmed.indexOf('\n') < 0) {
      // whole statement on one line: "BEGIN NULL; END;"
      return ONE_LINE_END.matcher(trimmed).find();
    }
    String line = all.substring(all.lastIndexOf('\n') + 1);
    if (line.isEmpty() || Character.isWhitespace(line.charAt(0))) {
      return false; // indented line: nested block, keep going
    }
    String l = line.trim();
    return BLOCK_END_LINE.matcher(l).matches() || ONE_LINE_BLOCK.matcher(l).matches();
  }

  /** '/' alone on its line (only whitespace around). */
  private static boolean isSlashLine(String text, int pos) {
    int a = pos - 1;
    while (a >= 0 && text.charAt(a) != '\n') {
      if (!Character.isWhitespace(text.charAt(a))) {
        return false;
      }
      a--;
    }
    int b = pos + 1;
    while (b < text.length() && text.charAt(b) != '\n') {
      if (!Character.isWhitespace(text.charAt(b))) {
        return false;
      }
      b++;
    }
    return true;
  }

  /** Real JDBC executor. */
  static final class JdbcStatementExecutor implements StatementExecutor {
    private final Connection conn;

    JdbcStatementExecutor(Connection conn) {
      this.conn = conn;
    }

    @Override
    public Result execute(String sql) throws SQLException {
      try (Statement st = conn.createStatement()) {
        boolean hasRs = st.execute(sql);
        if (!hasRs) {
          return Result.update();
        }
        int rows = 0;
        try (ResultSet rs = st.getResultSet()) {
          while (rs.next()) {
            rows++;
          }
        }
        return Result.query(rows);
      }
    }
  }
}
