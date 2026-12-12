package com.expressai.application.button;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.application.button.ButtonActionPayload.ParsedAction;
import com.expressai.domain.enums.ButtonActionType;
import org.junit.jupiter.api.Test;

class ButtonActionPayloadTest {

  @Test
  void encodesEachActionType() {
    assertThat(ButtonActionPayload.encode(ButtonActionType.OPT_OUT, null)).isEqualTo("ACT:OPT_OUT");
    assertThat(ButtonActionPayload.encode(ButtonActionType.ASK_QUANTITY, null)).isEqualTo("ACT:ASK_QTY");
    assertThat(ButtonActionPayload.encode(ButtonActionType.PLEDGE, 2)).isEqualTo("ACT:PLEDGE:2");
    assertThat(ButtonActionPayload.encode(ButtonActionType.AI, null)).isNull();
  }

  @Test
  void decodesNewForms() {
    assertThat(ButtonActionPayload.decode("ACT:OPT_OUT"))
        .contains(new ParsedAction(ButtonActionType.OPT_OUT, null));
    assertThat(ButtonActionPayload.decode("ACT:ASK_QTY"))
        .contains(new ParsedAction(ButtonActionType.ASK_QUANTITY, null));
    assertThat(ButtonActionPayload.decode("ACT:PLEDGE:3"))
        .contains(new ParsedAction(ButtonActionType.PLEDGE, 3));
  }

  @Test
  void decodesLegacyForms() {
    assertThat(ButtonActionPayload.decode("MARKETING_OPT_OUT"))
        .contains(new ParsedAction(ButtonActionType.OPT_OUT, null));
    assertThat(ButtonActionPayload.decode("PLEDGE_2"))
        .contains(new ParsedAction(ButtonActionType.PLEDGE, 2));
  }

  @Test
  void returnsEmptyForUnknownOrBlank() {
    assertThat(ButtonActionPayload.decode("Otra cantidad")).isEmpty();
    assertThat(ButtonActionPayload.decode("")).isEmpty();
    assertThat(ButtonActionPayload.decode(null)).isEmpty();
    assertThat(ButtonActionPayload.decode("ACT:PLEDGE:0")).isEmpty();
  }
}
