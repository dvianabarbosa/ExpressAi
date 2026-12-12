package com.expressai.application.port.in;

import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.DailyOrderPledge;
import java.util.Optional;

/** Mints a Stripe Checkout Session that collects payment for a batch pre-order pledge UP FRONT —
 *  the pay-first model ({@link Bot#batchPrepayEnabled()}). The session charges {@code rations} ×
 *  the bot's per-ración price, restricted to the bot's allowed payment methods (e.g. Bizum only),
 *  and carries pledge metadata so the Stripe webhook can mark the pledge paid on completion. */
public interface CreatePledgeCheckoutUseCase {

  /** Session-metadata marker identifying a pledge prepayment checkout. */
  String PURPOSE_BATCH_PLEDGE = "batch_pledge";

  String METADATA_PURPOSE = "purpose";
  String METADATA_PLEDGE_ID = "pledge_id";
  String METADATA_PLEDGE_RATIONS = "pledge_rations";

  /** Returns the payment URL to relay to the customer, or empty when the checkout can't be
   *  created (no ración price configured, Stripe Connect not linked, gateway failure). */
  Optional<Result> create(Command command);

  record Command(Bot bot, Conversation conversation, DailyOrderPledge pledge, int rations) {}

  /** {@code url} is the short redirect link to send the customer; {@code amountMinor} the base
   *  total (rations × unit price, pickup) for quoting in the reply — the optional home-delivery
   *  fee is chosen and added on the Stripe page itself. {@code discountPercent} is the referral
   *  discount already baked into the price ({@code 0} when none applied). */
  record Result(String url, long amountMinor, String currency, int discountPercent) {

    /** Undiscounted result. */
    public Result(String url, long amountMinor, String currency) {
      this(url, amountMinor, currency, 0);
    }
  }
}
