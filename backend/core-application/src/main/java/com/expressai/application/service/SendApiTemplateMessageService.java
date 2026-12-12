package com.expressai.application.service;

import com.expressai.application.log.PhoneMask;
import com.expressai.application.port.in.SendApiTemplateMessageUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.IdempotencyStore;
import com.expressai.application.port.out.IdempotencyStore.Claim;
import com.expressai.application.port.out.JsonCodec;
import com.expressai.application.port.out.KeyHasher;
import com.expressai.application.port.out.WhatsappGateway;
import com.expressai.application.port.out.WhatsappTemplateGateway;
import com.expressai.application.port.out.WhatsappTemplateGateway.TemplateSummary;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.exception.CapabilityNotProvisionedException;
import com.expressai.domain.exception.TemplateMessageException;
import com.expressai.domain.exception.TemplateMessageException.Code;
import com.expressai.domain.exception.WhatsappSendException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.valuetype.E164Phone;
import com.expressai.domain.valuetype.WhatsappJid;
import java.lang.System.Logger.Level;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Public-API template send (spec 2026-10-18-template-messages-and-inbound-relay-design). The
 * caller is the bot behind the API key; the recipient need not be a customer, so nothing is
 * recorded as a conversation. Order matters: validate the request, claim the idempotency key,
 * check the template against the WABA, then send. A claim is released whenever the send provably
 * did not happen, and kept (as in-progress) only when the outcome is unknown, so a retry can never
 * double-send within the stale window.
 */
@Service
public final class SendApiTemplateMessageService implements SendApiTemplateMessageUseCase {

  private static final System.Logger log =
      System.getLogger(SendApiTemplateMessageService.class.getName());

  static final int MAX_KEY_LENGTH = 128;
  static final int MAX_PAYLOAD_LENGTH = 256;
  /** Meta caps the text parameter of a URL/OTP button (the one-time code) at 15 characters. */
  static final int MAX_BUTTON_PARAM_LENGTH = 15;
  static final Duration TEMPLATE_TTL = Duration.ofMinutes(5);
  /** A missing template re-reads the WABA at most this often, so a just-approved template works. */
  static final Duration TEMPLATE_MISS_REFRESH = Duration.ofSeconds(30);

  private static final int POLL_ATTEMPTS = 10;

  private final BotRepository bots;
  private final WhatsappGateway whatsapp;
  private final WhatsappTemplateGateway templates;
  private final IdempotencyStore idempotency;
  private final KeyHasher hasher;
  private final JsonCodec json;
  private final Clock clock;
  private final long pollMillis;
  private final Map<String, CachedTemplates> cache = new ConcurrentHashMap<>();

  @Autowired
  public SendApiTemplateMessageService(
      BotRepository bots, WhatsappGateway whatsapp, WhatsappTemplateGateway templates,
      IdempotencyStore idempotency, KeyHasher hasher, JsonCodec json, Clock clock) {
    this(bots, whatsapp, templates, idempotency, hasher, json, clock, 150);
  }

  SendApiTemplateMessageService(
      BotRepository bots, WhatsappGateway whatsapp, WhatsappTemplateGateway templates,
      IdempotencyStore idempotency, KeyHasher hasher, JsonCodec json, Clock clock,
      long pollMillis) {
    this.bots = Objects.requireNonNull(bots, "bots");
    this.whatsapp = Objects.requireNonNull(whatsapp, "whatsapp");
    this.templates = Objects.requireNonNull(templates, "templates");
    this.idempotency = Objects.requireNonNull(idempotency, "idempotency");
    this.hasher = Objects.requireNonNull(hasher, "hasher");
    this.json = Objects.requireNonNull(json, "json");
    this.clock = Objects.requireNonNull(clock, "clock");
    this.pollMillis = pollMillis;
  }

  @Override
  public Result send(BotId botId, Command command) {
    Bot bot = bots.findById(botId).orElseThrow(() -> new BotNotFoundException(botId));
    if (!bot.hasCapability(Bot.CAPABILITY_INTEGRATIONS)) {
      throw new CapabilityNotProvisionedException(botId, Bot.CAPABILITY_INTEGRATIONS);
    }
    String key = command.idempotencyKey();
    if (key == null || key.isBlank() || key.length() > MAX_KEY_LENGTH) {
      throw invalid("Idempotency-Key header is required (1-" + MAX_KEY_LENGTH + " characters)");
    }
    E164Phone to = parseRecipient(command.to());
    validateShape(command);
    String phoneNumberId = bot.whatsappPhoneNumberId().orElseThrow(
        () -> new TemplateMessageException(Code.UNAVAILABLE, "the bot has no WhatsApp number"));
    String wabaId = bot.whatsappBusinessAccountId().orElseThrow(
        () -> new TemplateMessageException(Code.UNAVAILABLE, "the bot has no WhatsApp account"));

    String fingerprint = fingerprint(command, to);
    Claim claim = claimOrWait(botId, key, fingerprint);
    switch (claim.outcome()) {
      case REPLAY:
        return new Result(claim.responseId(), "sent");
      case MISMATCH:
        throw new TemplateMessageException(
            Code.IDEMPOTENCY_KEY_REUSE, "Idempotency-Key was already used with a different request");
      case IN_PROGRESS:
        throw new TemplateMessageException(
            Code.UNAVAILABLE, "an identical request is still being processed; retry shortly");
      default:
        break;
    }

    boolean keepClaim = false;
    try {
      TemplateSummary summary = findApproved(wabaId, command.template(), command.language());
      checkAgainstTemplate(summary, command);
      List<String> payloads = new ArrayList<>();
      for (QuickReply quickReply : command.quickReplies()) {
        payloads.add(quickReply.payload());
      }
      String wamid = whatsapp.sendTemplateClassified(
          phoneNumberId,
          WhatsappJid.of(to.value().substring(1) + "@s.whatsapp.net"),
          new WhatsappGateway.TemplateMessage(
              command.template(), command.language(), List.of(), command.bodyParams(), payloads, null,
              command.buttonParams()));
      if (wamid == null || wamid.isBlank()) {
        // Meta answered without a message id: it did not accept the message.
        throw new TemplateMessageException(Code.UNAVAILABLE, "WhatsApp did not accept the message");
      }
      keepClaim = true; // the message is out: whatever happens next, a retry must not resend
      try {
        idempotency.complete(botId, key, wamid);
      } catch (RuntimeException e) {
        log.log(Level.WARNING, "idempotency complete failed bot=" + botId.value() + ": " + e);
      }
      log.log(Level.INFO, "template sent bot=" + botId.value() + " template=" + command.template()
          + " to=" + PhoneMask.mask(to.value()));
      return new Result(wamid, "sent");
    } catch (WhatsappSendException e) {
      keepClaim = e.httpStatus() == 0;
      throw map(botId, command.template(), to, e);
    } finally {
      if (!keepClaim) {
        release(botId, key);
      }
    }
  }

  private Claim claimOrWait(BotId botId, String key, String fingerprint) {
    Claim claim = idempotency.claim(botId, key, fingerprint, clock.now());
    for (int i = 0; i < POLL_ATTEMPTS && claim.outcome() == IdempotencyStore.Outcome.IN_PROGRESS; i++) {
      try {
        Thread.sleep(pollMillis);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        break;
      }
      claim = idempotency.claim(botId, key, fingerprint, clock.now());
    }
    return claim;
  }

  private void release(BotId botId, String key) {
    try {
      idempotency.release(botId, key);
    } catch (RuntimeException e) {
      log.log(Level.WARNING, "idempotency release failed bot=" + botId.value() + ": " + e);
    }
  }

  private static E164Phone parseRecipient(String to) {
    try {
      return E164Phone.of(to == null ? null : to.trim());
    } catch (IllegalArgumentException e) {
      throw new TemplateMessageException(
          Code.INVALID_RECIPIENT, "'to' must be an E.164 number such as +34611222333");
    }
  }

  private static void validateShape(Command c) {
    if (c.template() == null || c.template().isBlank()) {
      throw invalid("'template' is required");
    }
    if (c.language() == null || c.language().isBlank()) {
      throw invalid("'language' is required");
    }
    for (String param : c.bodyParams()) {
      if (param == null || param.isBlank()) {
        throw invalid("'body_params' entries must be non-blank text");
      }
    }
    for (String param : c.buttonParams()) {
      if (param == null || param.isBlank()) {
        throw invalid("'button_params' entries must be non-blank text");
      }
      if (param.length() > MAX_BUTTON_PARAM_LENGTH) {
        throw invalid("'button_params' entries are at most " + MAX_BUTTON_PARAM_LENGTH
            + " characters");
      }
    }
    for (QuickReply quickReply : c.quickReplies()) {
      if (quickReply == null || quickReply.title() == null || quickReply.title().isBlank()) {
        throw invalid("every quick reply needs a 'title'");
      }
      String payload = quickReply.payload();
      if (payload == null || payload.isBlank() || payload.length() > MAX_PAYLOAD_LENGTH) {
        throw invalid("every quick reply needs a 'payload' of 1-" + MAX_PAYLOAD_LENGTH
            + " characters");
      }
    }
  }

  private TemplateSummary findApproved(String wabaId, String name, String language) {
    Instant now = clock.now();
    CachedTemplates cached = cache.get(wabaId);
    if (cached == null || cached.loadedAt.plus(TEMPLATE_TTL).isBefore(now)) {
      cached = reload(wabaId, now);
    }
    TemplateSummary found = lookup(cached.list, name, language);
    if ((found == null || !"APPROVED".equalsIgnoreCase(found.status()))
        && cached.loadedAt.plus(TEMPLATE_MISS_REFRESH).isBefore(now)) {
      found = lookup(reload(wabaId, now).list, name, language);
    }
    if (found == null || !"APPROVED".equalsIgnoreCase(found.status())) {
      throw new TemplateMessageException(Code.TEMPLATE_NOT_FOUND,
          "template '" + name + "' (" + language + ") is not approved for this WhatsApp account");
    }
    return found;
  }

  private CachedTemplates reload(String wabaId, Instant now) {
    try {
      CachedTemplates fresh = new CachedTemplates(now, templates.listTemplates(wabaId));
      cache.put(wabaId, fresh);
      return fresh;
    } catch (RuntimeException e) {
      throw new TemplateMessageException(
          Code.UNAVAILABLE, "could not read the WhatsApp templates", e);
    }
  }

  private static TemplateSummary lookup(List<TemplateSummary> list, String name, String language) {
    TemplateSummary fallback = null;
    for (TemplateSummary summary : list) {
      if (name.equals(summary.name()) && language.equalsIgnoreCase(summary.language())) {
        if ("APPROVED".equalsIgnoreCase(summary.status())) {
          return summary;
        }
        fallback = summary;
      }
    }
    return fallback;
  }

  private static void checkAgainstTemplate(TemplateSummary summary, Command command) {
    if (summary.headerParamCount() > 0 || summary.headerFormat() != null) {
      throw invalid("templates with a header are not supported by this endpoint");
    }
    if (command.bodyParams().size() != summary.bodyParamCount()) {
      throw invalid("template '" + summary.name() + "' takes " + summary.bodyParamCount()
          + " body parameter(s), got " + command.bodyParams().size());
    }
    checkOtpButton(summary, command);
    List<QuickReply> replies = command.quickReplies();
    if (replies.isEmpty()) {
      return;
    }
    List<String> labels = summary.quickReplyButtons();
    if (replies.size() != labels.size()) {
      throw invalid("template '" + summary.name() + "' has " + labels.size()
          + " quick-reply button(s), got " + replies.size());
    }
    for (int i = 0; i < replies.size(); i++) {
      if (!labels.get(i).equals(replies.get(i).title())) {
        throw invalid("quick reply " + (i + 1) + " title does not match the template button");
      }
    }
  }

  /**
   * A one-time-code template (Authentication) carries the code twice: as its only body parameter
   * and as the parameter of its copy-code button. Meta rejects a send where they differ, so the
   * request is refused here instead of costing a failed delivery. Any other template takes no
   * button parameter.
   */
  private static void checkOtpButton(TemplateSummary summary, Command command) {
    List<String> buttonParams = command.buttonParams();
    if (!summary.otpButton()) {
      if (!buttonParams.isEmpty()) {
        throw invalid("template '" + summary.name() + "' has no one-time-code button");
      }
      return;
    }
    if (buttonParams.size() != 1) {
      throw invalid("template '" + summary.name()
          + "' has a one-time-code button: send the code once in 'button_params'");
    }
    if (!buttonParams.get(0).equals(command.bodyParams().get(0))) {
      throw invalid("'button_params' must equal the code in 'body_params'");
    }
    if (!command.quickReplies().isEmpty()) {
      throw invalid("template '" + summary.name() + "' has no quick-reply buttons");
    }
  }

  private TemplateMessageException map(
      BotId botId, String template, E164Phone to, WhatsappSendException e) {
    Integer code = e.metaCode();
    log.log(Level.WARNING, "template send refused bot=" + botId.value() + " template=" + template
        + " to=" + PhoneMask.mask(to.value()) + " http=" + e.httpStatus() + " meta=" + code);
    if (code != null) {
      switch (code) {
        case 131026, 131021:
          return new TemplateMessageException(
              Code.INVALID_RECIPIENT, "the number cannot receive WhatsApp messages");
        case 132001:
          return new TemplateMessageException(Code.TEMPLATE_NOT_FOUND,
              "template '" + template + "' does not exist in that language");
        case 132000, 132005, 132007, 132012, 132015, 132016, 131008, 131009:
          return new TemplateMessageException(
              Code.INVALID_PARAMS, "WhatsApp rejected the template parameters");
        case 130429, 131056, 80007:
          return new TemplateMessageException(Code.RATE_LIMITED, "WhatsApp is rate limiting this number");
        default:
          break;
      }
    }
    return new TemplateMessageException(Code.UNAVAILABLE, "WhatsApp is temporarily unavailable", e);
  }

  private String fingerprint(Command c, E164Phone to) {
    Map<String, Object> canonical = new LinkedHashMap<>();
    canonical.put("to", to.value());
    canonical.put("template", c.template());
    canonical.put("language", c.language());
    canonical.put("body_params", c.bodyParams());
    List<Map<String, Object>> replies = new ArrayList<>();
    for (QuickReply quickReply : c.quickReplies()) {
      Map<String, Object> entry = new LinkedHashMap<>();
      entry.put("title", quickReply.title());
      entry.put("payload", quickReply.payload());
      replies.add(entry);
    }
    canonical.put("quick_replies", replies);
    if (!c.buttonParams().isEmpty()) {
      // Only when present, so keys already in flight for plain templates keep their fingerprint.
      canonical.put("button_params", c.buttonParams());
    }
    return hasher.sha256Hex(json.toJson(canonical));
  }

  private static TemplateMessageException invalid(String message) {
    return new TemplateMessageException(Code.INVALID_PARAMS, message);
  }

  private record CachedTemplates(Instant loadedAt, List<TemplateSummary> list) {}
}
