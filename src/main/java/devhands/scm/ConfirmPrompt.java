package devhands.scm;

public interface ConfirmPrompt {

  /** Ask user a yes/no question. Returns true only on explicit yes. */
  boolean confirm(String message);
}
