package com.expressai.application.service;

import com.expressai.application.port.in.CreateMessageTemplateUseCase;
import com.expressai.application.port.out.BotDocumentStorageGateway;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.TemplateButtonActionRepository;
import com.expressai.application.port.out.TemplateHeaderImageRepository;
import com.expressai.application.port.out.WhatsappTemplateGateway;
import com.expressai.application.port.out.WhatsappTemplateGateway.Authentication;
import com.expressai.application.port.out.WhatsappTemplateGateway.Component;
import com.expressai.application.port.out.WhatsappTemplateGateway.CreateTemplateCommand;
import com.expressai.application.port.out.WhatsappTemplateGateway.TemplateCategory;
import com.expressai.application.port.out.WhatsappTemplateGateway.TemplateSummary;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.TemplateHeaderImage;
import com.expressai.domain.exception.BotNotFoundException;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;

@Service
public final class CreateMessageTemplateService implements CreateMessageTemplateUseCase {

  /** Meta requires template names to be lowercase alphanumerics + underscores. */
  private static final Pattern NAME = Pattern.compile("^[a-z0-9_]{1,512}$");

  private final BotRepository bots;
  private final WhatsappTemplateGateway templates;
  private final TemplateButtonActionRepository buttonActions;
  private final TemplateHeaderImageRepository headerImages;
  private final BotDocumentStorageGateway storage;

  public CreateMessageTemplateService(
      BotRepository bots,
      WhatsappTemplateGateway templates,
      TemplateButtonActionRepository buttonActions,
      TemplateHeaderImageRepository headerImages,
      BotDocumentStorageGateway storage) {
    this.bots = Objects.requireNonNull(bots, "bots");
    this.templates = Objects.requireNonNull(templates, "templates");
    this.buttonActions = Objects.requireNonNull(buttonActions, "buttonActions");
    this.headerImages = Objects.requireNonNull(headerImages, "headerImages");
    this.storage = Objects.requireNonNull(storage, "storage");
  }

  @Override
  public TemplateSummary create(Command command) {
    Bot bot = bots.findById(command.botId())
        .orElseThrow(() -> new BotNotFoundException(command.botId()));
    bot.assertOwnedBy(command.requesterId());
    String wabaId = requireWaba(bot);

    String name = command.name() == null ? "" : command.name().trim();
    if (!NAME.matcher(name).matches()) {
      throw new IllegalArgumentException(
          "template name must be lowercase letters, digits and underscores");
    }
    if (command.category() == null) {
      throw new IllegalArgumentException("category is required");
    }
    String language = command.language() == null ? "" : command.language().trim();
    if (language.isBlank()) {
      throw new IllegalArgumentException("language is required (e.g. es_ES, en_US)");
    }
    if (command.category() == TemplateCategory.AUTHENTICATION) {
      return createAuthentication(bot, wabaId, name, language, command);
    }
    // An IMAGE header needs a fresh Meta upload handle derived from the staged bytes; the binding
    // row is only persisted after Meta accepts the template.
    String headerImageKey = normalizeKey(command.headerImageKey());
    String headerImageHandle = null;
    TemplateHeaderImage headerImage = null;
    if (headerImageKey != null) {
      TemplateHeaderImages.requireOwn(bot.id().value(), headerImageKey);
      String mimeType = TemplateHeaderImages.mimeFromKey(headerImageKey);
      headerImageHandle = templates.uploadHeaderImage(storage.download(headerImageKey), mimeType);
      headerImage = new TemplateHeaderImage(bot.id(), name, headerImageKey, mimeType);
    }

    List<Component> components = MessageTemplateComponents.build(
        command.bodyText(), command.headerText(), command.footerText(), command.bodyExamples(),
        headerImageHandle);
    List<String> buttons = MessageTemplateComponents.normalizeButtons(command.quickReplyButtons());

    TemplateSummary created = templates.createTemplate(
        new CreateTemplateCommand(wabaId, name, language, command.category(), components, buttons));
    // Persist the per-button action bindings (keyed by name) once the template is accepted.
    buttonActions.replaceForTemplate(
        bot.id(), name, MessageTemplateComponents.toBindings(bot.id(), name, command.buttonActions()));
    if (headerImage != null) {
      headerImages.put(headerImage);
    } else {
      // A same-named template may have existed before with an image header; drop the stale binding
      // so the send path doesn't attach an image this template doesn't have.
      headerImages.deleteByBotIdAndTemplateName(bot.id(), name);
    }
    return created;
  }

  static final int MAX_CODE_EXPIRATION_MINUTES = 90;
  static final int DEFAULT_CODE_EXPIRATION_MINUTES = 10;
  static final int MAX_OTP_BUTTON_LENGTH = 25;

  /** One-time-code template: Meta fixes the body, so the caller picks only the code validity, the
   *  copy-code button label and whether to add the security recommendation. */
  private TemplateSummary createAuthentication(
      Bot bot, String wabaId, String name, String language, Command command) {
    if (hasText(command.bodyText()) || hasText(command.headerText()) || hasText(command.footerText())
        || hasText(command.headerImageKey()) || !command.quickReplyButtons().isEmpty()) {
      throw new IllegalArgumentException(
          "an Authentication template has a fixed body, header, footer and buttons: "
              + "set only the code validity, the copy-code label and the security recommendation");
    }
    int minutes = command.codeExpirationMinutes() == null
        ? DEFAULT_CODE_EXPIRATION_MINUTES : command.codeExpirationMinutes();
    if (minutes < 1 || minutes > MAX_CODE_EXPIRATION_MINUTES) {
      throw new IllegalArgumentException(
          "code validity must be between 1 and " + MAX_CODE_EXPIRATION_MINUTES + " minutes");
    }
    String buttonText = hasText(command.otpButtonText())
        ? command.otpButtonText().trim()
        : (language.toLowerCase(java.util.Locale.ROOT).startsWith("es") ? "Copiar código" : "Copy code");
    if (buttonText.length() > MAX_OTP_BUTTON_LENGTH) {
      throw new IllegalArgumentException(
          "the copy-code label is at most " + MAX_OTP_BUTTON_LENGTH + " characters");
    }
    boolean securityRecommendation = command.addSecurityRecommendation() == null
        || command.addSecurityRecommendation();
    TemplateSummary created = templates.createTemplate(new CreateTemplateCommand(
        wabaId, name, language, TemplateCategory.AUTHENTICATION, List.of(), List.of(),
        new Authentication(minutes, securityRecommendation, buttonText)));
    // Nothing to bind: no quick replies and no header image.
    buttonActions.replaceForTemplate(bot.id(), name, List.of());
    headerImages.deleteByBotIdAndTemplateName(bot.id(), name);
    return created;
  }

  private static boolean hasText(String value) {
    return value != null && !value.isBlank();
  }

  static String normalizeKey(String key) {
    return key == null || key.isBlank() ? null : key.trim();
  }

  static String requireWaba(Bot bot) {
    return bot.whatsappBusinessAccountId().orElseThrow(() -> new IllegalStateException(
        "Bot has no WhatsApp Business Account ID configured; add it before managing templates."));
  }
}
