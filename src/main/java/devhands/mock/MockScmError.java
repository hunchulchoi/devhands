package devhands.mock;

/** Internal error mapped directly to DevEye FTP/SCM numeric reply codes. */
public final class MockScmError extends Exception {

  private final int code;

  public MockScmError(int code, String message) {
    super(message);
    this.code = code;
  }

  public int getCode() {
    return code;
  }
}
