package devhands.cli;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import devhands.model.ApplyMode;
import devhands.report.ApplyReport;
import devhands.report.ApplyReport.Action;
import devhands.report.ApplyReport.Row;
import devhands.report.ApplyReport.Status;
import devhands.scm.ApplyRequest;
import devhands.scm.ConfirmPrompt;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import picocli.CommandLine;

class ApplyCommandTest {

  @TempDir Path tmp;

  private Path patch;
  private Path env;
  private ByteArrayOutputStream outBuf;
  private ByteArrayOutputStream errBuf;
  private ApplyRequest captured;
  private ApplyReport reportToReturn;

  @BeforeEach
  void setUp() throws IOException {
    patch = Files.createDirectories(tmp.resolve("patch"));
    Files.write(
        patch.resolve("x-FILES.txt"),
        "twp/src/a/A.java\n".getBytes(StandardCharsets.UTF_8));
    env = tmp.resolve(".env");
    Files.write(
        env,
        ("SRC_ROOT=" + tmp.resolve("src") + "\nECLIPSE_WORKSPACE=" + tmp.resolve("ws")
                + "\nDEVEYE_PASSWORD=envpw\n")
            .getBytes(StandardCharsets.UTF_8));
    outBuf = new ByteArrayOutputStream();
    errBuf = new ByteArrayOutputStream();
    captured = null;
    reportToReturn = new ApplyReport();
  }

  private Path baseDir;

  private int run(String... args) throws Exception {
    return runWithPrompt(null, args);
  }

  private int runWithPrompt(ConfirmPrompt prompt, String... args) throws Exception {
    ApplyCommand cmd =
        new ApplyCommand()
            .setBaseDir(baseDir != null ? baseDir : tmp.resolve("empty-base"))
            .setStreams(new PrintStream(outBuf, true, "UTF-8"), new PrintStream(errBuf, true, "UTF-8"))
            .setApplier(
                new ApplyCommand.Applier() {
                  @Override
                  public ApplyReport apply(ApplyRequest request) {
                    captured = request;
                    return reportToReturn;
                  }
                });
    if (prompt != null) {
      cmd.setConfirmPrompt(prompt);
    }
    CommandLine cl = new CommandLine(cmd);
    cl.setErr(new java.io.PrintWriter(errBuf, true));
    return cl.execute(args);
  }

  @Test
  void parsesAllOptionsAndBuildsRequest() throws Exception {
    Path ws2 = tmp.resolve("ws2");
    int code =
        run(
            "--patch", patch.toString(),
            "--env", env.toString(),
            "--workspace", ws2.toString(),
            "--srid-map", "twp=282,twpadm=283",
            "--project-map", "twp=Name1",
            "--mode", "checkout",
            "--skip-copy",
            "--dry-run",
            "-y");
    assertEquals(0, code);
    assertEquals(patch, captured.getPatchDir());
    assertEquals(patch.resolve("x-FILES.txt"), captured.getFilesPath());
    assertEquals(ws2, captured.getEnv().getEclipseWorkspace());
    assertEquals(ApplyMode.CHECKOUT, captured.getMode());
    assertTrue(captured.isDryRun());
    assertTrue(captured.isSkipCopy());
    assertTrue(captured.isAutoConfirm());
    assertEquals("envpw", captured.getPassword());
    assertEquals("282", captured.getSridMap().get("twp"));
    assertEquals("283", captured.getSridMap().get("twpadm"));
    assertEquals("Name1", captured.getProjectMap().get("twp"));
  }

  @Test
  void passwordOptionOverridesEnv() throws Exception {
    assertEquals(0, run("--patch", patch.toString(), "--env", env.toString(), "--password", "cli"));
    assertEquals("cli", captured.getPassword());
    assertEquals(ApplyMode.ALL, captured.getMode());
    assertEquals(tmp.resolve("ws"), captured.getEnv().getEclipseWorkspace());
  }

  @Test
  void missingPasswordIsUsageError() throws Exception {
    Files.write(
        env,
        ("SRC_ROOT=/s\nECLIPSE_WORKSPACE=/w\n").getBytes(StandardCharsets.UTF_8));
    assertEquals(2, run("--patch", patch.toString(), "--env", env.toString()));
    assertTrue(errBuf.toString().contains("password"));
  }

  @Test
  void ambiguousFilesIsUsageError() throws Exception {
    Files.write(patch.resolve("y-FILES.txt"), new byte[0]);
    assertEquals(2, run("--patch", patch.toString(), "--env", env.toString()));
    Path explicit = patch.resolve("y-FILES.txt");
    assertEquals(
        0, run("--patch", patch.toString(), "--env", env.toString(), "--files", explicit.toString()));
    assertEquals(explicit, captured.getFilesPath());
  }

  @Test
  void badMapAndModeAreUsageErrors() throws Exception {
    assertEquals(
        2, run("--patch", patch.toString(), "--env", env.toString(), "--srid-map", "twp"));
    assertEquals(
        2, run("--patch", patch.toString(), "--env", env.toString(), "--mode", "bogus"));
    assertEquals(
        2, run("--patch", patch.toString(), "--env", tmp.resolve("nope").toString()));
    ConfirmPrompt empty =
        new ConfirmPrompt() {
          @Override
          public boolean confirm(String message) {
            return false;
          }

          @Override
          public String ask(String message) {
            return "";
          }
        };
    assertEquals(2, runWithPrompt(empty, "--env", env.toString())); // empty patch answer → usage
  }

  @Test
  void missingPatch_promptsAndUsesEnteredPath() throws Exception {
    final List<String> asks = new ArrayList<String>();
    ConfirmPrompt prompt =
        new ConfirmPrompt() {
          @Override
          public boolean confirm(String message) {
            return false;
          }

          @Override
          public String ask(String message) {
            asks.add(message);
            return patch.toString();
          }
        };
    assertEquals(0, runWithPrompt(prompt, "--env", env.toString()));
    assertEquals(1, asks.size());
    assertTrue(asks.get(0).contains("Patch directory"));
    assertEquals(patch, captured.getPatchDir());
  }

  @Test
  void missingPatch_withYesIsUsageError() throws Exception {
    assertEquals(2, run("--env", env.toString(), "--yes"));
    assertTrue(errBuf.toString().contains("--patch"));
  }

  @Test
  void exitCodeReflectsReport() throws Exception {
    reportToReturn.addMessage("DbWarn: db changes");
    reportToReturn.addRow(new Row("twp", "a", "/a", Action.LOCK, Status.OK, ""));
    assertEquals(0, run("--patch", patch.toString(), "--env", env.toString()));
    assertTrue(errBuf.toString().contains("DbWarn"));
    assertTrue(outBuf.toString().contains("Summary:"));

    reportToReturn.addRow(new Row("twp", "b", "/b", Action.LOCK, Status.FAIL, "boom"));
    assertEquals(1, run("--patch", patch.toString(), "--env", env.toString()));
  }

  private void writeProps(Path file, String extra) throws IOException {
    Files.write(
        file,
        ("ECLIPSE_WORKSPACE=" + tmp.resolve("pws").toString().replace("\\", "\\\\")
                + "\nSRC_ROOT_TWP=" + tmp.resolve("twpsrc").toString().replace("\\", "\\\\")
                + "\n" + extra)
            .getBytes(StandardCharsets.UTF_8));
  }

  @Test
  void defaultPrefersPropertiesOverEnv() throws Exception {
    baseDir = Files.createDirectories(tmp.resolve("base"));
    Files.write(
        baseDir.resolve(".env"),
        ("SRC_ROOT=/s\nECLIPSE_WORKSPACE=/envws\nDEVEYE_PASSWORD=envpw\n")
            .getBytes(StandardCharsets.UTF_8));
    writeProps(baseDir.resolve("devhands.properties"), "DEVEYE_PASSWORD=propspw\n");
    assertEquals(0, run("--patch", patch.toString()));
    assertEquals("propspw", captured.getPassword());
    assertEquals(tmp.resolve("pws"), captured.getEnv().getEclipseWorkspace());
    assertEquals(tmp.resolve("twpsrc"), captured.getEnv().projectDir("twp"));
  }

  @Test
  void defaultFallsBackToEnv() throws Exception {
    baseDir = Files.createDirectories(tmp.resolve("base"));
    Files.write(
        baseDir.resolve(".env"),
        ("SRC_ROOT=/s\nECLIPSE_WORKSPACE=/envws\nDEVEYE_PASSWORD=envpw\n")
            .getBytes(StandardCharsets.UTF_8));
    assertEquals(0, run("--patch", patch.toString()));
    assertEquals("envpw", captured.getPassword());
  }

  @Test
  void noConfigAnywhereIsUsageError() throws Exception {
    baseDir = Files.createDirectories(tmp.resolve("base"));
    assertEquals(2, run("--patch", patch.toString()));
    assertTrue(errBuf.toString().contains("devhands.properties"));
  }

  @Test
  void explicitPropertiesFileKeepsMappingsOnWorkspaceOverride() throws Exception {
    Path props = tmp.resolve("my.properties");
    writeProps(props, "DEVEYE_PASSWORD=pp\n");
    Path ws2 = tmp.resolve("ws2");
    assertEquals(
        0, run("--patch", patch.toString(), "--env", props.toString(), "--workspace", ws2.toString()));
    assertEquals("pp", captured.getPassword());
    assertEquals(ws2, captured.getEnv().getEclipseWorkspace());
    assertEquals(tmp.resolve("twpsrc"), captured.getEnv().projectDir("twp"));
  }

  @Test
  void propertiesEncPasswordWithoutKeyIsUsageErrorUnlessCliPassword() throws Exception {
    Assumptions.assumeTrue(System.getenv("DEVHANDS_SECRET_KEY") == null);
    Path props = tmp.resolve("enc.properties");
    writeProps(props, "DEVEYE_PASSWORD=ENC(AAAA)\n");
    assertEquals(2, run("--patch", patch.toString(), "--env", props.toString()));
    assertTrue(errBuf.toString().contains("DEVHANDS_SECRET_KEY"));
    assertEquals(0, run("--patch", patch.toString(), "--env", props.toString(), "--password", "cli"));
    assertEquals("cli", captured.getPassword());
  }

  @Test
  void propertiesMissingRequiredKeysIsUsageError() throws Exception {
    Path props = tmp.resolve("bad.properties");
    Files.write(props, "DEVEYE_PASSWORD=x\n".getBytes(StandardCharsets.UTF_8));
    assertEquals(2, run("--patch", patch.toString(), "--env", props.toString()));
    assertTrue(errBuf.toString().contains("ECLIPSE_WORKSPACE"));
  }
}
