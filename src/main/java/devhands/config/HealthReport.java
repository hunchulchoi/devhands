package devhands.config;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Ordered list of {@link HealthItem}. */
public final class HealthReport {
  private final List<HealthItem> items = new ArrayList<HealthItem>();

  void add(String id, HealthGrade grade, String message) {
    items.add(new HealthItem(id, grade, message));
  }

  public List<HealthItem> getItems() {
    return Collections.unmodifiableList(items);
  }

  /** @return first item with id, or null */
  public HealthItem get(String id) {
    for (HealthItem i : items) {
      if (i.getId().equals(id)) {
        return i;
      }
    }
    return null;
  }

  /** @return grade of item id, or null if absent */
  public HealthGrade gradeOf(String id) {
    HealthItem i = get(id);
    return i == null ? null : i.getGrade();
  }

  public HealthGrade worst() {
    HealthGrade w = HealthGrade.OK;
    for (HealthItem i : items) {
      if (i.getGrade().compareTo(w) > 0) {
        w = i.getGrade();
      }
    }
    return w;
  }

  public boolean hasError() {
    return worst() == HealthGrade.ERROR;
  }

  public boolean hasWarnOrError() {
    return worst() != HealthGrade.OK;
  }
}
