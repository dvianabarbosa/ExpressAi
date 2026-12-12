package com.expressai.application.service;

import com.expressai.application.i18n.BotMessages;
import com.expressai.application.port.in.IngestIncomingInstagramMessageUseCase;
import com.expressai.application.port.out.AccountUsageRepository;
import com.expressai.application.port.out.AiGateway;
import com.expressai.application.port.out.AiGateway.AiRequest;
import com.expressai.application.port.out.AiGateway.AiResult;
import com.expressai.application.port.out.AiGateway.KnowledgeDocument;
import com.expressai.application.port.out.AiGateway.SellableOption;
import com.expressai.application.port.out.AiGateway.ToolCall;
import com.expressai.application.port.out.AiGateway.ToolResult;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.InstagramGateway;
import com.expressai.application.port.out.ProcessedMessageStore;
import com.expressai.application.port.out.WebhookEventPublisher;
import com.expressai.application.port.out.SubscriptionRepository;
import com.expressai.application.service.support.BotKnowledgeLoader;
import com.expressai.application.service.support.BusinessProfilePrompt;
import com.expressai.application.service.support.CustomerMemoryTool;
import com.expressai.application.service.support.WebhookPayloads;
import com.expressai.application.spend.AiSpendRefusedException;
import com.expressai.application.spend.SpendAttribution;
import com.expressai.application.spend.SpendCapNotice;
import com.expressai.application.spend.SpendGuard;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.Message;
import com.expressai.domain.entity.Subscription;
import com.expressai.domain.enums.AiProvider;
import com.expressai.domain.enums.Plan;
import com.expressai.domain.enums.ReplyMode;
import com.expressai.domain.enums.WebhookEventType;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.MessageId;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Service;

/** Instagram DM ingest — the deliberately lean sibling of
 *  {@link IngestIncomingWhatsappMessageService}. Same conversational core (dedup → reply gate →
 *  paused check → plan limits → AI → send) over the same conversation/message aggregates, but
 *  plus the shared food-ordering brain (menu/batch contexts and the Stripe payment tools via
 *  {@link FoodOrderingToolkit}) — but none of the WhatsApp-only delivery features: no templates,
 *  Flows/surveys, catalog messages, buttons, referral, transcription or coexistence. Instagram is
 *  policy-bound to user-initiated DMs with a 24h reply window, so every send here happens inside
 *  the turn the customer just opened. */
@Service
public class IngestIncomingInstagramMessageService
    implements IngestIncomingInstagramMessageUseCase {

  static final int HISTORY_LIMIT = IngestIncomingWhatsappMessageService.HISTORY_LIMIT;

  /** Bubble text recorded for inbound attachments/reactions the MVP does not process. */
  static final String ATTACHMENT_PLACEHOLDER = "[Adjunto]";

  private final BotRepository bots;
  private final ConversationRepository conversations;
  private final ProcessedMessageStore processedMessages;
  private final InstagramGateway instagram;
  private final AiGateway ai;
  private final BotKnowledgeLoader knowledgeLoader;
  private final FoodOrderingToolkit foodOrdering;
  private final SubscriptionRepository subscriptions;
  private final AccountUsageRepository accountUsage;
  private final IdGenerator ids;
  private final Clock clock;
  private final ZoneId zone;
  private SpendGuard spendGuard = SpendGuard.OPEN;
  private final WebhookEventPublisher webhookEvents;

  public IngestIncomingInstagramMessageService(
      BotRepository bots,
      ConversationRepository conversations,
      ProcessedMessageStore processedMessages,
      InstagramGateway instagram,
      AiGateway ai,
      BotKnowledgeLoader knowledgeLoader,
      FoodOrderingToolkit foodOrdering,
      SubscriptionRepository subscriptions,
      AccountUsageRepository accountUsage,
      IdGenerator ids,
      Clock clock,
      ZoneId zone,
      WebhookEventPublisher webhookEvents) {
    this.bots = Objects.requireNonNull(bots);
    this.conversations = Objects.requireNonNull(conversations);
    this.processedMessages = Objects.requireNonNull(processedMessages);
    this.instagram = Objects.requireNonNull(instagram);
    this.ai = Objects.requireNonNull(ai);
    this.knowledgeLoader = Objects.requireNonNull(knowledgeLoader);
    this.foodOrdering = Objects.requireNonNull(foodOrdering);
    this.subscriptions = Objects.requireNonNull(subscriptions);
    this.accountUsage = Objects.requireNonNull(accountUsage);
    this.ids = Objects.requireNonNull(ids);
    this.clock = Objects.requireNonNull(clock);
    this.zone = Objects.requireNonNull(zone);
    this.webhookEvents = Objects.requireNonNull(webhookEvents);
  }

  /** Setter-injected so hand-built tests keep the spend cap off. */
  @org.springframework.beans.factory.annotation.Autowired(required = false)
  public void setSpendGuard(SpendGuard spendGuard) {
    this.spendGuard = spendGuard == null ? SpendGuard.OPEN : spendGuard;
  }

  @Override
  public IngestResult ingest(Command command) {
    // IG mids and WhatsApp wamids are both globally unique opaque strings, so they share the
    // idempotency namespace safely. Also guards against echoes of our own sends (we record the
    // sent mid below).
    if (command.messageId() != null && !processedMessages.recordIfAbsent(command.messageId())) {
      return IngestResult.IGNORED_DUPLICATE;
    }

    Optional<Bot> botOpt = bots.findByInstagramUserId(command.recipientIgUserId());
    if (botOpt.isEmpty()) {
      return IngestResult.IGNORED_NO_BOT;
    }
    Bot bot = botOpt.get();
    try (var spend = SpendAttribution.forBot(bot.id().value())) {
      return ingestFor(bot, command);
    }
  }

  private IngestResult ingestFor(Bot bot, Command command) {
    String accessToken = bot.instagramAccessToken().orElse(null);
    if (accessToken == null) {
      return IngestResult.IGNORED_NO_BOT;
    }

    Instant now = clock.now();
    WhatsappJid jid = WhatsappJid.ofInstagram(command.senderIgsid());
    Conversation conversation = getOrCreateConversation(bot, jid, accessToken, now);

    // Non-text inbound (attachment, reaction, story reply): keep the inbox truthful with a
    // placeholder bubble, but never dispatch the AI — it cannot see the content.
    if (command.text() == null) {
      conversation.appendUserMessage(MessageId.of(ids.newId()), ATTACHMENT_PLACEHOLDER, now);
      conversations.save(conversation);
      return IngestResult.RECORDED_ONLY;
    }
    String text = command.text().trim();
    if (text.isEmpty()) {
      return IngestResult.IGNORED_NO_CONTENT;
    }

    // WHITELIST/SELF_ONLY are phone-number concepts with no Instagram equivalent: record the
    // inbound for owner visibility, skip the automated reply.
    if (bot.replyMode() != ReplyMode.ALL) {
      conversation.appendUserMessage(MessageId.of(ids.newId()), text, now);
      conversations.save(conversation);
      return IngestResult.IGNORED_REPLY_MODE;
    }

    if (conversation.isBotPaused()) {
      conversation.appendUserMessage(MessageId.of(ids.newId()), text, now);
      conversations.save(conversation);
      return IngestResult.IGNORED_BOT_PAUSED;
    }

    // Per-bot daily limit — same shape as the WhatsApp path: store the inbound, notify exactly
    // once at the crossing, stay silent after.
    Optional<Integer> dailyLimit = bot.dailyMessageLimit();
    if (dailyLimit.isPresent()) {
      Instant startOfDay = now.atZone(zone).toLocalDate().atStartOfDay(zone).toInstant();
      long todayCount = conversation.countUserMessagesSince(startOfDay);
      int limit = dailyLimit.get();
      if (todayCount >= limit) {
        conversation.appendUserMessage(MessageId.of(ids.newId()), text, now);
        conversations.save(conversation);
        if (todayCount == limit) {
          String notice = BotMessages.dailyLimitReached(bot.language(), limit);
          String sentId = instagram.sendText(accessToken, command.senderIgsid(), notice);
          if (sentId != null) {
            processedMessages.recordIfAbsent(sentId);
          }
          return IngestResult.DAILY_LIMIT_NOTIFIED;
        }
        return IngestResult.DAILY_LIMIT_SILENT;
      }
    }

    // Account-wide monthly plan quota — mirrors the WhatsApp path so Instagram traffic meters
    // against the same pool.
    Plan plan = subscriptions.findByUserId(bot.ownerId()).map(Subscription::plan).orElse(Plan.FREE);
    if (!plan.unlimitedMessages()) {
      String period = java.time.YearMonth.from(now.atZone(zone)).toString();
      int monthlyUsed = accountUsage.currentUsage(bot.ownerId(), period);
      int monthlyLimit = plan.monthlyMessageLimit();
      accountUsage.increment(bot.ownerId(), period);
      if (monthlyUsed >= monthlyLimit) {
        conversation.appendUserMessage(MessageId.of(ids.newId()), text, now);
        conversations.save(conversation);
        if (monthlyUsed == monthlyLimit) {
          String notice = BotMessages.monthlyLimitReached(bot.language(), monthlyLimit);
          String sentId = instagram.sendText(accessToken, command.senderIgsid(), notice);
          if (sentId != null) {
            processedMessages.recordIfAbsent(sentId);
          }
          return IngestResult.MONTHLY_LIMIT_NOTIFIED;
        }
        return IngestResult.MONTHLY_LIMIT_SILENT;
      }
    }

    // Over the monthly AI spend cap (spec 2026-10-06-spend-cap): recorded for the owner, the
    // customer told once a month, no AI call.
    if (!spendGuard.canSpend(bot.id().value(), AiProvider.ANTHROPIC)) {
      conversation.appendUserMessage(MessageId.of(ids.newId()), text, now);
      return noticeSpendCapped(bot, conversation, accessToken, command.senderIgsid(), now);
    }

    conversation.appendUserMessage(MessageId.of(ids.newId()), text, now);
    List<Message> historyForAi = priorHistory(conversation);
    List<KnowledgeDocument> knowledgeDocs = knowledgeLoader.loadKnowledgeDocs(bot);

    // Same food-ordering brain as WhatsApp: menu of the day, batch pre-order rules and the
    // Stripe payment tools (create_order_checkout / record_pledge) — the
    // checkout link and its confirmation are channel-agnostic. Still off relative to WhatsApp:
    // calendar/gmail, reminders, referral and catalog (their delivery is WhatsApp-specific).
    boolean stripeReady = foodOrdering.isStripeReady(bot);
    List<SellableOption> sellableOptions =
        stripeReady ? foodOrdering.loadSellableOptions(bot) : List.of();
    String timeContext =
        (bot.dailyReminderEnabled() || bot.batchPreorderEnabled() || bot.operatingHoursEnabled()
            || bot.vacationEnabled())
            ? IngestIncomingWhatsappMessageService.buildBotTimeContext(bot, now, bot.language())
            : null;
    String orderCutoffContext =
        IngestIncomingWhatsappMessageService.buildOrderCutoffContext(bot, now, bot.language());
    String batchPreorderContext = foodOrdering.buildBatchPreorderContext(bot, now, bot.language());
    String menuContext = IngestIncomingWhatsappMessageService.joinNonBlank(
        foodOrdering.buildMenuContext(bot, now, bot.language()),
        instagramChannelDirective(bot.language()));

    AiRequest request = new AiRequest(
        bot.personality(), historyForAi, text, bot.knowledgeHostnames(), knowledgeDocs,
        false, false, null, sellableOptions, false,
        timeContext, orderCutoffContext, batchPreorderContext, menuContext,
        false, false, bot.batchPrepayEnabled(), false, false, null,
        List.of(), BusinessProfilePrompt.render(bot),
        conversation.customerMemoryPromptSection(),
        conversation.supervisorNotePromptSection(now));
    // Consumed once the turn completes; a note left meanwhile is newer and survives.
    Instant noteAt = conversation.supervisorNoteAt().orElse(null);

    AiResult initial;
    try {
      initial = ai.processMessage(request);
    } catch (AiSpendRefusedException refused) {
      // The allowance ran out or the owner's key failed mid-call: same notice as the pre-check.
      return noticeSpendCapped(bot, conversation, accessToken, command.senderIgsid(), now);
    }
    String reply = initial.reply();

    if (initial.toolCalls() != null && !initial.toolCalls().isEmpty()) {
      List<ToolResult> toolResults = dispatchToolCalls(bot, conversation, initial.toolCalls());
      // The CUSTOMER MEMORY block is refreshed for the follow-up turn so a fact the tools just
      // saved (remember_customer_fact) is visible to the model wording the reply; only that
      // uncached trailing block changes, so the cached prefix is untouched.
      try {
        reply = ai.processWithToolResults(
            request.withCustomerMemoryContext(conversation.customerMemoryPromptSection()),
            toolResults);
      } catch (AiSpendRefusedException refused) {
        reply = null; // the tools already ran: salvage their outcome below
      }
      if (reply == null || reply.isBlank()) {
        reply = IngestIncomingWhatsappMessageService.fallbackToolReply(toolResults, bot.language());
      }
    }
    if (reply == null || reply.isBlank()) {
      conversations.save(conversation);
      consumeNote(conversation, request, noteAt);
      return IngestResult.IGNORED_NO_CONTENT;
    }

    Message assistantReply =
        conversation.appendAssistantMessage(MessageId.of(ids.newId()), reply, clock.now());
    conversations.save(conversation);
    consumeNote(conversation, request, noteAt);

    String sentId = instagram.sendText(accessToken, command.senderIgsid(), reply);
    if (sentId != null) {
      // Reuses the wamid column — it is just the provider message id — and records the mid so a
      // webhook echo of our own reply is dropped by the dedup guard above.
      conversations.attachWabaMessageId(assistantReply.id(), sentId);
      processedMessages.recordIfAbsent(sentId);
    }
    return IngestResult.REPLIED;
  }

  /** Records the customer notice (once per conversation per month) and sends it. The user
   *  message is already on the conversation. */
  private IngestResult noticeSpendCapped(
      Bot bot, Conversation conversation, String accessToken, String igsid, Instant now) {
    boolean told = SpendCapNotice.alreadySent(conversation, bot.language(), now, zone);
    String notice = SpendCapNotice.text(bot.language());
    if (!told) {
      conversation.appendAssistantMessage(MessageId.of(ids.newId()), notice, now);
    }
    conversations.save(conversation);
    if (told) {
      return IngestResult.SPEND_CAP_SILENT;
    }
    String sentId = instagram.sendText(accessToken, igsid, notice);
    if (sentId != null) {
      processedMessages.recordIfAbsent(sentId);
    }
    return IngestResult.SPEND_CAP_NOTIFIED;
  }

  private void consumeNote(Conversation conversation, AiRequest request, Instant noteAt) {
    if (request.supervisorNoteContext() != null) {
      conversations.clearSupervisorNote(conversation.id(), noteAt);
    }
  }

  /** The payment tools the Instagram prompt can emit (everything else is off), plus
   *  {@code remember_customer_fact} and {@code request_human_handoff}, both unconditional in
   *  {@code AnthropicAiGateway.buildTools} — offered on every channel, including this one — so
   *  they must be dispatched here too. Reuses the WhatsApp handlers — checkout links and pledge
   *  records are channel-agnostic, and their payment confirmations already route by conversation
   *  channel. */
  private List<ToolResult> dispatchToolCalls(
      Bot bot, Conversation conversation, List<ToolCall> calls) {
    List<ToolResult> results = new ArrayList<>(calls.size());
    for (ToolCall tc : calls) {
      try {
        results.add(switch (tc.name()) {
          case "create_order_checkout" ->
              foodOrdering.handleCreateOrderCheckout(bot, conversation, tc);
          case "record_pledge" -> foodOrdering.handleRecordPledge(bot, conversation, tc);
          case CustomerMemoryTool.NAME -> {
            ToolResult r = CustomerMemoryTool.apply(conversation, tc, clock.now());
            conversations.save(conversation);
            yield r;
          }
          case "request_human_handoff" -> handleRequestHumanHandoff(conversation, tc);
          default -> new ToolResult(tc.name(), "Unknown tool: " + tc.name());
        });
      } catch (RuntimeException ex) {
        results.add(new ToolResult(tc.name(),
            "Error: " + (ex.getMessage() == null ? "Unknown error" : ex.getMessage())));
      }
    }
    return results;
  }

  /** request_human_handoff is unconditional in {@code AnthropicAiGateway.buildTools} — offered on
   *  every channel, including this one — so it must be handled here too; leaving it undispatched
   *  would mean an Instagram customer's handoff request silently no-ops (the exact "promise not
   *  backed by code" failure this tool exists to close, just moved to a different channel). Shares
   *  {@link RequestHumanHandoffService#applyHandoff} with the WhatsApp dispatch — same reasoning
   *  as that call site: {@link #ingest} already holds the in-memory {@code conversation} it saves
   *  once at the end of the turn, so mutating it directly here (and saving defensively too) avoids
   *  the double-fetch/stale-save hazard a full {@code RequestHumanHandoffUseCase.request(...)}
   *  round trip would risk. */
  private ToolResult handleRequestHumanHandoff(Conversation conversation, ToolCall tc) {
    Object reasonArg = tc.args() == null ? null : tc.args().get("reason");
    String reason = reasonArg == null ? "" : reasonArg.toString();
    if (reason.isBlank()) {
      return new ToolResult(tc.name(), "Error: reason must not be blank.");
    }
    RequestHumanHandoffService.applyHandoff(conversation, reason, "INSTAGRAM", ids, clock.now());
    conversations.save(conversation);
    return new ToolResult(tc.name(),
        "The conversation has been handed to the business owner and the bot is now paused on "
            + "this thread. Tell the customer, in your own voice, that a person will take over "
            + "and reply here — do NOT promise a phone call, and do NOT mention email.");
  }

  /** Channel note folded into the menu context: payment links work, but the WhatsApp-only
   *  affordances (attachments, in-chat forms, catalogs) don't exist here — keep the model from
   *  promising them. */
  private static String instagramChannelDirective(String language) {
    if ("en".equals(language)) {
      return "INSTAGRAM CHANNEL NOTE: you are chatting on Instagram Direct. Payment links work "
          + "normally here — share them as plain text. There are no attachments, in-chat forms or "
          + "product catalogs on this channel; never promise to send one.";
    }
    return "NOTA DE CANAL INSTAGRAM: estás chateando por Instagram Direct. Los enlaces de pago "
        + "funcionan igual aquí — compártelos como texto. En este canal no hay adjuntos, "
        + "formularios en el chat ni catálogos de productos; nunca prometas enviar uno.";
  }

  private Conversation getOrCreateConversation(
      Bot bot, WhatsappJid jid, String accessToken, Instant now) {
    return conversations.findByBotIdAndJid(bot.id(), jid).orElseGet(() -> {
      Conversation conv =
          Conversation.startInstagram(ConversationId.of(ids.newId()), bot.id(), jid, now);
      // Best-effort handle lookup, once per thread, so the inbox shows @username instead of the
      // opaque IGSID. A failure leaves it null — display falls back to the id.
      instagram.fetchUsername(accessToken, jid.instagramScopedId())
          .ifPresent(conv::setExternalUsername);
      webhookEvents.publish(
          bot.id(), WebhookEventType.CUSTOMER_CREATED, WebhookPayloads.customer(conv));
      return conv;
    });
  }

  /** Checkpoint-aware recent history, minus the just-appended inbound (same as the WhatsApp
   *  ingest's priorHistory). */
  private List<Message> priorHistory(Conversation conversation) {
    List<Message> recent = new ArrayList<>(conversation.recentMessagesForAiContext(HISTORY_LIMIT));
    if (!recent.isEmpty()) {
      recent.remove(recent.size() - 1);
    }
    return recent;
  }
}
