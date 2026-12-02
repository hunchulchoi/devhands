package devhands;

import devhands.cli.ApplyCommand;
import devhands.cli.TestCommand;
import picocli.CommandLine;
import picocli.CommandLine.Command;

@Command(
    name = "devhands",
    mixinStandardHelpOptions = true,
    subcommands = {ApplyCommand.class, TestCommand.class},
    description = "DevEye batch checkout/checkin helper.")
public class Main implements Runnable {

  @Override
  public void run() {
    CommandLine.usage(this, System.err);
  }

  public static void main(String[] args) {
    CommandLine cmd = new CommandLine(new Main());
    cmd.setExecutionExceptionHandler(
        (ex, c, parseResult) -> {
          c.getErr().println("ERROR: " + ex);
          return ApplyCommand.EXIT_FAIL;
        });
    cmd.setParameterExceptionHandler(
        (ex, args1) -> {
          ex.getCommandLine().getErr().println(ex.getMessage());
          ex.getCommandLine().usage(ex.getCommandLine().getErr());
          return ApplyCommand.EXIT_USAGE;
        });
    int code;
    try {
      code = cmd.execute(args);
    } catch (Throwable t) {
      System.err.println("ERROR: " + t);
      code = ApplyCommand.EXIT_FAIL;
    }
    System.exit(code);
  }
}
