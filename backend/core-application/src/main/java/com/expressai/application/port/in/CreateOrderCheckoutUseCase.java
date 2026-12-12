package com.expressai.application.port.in;

import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.PaymentId;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Composes a Stripe Checkout Session from a list of catalog-product+quantity pairs and returns
 * the URL the bot should hand to the customer. Mints a PENDING {@code Payment} row whose id is
 * sent to Stripe as {@code client_reference_id}, so the webhook handler can close the loop.
 *
 * <p>Refusal returns empty Optional (rather than throwing) so the LLM/auto-trigger caller can
 * fall back gracefully — typical reasons:
 * <ul>
 *   <li>One of the retailer ids doesn't resolve against the bot's Meta catalog;
 *   <li>Operator's Stripe Connect link is missing or deauthorized;
 *   <li>Empty item list.
 * </ul>
 */
public interface CreateOrderCheckoutUseCase {

  /** Like {@link #create(Command)} but also returns the id of the PENDING payment that was
   *  minted, so a caller that must observe the payment later (the voice channel polls it while
   *  the customer is still on the line) does not have to guess which row it created. */
  Optional<Checkout> createDetailed(Command command);

  /** Back-compat for callers that only need somewhere to send the customer. */
  default Optional<String> create(Command command) {
    return createDetailed(command).map(Checkout::url);
  }

  record Checkout(String url, PaymentId paymentId) {
    public Checkout {
      Objects.requireNonNull(url, "url");
      Objects.requireNonNull(paymentId, "paymentId");
    }
  }

  /** {@code fulfilment} is the fulfilment mode already agreed with the customer, when the caller
   *  knows it. Null means "not agreed yet — let the customer choose on the Stripe page", which is
   *  the chat channel's behaviour and stays exactly as it was.
   *
   *  <p>It matters because the delivery fee rides as a Stripe <em>shipping option</em>: with two
   *  options on the page the customer picks, and the free pickup option is listed first and so
   *  preselected. A channel that has already quoted a total out loud — the voice agent reads the
   *  order back and requires an explicit yes — cannot leave that choice open: a DELIVERY order
   *  could be paid without the fee, and a PICKUP order could be paid with it, on a system with no
   *  refund capability. Supplying the mode pins the page to what was actually agreed. */
  record Command(
      BotId botId, ConversationId conversationId, List<Item> items, Fulfilment fulfilment) {

    public Command {
      Objects.requireNonNull(botId, "botId");
      Objects.requireNonNull(conversationId, "conversationId");
      Objects.requireNonNull(items, "items");
    }

    /** Chat-channel shape: the customer has not committed to a fulfilment mode yet. */
    public Command(BotId botId, ConversationId conversationId, List<Item> items) {
      this(botId, conversationId, items, null);
    }
  }

  /** How the order will be handed over, when the calling channel already knows. */
  enum Fulfilment { DELIVERY, PICKUP }

  record Item(String retailerId, long quantity) {
    public Item {
      if (retailerId == null || retailerId.isBlank()) throw new IllegalArgumentException("retailerId must not be blank");
      if (quantity <= 0) throw new IllegalArgumentException("quantity must be positive");
    }
  }
}
