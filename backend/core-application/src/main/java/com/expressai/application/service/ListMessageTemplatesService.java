package com.expressai.application.service;

import com.expressai.application.port.in.ListMessageTemplatesUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.TemplateButtonActionRepository;
import com.expressai.application.port.out.TemplateHeaderImageRepository;
import com.expressai.application.port.out.WhatsappTemplateGateway;
import com.expressai.application.port.out.WhatsappTemplateGateway.TemplateSummary;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Service;

@Service
public final class ListMessageTemplatesService implements ListMessageTemplatesUseCase {

  private final BotRepository bots;
  private final WhatsappTemplateGateway templates;
  private final TemplateButtonActionRepository buttonActions;
  private final TemplateHeaderImageRepository headerImages;

  public ListMessageTemplatesService(
      BotRepository bots,
      WhatsappTemplateGateway templates,
      TemplateButtonActionRepository buttonActions,
      TemplateHeaderImageRepository headerImages) {
    this.bots = Objects.requireNonNull(bots, "bots");
    this.templates = Objects.requireNonNull(templates, "templates");
    this.buttonActions = Objects.requireNonNull(buttonActions, "buttonActions");
    this.headerImages = Objects.requireNonNull(headerImages, "headerImages");
  }

  @Override
  public List<MessageTemplateView> list(UserId requesterId, BotId botId) {
    Bot bot = bots.findById(botId).orElseThrow(() -> new BotNotFoundException(botId));
    bot.assertOwnedBy(requesterId);
    String wabaId = CreateMessageTemplateService.requireWaba(bot);
    List<TemplateSummary> summaries = templates.listTemplates(wabaId);
    return summaries.stream()
        .map(s -> new MessageTemplateView(
            s,
            buttonActions.findByBotIdAndTemplateName(botId, s.name()),
            headerImages.findByBotIdAndTemplateName(botId, s.name()).isPresent()))
        .toList();
  }
}
