package devhands.scm;

import java.nio.file.Path;

public interface DevEyeOps extends AutoCloseable {

  void checkout(String vcsPath) throws Exception;

  void checkin(Path localFile, String vcsPath, String srid, String comment) throws Exception;

  void add(Path localFile, String vcsPath, String srid, String comment) throws Exception;

  default boolean exists(String vcsPath) throws Exception {
    return true;
  }

  @Override
  void close() throws Exception;
}
