package com.expressai.web.conversation;

import com.expressai.application.port.in.AssignReferralCodeUseCase;
import com.expressai.application.port.in.ClearBotConversationsUseCase;
import com.expressai.application.port.in.DismissSupervisionUseCase;
import com.expressai.application.port.in.FetchConversationMediaUseCase;
import com.expressai.application.port.in.HideConversationUseCase;
import com.expressai.application.port.in.PauseConversationBotUseCase;
import com.expressai.application.port.in.ReplaceCustomerMemoryUseCase;
import com.expressai.application.port.in.ResetConversationContextUseCase;
import com.expressai.application.port.in.ResumeConversationBotUseCase;
import com.expressai.application.port.in.RecordCustomerPurchaseUseCase;
import com.expressai.application.port.in.SendConversationMediaUseCase;
import com.expressai.application.port.in.SendConversationReplyUseCase;
import com.expressai.application.port.in.SendReferralKitUseCase;
import com.expressai.application.port.in.UpdateConversationDisplayPhoneUseCase;
import com.expressai.application.port.in.UpdateConversationMarketingOptOutUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.Message;
import com.expressai.domain.enums.MessageDeliveryStatus;
import com.expressai.domain.enums.MessageMediaType;
import com.expressai.domain.enums.MessageRole;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.MessageId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.CustomerMemory;
import com.expressai.web.security.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class ConversationController {

  private final ConversationRepository conversations;
  private final BotRepository bots;
  private final SendConversationReplyUseCase sendConversationReply;
  private final SendConversationMediaUseCase sendConversationMedia;
  private final FetchConversationMediaUseCase fetchConversationMedia;
  private final PauseConversationBotUseCase pauseConversationBot;
  private final ResumeConversationBotUseCase resumeConversationBot;
  private final com.expressai.application.port.in.ListBotConversationsUseCase listBotConversations;
  private final ClearBotConversationsUseCase clearBotConversations;
  private final UpdateConversationDisplayPhoneUseCase updateConversationDisplayPhone;
  private final UpdateConversationMarketingOptOutUseCase updateConversationMarketingOptOut;
  private final HideConversationUseCase hideConversation;
  private final ResetConversationContextUseCase resetConversationContext;
  private final AssignReferralCodeUseCase assignReferralCode;
  private final SendReferralKitUseCase sendReferralKit;
  private final RecordCustomerPurchaseUseCase recordCustomerPurchase;
  private final ReplaceCustomerMemoryUseCase replaceCustomerMemory;
  private final DismissSupervisionUseCase dismissSupervision;

  public ConversationController(
      ConversationRepository conversations,
      BotRepository bots,
      SendConversationReplyUseCase sendConversationReply,
      SendConversationMediaUseCase sendConversationMedia,
      FetchConversationMediaUseCase fetchConversationMedia,
      PauseConversationBotUseCase pauseConversationBot,
      ResumeConversationBotUseCase resumeConversationBot,
      com.expressai.application.port.in.ListBotConversationsUseCase listBotConversations,
      ClearBotConversationsUseCase clearBotConversations,
      UpdateConversationDisplayPhoneUseCase updateConversationDisplayPhone,
      UpdateConversationMarketingOptOutUseCase updateConversationMarketingOptOut,
      HideConversationUseCase hideConversation,
      ResetConversationContextUseCase resetConversationContext,
      AssignReferralCodeUseCase assignReferralCode,
      SendReferralKitUseCase sendReferralKit,
      RecordCustomerPurchaseUseCase recordCustomerPurchase,
      ReplaceCustomerMemoryUseCase replaceCustomerMemory,
      DismissSupervisionUseCase dismissSupervision) {
    this.conversations = conversations;
    this.bots = bots;
    this.sendConversationReply = sendConversationReply;
    this.sendConversationMedia = sendConversationMedia;
    this.fetchConversationMedia = fetchConversationMedia;
    this.pauseConversationBot = pauseConversationBot;
    this.resumeConversationBot = resumeConversationBot;
    this.listBotConversations = listBotConversations;
    this.clearBotConversations = clearBotConversations;
    this.updateConversationDisplayPhone = updateConversationDisplayPhone;
    this.updateConversationMarketingOptOut = updateConversationMarketingOptOut;
    this.hideConversation = hideConversation;
    this.resetConversationContext = resetConversationContext;
    this.assignReferralCode = assignReferralCode;
    this.sendReferralKit = sendReferralKit;
    this.recordCustomerPurchase = recordCustomerPurchase;
    this.replaceCustomerMemory = replaceCustomerMemory;
    this.dismissSupervision = dismissSupervision;
  }

  /** Returns one page of a conversation's messages, oldest→newest, capped at {@code limit}
   *  (default 30). Pass {@code before} (an ISO-8601 instant) to page into older history. Full
   *  history stays in the database; this endpoint only ever reads the requested window so large
   *  threads stay fast. The {@code X-Has-More-Messages} response header signals whether older
   *  messages remain. */
  @GetMapping("/conversations/{id}/messages")
  public ResponseEntity<List<MessageResponse>> listMessages(
      @CurrentUser UserId userId,
      @PathVariable("id") String id,
      @RequestParam(name = "limit", defaultValue = "30") int limit,
      @RequestParam(name = "before", required = false) String before) {
    ConversationId conversationId = ConversationId.of(id);
    BotId botId = conversations.findBotId(conversationId).orElse(null);
    if (botId == null) {
      return ResponseEntity.notFound().build();
    }
    Bot bot = bots.findById(botId)
        .orElseThrow(() -> new IllegalStateException(
            "Conversation references missing bot: " + botId));
    bot.assertOwnedBy(userId);

    int pageSize = Math.min(Math.max(limit, 1), 200);
    Instant beforeTs = (before == null || before.isBlank()) ? null : Instant.parse(before);
    // Fetching the latest page IS the owner reading the thread — clears its unread flag. Paging
    // into older history (before != null) is not "catching up on new messages", so it doesn't.
    if (beforeTs == null) {
      conversations.markOwnerRead(conversationId, Instant.now());
    }
    List<Message> page = conversations.findMessages(conversationId, pageSize, beforeTs);
    boolean hasMore = page.size() == pageSize;
    return ResponseEntity.ok()
        .header("X-Has-More-Messages", Boolean.toString(hasMore))
        .body(page.stream().map(MessageResponse::from).toList());
  }

  /** Visible customer threads plus unlinked owner threads, flagged {@code ownerThread} — see
   *  {@code ListBotConversationsUseCase} (spec 2026-09-05 v2). Ownership is checked there. */
  @GetMapping("/bots/{id}/conversations")
  public List<ConversationResponse> listBotConversations(
      @CurrentUser UserId userId, @PathVariable("id") String id) {
    return listBotConversations.list(userId, BotId.of(id)).stream()
        .map(l -> ConversationResponse.from(l.conversation(), l.ownerThread()))
        .toList();
  }

  @DeleteMapping("/bots/{id}/conversations")
  public ResponseEntity<Void> clearBotConversations(
      @CurrentUser UserId userId, @PathVariable("id") String id) {
    clearBotConversations.clear(
        new ClearBotConversationsUseCase.Command(userId, BotId.of(id)));
    return ResponseEntity.noContent().build();
  }

  @PostMapping("/conversations/{id}/messages")
  public ResponseEntity<MessageResponse> sendMessage(
      @CurrentUser UserId userId,
      @PathVariable("id") String id,
      @Valid @RequestBody SendMessageRequest request) {
    Message sent = sendConversationReply.send(new SendConversationReplyUseCase.Command(
        userId, ConversationId.of(id), request.content()));
    return ResponseEntity.ok(MessageResponse.from(sent));
  }

  /** Operator sends an attachment (image/document, optional caption) into the conversation. Like
   *  a manual text reply, this pauses the bot. */
  @PostMapping("/conversations/{id}/media-messages")
  public ResponseEntity<MessageResponse> sendMediaMessage(
      @CurrentUser UserId userId,
      @PathVariable("id") String id,
      @RequestParam("file") org.springframework.web.multipart.MultipartFile file,
      @RequestParam(value = "caption", required = false) String caption) {
    byte[] bytes;
    try {
      bytes = file.getBytes();
    } catch (java.io.IOException e) {
      throw new IllegalArgumentException("could not read the uploaded file");
    }
    Message sent = sendConversationMedia.send(new SendConversationMediaUseCase.Command(
        userId,
        ConversationId.of(id),
        bytes,
        file.getContentType(),
        file.getOriginalFilename(),
        caption));
    return ResponseEntity.ok(MessageResponse.from(sent));
  }

  /** Streams a message's archived media bytes (inline for images, attachment for documents) so
   *  the dashboard thread can render previews long after WhatsApp's own URLs expired. */
  @GetMapping("/conversations/{id}/media/{messageId}")
  public ResponseEntity<byte[]> getMedia(
      @CurrentUser UserId userId,
      @PathVariable("id") String id,
      @PathVariable("messageId") String messageId) {
    return fetchConversationMedia
        .fetch(new FetchConversationMediaUseCase.Command(
            userId, ConversationId.of(id), MessageId.of(messageId)))
        .map(media -> {
          org.springframework.http.HttpHeaders headers = new org.springframework.http.HttpHeaders();
          headers.set("Content-Type", media.mimeType());
          headers.setCacheControl("private, max-age=86400");
          boolean image = media.mimeType() != null && media.mimeType().startsWith("image/");
          String filename = media.filename() == null ? "attachment" : media.filename();
          headers.set(
              "Content-Disposition",
              (image ? "inline" : "attachment") + "; filename=\""
                  + filename.replaceAll("[\"\\r\\n]", "_") + "\"");
          return new ResponseEntity<>(media.bytes(), headers, org.springframework.http.HttpStatus.OK);
        })
        .orElseGet(() -> ResponseEntity.notFound().build());
  }

  @PostMapping("/conversations/{id}/pause")
  public ConversationResponse pauseBot(
      @CurrentUser UserId userId, @PathVariable("id") String id) {
    Conversation conv = pauseConversationBot.pause(
        new PauseConversationBotUseCase.Command(userId, ConversationId.of(id)));
    return ConversationResponse.from(conv);
  }

  @PostMapping("/conversations/{id}/resume")
  public ConversationResponse resumeBot(
      @CurrentUser UserId userId, @PathVariable("id") String id) {
    Conversation conv = resumeConversationBot.resume(
        new ResumeConversationBotUseCase.Command(userId, ConversationId.of(id)));
    return ConversationResponse.from(conv);
  }

  @PatchMapping("/conversations/{id}/display-phone")
  public ConversationResponse updateDisplayPhone(
      @CurrentUser UserId userId,
      @PathVariable("id") String id,
      @Valid @RequestBody UpdateDisplayPhoneRequest request) {
    Conversation conv = updateConversationDisplayPhone.update(
        new UpdateConversationDisplayPhoneUseCase.Command(
            userId, ConversationId.of(id), request.displayPhone()));
    return ConversationResponse.from(conv);
  }

  /** Operator toggle for a contact's global marketing opt-out (honours an off-channel unsubscribe,
   *  or resubscribes a contact). */
  @PatchMapping("/conversations/{id}/marketing-opt-out")
  public ConversationResponse updateMarketingOptOut(
      @CurrentUser UserId userId,
      @PathVariable("id") String id,
      @RequestBody UpdateMarketingOptOutRequest request) {
    Conversation conv = updateConversationMarketingOptOut.update(
        new UpdateConversationMarketingOptOutUseCase.Command(
            userId, ConversationId.of(id), request.optOut()));
    return ConversationResponse.from(conv);
  }

  /** Assigns (or clears) the owner-chosen referral code this customer shares with friends, used by
   *  the referral deep-link interceptor to recognise their invitees. */
  @PatchMapping("/conversations/{id}/referral-code")
  public ConversationResponse assignReferralCode(
      @CurrentUser UserId userId,
      @PathVariable("id") String id,
      @Valid @RequestBody AssignReferralCodeRequest request) {
    Conversation conv = assignReferralCode.assign(
        new AssignReferralCodeUseCase.Command(
            userId, ConversationId.of(id), request.referralCode()));
    return ConversationResponse.from(conv);
  }

  /** Sends the referrer their share link + how-it-works instructions over WhatsApp. Requires a
   *  referral code on the conversation and the contact to be inside the 24h window. */
  @PostMapping("/conversations/{id}/referral-kit")
  public ResponseEntity<Map<String, Object>> sendReferralKit(
      @CurrentUser UserId userId, @PathVariable("id") String id) {
    SendReferralKitUseCase.Result result = sendReferralKit.send(
        new SendReferralKitUseCase.Command(userId, ConversationId.of(id)));
    return switch (result) {
      case SENT -> ResponseEntity.ok(Map.of("sent", true));
      case CAMPAIGN_DISABLED ->
          ResponseEntity.status(409).body(Map.of("sent", false, "reason", "CAMPAIGN_DISABLED"));
      case NO_CODE ->
          ResponseEntity.badRequest().body(Map.of("sent", false, "reason", "NO_CODE"));
      case NO_WHATSAPP_NUMBER ->
          ResponseEntity.badRequest().body(Map.of("sent", false, "reason", "NO_WHATSAPP_NUMBER"));
      case OUTSIDE_WINDOW ->
          ResponseEntity.status(409).body(Map.of("sent", false, "reason", "OUTSIDE_WINDOW"));
    };
  }

  /** Operator marks an order for this contact as delivered/purchased — increments the customer's
   *  purchase count so the bot stops treating them as a first-time buyer. */
  @PostMapping("/conversations/{id}/order-delivered")
  public ConversationResponse markOrderDelivered(
      @CurrentUser UserId userId, @PathVariable("id") String id) {
    Conversation conv = recordCustomerPurchase.record(
        new RecordCustomerPurchaseUseCase.Command(userId, ConversationId.of(id)));
    return ConversationResponse.from(conv);
  }

  /** Makes the assistant forget this conversation: the transcript stops being replayed to the
   *  model from here on, while every bubble stays in the database and in the thread view. Records
   *  no purchase — unlike {@code /order-delivered}, which checkpoints the context as a side effect
   *  of counting a sale. */
  @PostMapping("/conversations/{id}/reset-context")
  public ResponseEntity<Void> resetContext(
      @CurrentUser UserId userId, @PathVariable("id") String id) {
    resetConversationContext.reset(
        new ResetConversationContextUseCase.Command(userId, ConversationId.of(id)));
    return ResponseEntity.noContent().build();
  }

  /** Replaces what the bot remembers about this customer with the list the owner edited. Replace
   *  semantics (spec 2026-09-07 §6); a human typed these, so over-cap input is a 400, never a
   *  silent truncation. Never bumps the thread's ordering. */
  @PutMapping("/conversations/{id}/memory")
  public ConversationResponse replaceMemory(
      @CurrentUser UserId userId,
      @PathVariable("id") String id,
      @Valid @RequestBody ReplaceMemoryRequest request) {
    Conversation conv = replaceCustomerMemory.replace(
        new ReplaceCustomerMemoryUseCase.Command(
            userId, ConversationId.of(id),
            request.facts() == null ? List.of()
                : request.facts().stream()
                    .map(f -> new ReplaceCustomerMemoryUseCase.Entry(f.key(), f.value()))
                    .toList()));
    return ConversationResponse.from(conv);
  }

  /** Removes a single conversation from the admin list (a soft-hide, not a delete). It also drops
   *  out of the announcement recipient list, and is restored automatically the next time the
   *  contact messages us. */
  @DeleteMapping("/conversations/{id}/supervisor-note")
  public ConversationResponse clearSupervisorNote(
      @CurrentUser UserId userId, @PathVariable("id") String id) {
    return ConversationResponse.from(
        dismissSupervision.clearNote(userId, ConversationId.of(id)));
  }

  @DeleteMapping("/conversations/{id}/flag")
  public ConversationResponse clearFlag(
      @CurrentUser UserId userId, @PathVariable("id") String id) {
    return ConversationResponse.from(
        dismissSupervision.clearFlag(userId, ConversationId.of(id)));
  }

  @DeleteMapping("/conversations/{id}")
  public ResponseEntity<Void> hideConversation(
      @CurrentUser UserId userId, @PathVariable("id") String id) {
    hideConversation.hide(
        new HideConversationUseCase.Command(userId, ConversationId.of(id)));
    return ResponseEntity.noContent().build();
  }

  public record MessageResponse(
      String id,
      String conversationId,
      MessageRole role,
      String content,
      boolean manualReply,
      MessageDeliveryStatus deliveryStatus,
      String failureReason,
      MessageMediaType mediaType,
      String mediaMimeType,
      String mediaFilename,
      boolean mediaAvailable,
      Instant createdAt) {

    public static MessageResponse from(Message m) {
      return new MessageResponse(
          m.id().value(),
          m.conversationId().value(),
          m.role(),
          m.content(),
          m.manualReply(),
          m.deliveryStatus(),
          m.failureReason().orElse(null),
          m.mediaType().orElse(null),
          m.mediaMimeType().orElse(null),
          m.mediaFilename().orElse(null),
          m.mediaStorageKey().isPresent(),
          m.createdAt());
    }
  }

  public record ConversationResponse(
      String id,
      String botId,
      String whatsappJid,
      String displayPhone,
      int messageCount,
      String lastMessageContent,
      MessageRole lastMessageRole,
      boolean lastMessageManualReply,
      Instant lastMessageCreatedAt,
      boolean botPaused,
      Instant botPausedAt,
      /** True when the pause is because this number is a muted contact (spec 2026-09-09): the
       *  dashboard labels it "muted contact" and Resume also unmutes. */
      boolean pausedByContact,
      boolean marketingOptOut,
      String referralCode,
      int completedOrderCount,
      boolean firstTimeBuyer,
      boolean unread,
      String channel,
      String externalUsername,
      String contactName,
      Instant createdAt,
      Instant updatedAt,
      /** True only for an OWNER_ADMIN thread listed because its number is no longer the bot's
       *  admin phone; single-row endpoints always report false. */
      boolean ownerThread,
      /** What the bot remembers about this customer (spec 2026-09-07 §6); empty when nothing is
       *  remembered. */
      List<MemoryFactResponse> customerMemory,
      /** The supervisor's note for the next reply, null once used, dismissed or expired. */
      String supervisorNote,
      /** Why the supervisor wants the owner to look, null when not flagged. */
      String flagReason,
      Instant flaggedAt) {

    public static ConversationResponse from(Conversation c) {
      return from(c, false);
    }

    public static ConversationResponse from(Conversation c, boolean ownerThread) {
      Message last = c.messages().isEmpty() ? null : c.messages().get(c.messages().size() - 1);
      return new ConversationResponse(
          c.id().value(),
          c.botId().value(),
          c.jid().value(),
          c.displayPhone().orElse(null),
          c.messages().size(),
          last == null ? null : last.content(),
          last == null ? null : last.role(),
          last != null && last.manualReply(),
          last == null ? null : last.createdAt(),
          c.isBotPaused(),
          c.botPausedAt().orElse(null),
          c.isPausedByContact(),
          c.isMarketingOptedOut(),
          c.referralCode().orElse(null),
          c.completedOrderCount(),
          c.isFirstTimeBuyer(),
          // An unlinked owner thread is "unread" by construction (the owner's own USER bubbles,
          // ownerLastReadAt never stamped) and is never pending owner attention.
          !ownerThread && c.hasUnreadForOwner(),
          c.channel().name(),
          c.externalUsername().orElse(null),
          c.contactName().orElse(null),
          c.createdAt(),
          c.updatedAt(),
          ownerThread,
          c.customerMemory()
              .map(m -> m.facts().stream()
                  .map(f -> new MemoryFactResponse(f.key(), f.value(), f.updatedAt()))
                  .toList())
              .orElse(List.of()),
          c.activeSupervisorNote(Instant.now()).orElse(null),
          c.flagReason().orElse(null),
          c.flaggedAt().orElse(null));
    }
  }

  public record SendMessageRequest(@NotBlank String content) {}

  public record UpdateDisplayPhoneRequest(
      @Size(max = Conversation.DISPLAY_PHONE_MAX_LENGTH) String displayPhone) {}

  public record UpdateMarketingOptOutRequest(boolean optOut) {}

  public record AssignReferralCodeRequest(
      @Size(max = 32) String referralCode) {}

  public record ReplaceMemoryRequest(
      @Valid @Size(max = CustomerMemory.MAX_FACTS) List<MemoryFactRequest> facts) {}

  /** {@code @Size} counts UTF-16 code units, not code points, so it cannot enforce
   *  {@link CustomerMemory}'s per-field caps (150 emoji, all within cap, are 300 UTF-16 units)
   *  without rejecting valid code-point-length input. Those caps are enforced in code points by
   *  {@code ReplaceCustomerMemoryService}/{@link CustomerMemory#sanitize}, not here. */
  public record MemoryFactRequest(@NotBlank String key, String value) {}

  public record MemoryFactResponse(String key, String value, Instant updatedAt) {}
}
