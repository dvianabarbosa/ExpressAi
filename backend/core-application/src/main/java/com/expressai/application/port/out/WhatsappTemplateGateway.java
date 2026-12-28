package com.expressai.application.port.out;

import java.util.List;

/**
 * Outbound port for WhatsApp message-template <em>management</em> (create / list). Backed by the
 * Graph API on the WhatsApp Business Account: {@code POST|GET /<waba-id>/message_templates}.
 *
 * <p>Kept separate from {@link WhatsappGateway} on purpose: management is keyed on the
 * <strong>WABA id</strong> (not the phone number) and uses the {@code whatsapp_business_management}
 * permission, whereas messaging uses {@code whatsapp_business_messaging}. Template <em>sending</em>
 * is a messaging concern and lives on {@link WhatsappGateway}, not here.
 */
public interface WhatsappTemplateGateway {

  /** Creates a template on the WABA. New templates start in {@code PENDING} and are reviewed by
   *  Meta asynchronously. Returns the created template's summary (id + status). */
  TemplateSummary createTemplate(CreateTemplateCommand command);

  /** Lists the WABA's templates with their current review status. */
  List<TemplateSummary> listTemplates(String wabaId);

  /** Edits an existing template in place by its id ({@code POST /<template-id>}). Only templates in
   *  APPROVED/REJECTED/PAUSED state can be edited; name and language are immutable (not sent). The
   *  edit re-enters Meta review while the previously-approved version stays sendable. */
  void editTemplate(EditTemplateCommand command);

  /** Deletes a template (all language versions) by name from the WABA. */
  void deleteTemplate(String wabaId, String name);

  /** Uploads header-image bytes through Meta's Resumable Upload API and returns the asset handle
   *  ({@code h:...}) that a template's IMAGE header example requires at create/edit time. The
   *  handle is single-purpose and short-lived — obtain a fresh one for every create/edit; it is
   *  not the send-time image (sends re-supply the image as a per-message parameter). */
  String uploadHeaderImage(byte[] bytes, String mimeType);

  enum TemplateCategory {
    MARKETING,
    UTILITY,
    AUTHENTICATION
  }

  /**
   * A single template component:
   * <ul>
   *   <li>{@code BODY} (required) — the main text, may contain {@code {{1}}} placeholders.</li>
   *   <li>{@code HEADER} with {@code format=TEXT} — optional short title; or {@code format=IMAGE}
   *       — an image banner, where {@code example} carries the upload handle from
   *       {@link #uploadHeaderImage} instead of sample variable values.</li>
   *   <li>{@code FOOTER} — optional small print.</li>
   * </ul>
   */
  /** {@code example} holds sample values for this component's {@code {{1}}, {{2}}, …} variables, in
   *  order — required by Meta at creation for any component that contains variables — or, for an
   *  IMAGE header, the single resumable-upload handle. Null/empty otherwise. */
  record Component(String type, String format, String text, List<String> example) {
    public static Component body(String text) {
      return new Component("BODY", null, text, null);
    }

    public static Component body(String text, List<String> example) {
      return new Component("BODY", null, text, example);
    }

    public static Component textHeader(String text) {
      return new Component("HEADER", "TEXT", text, null);
    }

    public static Component imageHeader(String uploadHandle) {
      return new Component("HEADER", "IMAGE", null, List.of(uploadHandle));
    }

    public static Component footer(String text) {
      return new Component("FOOTER", null, text, null);
    }
  }

  /** {@code quickReplyButtons} are the labels of the template's quick-reply buttons, in order
   *  (max 3 per Meta). Emitted as a single trailing {@code BUTTONS} component. Empty = no buttons.
   *  The tap payloads are set per-send (see {@link WhatsappGateway.TemplateMessage}), not here. */
  /** The settings of an Authentication (one-time-code) template. Meta fixes its body ("{{1}} es tu
   *  código de verificación…"), so only these are chosen: whether to append the security
   *  recommendation, how many minutes the code is valid (1-90, shown in the footer), and the
   *  label of the copy-code button. */
  record Authentication(int codeExpirationMinutes, boolean securityRecommendation, String buttonText) {}

  /** {@code authentication}, when set, replaces {@code components}/{@code quickReplyButtons}: the
   *  adapter then sends Meta's fixed Authentication shape. */
  record CreateTemplateCommand(
      String wabaId,
      String name,
      String language,
      TemplateCategory category,
      List<Component> components,
      List<String> quickReplyButtons,
      Authentication authentication) {

    public CreateTemplateCommand {
      quickReplyButtons = quickReplyButtons == null ? List.of() : List.copyOf(quickReplyButtons);
    }

    public CreateTemplateCommand(
        String wabaId,
        String name,
        String language,
        TemplateCategory category,
        List<Component> components,
        List<String> quickReplyButtons) {
      this(wabaId, name, language, category, components, quickReplyButtons, null);
    }

    public CreateTemplateCommand(
        String wabaId,
        String name,
        String language,
        TemplateCategory category,
        List<Component> components) {
      this(wabaId, name, language, category, components, List.of());
    }
  }

  /** Edit of an existing template, keyed by Meta's template id. {@code components} is the full new
   *  set (not a diff); {@code category} may be changed. Name/language are immutable and omitted. */
  record EditTemplateCommand(
      String templateId,
      TemplateCategory category,
      List<Component> components,
      List<String> quickReplyButtons) {

    public EditTemplateCommand {
      quickReplyButtons = quickReplyButtons == null ? List.of() : List.copyOf(quickReplyButtons);
    }
  }

  /** @param headerParamCount number of variables in a TEXT header (0 if no header or a media header);
   *  @param bodyParamCount number of variables in the body; @param bodyText the body text (for a
   *  composer preview), null when unknown; @param quickReplyButtons the template's quick-reply button
   *  labels in order (empty when none); @param unsubscribeButtonIndex the index within
   *  {@code quickReplyButtons} of the unsubscribe button, or -1 if the template has none. Drives the
   *  announcement composer's variable inputs and the auto-attached opt-out payload.
   *  @param headerFormat the header component's format ({@code TEXT} or {@code IMAGE}), null when
   *  the template has no header. */
  record TemplateSummary(
      String id, String name, String status, String category, String language,
      int headerParamCount, int bodyParamCount, String bodyText,
      List<String> quickReplyButtons, int unsubscribeButtonIndex,
      String headerText, String footerText, List<String> bodyExamples, String headerFormat,
      boolean otpButton, boolean incompletePreview) {

    public TemplateSummary(
        String id, String name, String status, String category, String language,
        int headerParamCount, int bodyParamCount, String bodyText,
        List<String> quickReplyButtons, int unsubscribeButtonIndex,
        String headerText, String footerText, List<String> bodyExamples, String headerFormat,
        boolean otpButton) {
      this(id, name, status, category, language, headerParamCount, bodyParamCount, bodyText,
          quickReplyButtons, unsubscribeButtonIndex, headerText, footerText, bodyExamples,
          headerFormat, otpButton, false);
    }

    /** Summary of a template without a one-time-code button. */
    public TemplateSummary(
        String id, String name, String status, String category, String language,
        int headerParamCount, int bodyParamCount, String bodyText,
        List<String> quickReplyButtons, int unsubscribeButtonIndex,
        String headerText, String footerText, List<String> bodyExamples, String headerFormat) {
      this(id, name, status, category, language, headerParamCount, bodyParamCount, bodyText,
          quickReplyButtons, unsubscribeButtonIndex, headerText, footerText, bodyExamples,
          headerFormat, false);
    }

    public TemplateSummary {
      quickReplyButtons = quickReplyButtons == null ? List.of() : List.copyOf(quickReplyButtons);
      bodyExamples = bodyExamples == null ? List.of() : List.copyOf(bodyExamples);
    }

    /** Summary without component detail — counts default to 0 (e.g. right after creation). */
    public TemplateSummary(String id, String name, String status, String category, String language) {
      this(id, name, status, category, language, 0, 0, null, List.of(), -1, null, null, List.of(),
          null, false);
    }
  }
}
