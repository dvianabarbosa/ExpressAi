package com.expressai.application.service;

import com.expressai.application.port.in.IngestOwnerEchoUseCase;
import com.expressai.application.port.out.BotContactRepository;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.ProcessedMessageStore;
import com.expressai.application.port.out.WebhookEventPublisher;
import com.expressai.application.service.support.PhoneNumbers;
import com.expressai.application.service.support.WebhookPayloads;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.BotContact;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.Message;
import com.expressai.domain.enums.MessageRole;
import com.expressai.domain.enums.WebhookEventType;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.MessageId;
import com.expressai.domain.valuetype.WhatsappJid;
import java.lang.System.Logger.Level;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import org.springframework.stereotype.Service;

@Service
public final class IngestOwnerEchoService implements IngestOwnerEchoUseCase {

  // core-application has no logging-framework dependency by design (Spring DI only; see the
  // module's pom.xml description) — java.lang.System.Logger is the convention every other
  // logging service class in this module uses (e.g. RunPendingAiTurnService), so it is used here
  // too rather than pulling in org.slf4j, which is not on this module's compile classpath.
  private static final System.Logger log = System.getLogger(IngestOwnerEchoService.class.getName());

  /** Typed by the owner in their OWN WhatsApp chat ("Message yourself") to hand threads back to
   *  the bot. Deliberately not accepted in a customer's chat: WhatsApp delivers the owner's text
   *  to the customer before the echo ever reaches us and the Cloud API cannot recall a sent
   *  message, so an in-chat command is always visible to the customer. The self-chat is not. */
  private static final String RESUME_COMMAND = "/bot";

  /** Typed the same way, in the same chat: makes the assistant forget one thread's transcript.
   *  Always takes a number — see {@link #handleResetCommand}. */
  private static final String RESET_COMMAND = "/reset";

  /** How recently one of our own outbound sends must have gone out for an identical echo to be
   *  read as that send bouncing back rather than as the owner typing. */
  private static final Duration SELF_ECHO_WINDOW = Duration.ofMinutes(2);

  private final BotRepository bots;
  private final ConversationRepository conversations;
  private final ProcessedMessageStore processedMessages;
  private final IdGenerator ids;
  private final Clock clock;
  private final WebhookEventPublisher webhookEvents;
  private final BotContactRepository contacts;

  /** Bot ids already warned about a missing own-number. The condition is a standing
   *  misconfiguration, not a per-message event: without this, every echo from an affected bot's
   *  owner logs a warning. Bounded by the number of bots, so it needs no eviction. Instance field,
   *  not static — the service is a singleton {@code @Service}, so one set per application is what
   *  we want, and it keeps tests isolated from each other. */
  private final Set<String> warnedMissingOwnNumber = ConcurrentHashMap.newKeySet();

  public IngestOwnerEchoService(
      BotRepository bots,
      ConversationRepository conversations,
      ProcessedMessageStore processedMessages,
      IdGenerator ids,
      Clock clock,
      WebhookEventPublisher webhookEvents,
      BotContactRepository contacts) {
    this.bots = Objects.requireNonNull(bots, "bots");
    this.conversations = Objects.requireNonNull(conversations, "conversations");
    this.processedMessages = Objects.requireNonNull(processedMessages, "processedMessages");
    this.ids = Objects.requireNonNull(ids, "ids");
    this.clock = Objects.requireNonNull(clock, "clock");
    this.webhookEvents = Objects.requireNonNull(webhookEvents, "webhookEvents");
    this.contacts = Objects.requireNonNull(contacts, "contacts");
  }

  @Override
  public Result ingest(Command command) {
    // Dedupe first so a message the bot/panel already sent via the Cloud API (recorded under its
    // wamid) is ignored if it ever echoes back, rather than double-stored.
    if (command.echoMessageId() != null
        && !processedMessages.recordIfAbsent(command.echoMessageId())) {
      return Result.IGNORED_DUPLICATE;
    }
    if (command.content() == null || command.content().isBlank()) {
      return Result.IGNORED_NO_CONTENT;
    }
    if (command.recipientWaId() == null || command.recipientWaId().isBlank()) {
      return Result.IGNORED_NO_CONTENT;
    }

    Optional<Bot> botOpt = bots.findByWhatsappPhoneNumberId(command.phoneNumberId());
    if (botOpt.isEmpty()) {
      return Result.IGNORED_NO_BOT;
    }
    Bot bot = botOpt.get();

    // Auto-learn the bot's own business number from the webhook metadata the first time we see it,
    // exactly as IngestIncomingWhatsappMessageService does for inbound customer traffic.
    // Coexistence onboarding attaches the phone-number-id with a null number, so until some traffic
    // teaches it
    // the self-chat check below cannot fire — and an owner who completes signup and types "/bot" in
    // their own chat before any customer has ever written in would get a phantom customer thread,
    // keyed to their own number, that nothing ever deletes. No-op once known or when blank.
    if (bot.ensureWhatsappNumber(command.displayPhoneNumber(), clock.now())) {
      bots.save(bot);
    }

    // Meta mirrors the owner's "Message yourself" chat through smb_message_echoes exactly like a
    // customer chat, which makes that thread a control channel no customer can see. Such an echo
    // is consumed here and NEVER stored: storing it would put a fake customer in the dashboard,
    // inflate the weekly metrics, and — via findByBotId — send the owner their own broadcasts and
    // scheduled announcements.
    String ownNumber = PhoneNumbers.digitsOnly(bot.whatsappNumber().orElse(null));
    if (command.selfChat()) return handleSelfChatCommand(bot, command.content().trim(), clock.now());
    if (ownNumber == null) {
      if (warnedMissingOwnNumber.add(bot.id().value())) {
        log.log(Level.WARNING,
            "[owner-echo] bot " + bot.id().value() + " has no whatsappNumber, so the /bot control"
                + " channel is unavailable and self-chat messages will be stored as an ordinary"
                + " thread");
      }
    } else if (ownNumber.equals(PhoneNumbers.digitsOnly(command.recipientWaId()))) {
      return handleSelfChatCommand(bot, command.content().trim(), clock.now());
    }

    WhatsappJid jid = WhatsappJid.of(command.recipientWaId() + "@s.whatsapp.net");
    Instant now = clock.now();

    Optional<Conversation> existing = conversations.findByBotIdAndJid(bot.id(), jid);
    boolean preExisting = existing.isPresent();
    Conversation conversation;
    if (preExisting) {
      conversation = existing.get();
    } else {
      conversation = Conversation.start(ConversationId.of(ids.newId()), bot.id(), jid, now);
      webhookEvents.publish(
          bot.id(), WebhookEventType.CUSTOMER_CREATED, WebhookPayloads.customer(conversation));
    }
    conversation.appendOwnerMessage(MessageId.of(ids.newId()), command.content(), now);
    // A reply typed on the owner's phone is a human takeover, exactly like a reply typed in the
    // panel (Conversation.appendManualAssistantMessage). Paused here rather than inside
    // appendOwnerMessage because ImportConversationHistoryService shares that method for the
    // onboarding backfill — pausing there would pause every thread a new customer imports.
    //
    // Only a thread that already existed is paused. When the owner messages a brand-new contact
    // from their phone (cold outreach) the thread is born here: there is no bot activity to take
    // over, and the owner has never seen the bot answer in it, so has no reason to think of
    // "/bot". Such a thread starts unpaused; a later owner reply to it pauses normally.
    if (preExisting && !looksLikeOurOwnSend(conversation, command.content(), now)) {
      conversation.pauseBot(now);
    }
    conversations.save(conversation);
    return Result.RECORDED;
  }

  /** True when this echo repeats any of our own outbound sends inside {@link #SELF_ECHO_WINDOW}.
   *
   *  <p>Checks EVERY {@code ASSISTANT} message in the thread, returning true on the first whose
   *  content matches and whose {@code createdAt} is inside the window (inclusive at the far edge),
   *  and false only once the list is exhausted. Deliberately not just the newest assistant turn:
   *  sends often land in pairs — a reply then a payment confirmation, a catalog then its
   *  acknowledgement — and the echo of the first would otherwise be compared against the second,
   *  read as the owner typing, and pause the bot with no human involved.
   *
   *  <p>Equally deliberately, the walk does not stop early at the first out-of-window message. It
   *  makes no assumption that {@code messages()} is ordered by {@code createdAt}: merged burst
   *  replies are stamped at the burst's {@code consumedThrough}, not at send time, so an assistant
   *  message CAN sit at the tail with an older timestamp than the one before it. Stopping there
   *  would return false — and false means pause — silently switching a customer's bot off. The
   *  aggregate is fully hydrated already, so the full walk is a bounded in-memory scan.
   *
   *  <p>Second line of defence behind the wamid dedupe at the top of {@link #ingest}, which runs on
   *  {@code InMemoryProcessedMessageStore} — a bounded in-memory LRU that empties on restart and is
   *  not shared across replicas. Before echoes paused the bot a missed dedupe merely duplicated a
   *  bubble; now it would switch the bot off silently.
   *
   *  <p>The trade-off runs both ways and neither direction is free. A false positive (the owner
   *  retypes or forwards the bot's own last words within the window) means the takeover goes
   *  undetected and the bot keeps answering over the human — the exact failure this feature was
   *  built to prevent. A false negative pauses a thread nobody took over. The window is kept short
   *  and the match exact for that reason; do not widen either without a reason to. */
  private static boolean looksLikeOurOwnSend(
      Conversation conversation, String content, Instant now) {
    Instant cutoff = now.minus(SELF_ECHO_WINDOW);
    for (Message candidate : conversation.messages()) {
      if (candidate.role() != MessageRole.ASSISTANT) continue;
      if (candidate.content().equals(content) && !candidate.createdAt().isBefore(cutoff)) {
        return true;
      }
    }
    return false;
  }

  /** Interprets a message the owner sent to themselves. Only {@link #RESUME_COMMAND} means
   *  anything; everything else is ignored so the self-chat stays usable as a notepad.
   *
   *  <p>Bare {@code /bot} resumes every paused thread for the bot, on every channel — the owner
   *  asked to "turn bot activity back on", and a channel-scoped rule would leave threads paused
   *  for a reason they have no way to see. {@code /bot <number>} resumes just that thread.
   *
   *  <p>Nothing is ever sent back: the self-chat produces no inbound webhook, so no 24-hour
   *  customer-service window opens on it and the Cloud API cannot write there. The dashboard
   *  showing the threads unpaused is the only feedback that exists. */
  private Result handleSelfChatCommand(Bot bot, String text, Instant now) {
    String lower = text.toLowerCase(Locale.ROOT);
    if (isCommand(lower, RESUME_COMMAND)) {
      return handleResumeCommand(bot, text.substring(RESUME_COMMAND.length()).trim(), now);
    }
    if (isCommand(lower, RESET_COMMAND)) {
      return handleResetCommand(bot, text.substring(RESET_COMMAND.length()).trim(), now);
    }
    return Result.IGNORED_SELF_CHAT;
  }

  /** Exact match or "{@code <command> <arg>}" — never a longer word like "/botanica" or
   *  "/reset34600111222", whose argument would otherwise parse as a real number. */
  private static boolean isCommand(String lowerText, String command) {
    return lowerText.equals(command) || lowerText.startsWith(command + " ");
  }

  /** Bare {@code /bot} resumes every paused thread EXCEPT those paused because their contact is
   *  muted (spec 2026-09-09 §3 — the repository query excludes them: "turn the bot back on" must
   *  not wipe the owner's mute list). {@code /bot <number>} resumes just that thread and, if it
   *  was muted, unmutes the contact. */
  private Result handleResumeCommand(Bot bot, String argument, Instant now) {
    if (argument.isEmpty()) {
      List<Conversation> paused = conversations.findPausedByBotId(bot.id());
      for (Conversation convo : paused) {
        convo.resumeBot(now);
        conversations.save(convo);
      }
      return paused.isEmpty() ? Result.IGNORED_NO_CONVERSATION : Result.RESUMED;
    }
    return onNamedThread(bot, argument, convo -> {
      if (convo.isPausedByContact() && !convo.jid().isInstagram()) {
        contacts.find(bot.id(), convo.jid().toE164())
            .filter(BotContact::muted)
            .ifPresent(c -> contacts.save(c.withMuted(false, now)));
      }
      convo.resumeBot(now);
    }, Result.RESUMED);
  }

  /** {@code /reset <number>} checkpoints that thread's AI context: the assistant stops replaying
   *  the transcript, while every bubble stays in the database and in the dashboard.
   *
   *  <p>Unlike {@code /bot} there is no bare form. A reset needs a target, and with no way to reply
   *  in the self-chat there is no usage hint to send and no way to confirm which thread was hit —
   *  so acting on an implicit "most recent" thread would be a silent guess. */
  private Result handleResetCommand(Bot bot, String argument, Instant now) {
    if (argument.isEmpty()) {
      return Result.IGNORED_SELF_CHAT;
    }
    return onNamedThread(bot, argument, convo -> convo.resetAiContext(now), Result.CONTEXT_RESET);
  }

  /** Applies {@code action} to the thread the argument names, if we have one. A number we have
   *  never spoken to resolves to nothing and is NEVER created here: the self-chat is a control
   *  channel, and a typo in it must not conjure a phantom contact into the dashboard. */
  private Result onNamedThread(
      Bot bot, String argument, Consumer<Conversation> action, Result success) {
    String wanted = PhoneNumbers.digitsOnly(argument);
    if (wanted == null) {
      return Result.IGNORED_SELF_CHAT;
    }
    Optional<Conversation> target =
        conversations.findByBotIdAndJid(bot.id(), WhatsappJid.of(wanted + "@s.whatsapp.net"));
    if (target.isEmpty()) {
      return Result.IGNORED_NO_CONVERSATION;
    }
    Conversation convo = target.get();
    action.accept(convo);
    conversations.save(convo);
    return success;
  }
}
