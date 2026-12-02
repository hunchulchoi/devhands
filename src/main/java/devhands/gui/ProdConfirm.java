package devhands.gui;

import devhands.scm.ConfirmPrompt;

/** Double confirmation before running SQL on PROD: type patch name, then type 운영. */
final class ProdConfirm {
  static final String WORD = "운영";

  private ProdConfirm() {}

  static boolean confirm(ConfirmPrompt prompt, String patchName, String target) {
    String a =
        prompt.ask(
            "운영 DB(" + target + ")에 SQL을 반영합니다.\n확인: 패치 이름을 입력하세요 [" + patchName + "]");
    if (a == null || !a.trim().equals(patchName)) {
      return false;
    }
    String b = prompt.ask("마지막 확인: '" + WORD + "' 를 입력하세요");
    return b != null && b.trim().equals(WORD);
  }
}
