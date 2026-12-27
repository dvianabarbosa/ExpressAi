package com.expressai.application.port.in;

/**
 * Records a message the business owner sent from the WhatsApp Business mobile app, mirrored to us
 * via the {@code smb_message_echoes} Coexistence webhook. Storing the utterance with
 * {@link com.expressai.domain.enums.MessageRole#OWNER} is only half the job: recording it also
 * PAUSES the bot for that conversation, because a reply from the owner's phone is a human takeover
 * just like a reply typed in the panel. The one exception is a conversation this very echo creates
 * — cold outreach to a new contact, where there is no bot activity to take over. It triggers no AI
 * reply and no outbound send either way.
 *
 * <p>Deduped by the echo's own wamid via the shared {@code ProcessedMessageStore}: a message the
 * bot/panel sent via the Cloud API was already recorded under its wamid, so if it ever echoes back
 * it is ignored rather than double-stored.
 */
public interface IngestOwnerEchoUseCase {

  Result ingest(Command command);

  enum Result {
    RECORDED,
    /** The echo was the {@code /bot} command in the owner's own chat: matching conversations were
     *  resumed and nothing was stored. */
    RESUMED,
    /** The echo was the {@code /reset <number>} command in the owner's own chat: that thread's AI
     *  context was checkpointed, so the assistant no longer replays the transcript. Nothing was
     *  deleted and nothing was stored. */
    CONTEXT_RESET,
    IGNORED_DUPLICATE,
    IGNORED_NO_BOT,
    /** A command matched no conversation to act on — either {@code /bot} found nothing paused, or
     *  the number given named a contact we have no thread with. A number we do not know is never
     *  turned into a new thread. */
    IGNORED_NO_CONVERSATION,
    /** The echo was addressed to the bot's own number — the owner's private control channel.
     *  Consumed, never stored as a conversation. */
    IGNORED_SELF_CHAT,
    IGNORED_NO_CONTENT
  }

  /**
   * @param phoneNumberId the bot's WABA phone-number-id (webhook {@code metadata.phone_number_id})
   * @param displayPhoneNumber the bot's own business number (webhook
   *     {@code metadata.display_phone_number}). Carried so an echo can auto-learn it: coexistence
   *     onboarding attaches the phone-number-id with a null number, and until it is known the
   *     self-chat cannot be told apart from a customer chat — so the owner's private notes would be
   *     stored as a phantom customer thread.
   * @param echoMessageId the echoed message's wamid, used for idempotency
   * @param recipientWaId the customer the owner messaged (the conversation counterpart), or the
   *     bot's own number when the owner wrote in their "Message yourself" chat
   * @param content the owner's message text
   */
  record Command(
      String phoneNumberId,
      String displayPhoneNumber,
      String echoMessageId,
      String recipientWaId,
      String content,
      boolean selfChat) {
    public Command(String phoneNumberId, String displayPhoneNumber, String echoMessageId,
        String recipientWaId, String content) {
      this(phoneNumberId, displayPhoneNumber, echoMessageId, recipientWaId, content, false);
    }
  }
}
