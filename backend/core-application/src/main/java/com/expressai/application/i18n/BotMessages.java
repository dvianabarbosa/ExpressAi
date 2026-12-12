package com.expressai.application.i18n;

/** Localised system-style messages the bot sends back to users on WhatsApp.
 *  Mirrors {@code lib/translations.ts} {@code botMessages}. */
public final class BotMessages {

  private BotMessages() {}

  public static String dailyLimitReached(String language, int limit) {
    return "en".equals(language)
        ? "⚠️ You've reached the daily message limit (" + limit + " messages). The bot will be"
            + " available again tomorrow. Thank you for your patience!"
        : "⚠️ Has alcanzado el límite diario de mensajes (" + limit + " mensajes). El bot estará"
            + " disponible de nuevo mañana. ¡Gracias por tu paciencia!";
  }

  /** Sent once when the account crosses its plan's monthly message quota. Unlike the daily limit
   *  this resets at the start of the next calendar month, not the next day. */
  public static String monthlyLimitReached(String language, int limit) {
    return "en".equals(language)
        ? "⚠️ This account has reached its monthly message limit (" + limit + " messages) on its"
            + " current plan. It resets at the start of next month. Thank you for your patience!"
        : "⚠️ Esta cuenta ha alcanzado el límite de mensajes de este mes (" + limit + " mensajes)"
            + " de su plan actual. Se renueva al inicio del mes que viene. ¡Gracias por tu"
            + " paciencia!";
  }

  /** Sent when a customer's voice note could not be turned into text — the transcription call
   *  failed or came back empty. A typed fallback beats the silence that hid a real outage in
   *  prod (placeholder OPENAI_API_KEY, 2026-08-11..09-01). */
  public static String voiceNoteFallback(String language) {
    return "en".equals(language)
        ? "I couldn't make out your voice note 🙏 Could you type it as a message?"
        : "No he podido escuchar tu audio 🙏 ¿Me lo escribes en un mensaje?";
  }

  /** Acknowledges an inbound document that arrived without a caption — the AI cannot read
   *  arbitrary file formats, so a deterministic receipt beats silence. Photos do NOT come here:
   *  they take the AI path, because the model can see them. */
  public static String mediaReceived(String language) {
    return "en".equals(language)
        ? "📎 Got your file, thanks! If there's anything you'd like us to check or answer "
            + "about it, just tell me."
        : "📎 ¡Recibido tu archivo, gracias! Si quieres que miremos o respondamos algo sobre él, "
            + "dímelo.";
  }

  /** Sent to a customer who tries to pledge/order (bare quantity reply or pledge button tap)
   *  while the bot is in an active vacation closure. Warm, not an error, matching the tone of the
   *  rest of the bot's messaging — a tap that appears to do nothing is worse than a refusal. */
  public static String vacationClosed(String language, String returnDate) {
    return "en".equals(language)
        ? "We're on holiday right now 🌴 — we're back on " + returnDate + ". We'll let you know "
            + "as soon as we reopen!"
        : "Ahora mismo estamos de vacaciones 🌴 — volvemos el " + returnDate + ". Te avisamos en "
            + "cuanto abramos.";
  }

  /** Prompts for a ration count after the customer taps the batch "Other amount" button. */
  public static String askPledgeQuantity(String language) {
    return "en".equals(language)
        ? "How many rations would you like? Reply with a number (e.g. 3)."
        : "¿Cuántas raciones quieres? Responde con un número (por ejemplo, 3).";
  }

  /** Confirms a marketing opt-out ("STOP") — the customer will no longer receive announcements. */
  public static String marketingOptOutConfirmed(String language) {
    return "en".equals(language)
        ? "You've been unsubscribed and won't receive further announcements. Reply START to "
            + "resubscribe at any time."
        : "Te has dado de baja y no recibirás más avisos. Responde ALTA para volver a "
            + "suscribirte cuando quieras.";
  }

  /** Confirms a marketing opt-in / resubscribe ("START"). */
  public static String marketingOptInConfirmed(String language) {
    return "en".equals(language)
        ? "You're subscribed again and will receive our announcements. Reply STOP to unsubscribe."
        : "Te has vuelto a suscribir y recibirás nuestros avisos. Responde BAJA para darte de baja.";
  }

  /** Sent when Stripe confirms a checkout. {@code reference} is the asset's display name (e.g.
   *  "Premium plan") so the user gets context, not a generic "thanks". */
  public static String paymentReceived(String language, String reference) {
    return paymentReceived(language, reference, null, null);
  }

  /** Variant carrying the fulfilment the customer chose on the Stripe page (extras purchases on
   *  delivery-capable bots): {@code delivery} true = home delivery, false = pickup (named with
   *  {@code pickupAddress} when the bot has one), null = no choice was offered. */
  public static String paymentReceived(
      String language, String reference, Boolean delivery, String pickupAddress) {
    return paymentReceived(language, reference, delivery, pickupAddress, null, null);
  }

  /** Variant that also confirms the total the customer paid, so the acknowledgement doubles as a
   *  receipt. {@code amountMinor} is the charged amount in the currency's minor unit (cents) and
   *  {@code currency} its ISO code (Stripe sends it lowercase); when either is null the total is
   *  omitted and the message reads exactly like the shorter overloads. */
  public static String paymentReceived(
      String language, String reference, Boolean delivery, String pickupAddress,
      Long amountMinor, String currency) {
    boolean en = "en".equals(language);
    String tag = (reference == null || reference.isBlank()) ? "" : " (" + reference + ")";
    String total = (amountMinor == null || currency == null)
        ? ""
        : (en ? " Total: " : " Total: ") + formatMoney(amountMinor, currency) + ".";
    boolean hasAddress = pickupAddress != null && !pickupAddress.isBlank();
    String fulfilment = delivery == null ? ""
        : en
            ? (delivery ? " 🚚 Home delivery selected."
                : hasAddress
                    ? " 🛍️ For pickup at the venue: " + pickupAddress.trim() + "."
                    : " 🛍️ For pickup at the venue.")
            : (delivery ? " 🚚 Con entrega a domicilio."
                : hasAddress
                    ? " 🛍️ Para recoger en el local: " + pickupAddress.trim() + "."
                    : " 🛍️ Para recoger en el local.");
    return en
        ? "✅ Payment received" + tag + "." + total + fulfilment + " Thank you!"
        : "✅ Pago recibido" + tag + "." + total + fulfilment + " ¡Gracias!";
  }

  /** Formats a minor-unit amount with a currency symbol for the common cases ({@code €/$/£}) and
   *  falls back to the uppercase ISO code otherwise. Used to surface the charged total on payment
   *  acknowledgements. */
  private static String formatMoney(long amountMinor, String currency) {
    String iso = currency.toUpperCase(java.util.Locale.ROOT);
    String amount = String.format(java.util.Locale.ROOT, "%.2f", amountMinor / 100.0);
    return switch (iso) {
      case "EUR" -> amount + " €";
      case "USD" -> "$" + amount;
      case "GBP" -> "£" + amount;
      default -> amount + " " + iso;
    };
  }

  /** Sent when Stripe confirms a batch-pledge PREPAYMENT (pay-first bots): tells the customer
   *  their payment went through, their order is confirmed, and where the day's paid tally stands.
   *  This is the "payment was successful" promise of the pay-first model — it must be explicit.
   *  {@code delivery}: true = customer chose home delivery on the payment page, false = pickup,
   *  null = the session offered no fulfilment choice (nothing to mention). {@code pickupAddress}
   *  (nullable) is named when the customer chose pickup, so they know where to go. */
  public static String pledgePaymentConfirmed(
      String language, int rations, String serviceDate, int total, int min, boolean kitchenOpen,
      boolean justOpened, Boolean delivery, String pickupAddress, Long amountMinor,
      String currency) {
    boolean en = "en".equals(language);
    String portionsEn = rations == 1 ? "1 portion" : rations + " portions";
    String portionsEs = rations == 1 ? "1 ración" : rations + " raciones";
    String paid = (amountMinor == null || currency == null)
        ? ""
        : " Total: " + formatMoney(amountMinor, currency) + ".";
    boolean hasAddress = pickupAddress != null && !pickupAddress.isBlank();
    String fulfilment = delivery == null ? ""
        : en
            ? (delivery ? " 🚚 Home delivery selected."
                : hasAddress
                    ? " 🛍️ For pickup at the venue: " + pickupAddress.trim() + "."
                    : " 🛍️ For pickup at the venue.")
            : (delivery ? " 🚚 Con entrega a domicilio."
                : hasAddress
                    ? " 🛍️ Para recoger en el local: " + pickupAddress.trim() + "."
                    : " 🛍️ Para recoger en el local.");
    if (en) {
      String head = "✅ Payment received! Your order of " + portionsEn + " for " + serviceDate
          + " is confirmed and paid." + paid + fulfilment + " ";
      if (justOpened) {
        return head + "🎉 And with it we hit " + total + "/" + min
            + " — the kitchen is OPEN for that day!";
      }
      if (kitchenOpen) {
        return head + "We're at " + total + "/" + min + " paid portions — the kitchen is "
            + "already confirmed. See you at delivery!";
      }
      return head + "We're at " + total + "/" + min + " paid portions — "
          + Math.max(0, min - total) + " more and the kitchen opens. I'll keep you posted!";
    }
    String head = "✅ ¡Pago recibido! Tu pedido de " + portionsEs + " para el " + serviceDate
        + " está confirmado y pagado." + paid + fulfilment + " ";
    if (justOpened) {
      return head + "🎉 ¡Y con él llegamos a " + total + "/" + min
          + " — la cocina queda ABIERTA para ese día!";
    }
    if (kitchenOpen) {
      return head + "Vamos " + total + "/" + min + " raciones pagadas — la cocina ya está "
          + "confirmada. ¡Nos vemos en la entrega!";
    }
    return head + "Vamos " + total + "/" + min + " raciones pagadas — faltan "
        + Math.max(0, min - total) + " para abrir la cocina. ¡Te voy contando!";
  }

  // ── Referral programme ────────────────────────────────────────────────────

  /** Welcomes a new customer who arrived via a valid referral deep link. {@code referrerLabel} is
   *  the referrer's display label (may be null/blank — then a generic phrase is used). For
   *  pay-first bots ({@code prepay}) the business takes Bizum prepayment ONLY, so the message
   *  must not suggest cash or any other method — the discount is baked into the payment link. */
  public static String referralWelcome(
      String language, String referrerLabel, int percentOff, boolean prepay) {
    boolean en = "en".equals(language);
    String friend = (referrerLabel == null || referrerLabel.isBlank())
        ? (en ? "the friend who invited you" : "la persona que te invitó")
        : referrerLabel;
    if (en) {
      String how = prepay
          ? "it's applied automatically inside your Bizum payment link when you order. "
          : "it works with any payment method, even cash. ";
      return "Hi! Great that " + friend + " sent you 🙌 We've applied your " + percentOff
          + "% discount on your first order — " + how
          + "Type *menu* to see today's dishes and start your order.";
    }
    String how = prepay
        ? "se aplica automáticamente en tu enlace de pago Bizum al pedir. "
        : "vale con cualquier forma de pago, incluso en efectivo. ";
    return "¡Hola! Qué bueno que vienes de parte de " + friend + " 🙌 Te hemos aplicado tu "
        + percentOff + "% de descuento en tu primer pedido — " + how
        + "Escribe *menú* para ver los platos de hoy y empezar tu pedido.";
  }

  /** The referral code in the deep link doesn't exist. */
  public static String referralCodeUnknown(String language) {
    return "en".equals(language)
        ? "Hmm, that referral code isn't valid 🤔 No worries — type *menu* and let's get started."
        : "Mmm, ese código de referido no es válido 🤔 ¡Sin problema! Escribe *menú* y empezamos.";
  }

  /** The customer is not eligible (already a customer, or already used a referral). */
  public static String referralNotEligible(String language) {
    return "en".equals(language)
        ? "Thanks! The referral discount is for new customers' first order, so it doesn't apply "
            + "here — but you're always welcome. Type *menu* to order."
        : "¡Gracias! El descuento de referido es para el primer pedido de clientes nuevos, así que "
            + "en este caso no aplica — pero siempre eres bienvenid@. Escribe *menú* para pedir.";
  }

  /** The "referral kit" the owner sends to a customer who has a referral code: their personal
   *  share link plus a plain explanation of how the programme works. The percentages, milestone
   *  size and reward label come from the bot's referral-campaign config. The milestone line (3️⃣)
   *  is only shown when that tier is enabled and a reward label is configured. */
  public static String referralKit(
      String language,
      String shareLink,
      String code,
      int refereePercent,
      int referrerPercent,
      boolean milestoneEnabled,
      int milestoneSize,
      String rewardLabel) {
    boolean en = "en".equals(language);
    boolean showMilestone = milestoneEnabled && rewardLabel != null && !rewardLabel.isBlank();
    StringBuilder sb = new StringBuilder();
    if (en) {
      sb.append("🎁 Your referral link is ready! Share it with friends and family:\n")
          .append(shareLink).append("\n\nHow it works:\n")
          .append("1️⃣ Your friend taps the link and orders → they get ").append(refereePercent)
          .append("% off their first order.\n")
          .append("2️⃣ When they place that first order, you get ").append(referrerPercent)
          .append("% off your next order too.\n");
      if (showMilestone) {
        sb.append("3️⃣ Bonus: if ").append(milestoneSize)
            .append(" people you invite turn on the daily-menu reminder (no purchase needed at "
                + "all), you earn ").append(rewardLabel).append("!\n");
      }
      sb.append("\nYour code is *").append(code).append("*. Happy sharing! 🚀");
    } else {
      sb.append("🎁 ¡Tu enlace de referido está listo! Compártelo con amig@s y familia:\n")
          .append(shareLink).append("\n\nCómo funciona:\n")
          .append("1️⃣ Tu amig@ pulsa el enlace y pide → recibe un ").append(refereePercent)
          .append("% de descuento en su primer pedido.\n")
          .append("2️⃣ Cuando haga ese primer pedido, tú también recibes un ").append(referrerPercent)
          .append("% para tu próximo pedido.\n");
      if (showMilestone) {
        sb.append("3️⃣ Bonus: si ").append(milestoneSize)
            .append(" personas que invites activan el recordatorio del menú diario (no hace falta "
                + "ni que compren nada), ¡te regalamos ").append(rewardLabel).append("!\n");
      }
      sb.append("\nTu código es *").append(code).append("*. ¡A compartir! 🚀");
    }
    return sb.toString();
  }

  /** The daily new-referral circuit breaker tripped — serve the customer without applying the
   *  referral (a rare abuse-protection path). */
  public static String referralTemporarilyUnavailable(String language) {
    return "en".equals(language)
        ? "Thanks for coming! We can't validate referral codes right now, but we'd love to take "
            + "your order — type *menu* to get started."
        : "¡Gracias por venir! Ahora mismo no podemos validar códigos de referido, pero "
            + "encantados de tomar tu pedido — escribe *menú* para empezar.";
  }

  /** The customer typed their own referral code. */
  public static String referralCodeSelf(String language) {
    return "en".equals(language)
        ? "That's your own referral code 😉 Share it with friends! Type *menu* to order."
        : "Ese es tu propio código de referido 😉 ¡Compártelo con tus amig@s! Escribe *menú* para "
            + "pedir.";
  }

  /** Proactive notice to the referrer when they hit the reminder milestone ({@code milestoneSize}
   *  referred customers activated the daily reminder). {@code rewardLabel} is the configured reward
   *  (e.g. "un menú del lunes gratis"); falls back to a generic phrase when not set. */
  public static String mondayMenuRewardNotice(
      String language, String voucherCode, int milestoneSize, String rewardLabel) {
    boolean en = "en".equals(language);
    String reward = (rewardLabel == null || rewardLabel.isBlank())
        ? (en ? "a special reward" : "una recompensa especial")
        : rewardLabel;
    if (en) {
      return "Incredible! 🎉 " + milestoneSize + " people you referred turned on the daily-menu "
          + "reminder — you've earned *" + reward + "*! Show this code to claim it: *" + voucherCode
          + "*. Keep sharing your link to earn more!";
    }
    return "¡Increíble! 🎉 " + milestoneSize + " personas que invitaste activaron el recordatorio "
        + "del menú diario — ¡has ganado *" + reward + "*! Muestra este código para canjearlo: *"
        + voucherCode + "*. ¡Sigue compartiendo tu enlace para ganar más!";
  }

  /** Proactive notice to the referrer (Cliente A) once their referee's first order is finalised.
   *  Pay-first bots ({@code prepay}) bake the reward into the next Bizum payment link
   *  automatically, so there is no code to show or type. */
  public static String referralRewardNotice(
      String language, String rewardCode, int percentOff, boolean prepay) {
    if ("en".equals(language)) {
      if (prepay) {
        return "Your friend just placed their first order 🎉 Here's your reward: " + percentOff
            + "% off your next order — it will be applied automatically in your next Bizum "
            + "payment link. Thanks for spreading the word!";
      }
      return "Your friend just placed their first order 🎉 Here's your reward: use code *"
          + rewardCode + "* for " + percentOff + "% off your next order. Thanks for spreading the "
          + "word!";
    }
    if (prepay) {
      return "¡Tu amig@ acaba de hacer su primer pedido! 🎉 Aquí tienes tu recompensa: un "
          + percentOff + "% de descuento en tu próximo pedido — se aplicará automáticamente en "
          + "tu próximo enlace de pago Bizum. ¡Gracias por recomendarnos!";
    }
    return "¡Tu amig@ acaba de hacer su primer pedido! 🎉 Aquí tienes tu recompensa: usa el código *"
        + rewardCode + "* y consigue un " + percentOff + "% de descuento en tu próximo pedido. "
        + "¡Gracias por recomendarnos!";
  }

  /** Fallback for a message the platform cannot read (live locations, stickers, contact cards,
   *  video…). The bot must never go silent on a substantive customer message. */
  public static String unsupportedMessage(String language) {
    return "en".equals(language)
        ? "Sorry, I can't read this kind of message. 🙏 You can write me a text message or send"
            + " a voice note."
        : "Lo siento, no puedo leer este tipo de mensaje. 🙏 Puedes escribirme un mensaje de"
            + " texto o enviarme un audio.";
  }
}
