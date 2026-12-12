package com.expressai.application.service;

import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.DeleteBotUseCase.Command;
import com.expressai.application.port.out.BotRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.exception.BotOwnershipException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class DeleteBotServiceTest {

  private static final Instant NOW = Instant.parse("2026-04-29T10:00:00Z");

  @Mock BotRepository bots;

  @InjectMocks DeleteBotService service;

  @Test
  void deletesBotForOwner() {
    Bot bot = Bot.create(BotId.of("b_1"), UserId.of("u_1"), "Bot", "p", NOW);
    bot.attachWhatsappPhoneNumber("PHONE_NUMBER_ID_123", "+15551234567", NOW);
    when(bots.findById(BotId.of("b_1"))).thenReturn(Optional.of(bot));

    service.delete(new Command(UserId.of("u_1"), BotId.of("b_1")));

    verify(bots).delete(BotId.of("b_1"));
  }

  @Test
  void throwsNotFoundWhenBotMissing() {
    when(bots.findById(BotId.of("missing"))).thenReturn(Optional.empty());

    org.assertj.core.api.Assertions.assertThatThrownBy(() ->
        service.delete(new Command(UserId.of("u_1"), BotId.of("missing"))))
        .isInstanceOf(BotNotFoundException.class);
  }

  @Test
  void throwsOwnershipExceptionWhenRequesterIsNotOwner() {
    Bot bot = Bot.create(BotId.of("b_1"), UserId.of("u_1"), "Bot", "p", NOW);
    when(bots.findById(BotId.of("b_1"))).thenReturn(Optional.of(bot));

    org.assertj.core.api.Assertions.assertThatThrownBy(() ->
        service.delete(new Command(UserId.of("u_attacker"), BotId.of("b_1"))))
        .isInstanceOf(BotOwnershipException.class);
    verify(bots, never()).delete(BotId.of("b_1"));
  }
}
