package devhands.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import devhands.scm.ConfirmPrompt;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class ProdConfirmTest {

  private static final class Fake implements ConfirmPrompt {
    final List<String> answers;
    int asked;

    Fake(String... a) {
      answers = new ArrayList<String>(Arrays.asList(a));
    }

    @Override
    public boolean confirm(String message) {
      return false;
    }

    @Override
    public String ask(String message) {
      asked++;
      return answers.isEmpty() ? "" : answers.remove(0);
    }
  }

  @Test
  void bothAnswersCorrect() {
    assertTrue(ProdConfirm.confirm(new Fake("p1", "운영"), "p1", "u@db"));
  }

  @Test
  void wrongNameStopsBeforeSecondAsk() {
    Fake f = new Fake("nope", "운영");
    assertFalse(ProdConfirm.confirm(f, "p1", "u@db"));
    assertEquals(1, f.asked);
  }

  @Test
  void wrongWordFails() {
    assertFalse(ProdConfirm.confirm(new Fake("p1", "prod"), "p1", "u@db"));
    assertFalse(ProdConfirm.confirm(new Fake("p1"), "p1", "u@db"));
  }
}
