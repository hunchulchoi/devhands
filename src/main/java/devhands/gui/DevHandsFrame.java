package devhands.gui;

import devhands.archive.ArchiveExtractor;
import devhands.config.CryptoFactories;
import devhands.config.AppProperties;
import devhands.config.HealthCheck;
import devhands.config.HealthGrade;
import devhands.config.HealthItem;
import devhands.config.HealthReport;
import devhands.config.SecretCrypto;
import devhands.db.DbApplyReport;
import devhands.db.DbApplyService;
import devhands.db.DbTarget;
import devhands.db.SqlSet;
import devhands.db.SqlSetScanner;
import devhands.env.EnvAdapter;
import devhands.model.ApplyMode;
import devhands.report.ApplyReport;
import devhands.scm.ApplyRequest;
import devhands.scm.ApplyService;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.DriverManager;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.prefs.Preferences;
import javax.swing.JButton;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;

/** Main window: health list, drop zone, Apply (DEV SQL + DevEye) and PROD SQL button. */
public final class DevHandsFrame extends JFrame {
  private static final long serialVersionUID = 1L;
  private static final String PREF_PROPS = "propsPath";
  private static final String DEFAULT_PROPS = "devhands.properties";

  private final HealthPanel healthPanel = new HealthPanel();
  private final JTextArea log = new JTextArea();
  private final JButton openBtn = new JButton("설정 열기");
  private final JButton reloadBtn = new JButton("Reload config");
  private final JButton applyBtn = new JButton("Apply (개발)");
  private final JButton prodBtn = new JButton("운영 DB 반영");
  private final JLabel patchLabel = new JLabel("패치 없음");
  private final DropPanel dropPanel;
  private final GuiConfirmPrompt prompt = new GuiConfirmPrompt(this);
  private final Preferences prefs = Preferences.userNodeForPackage(DevHandsFrame.class);

  // UI-thread state
  private Path chosenProps;
  private Path propsFile;
  private AppProperties props;
  private SecretCrypto crypto;
  private HealthReport health;
  private Path patchRoot;
  private String patchName;
  private boolean devSqlOk;
  private boolean prodDone;
  private boolean busy;

  public DevHandsFrame() {
    super("DevHands");
    setDefaultCloseOperation(EXIT_ON_CLOSE);
    dropPanel =
        new DropPanel(
            new DropPanel.Listener() {
              @Override
              public void patchDropped(Path path) {
                onDrop(path);
              }
            });
    log.setEditable(false);

    JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT));
    bar.add(openBtn);
    bar.add(reloadBtn);
    bar.add(applyBtn);
    bar.add(prodBtn);
    bar.add(patchLabel);

    JPanel top = new JPanel(new BorderLayout());
    top.add(new JScrollPane(healthPanel), BorderLayout.WEST);
    top.add(dropPanel, BorderLayout.CENTER);

    JSplitPane split =
        new JSplitPane(JSplitPane.VERTICAL_SPLIT, top, new JScrollPane(log));
    split.setResizeWeight(0.4);
    getContentPane().add(bar, BorderLayout.NORTH);
    getContentPane().add(split, BorderLayout.CENTER);
    setPreferredSize(new Dimension(1000, 640));
    pack();
    setLocationRelativeTo(null);

    openBtn.addActionListener(
        new ActionListener() {
          @Override
          public void actionPerformed(ActionEvent e) {
            chooseProps();
          }
        });
    reloadBtn.addActionListener(
        new ActionListener() {
          @Override
          public void actionPerformed(ActionEvent e) {
            loadConfig(false);
          }
        });
    applyBtn.addActionListener(
        new ActionListener() {
          @Override
          public void actionPerformed(ActionEvent e) {
            runApply();
          }
        });
    prodBtn.addActionListener(
        new ActionListener() {
          @Override
          public void actionPerformed(ActionEvent e) {
            runProd();
          }
        });
    addWindowListener(
        new WindowAdapter() {
          @Override
          public void windowOpened(WindowEvent e) {
            loadConfig(true);
          }
        });
    updateButtons();
  }

  // ---------- config + health ----------

  private static final class Loaded {
    Path file;
    AppProperties props;
    SecretCrypto crypto;
    HealthReport health;
    String cryptoWarning;
  }

  private Path resolvePropsFile() {
    if (chosenProps != null) {
      return chosenProps;
    }
    Path cwd = Paths.get(DEFAULT_PROPS);
    if (Files.isRegularFile(cwd)) {
      return cwd;
    }
    String saved = prefs.get(PREF_PROPS, null);
    if (saved != null && Files.isRegularFile(Paths.get(saved))) {
      return Paths.get(saved);
    }
    return cwd;
  }

  private void chooseProps() {
    JFileChooser fc = new JFileChooser(new java.io.File("."));
    fc.setDialogTitle("devhands.properties 선택");
    if (fc.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
      chosenProps = fc.getSelectedFile().toPath();
      prefs.put(PREF_PROPS, chosenProps.toAbsolutePath().toString());
      loadConfig(true);
    }
  }

  private void loadConfig(final boolean warnDialog) {
    if (busy) {
      return;
    }
    final Path file = resolvePropsFile();
    setBusy(true);
    appendLog("설정 로드/점검: " + file.toAbsolutePath());
    new SwingWorker<Loaded, Void>() {
      @Override
      protected Loaded doInBackground() {
        Loaded l = new Loaded();
        l.file = file;
        try {
          l.crypto = new SecretCrypto(CryptoFactories.bestAvailable());
        } catch (RuntimeException e) {
          l.cryptoWarning = e.getMessage();
          l.crypto = new SecretCrypto(new UnavailableCryptoBackend(e.getMessage()));
        }
        try {
          if (Files.isRegularFile(file)) {
            l.props = AppProperties.load(file);
          }
        } catch (IOException e) {
          l.props = null;
        }
        l.health = HealthCheck.check(l.props, file, l.crypto);
        return l;
      }

      @Override
      protected void done() {
        setBusy(false);
        try {
          Loaded l = get();
          propsFile = l.file;
          props = l.props;
          crypto = l.crypto;
          health = l.health;
          healthPanel.update(health);
          if (l.cryptoWarning != null) {
            appendLog("WARN 암호키 없음 (ENC 값 복호화 불가): " + l.cryptoWarning);
          }
          appendLog("점검 결과: " + health.worst());
          if (warnDialog && health.hasWarnOrError()) {
            showHealthWarning(health);
          }
        } catch (Exception e) {
          appendLog("ERROR 설정 로드 실패: " + rootMessage(e));
        }
        updateButtons();
      }
    }.execute();
  }

  private void showHealthWarning(HealthReport r) {
    StringBuilder b = new StringBuilder("점검에서 문제가 발견되었습니다:\n\n");
    for (HealthItem i : r.getItems()) {
      if (i.getGrade() != HealthGrade.OK) {
        b.append(HealthPanel.symbol(i.getGrade())).append(' ').append(i.getId()).append(": ")
            .append(i.getMessage()).append('\n');
      }
    }
    JOptionPane.showMessageDialog(
        this,
        b.toString(),
        "설정 점검",
        r.hasError() ? JOptionPane.ERROR_MESSAGE : JOptionPane.WARNING_MESSAGE);
  }

  // ---------- drop ----------

  private void onDrop(final Path dropped) {
    if (busy) {
      appendLog("작업 중: 드롭 무시");
      return;
    }
    final Path alzip = props == null ? null : props.getAlzipPath();
    setBusy(true);
    appendLog("패치 준비: " + dropped);
    new SwingWorker<Path, Void>() {
      @Override
      protected Path doInBackground() throws Exception {
        return PatchLocator.resolveRoot(ArchiveExtractor.extractToTemp(dropped, alzip));
      }

      @Override
      protected void done() {
        setBusy(false);
        try {
          patchRoot = get();
          patchName = PatchLocator.patchName(dropped);
          devSqlOk = false;
          prodDone = false;
          patchLabel.setText("패치: " + patchName);
          dropPanel.setPatchText("패치: " + patchName + "  (" + patchRoot + ")");
          appendLog("패치 루트: " + patchRoot);
        } catch (Exception e) {
          String m = rootMessage(e);
          appendLog("ERROR 패치 풀기 실패: " + m);
          JOptionPane.showMessageDialog(
              DevHandsFrame.this, m, "패치 풀기 실패", JOptionPane.ERROR_MESSAGE);
        }
        updateButtons();
      }
    }.execute();
  }

  // ---------- apply (DEV) ----------

  private static final class ApplyOutcome {
    boolean devSqlApplied;
    boolean failed;
  }

  private void runApply() {
    if (busy || patchRoot == null || props == null || health == null || health.hasError()) {
      return;
    }
    final Path patch = patchRoot;
    final AppProperties p = props;
    final SecretCrypto c = crypto;
    final boolean devDbOk = health.gradeOf("db_dev") == HealthGrade.OK;
    setBusy(true);
    appendLog("=== Apply 시작: " + patchName + " ===");
    new SwingWorker<ApplyOutcome, Void>() {
      @Override
      protected ApplyOutcome doInBackground() {
        ApplyOutcome o = new ApplyOutcome();
        try {
          applyAll(patch, p, c, devDbOk, o);
        } catch (Exception e) {
          o.failed = true;
          appendLog("ERROR " + rootMessage(e));
        }
        return o;
      }

      @Override
      protected void done() {
        setBusy(false);
        try {
          ApplyOutcome o = get();
          if (o.devSqlApplied) {
            devSqlOk = true;
            appendLog("개발 SQL 반영 성공: 「운영 DB 반영」 활성화 가능");
          }
          appendLog("=== Apply 종료" + (o.failed ? " (실패)" : "") + " ===");
        } catch (Exception e) {
          appendLog("ERROR " + rootMessage(e));
        }
        updateButtons();
      }
    }.execute();
  }

  private void applyAll(Path patch, AppProperties p, SecretCrypto c, boolean devDbOk, ApplyOutcome o)
      throws IOException {
    // 1. DEV SQL
    List<SqlSet> sets = SqlSetScanner.scan(patch.resolve("2_db"));
    if (!sets.isEmpty()) {
      if (!devDbOk) {
        if (!prompt.confirm("개발 DB 사용 불가 (점검 WARN). DB 없이 소스만 진행할까요?")) {
          o.failed = true;
          appendLog("중단: 개발 DB 미사용 거부");
          return;
        }
        appendLog("WARN 개발 DB 건너뜀: SQL 미실행");
      } else {
        DbApplyReport r = applyDb(DbTarget.DEV, patch, p, c, true);
        if (!r.isSuccess()) {
          o.failed = true;
          appendLog("ERROR 개발 SQL 실패: 소스 apply 안 함");
          return;
        }
        o.devSqlApplied = true;
      }
    }

    // 2. DevEye source apply
    Path files = PatchLocator.findFilesTxt(patch);
    if (files == null) {
      appendLog("WARN *-FILES.txt 없음: 소스 apply 건너뜀");
      return;
    }
    String pw;
    try {
      pw = p.getDeveyePasswordPlain(c);
    } catch (RuntimeException e) {
      pw = null;
    }
    if (pw == null || pw.isEmpty()) {
      pw = prompt.askPassword("DevEye 비밀번호");
      if (pw.isEmpty()) {
        o.failed = true;
        appendLog("중단: DevEye 비밀번호 없음");
        return;
      }
    }
    ApplyRequest req =
        new ApplyRequest()
            .setPatchDir(patch)
            .setEnv(EnvAdapter.fromProps(p, pw))
            .setFilesPath(files)
            .setMode(ApplyMode.ALL)
            .setPassword(pw)
            .setConfirmPrompt(prompt)
            .setDbHandled(true);
    ApplyReport rep = new ApplyService(logStream()).apply(req);
    for (String m : rep.getMessages()) {
      appendLog(m);
    }
    for (ApplyReport.Row row : rep.getRows()) {
      appendLog(row.getProjectKey() + " " + row);
    }
    boolean aborted = false;
    for (String m : rep.getMessages()) {
      if (m != null && m.startsWith("ERROR")) {
        aborted = true;
      }
    }
    if (rep.hasFailures() || aborted) {
      o.failed = true;
    }
  }

  // ---------- PROD ----------

  private void runProd() {
    if (busy || !devSqlOk || prodDone || patchRoot == null || props == null) {
      return;
    }
    final Path patch = patchRoot;
    final AppProperties p = props;
    final SecretCrypto c = crypto;
    String target = p.getDbUser(DbTarget.PROD) + "@" + p.getDbUrl(DbTarget.PROD);
    if (!ProdConfirm.confirm(prompt, patchName, target)) {
      appendLog("운영 반영 취소");
      return;
    }
    setBusy(true);
    appendLog("=== 운영 SQL 반영 시작: " + patchName + " ===");
    new SwingWorker<Boolean, Void>() {
      @Override
      protected Boolean doInBackground() {
        try {
          return applyDb(DbTarget.PROD, patch, p, c, false).isSuccess();
        } catch (Exception e) {
          appendLog("ERROR " + rootMessage(e));
          return Boolean.FALSE;
        }
      }

      @Override
      protected void done() {
        setBusy(false);
        try {
          if (get()) {
            prodDone = true;
            appendLog("=== 운영 SQL 반영 성공 ===");
          } else {
            appendLog("=== 운영 SQL 반영 실패 ===");
          }
        } catch (Exception e) {
          appendLog("ERROR " + rootMessage(e));
        }
        updateButtons();
      }
    }.execute();
  }

  // ---------- db ----------

  private DbApplyReport applyDb(
      DbTarget t, Path patch, AppProperties p, SecretCrypto c, boolean rollbackOnFail) {
    String url = p.getDbUrl(t);
    String user = p.getDbUser(t);
    String pw = p.getDbPasswordPlain(t, c);
    if (url == null || user == null || pw == null) {
      throw new IllegalStateException("DB_" + t + " URL/USER/PASSWORD 설정 필요");
    }
    appendLog(t + " DB 접속: " + user + "@" + url);
    DriverManager.setLoginTimeout(10);
    try (Connection conn = DriverManager.getConnection(url, user, pw)) {
      DbApplyReport r = new DbApplyService().apply(patch, conn, rollbackOnFail);
      for (DbApplyReport.SetResult s : r.getResults()) {
        appendLog(t + " SQL " + s);
      }
      if (r.getResults().isEmpty()) {
        appendLog(t + " SQL 세트 없음");
      }
      return r;
    } catch (java.sql.SQLException e) {
      throw new IllegalStateException(t + " DB 접속 실패: " + e.getMessage().replace(pw, "***"), e);
    }
  }

  // ---------- ui helpers ----------

  private void setBusy(boolean b) {
    busy = b;
    updateButtons();
  }

  private void updateButtons() {
    boolean healthy = health != null && !health.hasError();
    openBtn.setEnabled(!busy);
    reloadBtn.setEnabled(!busy);
    applyBtn.setEnabled(!busy && patchRoot != null && healthy && props != null);
    prodBtn.setEnabled(
        !busy && devSqlOk && !prodDone && health != null && health.gradeOf("db_prod") == HealthGrade.OK);
    dropPanel.setDropEnabled(!busy);
  }

  void appendLog(final String msg) {
    Runnable r =
        new Runnable() {
          @Override
          public void run() {
            log.append(msg + "\n");
            log.setCaretPosition(log.getDocument().getLength());
          }
        };
    if (SwingUtilities.isEventDispatchThread()) {
      r.run();
    } else {
      SwingUtilities.invokeLater(r);
    }
  }

  /** PrintStream that forwards each line to the log area. */
  private PrintStream logStream() {
    OutputStream os =
        new OutputStream() {
          private final ByteArrayOutputStream buf = new ByteArrayOutputStream();

          @Override
          public void write(int b) {
            if (b == '\n') {
              flushLine();
            } else if (b != '\r') {
              buf.write(b);
            }
          }

          @Override
          public void flush() {
            // lines flush on newline
          }

          private void flushLine() {
            appendLog(new String(buf.toByteArray(), StandardCharsets.UTF_8));
            buf.reset();
          }
        };
    try {
      return new PrintStream(os, true, "UTF-8");
    } catch (java.io.UnsupportedEncodingException e) {
      throw new IllegalStateException(e);
    }
  }

  private static String rootMessage(Throwable t) {
    Throwable x = t;
    while ((x instanceof ExecutionException || x instanceof IllegalStateException) && x.getCause() != null
        && x.getMessage() == null) {
      x = x.getCause();
    }
    if (x instanceof ExecutionException && x.getCause() != null) {
      x = x.getCause();
    }
    return x.getMessage() == null ? x.getClass().getSimpleName() : x.getMessage();
  }
}
