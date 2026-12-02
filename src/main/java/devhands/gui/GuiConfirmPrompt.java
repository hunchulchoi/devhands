package devhands.gui;

import devhands.scm.ConfirmPrompt;
import java.awt.Component;
import java.lang.reflect.InvocationTargetException;
import java.util.concurrent.Callable;
import javax.swing.JOptionPane;
import javax.swing.JPasswordField;
import javax.swing.SwingUtilities;

/** Swing dialogs as {@link ConfirmPrompt}. Safe to call from a worker thread. */
final class GuiConfirmPrompt implements ConfirmPrompt {
  private final Component parent;

  GuiConfirmPrompt(Component parent) {
    this.parent = parent;
  }

  @Override
  public boolean confirm(final String message) {
    Integer r =
        onEdt(
            new Callable<Integer>() {
              @Override
              public Integer call() {
                return JOptionPane.showConfirmDialog(
                    parent, message, "확인", JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE);
              }
            });
    return r != null && r == JOptionPane.YES_OPTION;
  }

  @Override
  public String ask(final String message) {
    String s =
        onEdt(
            new Callable<String>() {
              @Override
              public String call() {
                return JOptionPane.showInputDialog(parent, message, "입력", JOptionPane.QUESTION_MESSAGE);
              }
            });
    return s == null ? "" : s.trim();
  }

  /** @return typed password, empty string if cancelled */
  String askPassword(final String message) {
    char[] c =
        onEdt(
            new Callable<char[]>() {
              @Override
              public char[] call() {
                JPasswordField f = new JPasswordField(20);
                int r =
                    JOptionPane.showConfirmDialog(
                        parent,
                        new Object[] {message, f},
                        "비밀번호",
                        JOptionPane.OK_CANCEL_OPTION,
                        JOptionPane.PLAIN_MESSAGE);
                return r == JOptionPane.OK_OPTION ? f.getPassword() : new char[0];
              }
            });
    return c == null ? "" : new String(c);
  }

  private static <T> T onEdt(final Callable<T> task) {
    if (SwingUtilities.isEventDispatchThread()) {
      try {
        return task.call();
      } catch (Exception e) {
        throw new IllegalStateException(e);
      }
    }
    final Object[] box = new Object[1];
    try {
      SwingUtilities.invokeAndWait(
          new Runnable() {
            @Override
            public void run() {
              try {
                box[0] = task.call();
              } catch (Exception e) {
                throw new IllegalStateException(e);
              }
            }
          });
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      return null;
    } catch (InvocationTargetException e) {
      throw new IllegalStateException(e.getCause());
    }
    @SuppressWarnings("unchecked")
    T t = (T) box[0];
    return t;
  }
}
