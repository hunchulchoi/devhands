package devhands.config;

/** One health check result. {@code id} is a stable key (e.g. "workspace", "db_dev"). */
public final class HealthItem {
  private final String id;
  private final HealthGrade grade;
  private final String message;

  public HealthItem(String id, HealthGrade grade, String message) {
    if (id == null || grade == null) {
      throw new IllegalArgumentException("id/grade null");
    }
    this.id = id;
    this.grade = grade;
    this.message = message == null ? "" : message;
  }

  public String getId() {
    return id;
  }

  public HealthGrade getGrade() {
    return grade;
  }

  public String getMessage() {
    return message;
  }

  @Override
  public String toString() {
    return grade + " " + id + ": " + message;
  }
}
