package com.expressai.application.button;

import com.expressai.application.i18n.MarketingOptOutKeywords;
import com.expressai.application.port.in.RegisterDailyOrderPledgeUseCase;
import com.expressai.domain.entity.TemplateButtonAction;
import com.expressai.domain.enums.ButtonActionType;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * Encodes/decodes the self-describing payload attached to a bound quick-reply button. The action a
 * button fires is carried in its payload (set at send time), so the inbound handler can dispatch by
 * decoding the payload without a DB lookup.
 *
 * <p>New form: {@code ACT:OPT_OUT}, {@code ACT:ASK_QTY}, {@code ACT:PLEDGE:2}. Legacy forms still in
 * the wild ({@code MARKETING_OPT_OUT}, {@code PLEDGE_2}) also decode, so sends made before bindings
 * existed keep working. {@link ButtonActionType#AI} has no payload (the label goes to the model).
 */
public final class ButtonActionPayload {

  private ButtonActionPayload() {}

  private static final String PREFIX = "ACT:";
  private static final String OPT_OUT = PREFIX + "OPT_OUT";
  private static final String ASK_QTY = PREFIX + "ASK_QTY";
  private static final String PLEDGE = PREFIX + "PLEDGE:";

  /** The payload for a bound button, or null for {@link ButtonActionType#AI} (no payload attached). */
  public static String encode(ButtonActionType type, Integer param) {
    return switch (type) {
      case OPT_OUT -> OPT_OUT;
      case ASK_QUANTITY -> ASK_QTY;
      case PLEDGE -> PLEDGE + (param == null ? 1 : param);
      case AI -> null;
    };
  }

  /** Decodes a tapped button's payload into an action, recognising both new and legacy forms. */
  public static Optional<ParsedAction> decode(String payload) {
    if (payload == null || payload.isBlank()) {
      return Optional.empty();
    }
    String p = payload.trim();
    if (OPT_OUT.equals(p) || MarketingOptOutKeywords.OPT_OUT_BUTTON_PAYLOAD.equals(p)) {
      return Optional.of(new ParsedAction(ButtonActionType.OPT_OUT, null));
    }
    if (ASK_QTY.equals(p)) {
      return Optional.of(new ParsedAction(ButtonActionType.ASK_QUANTITY, null));
    }
    Integer pledge = parsePledge(p);
    if (pledge != null) {
      return Optional.of(new ParsedAction(ButtonActionType.PLEDGE, pledge));
    }
    return Optional.empty();
  }

  private static Integer parsePledge(String p) {
    String digits = null;
    if (p.startsWith(PLEDGE)) {
      digits = p.substring(PLEDGE.length());
    } else if (p.startsWith(RegisterDailyOrderPledgeUseCase.PLEDGE_PAYLOAD_PREFIX)) {
      digits = p.substring(RegisterDailyOrderPledgeUseCase.PLEDGE_PAYLOAD_PREFIX.length());
    }
    if (digits == null) {
      return null;
    }
    try {
      int q = Integer.parseInt(digits.trim());
      return q >= 1 ? q : null;
    } catch (NumberFormatException ex) {
      return null;
    }
  }

  /** Builds the index-positioned send payload list from a template's button bindings: position i
   *  holds the encoded payload for the button bound at index i, "" for unbound/AI buttons (the
   *  gateway skips blanks). Empty list when there are no bindings. */
  public static List<String> payloadsFor(List<TemplateButtonAction> bindings) {
    if (bindings == null || bindings.isEmpty()) {
      return List.of();
    }
    int size = bindings.stream().mapToInt(TemplateButtonAction::buttonIndex).max().orElse(-1) + 1;
    String[] payloads = new String[size];
    Arrays.fill(payloads, "");
    for (TemplateButtonAction b : bindings) {
      String encoded = encode(b.type(), b.param());
      if (encoded != null && b.buttonIndex() >= 0 && b.buttonIndex() < size) {
        payloads[b.buttonIndex()] = encoded;
      }
    }
    return List.of(payloads);
  }

  /** A decoded action; {@code param} is the pledge quantity for PLEDGE, null otherwise. */
  public record ParsedAction(ButtonActionType type, Integer param) {}
}
