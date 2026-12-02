package devhands.scm;

public interface ConfirmPrompt {

  /** Ask user a yes/no question. Returns true only on explicit yes. */
  boolean confirm(String message);

  /** Ask user for a free-text answer (trimmed). Empty string if cancelled/EOF. */
  String ask(String message);
}
