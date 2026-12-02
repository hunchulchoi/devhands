package devhands.gui;

import java.awt.Color;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingConstants;
import javax.swing.TransferHandler;

/** Drop zone for patch .egg / .zip / directory. */
final class DropPanel extends JPanel {
  private static final long serialVersionUID = 1L;

  interface Listener {
    void patchDropped(Path path);
  }

  private final JLabel label = new JLabel("패치 egg / zip / 폴더를 여기에 드롭", SwingConstants.CENTER);
  private final Listener listener;
  private volatile boolean enabledDrop = true;

  DropPanel(Listener listener) {
    this.listener = listener;
    setLayout(new java.awt.BorderLayout());
    setBorder(BorderFactory.createDashedBorder(Color.GRAY, 2f, 4f, 2f, true));
    add(label, java.awt.BorderLayout.CENTER);
    setTransferHandler(
        new TransferHandler() {
          private static final long serialVersionUID = 1L;

          @Override
          public boolean canImport(TransferSupport s) {
            return enabledDrop && s.isDataFlavorSupported(DataFlavor.javaFileListFlavor);
          }

          @Override
          public boolean importData(TransferSupport s) {
            if (!canImport(s)) {
              return false;
            }
            try {
              Transferable t = s.getTransferable();
              @SuppressWarnings("unchecked")
              List<File> files = (List<File>) t.getTransferData(DataFlavor.javaFileListFlavor);
              Path p = firstAcceptable(files);
              if (p == null) {
                label.setText("지원 안 함 (egg / zip / 폴더만)");
                return false;
              }
              DropPanel.this.listener.patchDropped(p);
              return true;
            } catch (Exception e) {
              label.setText("드롭 실패: " + e.getMessage());
              return false;
            }
          }
        });
  }

  void setPatchText(String text) {
    label.setText(text);
  }

  void setDropEnabled(boolean on) {
    enabledDrop = on;
  }

  /** egg / zip file or directory. */
  static boolean isAcceptable(Path p) {
    if (p == null) {
      return false;
    }
    if (Files.isDirectory(p)) {
      return true;
    }
    if (!Files.isRegularFile(p) || p.getFileName() == null) {
      return false;
    }
    String n = p.getFileName().toString().toLowerCase(Locale.ROOT);
    return n.endsWith(".egg") || n.endsWith(".zip");
  }

  /** First acceptable entry of a dropped list, or null. */
  static Path firstAcceptable(List<File> files) {
    if (files == null) {
      return null;
    }
    for (File f : files) {
      Path p = f.toPath();
      if (isAcceptable(p)) {
        return p;
      }
    }
    return null;
  }
}
