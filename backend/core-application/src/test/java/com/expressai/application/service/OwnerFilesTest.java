package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.IngestIncomingWhatsappMessageUseCase.MediaKind;
import com.expressai.application.port.in.IngestIncomingWhatsappMessageUseCase.MediaPayload;
import com.expressai.application.port.out.ManagerLinks;
import com.expressai.application.port.out.WhatsappGateway;
import com.expressai.application.service.support.OwnerLines;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class OwnerFilesTest {
  private static final Instant START = Instant.parse("2026-12-01T10:00:00Z");
  private final AtomicReference<Instant> now = new AtomicReference<>(START);
  private final WhatsappGateway gateway = mock(WhatsappGateway.class);
  private final OwnerLines lines = mock(OwnerLines.class);
  private final OwnerFiles files = new OwnerFiles(lines, now::get, gateway);
  private final Bot bot = Bot.create(BotId.of("one"), UserId.of("account"), "Shop", "p", START);
  private final MediaPayload file = new MediaPayload(MediaKind.DOCUMENT, "media", "text/plain", "", "a.txt");

  private Conversation thread(Bot b, String id, Instant verified) {
    var c = Conversation.startManager(ConversationId.of(id), b.id(), WhatsappJid.ofManager("34111"), START);
    when(lines.bound(b, c)).thenReturn(true);
    when(lines.sender(org.mockito.ArgumentMatchers.any())).thenReturn("manager");
    when(lines.manager(b, c)).thenReturn(Optional.of(new ManagerLinks.Link(
        b.ownerId(), "34111", verified, START, b.id())));
    return c;
  }

  @Test
  void oneHourOneThreadOneGeneration() {
    var owner = thread(bot, "owner", START);
    when(gateway.fetchOwnerMedia("manager", "media", "text/plain", 10 * 1024 * 1024))
        .thenReturn(new WhatsappGateway.MediaDownload(new byte[]{65}, "text/plain"));
    assertThat(files.receive(bot, owner, "manager", START, START, file)).isTrue();
    var alternate = thread(bot, "alternate", START);
    assertThatThrownBy(() -> files.last(bot, alternate)).isInstanceOf(IllegalArgumentException.class);
    for (var user : new UserId[]{bot.ownerId(), UserId.of("other")}) {
      var other = Bot.create(BotId.of("other"), user, "Other", "p", START);
      var otherThread = thread(other, "owner", START);
      assertThatThrownBy(() -> files.last(other, otherThread)).isInstanceOf(IllegalArgumentException.class);
    }
    now.set(START.plusSeconds(3599));
    assertThat(files.last(bot, owner).bytes()).containsExactly(65);
    when(lines.manager(bot, owner)).thenReturn(Optional.of(new ManagerLinks.Link(
        bot.ownerId(), "34111", now.get(), now.get(), bot.id())));
    assertThatThrownBy(() -> files.last(bot, owner)).isInstanceOf(IllegalArgumentException.class);
    when(lines.manager(bot, owner)).thenReturn(Optional.of(new ManagerLinks.Link(
        bot.ownerId(), "34111", START, START, bot.id())));
    now.set(START.plusSeconds(3600));
    assertThatThrownBy(() -> files.last(bot, owner)).isInstanceOf(IllegalArgumentException.class);
    files.purge();
  }

  @Test
  void accountWithItsOwnManagerNumberSendsFilesThere() {
    var owner = thread(bot, "owner", START);
    var link = new ManagerLinks.Link(bot.ownerId(), "34111", START, START, bot.id(), "assigned");
    when(lines.manager(bot, owner)).thenReturn(Optional.of(link));
    when(lines.sender(link)).thenReturn("assigned");
    when(gateway.fetchOwnerMedia("assigned", "media", "text/plain", 10 * 1024 * 1024))
        .thenReturn(new WhatsappGateway.MediaDownload(new byte[]{65}, "text/plain"));
    assertThat(files.receive(bot, owner, "manager", START, START, file)).isFalse();
    assertThat(files.receive(bot, owner, "assigned", START, START, file)).isTrue();
    assertThat(files.last(bot, owner).bytes()).containsExactly(65);
  }

  @Test
  void oneAccountCannotUseUpTheSpace() {
    byte[] big = new byte[9 * 1024 * 1024];
    java.util.Arrays.fill(big, (byte) 'a');
    when(gateway.fetchOwnerMedia("manager", "media", "text/plain", 10 * 1024 * 1024))
        .thenReturn(new WhatsappGateway.MediaDownload(big, "text/plain"));
    assertThat(files.receive(bot, thread(bot, "first", START), "manager", START, START, file)).isTrue();
    assertThat(files.receive(bot, thread(bot, "second", START), "manager", START, START, file)).isFalse();
    var other = Bot.create(BotId.of("other"), UserId.of("other"), "Other", "p", START);
    assertThat(files.receive(other, thread(other, "third", START), "manager", START, START, file)).isTrue();
  }

  @Test
  void rejectsUnlinkedWrongNumberStaleAndUnsupportedBeforeDownload() {
    var owner = thread(bot, "owner", START);
    var customer = Conversation.start(ConversationId.of("customer"), bot.id(),
        WhatsappJid.of("34111@s.whatsapp.net"), START);
    assertThat(files.receive(bot, customer, "manager", START, START, file)).isFalse();
    assertThat(files.receive(bot, owner, "wrong", START, START, file)).isFalse();
    assertThat(files.receive(bot, owner, "manager", START, START.minusSeconds(2), file)).isFalse();
    assertThat(files.receive(bot, owner, "manager", START, START,
        new MediaPayload(MediaKind.IMAGE, "media", "image/svg+xml", "", ""))).isFalse();
    verifyNoInteractions(gateway);
  }

  @Test
  void perAssistantUsesOwnNumberAndChecksActualBytes() {
    bot.attachWhatsappPhoneNumber("own", "+34999", START);
    bot.linkAdminPhone("34111", START);
    var owner = Conversation.start(ConversationId.of("employee"), bot.id(),
        WhatsappJid.of("34111@s.whatsapp.net"), START);
    owner.markOwnerAdmin();
    when(lines.bound(bot, owner)).thenReturn(true);
    var image = new MediaPayload(MediaKind.IMAGE, "pic", "image/jpeg", "", "");
    when(gateway.fetchOwnerMedia("own", "pic", "image/jpeg", 5 * 1024 * 1024))
        .thenReturn(new WhatsappGateway.MediaDownload(new byte[]{-1,-40,-1}, "image/jpeg"),
            new WhatsappGateway.MediaDownload(new byte[]{1,2,3}, "image/jpeg"),
            new WhatsappGateway.MediaDownload(new byte[]{-1,-40,-1}, "image/png"),
            new WhatsappGateway.MediaDownload(new byte[5 * 1024 * 1024 + 1], "image/jpeg"));
    assertThat(files.receive(bot, owner, "own", START, START, image)).isTrue();
    for (int i = 0; i < 3; i++) {
      assertThat(files.receive(bot, owner, "own", START, START, image)).isFalse();
      assertThatThrownBy(() -> files.last(bot, owner)).isInstanceOf(IllegalArgumentException.class);
    }
  }
}
