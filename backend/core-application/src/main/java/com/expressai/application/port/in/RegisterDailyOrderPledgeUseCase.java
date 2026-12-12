package com.expressai.application.port.in;

import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import java.time.Instant;
import java.time.LocalDate;

/** Records a customer's batch pre-order pledge (from a broadcast quick-reply button), updates the
 *  delivery day's running ration total, and replies with the live count and whether the kitchen
 *  has opened. Idempotent per customer per delivery day — re-tapping replaces the prior quantity.
 *
 *  <p>The button tap opens WhatsApp's 24-hour service window, so the reply is sent as free-form
 *  text; no template is needed. */
public interface RegisterDailyOrderPledgeUseCase {

  /** Prefix of the static quick-reply payload a pledge button carries, e.g. {@code PLEDGE_2} for a
   *  "2 raciones" button. The broadcast send attaches these payloads to the template's quick-reply
   *  buttons (per index) and inbound taps are matched back by this prefix. Centralised here so the
   *  send side and the ingest parser can't drift. */
  String PLEDGE_PAYLOAD_PREFIX = "PLEDGE_";

  /** The payload for a button that pledges {@code rations} rations, e.g. {@code PLEDGE_1}. */
  static String pledgePayload(int rations) {
    return PLEDGE_PAYLOAD_PREFIX + rations;
  }

  /** Registers the pledge and sends the customer the live tally. Returns the outcome (the caller
   *  treats any non-null result as "handled / replied"). Use for the broadcast button-tap path. */
  PledgeResult register(Command command);

  /** Records/updates the pledge and computes the day's tally WITHOUT sending any message. Use from
   *  the LLM tool path, where the model itself composes the customer-facing reply from the result. */
  PledgeResult recordPledge(Command command);

  record Command(Bot bot, Conversation conversation, int quantity, Instant now) {}

  /** For pay-first bots ({@code Bot#batchPrepayEnabled()}) the tally counts PAID rations only and
   *  {@code paymentUrl}/{@code amountDueMinor} carry the checkout the customer must complete for
   *  their unpaid rations ({@code null} when nothing is due — or when checkout creation failed,
   *  see {@code paymentLinkFailed}). Classic bots leave the prepay fields null/false. */
  record PledgeResult(
      LocalDate serviceDate,
      int totalRations,
      int minRations,
      boolean kitchenOpen,
      boolean justOpened,
      boolean prepayRequired,
      String paymentUrl,
      Long amountDueMinor,
      boolean paymentLinkFailed,
      int discountPercent) {

    /** Classic (pay-at-delivery) result. */
    public PledgeResult(
        LocalDate serviceDate, int totalRations, int minRations, boolean kitchenOpen,
        boolean justOpened) {
      this(serviceDate, totalRations, minRations, kitchenOpen, justOpened, false, null, null,
          false, 0);
    }

    /** Prepay result without a referral discount. */
    public PledgeResult(
        LocalDate serviceDate, int totalRations, int minRations, boolean kitchenOpen,
        boolean justOpened, boolean prepayRequired, String paymentUrl, Long amountDueMinor,
        boolean paymentLinkFailed) {
      this(serviceDate, totalRations, minRations, kitchenOpen, justOpened, prepayRequired,
          paymentUrl, amountDueMinor, paymentLinkFailed, 0);
    }
  }
}
