package com.expressai.domain.enums;

/**
 * What a quick-reply button does when tapped. Bound per template button in the buttons editor; the
 * engine dispatches by binding rather than by guessing from the label.
 *
 * <ul>
 *   <li>{@link #OPT_OUT} — unsubscribe the contact from marketing/announcements.</li>
 *   <li>{@link #ASK_QUANTITY} — prompt the customer to type a ration count (batch pre-order).</li>
 *   <li>{@link #PLEDGE} — record a pledge for a fixed quantity (carried as the action param).</li>
 *   <li>{@link #AI} — no special handling; the button label is handed to the model (the default for
 *       unbound buttons, never persisted).</li>
 * </ul>
 */
public enum ButtonActionType {
  OPT_OUT,
  ASK_QUANTITY,
  PLEDGE,
  AI
}
