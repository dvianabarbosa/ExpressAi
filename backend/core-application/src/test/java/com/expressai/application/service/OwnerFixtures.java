package com.expressai.application.service;

import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.mockito.Mockito;
import static org.mockito.Mockito.mock;

import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.ManagerLinks;
import com.expressai.application.port.out.WhatsappGateway;
import com.expressai.application.service.support.ManagerNumber;
import com.expressai.application.service.support.OwnerLines;
import com.expressai.application.service.support.OwnerThreadDelivery;

public final class OwnerFixtures {
  public static final ManagerNumber OFF = new ManagerNumber("", "", "");

  public static OwnerLines lines(ConversationRepository conversations) {
    return new OwnerLines(lockingLinks(), OFF, mock(BotRepository.class),
        conversations, mock(Clock.class), mock(IdGenerator.class));
  }

  public static OwnerThreadDelivery delivery(ConversationRepository conversations,
      WhatsappGateway whatsapp, IdGenerator ids) {
    return new OwnerThreadDelivery(conversations, whatsapp, null, ids, lines(conversations), OFF);
  }

  static final WhatsappJid OWNER = WhatsappJid.of("34600111222@s.whatsapp.net");

  /** A manager-only assistant with a sibling active and a second account on the same instance. */
  static OwnerThreadDelivery manager(Bot bot, ConversationRepository conversations,
      BotRepository bots, WhatsappGateway whatsapp, IdGenerator ids, Clock clock, Instant inbound) {
    var links = lockingLinks();
    var number = new ManagerNumber("manager", "34999", "manager-waba");
    var sibling = Bot.create(BotId.of("sibling"), bot.ownerId(), "Sibling", "p", inbound);
    var foreign = Bot.create(BotId.of("foreign"), UserId.of("other"), "Foreign", "p", inbound);
    Mockito.lenient().when(links.byUser(bot.ownerId())).thenReturn(Optional.of(
        new ManagerLinks.Link(bot.ownerId(), "34600111222", inbound, inbound, sibling.id())));
    Mockito.lenient().when(links.byUser(foreign.ownerId())).thenReturn(Optional.of(
        new ManagerLinks.Link(foreign.ownerId(), "34777", inbound, inbound, null)));
    Mockito.lenient().when(bots.findByOwner(bot.ownerId())).thenReturn(List.of(bot, sibling));
    Mockito.lenient().when(bots.findById(bot.id())).thenReturn(Optional.of(bot));
    var lines = new OwnerLines(links, number, bots, conversations, clock, ids);
    return new OwnerThreadDelivery(conversations, whatsapp, null, ids, lines, number);
  }

  static Conversation managerThread(Bot bot, ConversationId id, Instant now) {
    return Conversation.startManager(id, bot.id(), WhatsappJid.ofManager("34600111222"), now);
  }

  private static ManagerLinks lockingLinks() {
    var links = mock(ManagerLinks.class);
    Mockito.lenient().when(links.withBotLock(Mockito.any(), Mockito.any())).thenAnswer(i ->
        i.<java.util.function.Supplier<?>>getArgument(1).get());
    Mockito.lenient().when(links.admitEmployee(Mockito.any(), Mockito.any(), Mockito.any(),
        Mockito.any())).thenReturn(true);
    return links;
  }
}
