package com.expressai.web.template;

import com.expressai.application.port.in.ButtonActionInput;
import com.expressai.application.port.in.CreateMessageTemplateUseCase;
import com.expressai.application.port.in.DeleteMessageTemplateUseCase;
import com.expressai.application.port.in.EditMessageTemplateUseCase;
import com.expressai.application.port.in.GetTemplateHeaderImageUseCase;
import com.expressai.application.port.in.ListMessageTemplatesUseCase;
import com.expressai.application.port.in.UploadTemplateHeaderImageUseCase;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.web.security.CurrentUser;
import com.expressai.web.template.TemplateDtos.CreateTemplateRequest;
import com.expressai.web.template.TemplateDtos.HeaderImageUploadResponse;
import com.expressai.web.template.TemplateDtos.TemplateResponse;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Manage WhatsApp message templates for a bot's WABA. Requires the bot to have a WABA id set. */
@RestController
@RequestMapping("/api/bots/{id}/templates")
public class TemplateController {

  private final CreateMessageTemplateUseCase createTemplate;
  private final ListMessageTemplatesUseCase listTemplates;
  private final DeleteMessageTemplateUseCase deleteTemplate;
  private final EditMessageTemplateUseCase editTemplate;
  private final UploadTemplateHeaderImageUseCase uploadHeaderImage;
  private final GetTemplateHeaderImageUseCase getHeaderImage;

  public TemplateController(
      CreateMessageTemplateUseCase createTemplate,
      ListMessageTemplatesUseCase listTemplates,
      DeleteMessageTemplateUseCase deleteTemplate,
      EditMessageTemplateUseCase editTemplate,
      UploadTemplateHeaderImageUseCase uploadHeaderImage,
      GetTemplateHeaderImageUseCase getHeaderImage) {
    this.createTemplate = createTemplate;
    this.listTemplates = listTemplates;
    this.deleteTemplate = deleteTemplate;
    this.editTemplate = editTemplate;
    this.uploadHeaderImage = uploadHeaderImage;
    this.getHeaderImage = getHeaderImage;
  }

  @GetMapping
  public List<TemplateResponse> list(
      @CurrentUser UserId userId, @PathVariable("id") String id) {
    return listTemplates.list(userId, BotId.of(id)).stream().map(TemplateResponse::from).toList();
  }

  @PostMapping
  public TemplateResponse create(
      @CurrentUser UserId userId,
      @PathVariable("id") String id,
      @Valid @RequestBody CreateTemplateRequest request) {
    return TemplateResponse.from(createTemplate.create(
        new CreateMessageTemplateUseCase.Command(
            userId,
            BotId.of(id),
            request.name(),
            request.language(),
            request.category(),
            request.bodyText(),
            request.headerText(),
            request.footerText(),
            request.bodyExamples(),
            request.quickReplyButtons(),
            toInputs(request.buttonActions()),
            request.headerImageKey(),
            request.codeExpirationMinutes(),
            request.otpButtonText(),
            request.addSecurityRecommendation())));
  }

  /** Stages the image for an IMAGE-header template. The returned key goes into the subsequent
   *  create/edit request as {@code headerImageKey}. */
  @PostMapping("/header-image")
  public HeaderImageUploadResponse uploadHeaderImage(
      @CurrentUser UserId userId,
      @PathVariable("id") String id,
      @RequestParam("file") MultipartFile file) {
    byte[] bytes;
    try {
      bytes = file.getBytes();
    } catch (java.io.IOException e) {
      throw new IllegalArgumentException("could not read the uploaded file");
    }
    UploadTemplateHeaderImageUseCase.Result result = uploadHeaderImage.upload(
        new UploadTemplateHeaderImageUseCase.Command(
            userId, BotId.of(id), bytes, file.getContentType()));
    return new HeaderImageUploadResponse(result.key());
  }

  /** Streams the stored header image of an image-header template (the bucket is private, so the
   *  dashboard previews through the backend). */
  @GetMapping("/header-image")
  public ResponseEntity<byte[]> getHeaderImage(
      @CurrentUser UserId userId,
      @PathVariable("id") String id,
      @RequestParam("name") String templateName) {
    return getHeaderImage.get(userId, BotId.of(id), templateName)
        .map(image -> {
          HttpHeaders headers = new HttpHeaders();
          headers.set("Content-Type", image.mimeType());
          headers.setCacheControl("private, max-age=300");
          return new ResponseEntity<>(image.bytes(), headers, org.springframework.http.HttpStatus.OK);
        })
        .orElseGet(() -> ResponseEntity.notFound().build());
  }

  @PutMapping("/{templateId}")
  public ResponseEntity<Void> edit(
      @CurrentUser UserId userId,
      @PathVariable("id") String id,
      @PathVariable("templateId") String templateId,
      @Valid @RequestBody TemplateDtos.EditTemplateRequest request) {
    editTemplate.edit(new EditMessageTemplateUseCase.Command(
        userId,
        BotId.of(id),
        templateId,
        request.templateName(),
        request.category(),
        request.bodyText(),
        request.headerText(),
        request.footerText(),
        request.bodyExamples(),
        request.quickReplyButtons(),
        toInputs(request.buttonActions()),
        request.headerImageKey(),
        Boolean.TRUE.equals(request.keepHeaderImage())));
    return ResponseEntity.noContent().build();
  }

  private static List<ButtonActionInput> toInputs(List<TemplateDtos.ButtonActionDto> actions) {
    if (actions == null) {
      return List.of();
    }
    return actions.stream()
        .map(a -> new ButtonActionInput(a.type(), a.param()))
        .toList();
  }

  @DeleteMapping
  public ResponseEntity<Void> delete(
      @CurrentUser UserId userId,
      @PathVariable("id") String id,
      @RequestParam("name") String name) {
    deleteTemplate.delete(userId, BotId.of(id), name);
    return ResponseEntity.noContent().build();
  }
}
