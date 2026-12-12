package com.expressai.application.service;

import com.expressai.application.policy.GuardrailResult;
import com.expressai.application.policy.SendEmailGuardrail;
import com.expressai.application.port.in.SendOwnerEmailUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.SmtpMailGateway.ReplyRefs;
import com.expressai.application.service.support.BotEmailSender;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Integration;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.valuetype.Email;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Service;

@Service
public class OwnerSendEmailService implements SendOwnerEmailUseCase {

  private final BotRepository bots;
  private final SendEmailGuardrail guardrail;
  private final BotEmailSender emailSender;

  public OwnerSendEmailService(
      BotRepository bots, SendEmailGuardrail guardrail, BotEmailSender emailSender) {
    this.bots = Objects.requireNonNull(bots);
    this.guardrail = Objects.requireNonNull(guardrail);
    this.emailSender = Objects.requireNonNull(emailSender);
  }

  @Override
  public Result send(Command command) {
    Bot bot = bots.findById(command.botId())
        .orElseThrow(() -> new BotNotFoundException(command.botId()));
    bot.assertOwnedBy(command.requesterId());

    GuardrailResult check = guardrail.validate(bot,
        new SendEmailGuardrail.SendEmailArgs(command.to(), command.subject(), command.body()),
        true);
    if (!check.allowed()) {
      return new Result(false, check.reason());
    }

    Optional<Integration> transport = emailSender.transportFor(bot.id());
    if (transport.isEmpty()) {
      return new Result(false, "No email integration is connected for this bot");
    }

    ReplyRefs refs = command.inReplyTo() == null && command.references() == null
        ? null
        : new ReplyRefs(command.inReplyTo(), command.references());
    Optional<String> messageId = emailSender.send(
        transport.get(), Email.of(command.to()), command.subject(), command.body(), refs);
    return new Result(true, "sent to " + command.to(), messageId.orElse(null));
  }
}
