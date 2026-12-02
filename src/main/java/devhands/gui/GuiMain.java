package devhands.gui;

import java.awt.GraphicsEnvironment;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

/** Swing GUI entry. */
public final class GuiMain {

  private GuiMain() {}

  /** @return false when no display is available */
  public static boolean launch() {
    if (GraphicsEnvironment.isHeadless()) {
      System.err.println("ERROR: GUI needs a display (headless environment)");
      return false;
    }
    SwingUtilities.invokeLater(
        new Runnable() {
          @Override
          public void run() {
            try {
              UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            } catch (Exception ignore) {
              // default L&F
            }
            new DevHandsFrame().setVisible(true);
          }
        });
    return true;
  }

  public static void main(String[] args) {
    if (!launch()) {
      System.exit(1);
    }
  }
}
