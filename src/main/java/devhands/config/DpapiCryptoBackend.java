package devhands.config;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Windows DPAPI via PowerShell {@code ProtectedData} (CurrentUser). No JNI. Injectable runner for
 * tests.
 */
public final class DpapiCryptoBackend implements CryptoBackend {

  /** Runs a PowerShell snippet; returns stdout trimmed. */
  public interface PsRunner {
    String run(String script) throws IOException;
  }

  private static final String ASSEMBLY = "Add-Type -AssemblyName System.Security; ";

  private final PsRunner runner;

  public DpapiCryptoBackend() {
    this(DpapiCryptoBackend::runPowerShell);
  }

  public DpapiCryptoBackend(PsRunner runner) {
    if (runner == null) {
      throw new IllegalArgumentException("runner null");
    }
    this.runner = runner;
  }

  /** Round-trip probe; throws if DPAPI unavailable. */
  public void probe() {
    byte[] plain = "devhands-probe".getBytes(StandardCharsets.UTF_8);
    byte[] got = unprotect(protect(plain));
    if (!Arrays.equals(plain, got)) {
      throw new IllegalStateException("DPAPI probe mismatch");
    }
  }

  @Override
  public byte[] protect(byte[] plain) {
    byte[] in = plain == null ? new byte[0] : plain;
    String b64in = Base64.getEncoder().encodeToString(in);
    String script =
        ASSEMBLY
            + "$b=[Convert]::FromBase64String('"
            + b64in
            + "');"
            + "$p=[System.Security.Cryptography.ProtectedData]::Protect("
            + "$b,$null,[System.Security.Cryptography.DataProtectionScope]::CurrentUser);"
            + "[Convert]::ToBase64String($p)";
    try {
      String out = runner.run(script);
      return Base64.getDecoder().decode(out.trim());
    } catch (IOException e) {
      throw new IllegalStateException("DPAPI protect failed", e);
    } catch (IllegalArgumentException e) {
      throw new IllegalStateException("DPAPI protect returned invalid base64", e);
    }
  }

  @Override
  public byte[] unprotect(byte[] data) {
    if (data == null || data.length == 0) {
      throw new IllegalArgumentException("Invalid DPAPI payload");
    }
    String b64in = Base64.getEncoder().encodeToString(data);
    String script =
        ASSEMBLY
            + "$p=[Convert]::FromBase64String('"
            + b64in
            + "');"
            + "$b=[System.Security.Cryptography.ProtectedData]::Unprotect("
            + "$p,$null,[System.Security.Cryptography.DataProtectionScope]::CurrentUser);"
            + "[Convert]::ToBase64String($b)";
    try {
      String out = runner.run(script);
      return Base64.getDecoder().decode(out.trim());
    } catch (IOException e) {
      throw new IllegalArgumentException("DPAPI unprotect failed", e);
    } catch (IllegalArgumentException e) {
      throw new IllegalArgumentException("DPAPI unprotect failed", e);
    }
  }

  static String runPowerShell(String script) throws IOException {
    List<String> cmd = new ArrayList<String>();
    cmd.add("powershell.exe");
    cmd.add("-NoProfile");
    cmd.add("-NonInteractive");
    cmd.add("-Command");
    cmd.add(script);
    ProcessBuilder pb = new ProcessBuilder(cmd).redirectErrorStream(true);
    Process p = pb.start();
    StringBuilder out = new StringBuilder();
    try (BufferedReader r =
        new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
      String line;
      while ((line = r.readLine()) != null) {
        if (out.length() > 0) {
          out.append('\n');
        }
        out.append(line);
      }
    }
    try {
      if (!p.waitFor(30, TimeUnit.SECONDS)) {
        p.destroyForcibly();
        throw new IOException("PowerShell DPAPI timed out");
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      p.destroyForcibly();
      throw new IOException("Interrupted waiting for PowerShell", e);
    }
    if (p.exitValue() != 0) {
      throw new IOException("PowerShell exit " + p.exitValue() + ": " + out);
    }
    return out.toString();
  }
}
