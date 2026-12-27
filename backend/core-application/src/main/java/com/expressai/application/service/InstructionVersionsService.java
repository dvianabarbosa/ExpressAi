package com.expressai.application.service;

import com.expressai.application.port.in.InstructionVersionsUseCase;
import com.expressai.application.port.in.UpdateBotSettingsUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.InstructionVersionRepository;
import com.expressai.application.product.ProductFlavorPolicy;
import com.expressai.domain.entity.InstructionVersion.Source;
import com.expressai.domain.exception.AssistantConflictException;
import com.expressai.domain.exception.AssistantNotFoundException;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import org.springframework.stereotype.Service;

@Service
public class InstructionVersionsService implements InstructionVersionsUseCase {
  private final BotRepository bots;
  private final InstructionVersionRepository versions;
  private final ProductFlavorPolicy flavor;
  private final UpdateBotSettingsUseCase settings;

  public InstructionVersionsService(BotRepository bots, InstructionVersionRepository versions,
      ProductFlavorPolicy flavor, UpdateBotSettingsUseCase settings) {
    this.bots = bots;
    this.versions = versions;
    this.flavor = flavor;
    this.settings = settings;
  }

  @Override
  public History list(UserId user, BotId bot) {
    requireOwner(user, bot);
    return new History(flavor.botIdentityLocked(), versions.recent(bot, InstructionVersionRepository.KEEP));
  }

  @Override
  public String restore(UserId user, BotId bot, String versionId) {
    requireOwner(user, bot);
    if (flavor.botIdentityLocked()) {
      throw new AssistantConflictException("instructions_locked", "Instructions are fixed.");
    }
    var version = versions.find(bot, versionId)
        .orElseThrow(() -> new AssistantNotFoundException("Version not found."));
    return settings.update(new UpdateBotSettingsUseCase.Command(user, bot)
        .personality(version.body()).source(Source.RESTORE)).personality();
  }

  private void requireOwner(UserId user, BotId bot) {
    bots.findById(bot).filter(b -> b.ownerId().equals(user))
        .orElseThrow(() -> new BotNotFoundException(bot));
  }
}
