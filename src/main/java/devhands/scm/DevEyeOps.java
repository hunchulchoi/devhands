package devhands.scm;

import java.nio.file.Path;
import java.util.List;

public interface DevEyeOps extends AutoCloseable {

  void checkout(String vcsPath) throws Exception;

  void checkin(Path localFile, String vcsPath, String srid, String comment) throws Exception;

  void add(Path localFile, String vcsPath, String srid, String comment) throws Exception;

  default boolean exists(String vcsPath) throws Exception {
    return true;
  }

  /** SRs assigned to me that are in dev step (candidates for checkin SRID). */
  List<SrSummary> listMyDevSrs() throws Exception;

  @Override
  void close() throws Exception;
}
