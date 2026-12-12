package com.expressai.application.port.out;

import com.expressai.domain.entity.Message;
import java.util.List;
import java.util.Map;

/** Anthropic-style chat completion gateway. */
public interface AiGateway {

  /** Initial turn — may produce text and/or tool calls. */
  AiResult processMessage(AiRequest request);

  /** Follow-up turn after tool calls have been executed; produces a final text reply.
   *  Takes the same {@link AiRequest} as the initial turn so the implementation can replay the
   *  identical (cached) system prompt, tool schemas and conversation prefix — the tool-driven
   *  reply then reuses the prompt cache and inherits all the same context and guardrails. */
  /** Summarizes executed tool results into the customer-facing reply. May return {@code null}
   *  when the model produces no text even after a retry — callers must then build a fallback
   *  reply themselves (e.g. surfacing a payment link from the tool results) rather than
   *  sending nothing. */
  String processWithToolResults(AiRequest request, List<ToolResult> toolResults);

  record AiRequest(
      String personality,
      List<Message> history,
      String userMessage,
      List<String> webSearchDomains,
      List<KnowledgeDocument> knowledgeDocuments,
      boolean calendarEnabled,
      boolean emailEnabled,
      String defaultEmailRecipient,
      List<SellableOption> sellableOptions,
      boolean dailyReminderEnabled,
      String botCurrentTimeContext,
      String orderCutoffContext,
      String batchPreorderContext,
      String menuContext,
      boolean referralOrderPending,
      boolean referralCampaignEnabled,
      boolean batchPrepayEnabled,
      boolean appointmentsEnabled,
      boolean mealPlannerEnabled,
      String mealPlannerContext,
      List<InboundImage> images,
      String businessProfile,
      /** The CUSTOMER MEMORY block rendered by {@code CustomerMemory.promptSection()} — what the
       *  bot remembers about THIS customer. Per-conversation, so it rides in the uncached
       *  trailing context, never the cached per-bot prefix. Null when nothing is remembered. */
      String customerMemoryContext,
      /** {@code Conversation.supervisorNotePromptSection()}: private guidance for THIS turn only,
       *  uncached like the memory block. Null when there is no note, and then the request is
       *  exactly what it would be without a supervisor. */
      String supervisorNoteContext) {

    public AiRequest {
      images = images == null ? List.of() : List.copyOf(images);
    }

    /** Copy with the CUSTOMER MEMORY block replaced — used for the tool follow-up turn so a fact
     *  the tools just saved is visible to the model that words the reply. Only the uncached
     *  trailing block changes, so the cached prefix is untouched. */
    public AiRequest withCustomerMemoryContext(String customerMemoryContext) {
      return new AiRequest(personality, history, userMessage, webSearchDomains, knowledgeDocuments,
          calendarEnabled, emailEnabled, defaultEmailRecipient, sellableOptions,
          dailyReminderEnabled, botCurrentTimeContext, orderCutoffContext, batchPreorderContext,
          menuContext, referralOrderPending, referralCampaignEnabled, batchPrepayEnabled,
          appointmentsEnabled, mealPlannerEnabled, mealPlannerContext, images, businessProfile,
          customerMemoryContext, supervisorNoteContext);
    }

    public AiRequest withSupervisorNoteContext(String supervisorNoteContext) {
      return new AiRequest(personality, history, userMessage, webSearchDomains, knowledgeDocuments,
          calendarEnabled, emailEnabled, defaultEmailRecipient, sellableOptions,
          dailyReminderEnabled, botCurrentTimeContext, orderCutoffContext, batchPreorderContext,
          menuContext, referralOrderPending, referralCampaignEnabled, batchPrepayEnabled,
          appointmentsEnabled, mealPlannerEnabled, mealPlannerContext, images, businessProfile,
          customerMemoryContext, supervisorNoteContext);
    }

    /** Back-compat constructor from before {@code supervisorNoteContext} was added. */
    public AiRequest(
        String personality, List<Message> history, String userMessage,
        List<String> webSearchDomains, List<KnowledgeDocument> knowledgeDocuments,
        boolean calendarEnabled, boolean emailEnabled, String defaultEmailRecipient,
        List<SellableOption> sellableOptions,
        boolean dailyReminderEnabled, String botCurrentTimeContext, String orderCutoffContext,
        String batchPreorderContext, String menuContext, boolean referralOrderPending,
        boolean referralCampaignEnabled, boolean batchPrepayEnabled, boolean appointmentsEnabled,
        boolean mealPlannerEnabled, String mealPlannerContext, List<InboundImage> images,
        String businessProfile, String customerMemoryContext) {
      this(personality, history, userMessage, webSearchDomains, knowledgeDocuments, calendarEnabled,
          emailEnabled, defaultEmailRecipient, sellableOptions, dailyReminderEnabled,
          botCurrentTimeContext, orderCutoffContext, batchPreorderContext, menuContext,
          referralOrderPending, referralCampaignEnabled, batchPrepayEnabled, appointmentsEnabled,
          mealPlannerEnabled, mealPlannerContext, images, businessProfile, customerMemoryContext,
          null);
    }

    /** Back-compat constructor from before {@code customerMemoryContext} was added. */
    public AiRequest(
        String personality, List<Message> history, String userMessage,
        List<String> webSearchDomains, List<KnowledgeDocument> knowledgeDocuments,
        boolean calendarEnabled, boolean emailEnabled, String defaultEmailRecipient,
        List<SellableOption> sellableOptions,
        boolean dailyReminderEnabled, String botCurrentTimeContext, String orderCutoffContext,
        String batchPreorderContext, String menuContext, boolean referralOrderPending,
        boolean referralCampaignEnabled, boolean batchPrepayEnabled, boolean appointmentsEnabled,
        boolean mealPlannerEnabled, String mealPlannerContext, List<InboundImage> images,
        String businessProfile) {
      this(personality, history, userMessage, webSearchDomains, knowledgeDocuments, calendarEnabled,
          emailEnabled, defaultEmailRecipient, sellableOptions, dailyReminderEnabled,
          botCurrentTimeContext, orderCutoffContext, batchPreorderContext, menuContext,
          referralOrderPending, referralCampaignEnabled, batchPrepayEnabled, appointmentsEnabled,
          mealPlannerEnabled, mealPlannerContext, images, businessProfile, null);
    }

    /** Back-compat constructor from before {@code businessProfile} (the BUSINESS PROFILE block
     *  rendered by {@code BusinessProfilePrompt}) was added. */
    public AiRequest(
        String personality, List<Message> history, String userMessage,
        List<String> webSearchDomains, List<KnowledgeDocument> knowledgeDocuments,
        boolean calendarEnabled, boolean emailEnabled, String defaultEmailRecipient,
        List<SellableOption> sellableOptions,
        boolean dailyReminderEnabled, String botCurrentTimeContext, String orderCutoffContext,
        String batchPreorderContext, String menuContext, boolean referralOrderPending,
        boolean referralCampaignEnabled, boolean batchPrepayEnabled, boolean appointmentsEnabled,
        boolean mealPlannerEnabled, String mealPlannerContext, List<InboundImage> images) {
      this(personality, history, userMessage, webSearchDomains, knowledgeDocuments, calendarEnabled,
          emailEnabled, defaultEmailRecipient, sellableOptions, dailyReminderEnabled,
          botCurrentTimeContext, orderCutoffContext, batchPreorderContext, menuContext,
          referralOrderPending, referralCampaignEnabled, batchPrepayEnabled, appointmentsEnabled,
          mealPlannerEnabled, mealPlannerContext, images, null);
    }

    /** Back-compat constructor from before {@code images} (photos the customer sent, attached to
     *  the history message they arrived on as native Claude image blocks) was added. */
    public AiRequest(
        String personality,
        List<Message> history,
        String userMessage,
        List<String> webSearchDomains,
        List<KnowledgeDocument> knowledgeDocuments,
        boolean calendarEnabled,
        boolean emailEnabled,
        String defaultEmailRecipient,
        List<SellableOption> sellableOptions,
        boolean dailyReminderEnabled,
        String botCurrentTimeContext,
        String orderCutoffContext,
        String batchPreorderContext,
        String menuContext,
        boolean referralOrderPending,
        boolean referralCampaignEnabled,
        boolean batchPrepayEnabled,
        boolean appointmentsEnabled,
        boolean mealPlannerEnabled,
        String mealPlannerContext) {
      this(personality, history, userMessage, webSearchDomains, knowledgeDocuments, calendarEnabled,
          emailEnabled, defaultEmailRecipient, sellableOptions, dailyReminderEnabled,
          botCurrentTimeContext, orderCutoffContext, batchPreorderContext, menuContext,
          referralOrderPending, referralCampaignEnabled, batchPrepayEnabled, appointmentsEnabled,
          mealPlannerEnabled, mealPlannerContext, List.of());
    }

    /** Back-compat constructor from before the meal-planner fields landed (weekly meal plans:
     *  the save_meal_plan_preferences tool plus this customer's saved plan/preferences rendered
     *  into the dynamic context). */
    public AiRequest(
        String personality,
        List<Message> history,
        String userMessage,
        List<String> webSearchDomains,
        List<KnowledgeDocument> knowledgeDocuments,
        boolean calendarEnabled,
        boolean emailEnabled,
        String defaultEmailRecipient,
        List<SellableOption> sellableOptions,
        boolean dailyReminderEnabled,
        String botCurrentTimeContext,
        String orderCutoffContext,
        String batchPreorderContext,
        String menuContext,
        boolean referralOrderPending,
        boolean referralCampaignEnabled,
        boolean batchPrepayEnabled,
        boolean appointmentsEnabled) {
      this(personality, history, userMessage, webSearchDomains, knowledgeDocuments, calendarEnabled,
          emailEnabled, defaultEmailRecipient, sellableOptions, dailyReminderEnabled,
          botCurrentTimeContext, orderCutoffContext, batchPreorderContext, menuContext,
          referralOrderPending, referralCampaignEnabled, batchPrepayEnabled, appointmentsEnabled,
          false, null);
    }

    /** Back-compat constructor from before the appointmentsEnabled flag landed (book_appointment:
     *  save a dated customer event and remind them ahead of it). */
    public AiRequest(
        String personality,
        List<Message> history,
        String userMessage,
        List<String> webSearchDomains,
        List<KnowledgeDocument> knowledgeDocuments,
        boolean calendarEnabled,
        boolean emailEnabled,
        String defaultEmailRecipient,
        List<SellableOption> sellableOptions,
        boolean dailyReminderEnabled,
        String botCurrentTimeContext,
        String orderCutoffContext,
        String batchPreorderContext,
        String menuContext,
        boolean referralOrderPending,
        boolean referralCampaignEnabled,
        boolean batchPrepayEnabled) {
      this(personality, history, userMessage, webSearchDomains, knowledgeDocuments, calendarEnabled,
          emailEnabled, defaultEmailRecipient, sellableOptions, dailyReminderEnabled,
          botCurrentTimeContext, orderCutoffContext, batchPreorderContext, menuContext,
          referralOrderPending, referralCampaignEnabled, batchPrepayEnabled, false);
    }

    /** Back-compat constructor from before the batchPrepayEnabled flag landed (pay-first batch
     *  pre-orders: pledges are paid up-front via the record_pledge payment link). */
    public AiRequest(
        String personality,
        List<Message> history,
        String userMessage,
        List<String> webSearchDomains,
        List<KnowledgeDocument> knowledgeDocuments,
        boolean calendarEnabled,
        boolean emailEnabled,
        String defaultEmailRecipient,
        List<SellableOption> sellableOptions,
        boolean dailyReminderEnabled,
        String botCurrentTimeContext,
        String orderCutoffContext,
        String batchPreorderContext,
        String menuContext,
        boolean referralOrderPending,
        boolean referralCampaignEnabled) {
      this(personality, history, userMessage, webSearchDomains, knowledgeDocuments, calendarEnabled,
          emailEnabled, defaultEmailRecipient, sellableOptions, dailyReminderEnabled,
          botCurrentTimeContext, orderCutoffContext, batchPreorderContext, menuContext,
          referralOrderPending, referralCampaignEnabled, false);
    }

    /** Back-compat constructor from before the referralCampaignEnabled flag landed. */
    public AiRequest(
        String personality,
        List<Message> history,
        String userMessage,
        List<String> webSearchDomains,
        List<KnowledgeDocument> knowledgeDocuments,
        boolean calendarEnabled,
        boolean emailEnabled,
        String defaultEmailRecipient,
        List<SellableOption> sellableOptions,
        boolean dailyReminderEnabled,
        String botCurrentTimeContext,
        String orderCutoffContext,
        String batchPreorderContext,
        String menuContext,
        boolean referralOrderPending) {
      this(personality, history, userMessage, webSearchDomains, knowledgeDocuments, calendarEnabled,
          emailEnabled, defaultEmailRecipient, sellableOptions, dailyReminderEnabled,
          botCurrentTimeContext, orderCutoffContext, batchPreorderContext, menuContext,
          referralOrderPending, false);
    }

    /** Back-compat constructor for callers from before the referralOrderPending flag landed.
     *  Keeps the prior 15-arg signature (through menuContext) compiling, defaulting the flag off. */
    public AiRequest(
        String personality,
        List<Message> history,
        String userMessage,
        List<String> webSearchDomains,
        List<KnowledgeDocument> knowledgeDocuments,
        boolean calendarEnabled,
        boolean emailEnabled,
        String defaultEmailRecipient,
        List<SellableOption> sellableOptions,
        boolean dailyReminderEnabled,
        String botCurrentTimeContext,
        String orderCutoffContext,
        String batchPreorderContext,
        String menuContext) {
      this(personality, history, userMessage, webSearchDomains, knowledgeDocuments,
          calendarEnabled, emailEnabled, defaultEmailRecipient, sellableOptions,
          dailyReminderEnabled, botCurrentTimeContext, orderCutoffContext, batchPreorderContext,
          menuContext, false);
    }

    /** Back-compat constructor for callers from before the menuContext field landed.
     *  Keeps the prior 14-arg signature (through batchPreorderContext) compiling. */
    public AiRequest(
        String personality,
        List<Message> history,
        String userMessage,
        List<String> webSearchDomains,
        List<KnowledgeDocument> knowledgeDocuments,
        boolean calendarEnabled,
        boolean emailEnabled,
        String defaultEmailRecipient,
        List<SellableOption> sellableOptions,
        boolean dailyReminderEnabled,
        String botCurrentTimeContext,
        String orderCutoffContext,
        String batchPreorderContext) {
      this(personality, history, userMessage, webSearchDomains, knowledgeDocuments,
          calendarEnabled, emailEnabled, defaultEmailRecipient, sellableOptions,
          dailyReminderEnabled, botCurrentTimeContext, orderCutoffContext, batchPreorderContext,
          null);
    }

    /** Back-compat constructor for callers from before the batchPreorderContext field landed.
     *  Keeps the prior 13-arg signature (through orderCutoffContext) compiling. */
    public AiRequest(
        String personality,
        List<Message> history,
        String userMessage,
        List<String> webSearchDomains,
        List<KnowledgeDocument> knowledgeDocuments,
        boolean calendarEnabled,
        boolean emailEnabled,
        String defaultEmailRecipient,
        List<SellableOption> sellableOptions,
        boolean dailyReminderEnabled,
        String botCurrentTimeContext,
        String orderCutoffContext) {
      this(personality, history, userMessage, webSearchDomains, knowledgeDocuments,
          calendarEnabled, emailEnabled, defaultEmailRecipient, sellableOptions,
          dailyReminderEnabled, botCurrentTimeContext, orderCutoffContext, null);
    }

    /** Back-compat constructor used after botCurrentTimeContext but before the orderCutoffContext
     *  field landed. Keeps existing call sites and tests compiling. */
    public AiRequest(
        String personality,
        List<Message> history,
        String userMessage,
        List<String> webSearchDomains,
        List<KnowledgeDocument> knowledgeDocuments,
        boolean calendarEnabled,
        boolean emailEnabled,
        String defaultEmailRecipient,
        List<SellableOption> sellableOptions,
        boolean dailyReminderEnabled,
        String botCurrentTimeContext) {
      this(personality, history, userMessage, webSearchDomains, knowledgeDocuments,
          calendarEnabled, emailEnabled, defaultEmailRecipient, sellableOptions,
          dailyReminderEnabled, botCurrentTimeContext, null);
    }

    /** Back-compat constructor for callers that don't (yet) configure payments — preserves the
     *  pre-payment signature so existing services and tests keep compiling. */
    public AiRequest(
        String personality,
        List<Message> history,
        String userMessage,
        List<String> webSearchDomains,
        List<KnowledgeDocument> knowledgeDocuments,
        boolean calendarEnabled,
        boolean emailEnabled,
        String defaultEmailRecipient) {
      this(personality, history, userMessage, webSearchDomains, knowledgeDocuments,
          calendarEnabled, emailEnabled, defaultEmailRecipient, List.of(),
          false, null, null);
    }

    /** Back-compat constructor for callers that pre-date the dailyReminderEnabled flag. */
    public AiRequest(
        String personality,
        List<Message> history,
        String userMessage,
        List<String> webSearchDomains,
        List<KnowledgeDocument> knowledgeDocuments,
        boolean calendarEnabled,
        boolean emailEnabled,
        String defaultEmailRecipient,
        List<SellableOption> sellableOptions) {
      this(personality, history, userMessage, webSearchDomains, knowledgeDocuments,
          calendarEnabled, emailEnabled, defaultEmailRecipient, sellableOptions,
          false, null, null);
    }

    /** Back-compat constructor used after the dailyReminderEnabled flag but before the
     *  botCurrentTimeContext field landed. */
    public AiRequest(
        String personality,
        List<Message> history,
        String userMessage,
        List<String> webSearchDomains,
        List<KnowledgeDocument> knowledgeDocuments,
        boolean calendarEnabled,
        boolean emailEnabled,
        String defaultEmailRecipient,
        List<SellableOption> sellableOptions,
        boolean dailyReminderEnabled) {
      this(personality, history, userMessage, webSearchDomains, knowledgeDocuments,
          calendarEnabled, emailEnabled, defaultEmailRecipient, sellableOptions,
          dailyReminderEnabled, null, null);
    }
  }

  /** One item the LLM may add to a {@code create_order_checkout} call. The model picks one or
   *  more by id, with quantities, and the use case mints a Stripe Checkout Session. {@code id}
   *  is the Meta retailer id. {@code stockQuantity} is the remaining count when tracked; null
   *  means unlimited (no stock enforcement). The LLM must respect this and offer at most that
   *  many units. */
  record SellableOption(
      String id,
      String name,
      String description,
      String currency,
      long amountMinor,
      Integer stockQuantity) {}

  /** A photo the customer sent, attached to the history message it arrived on. {@code messageId}
   *  is that bubble's {@link Message#id()} value and {@code mediaType} is an Anthropic-supported
   *  image mime type. The gateway renders the bytes as a native {@code image} block in that
   *  message's position, so the photo sits inside the cached conversation prefix. */
  record InboundImage(String messageId, String mediaType, byte[] bytes) {}

  /** Knowledge document attached to a bot. {@link TextKnowledge} carries pre-extracted text
   *  (cheap, stitched into the system prompt). {@link PdfKnowledge} carries raw PDF bytes that
   *  the gateway sends as a native Claude {@code document} content block — used when the
   *  document has structure (tables, images, formatting) that plain-text extraction would lose. */
  sealed interface KnowledgeDocument permits TextKnowledge, PdfKnowledge {
    String filename();
  }

  record TextKnowledge(String filename, String text) implements KnowledgeDocument {}

  record PdfKnowledge(String filename, byte[] bytes) implements KnowledgeDocument {}

  record AiResult(String reply, List<ToolCall> toolCalls) {}

  record ToolCall(String name, Map<String, Object> args) {}

  record ToolResult(String name, String result) {}
}
