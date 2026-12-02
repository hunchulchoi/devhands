package devhands.db;

import java.nio.file.Path;

/** One 2_db set: {@code <id>_<shortname>.{ddl,verify,rollback}.sql}. */
public final class SqlSet {
  private final String id;
  private final Path ddl;
  private final Path verify;
  private final Path rollback;

  public SqlSet(String id, Path ddl, Path verify, Path rollback) {
    this.id = id;
    this.ddl = ddl;
    this.verify = verify;
    this.rollback = rollback;
  }

  /** e.g. {@code 65_tcamp_add_rsvt}. */
  public String getId() {
    return id;
  }

  public Path getDdl() {
    return ddl;
  }

  public Path getVerify() {
    return verify;
  }

  public Path getRollback() {
    return rollback;
  }

  @Override
  public String toString() {
    return "SqlSet[" + id + "]";
  }
}
