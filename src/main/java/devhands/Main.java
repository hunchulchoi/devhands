package devhands;

import devhands.cli.ApplyCommand;
import devhands.cli.DecryptCommand;
import devhands.cli.EncryptCommand;
import devhands.cli.MockServerCommand;
import devhands.gui.GuiMain;
import picocli.CommandLine;
import picocli.CommandLine.Command;

@Command(
    name = "devhands",
    mixinStandardHelpOptions = true,
    subcommands = {
      ApplyCommand.class,
      EncryptCommand.class,
      DecryptCommand.class,
      MockServerCommand.class
    },
    description = "DevEye batch checkout/checkin helper.")
public class Main implements Runnable {

  @Override
  public void run() {
    CommandLine.usage(this, System.err);
  }

  public static void main(String[] args) {
    if (args.length == 0 || "gui".equals(args[0])) {
      if (!GuiMain.launch()) {
        System.exit(ApplyCommand.EXIT_FAIL);
      }
      return;
    }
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
