package com.expressai.web.whatsapp;

import com.expressai.application.port.in.AttachExistingWhatsappNumberUseCase;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.id.BotId;
import com.expressai.web.bot.BotDtos.BotResponse;
import com.expressai.web.security.AuthenticatedUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * {@code POST /api/whatsapp/attach-existing} — binds one of the caller's bots to a number already
 * on a WABA our platform token operates, by (WABA id, phone number id). Operator only
 * ({@code expressai.admin.emails}): the platform token can read every customer's WABA, so this is
 * not an owner-facing alternative to Embedded Signup. Not gated by {@code coexistence-enabled}:
 * it never touches the signup popup.
 */
@RestController
@RequestMapping("/api/whatsapp/attach-existing")
public class AttachExistingNumberController {

  private final AttachExistingWhatsappNumberUseCase attach;
  private final Set<String> adminEmails;

  public AttachExistingNumberController(AttachExistingWhatsappNumberUseCase attach,
      @Value("${expressai.admin.emails:}") String adminEmails) {
    this.attach = attach;
    this.adminEmails = Arrays.stream(adminEmails.split(","))
        .map(e -> e.trim().toLowerCase(Locale.ROOT))
        .filter(e -> !e.isEmpty())
        .collect(Collectors.toUnmodifiableSet());
  }

  @PostMapping
  public BotResponse attach(@AuthenticationPrincipal AuthenticatedUser user,
      @Valid @RequestBody AttachRequest request) {
    if (user == null || !adminEmails.contains(user.email().toLowerCase(Locale.ROOT))) {
      throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    }
    Bot bot = attach.attach(new AttachExistingWhatsappNumberUseCase.Command(
        user.userId(), BotId.of(request.botId()), request.wabaId(), request.phoneNumberId()));
    return BotResponse.from(bot);
  }

  public record AttachRequest(
      @NotBlank String botId, @NotBlank String wabaId, @NotBlank String phoneNumberId) {}
}
