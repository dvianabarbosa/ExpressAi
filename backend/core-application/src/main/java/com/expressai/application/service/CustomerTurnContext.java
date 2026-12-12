package com.expressai.application.service;

import com.expressai.application.port.out.AiGateway.AiRequest;
import com.expressai.application.port.out.AiGateway.InboundImage;
import com.expressai.application.port.out.AiGateway.KnowledgeDocument;
import com.expressai.application.port.out.AiGateway.SellableOption;
import com.expressai.domain.entity.Integration;
import com.expressai.domain.entity.Message;
import java.util.List;
import java.util.Optional;

/**
 * The per-business half of a customer AI turn: everything the prompt and tool set take from the
 * bot and its configuration, and nothing from the conversation. Built once by
 * {@link IngestIncomingWhatsappMessageService#customerTurnContext} so the WhatsApp turn and the
 * dashboard test chat (spec assistant-test-chat) can never drift apart; each caller adds its own
 * per-conversation parts in {@link #request}.
 *
 * <p>{@code menuContext} and {@code referralPromoContext} are kept apart because the WhatsApp
 * turn inserts per-customer blocks (referral discount, purchase history) between them, and the
 * prompt must stay byte-identical to what it was before this record existed.
 */
public record CustomerTurnContext(
    String personality,
    List<String> webSearchDomains,
    List<KnowledgeDocument> knowledgeDocuments,
    Optional<Integration> calendarIntegration,
    Optional<Integration> emailIntegration,
    String defaultEmailRecipient,
    List<SellableOption> sellableOptions,
    boolean dailyReminderEnabled,
    String botCurrentTimeContext,
    String orderCutoffContext,
    String batchPreorderContext,
    String menuContext,
    String referralPromoContext,
    boolean referralCampaignEnabled,
    boolean batchPrepayEnabled,
    boolean appointmentsEnabled,
    boolean mealPlannerEnabled,
    String businessProfile) {

  /** Supplies the per-business context. Implemented by the WhatsApp ingest service, which owns
   *  the knowledge, catalog and menu helpers. */
  public interface Source {
    CustomerTurnContext customerTurnContext(
        com.expressai.domain.entity.Bot bot, java.time.Instant now);
  }

  /** The full request: this business context plus the caller's per-conversation parts. */
  public AiRequest request(
      List<Message> history,
      String userMessage,
      String fullMenuContext,
      boolean referralOrderPending,
      String mealPlannerContext,
      List<InboundImage> images,
      String customerMemoryContext) {
    return new AiRequest(
        personality,
        history,
        userMessage,
        webSearchDomains,
        knowledgeDocuments,
        calendarIntegration.isPresent(),
        emailIntegration.isPresent(),
        defaultEmailRecipient,
        sellableOptions,
        dailyReminderEnabled,
        botCurrentTimeContext,
        orderCutoffContext,
        batchPreorderContext,
        fullMenuContext,
        referralOrderPending,
        referralCampaignEnabled,
        batchPrepayEnabled,
        appointmentsEnabled,
        mealPlannerEnabled,
        mealPlannerContext,
        images,
        businessProfile,
        customerMemoryContext);
  }
}
