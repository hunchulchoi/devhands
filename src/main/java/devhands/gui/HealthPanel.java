package devhands.gui;

import devhands.config.HealthGrade;
import devhands.config.HealthItem;
import devhands.config.HealthReport;
import java.awt.Color;
import java.awt.Dimension;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JLabel;
import javax.swing.JPanel;

/** Startup/reload health list: one colored line per item. */
final class HealthPanel extends JPanel {
  private static final long serialVersionUID = 1L;

  HealthPanel() {
    setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
    setBorder(BorderFactory.createTitledBorder("점검"));
    setPreferredSize(new Dimension(340, 200));
  }

  void update(HealthReport report) {
    removeAll();
    if (report != null) {
      for (HealthItem i : report.getItems()) {
        JLabel l = new JLabel(symbol(i.getGrade()) + " " + i.getId() + ": " + i.getMessage());
        l.setForeground(color(i.getGrade()));
        l.setToolTipText(i.getMessage());
        add(l);
      }
    }
    revalidate();
    repaint();
  }

  static Color color(HealthGrade g) {
    switch (g) {
      case OK:
        return new Color(0, 128, 0);
      case WARN:
        return new Color(190, 130, 0);
      default:
        return new Color(200, 0, 0);
    }
  }

  static String symbol(HealthGrade g) {
    return g == HealthGrade.OK ? "[OK]" : g == HealthGrade.WARN ? "[WARN]" : "[ERROR]";
  }
}
