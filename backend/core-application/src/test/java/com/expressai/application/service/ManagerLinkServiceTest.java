package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.argThat;
import static org.mockito.Mockito.contains;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.expressai.application.port.out.AccountSecurityNotifier;
import com.expressai.application.port.out.AssistantProposalRepository;
import com.expressai.application.port.out.BotAdminLinkCodeRepository;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.ManagerLinks;
import com.expressai.application.port.out.OneShotReminderRepository;
import com.expressai.application.port.out.OwnerActionLogRepository;
import com.expressai.application.port.out.OwnerTaskRepository;
import com.expressai.application.port.out.UserRepository;
import com.expressai.application.port.out.WhatsappGateway;
import com.expressai.application.port.out.ManagerLinks.Link;
import com.expressai.application.port.out.ManagerLinks.Pending;
import com.expressai.application.service.support.LinkTokens;
import com.expressai.application.service.support.ManagerNumber;
import com.expressai.application.service.support.OwnerLines;
import com.expressai.application.service.support.OwnerPhoneTeardown;
import com.expressai.application.service.support.OwnerProposalButtons;
import com.expressai.application.service.support.OwnerThreadDelivery;
import com.expressai.application.service.support.ProposalDecisions;
import com.expressai.domain.entity.AssistantProposal;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.User;
import com.expressai.domain.exception.AssistantConflictException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.MessageId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.Email;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class ManagerLinkServiceTest {
  private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");
  private static final UserId A = UserId.of("a");
  private static final UserId B = UserId.of("b");
  private static final String PHONE = "34555";
  private final ManagerLinks links = mock(ManagerLinks.class);
  private final BotRepository bots = mock(BotRepository.class);
  private final UserRepository users = mock(UserRepository.class);
  private final ConversationRepository threads = mock(ConversationRepository.class);
  private final OwnerTaskRepository tasks = mock(OwnerTaskRepository.class);
  private final OneShotReminderRepository reminders = mock(OneShotReminderRepository.class);
  private final AssistantProposalRepository proposals = mock(AssistantProposalRepository.class);
  private final WhatsappGateway wa = mock(WhatsappGateway.class);
  private final AccountSecurityNotifier mail = mock(AccountSecurityNotifier.class);
  private final ManagerNumber number = new ManagerNumber("meta", "34999", "");
  private final OwnerLines lines = new OwnerLines(links, number, bots, threads, () -> NOW, () -> "c");
  private final OwnerThreadDelivery delivery =
      new OwnerThreadDelivery(threads, wa, null, () -> "m", lines, number);
  private final ManagerLinkService service = service(number);

  private ManagerLinkService service(ManagerNumber config) {
    var decisions = new ProposalDecisions(proposals, mock(OwnerActionLogRepository.class), () -> "l");
    return new ManagerLinkService(config, links, bots, users, mail,
        new OwnerPhoneTeardown(threads, reminders, decisions, tasks),
        mock(BotAdminLinkCodeRepository.class), delivery, () -> NOW, "https://app.test/");
  }

  @Test void prerequisitesAndHashOnlyMint() {
    var off = service(OwnerFixtures.OFF);
    assertThat(off.status(A).available()).isFalse();
    assertThat(off.status(A).number()).isNull();
    assertThatThrownBy(() -> off.mint(A)).isInstanceOfSatisfying(AssistantConflictException.class,
        ex -> assertThat(ex.code()).isEqualTo("manager_unavailable"));
    assertThatThrownBy(() -> service.mint(A)).isInstanceOfSatisfying(AssistantConflictException.class,
        ex -> assertThat(ex.code()).isEqualTo("confirmation_email_unavailable"));
    when(mail.available()).thenReturn(true);
    var code = service.mint(A);
    for (int i = 0; i < 200; i++) {
      var minted = service.mint(A).code();
      assertThat(minted).matches("[A-HJ-NP-Z2-9]{5}-[A-HJ-NP-Z2-9]{5}");
      assertThat(ManagerLinkService.holdsCode("Vincular: " + minted.toLowerCase() + ".")).isTrue();
    }
    assertThat(ManagerLinkService.holdsCode("anglo-saxon necesitaba 1234567890")).isFalse();
    verify(links).mint(A, LinkTokens.sha256Hex(code.code().replace("-", "")), NOW.plusSeconds(600));
    assertThat(service.status(B).linked()).isFalse();
  }

  @Test void aNumberSharedWithAnAssistantServesOnlyThatAssistantsAccount() {
    var config = new ManagerNumber("meta", "34999", "", "sales");
    var ownLines = new OwnerLines(links, config, bots, threads, () -> NOW, () -> "c");
    var decisions = new ProposalDecisions(proposals, mock(OwnerActionLogRepository.class), () -> "l");
    var shared = new ManagerLinkService(config, links, bots, users, mail,
        new OwnerPhoneTeardown(threads, reminders, decisions, tasks),
        mock(BotAdminLinkCodeRepository.class),
        new OwnerThreadDelivery(threads, wa, null, () -> "m", ownLines, config), () -> NOW, "https://app.test/");
    when(mail.available()).thenReturn(true);
    when(bots.findById(BotId.of("sales")))
        .thenReturn(Optional.of(Bot.create(BotId.of("sales"), A, "Sales", "p", NOW)));
    var foreign = new Link(B, PHONE, NOW, NOW, null);
    when(links.byUser(B)).thenReturn(Optional.of(foreign));
    when(links.pending(any(), any())).thenReturn(Optional.of(new Pending(B, PHONE)));

    assertThat(shared.status(A).number()).isEqualTo("34999");
    assertThat(shared.mint(A).code()).isNotBlank();
    assertThat(shared.status(B).available()).isFalse();
    assertThat(shared.status(B).number()).isNull();
    assertThat(shared.status(B).linked()).isFalse();
    assertThatThrownBy(() -> shared.mint(B)).isInstanceOf(AssistantConflictException.class);
    assertThat(shared.preview("token")).isEmpty();
    assertThat(shared.confirm("token")).isEmpty();
    verify(links, never()).confirm(any(), any(), any());
    assertThat(ownLines.current(foreign)).isFalse();
    assertThat(ownLines.account(Bot.create(BotId.of("theirs"), B, "Theirs", "p", NOW))).isEmpty();

    when(bots.findById(BotId.of("sales"))).thenReturn(Optional.empty());
    assertThat(shared.status(A).available()).isFalse();
  }

  @Test void emptyAccountCanMintEvenWithoutConfirmationMail() {
    when(links.firstEligible(A)).thenReturn(true);
    assertThat(service.mint(A).code()).isNotBlank();
  }

  @Test void sentenceStagesOnlyForLoginAndCannotBindWithoutConfirmation() {
    when(bots.findByOwner(A)).thenReturn(List.of(Bot.create(BotId.of("shop"), A, "Shop", "p", NOW)));
    String hash = LinkTokens.sha256Hex("ABCDE23456");
    when(users.findById(A)).thenReturn(Optional.of(User.newSignup(A, Email.of("a@x.test"), NOW)));
    when(links.stage(eq(hash), eq(PHONE), any(), eq(NOW), eq(NOW), any())).thenAnswer(inv -> {
      inv.<Consumer<UserId>>getArgument(5).accept(A);
      return true;
    });
    service.handle(PHONE, null, "Quiero vincular abcde23456.", NOW);
    var body = ArgumentCaptor.forClass(String.class);
    verify(mail).send(eq("a@x.test"), anyString(), body.capture());
    assertThat(body.getValue()).contains("https://app.test/link-confirm?token=", "&kind=manager");
    String token = body.getValue().split("token=")[1].split("&")[0];
    verify(links).stage(eq(hash), eq(PHONE), eq(LinkTokens.sha256Hex(token)), eq(NOW), eq(NOW), any());
    assertThat(service.status(A).linked()).isFalse();
    verifyNoInteractions(threads);
  }

  @Test void tenMissesLockOnlyTheSenderAndHelpIsHourly() {
    for (int i = 0; i < 11; i++) service.handle(PHONE, null, "ABCDE-23456", NOW);
    verify(links, times(10)).stage(any(), eq(PHONE), any(), any(), any(), any());
    verify(wa, times(10)).sendText(eq("meta"), any(), contains("expired"));
    verify(wa).sendText(eq("meta"), any(), contains("Link your phone"));
    service.handle("34666", null, "ABCDE-23456", NOW);
    verify(links).stage(any(), eq("34666"), any(), any(), any(), any());
    service.handle(PHONE, null, "ABCDE-23456", NOW.plusSeconds(3600));
    verify(links, times(11)).stage(any(), eq(PHONE), any(), any(), any(), any());
  }

  @Test void ordinaryWordsOfALinkedOwnerAlwaysReachTheManager() {
    var link = new Link(A, PHONE, NOW, NOW, null);
    for (int i = 0; i < 12; i++) {
      assertThat(service.handle(PHONE, link, "asistentes anglo-saxon pedido 1234567890", NOW)).isFalse();
    }
    verifyNoInteractions(wa, mail);
  }

  @Test void helpIsHourlyButAnExpiredCodeIsStillAnswered() {
    service.handle(PHONE, null, "hola", NOW);
    service.handle(PHONE, null, "hola", NOW);
    service.handle(PHONE, null, "Vincular mi cuenta de ExpressAi: ABCDE-23456", NOW);
    verify(wa).sendText(eq("meta"), any(), contains("Link your phone"));
    verify(wa).sendText(eq("meta"), any(), contains("expired"));
    service.handle(PHONE, null, "abcde23456", NOW);
    verify(wa, times(2)).sendText(eq("meta"), any(), contains("expired"));
    service.handle(PHONE, null, "necesitaba", NOW);
    verify(wa, times(3)).sendText(any(), any(), any());
  }

  @Test void linkedSenderCannotStartAnotherHandshake() {
    when(links.active(LinkTokens.sha256Hex("ABCDE23456"), NOW)).thenReturn(true);
    assertThat(service.handle(PHONE, new Link(B, PHONE, NOW, NOW, null),
        "code abcde-23456", NOW)).isTrue();
    verify(wa).sendText(eq("meta"), any(), contains("/desvincular"));
    verify(links, never()).stage(any(), any(), any(), any(), any(), any());
    verifyNoInteractions(mail);
  }

  @Test void confirmReplacesOnlyThisAccountsManagerAndSamePhoneLegacyLine() {
    var next = new Pending(A, PHONE);
    var old = new Link(A, "34666", NOW.minusSeconds(100), NOW, null);
    String hash = LinkTokens.sha256Hex("token");
    when(users.findById(A)).thenReturn(Optional.of(User.newSignup(A, Email.of("anna@x.test"), NOW)));
    when(links.pending(hash, NOW)).thenReturn(Optional.of(next));
    when(links.confirm(eq(hash), eq(NOW), any())).thenAnswer(inv -> {
      inv.<BiConsumer<Pending, Optional<Link>>>getArgument(2).accept(next, Optional.of(old));
      return true;
    });
    Bot mine = Bot.create(BotId.of("mine"), A, "Mine", "p", NOW);
    Bot employee = Bot.create(BotId.of("staff"), A, "Staff", "p", NOW);
    Bot foreign = Bot.create(BotId.of("other"), B, "Other", "p", NOW);
    mine.linkAdminPhone(PHONE, NOW);
    employee.linkAdminPhone("34777", NOW);
    foreign.linkAdminPhone(PHONE, NOW);
    when(bots.findByOwner(A)).thenReturn(List.of(mine, employee, foreign));
    Conversation previous = Conversation.startManager(ConversationId.of("old"), mine.id(),
        WhatsappJid.ofManager(old.phone()), NOW);
    when(threads.findByBotIdAndJid(mine.id(), previous.jid())).thenReturn(Optional.of(previous));
    when(links.byUser(A)).thenReturn(Optional.of(new Link(A, PHONE, NOW, NOW, null)));
    assertThat(service.confirm("token").orElseThrow().accountEmail()).isEqualTo("a•••@x.test");
    assertThat(service.status(A).maskedPhone()).isEqualTo("••••555");
    verify(bots).clearAdminPhone(mine);
    assertThat(employee.adminPhone()).contains("34777");
    assertThat(foreign.adminPhone()).contains(PHONE);
    verify(reminders).deletePendingByConversation(previous.id());
    verify(tasks).findActiveByConversation(previous.id());
    verify(proposals).findPendingByThread(previous.id());
    verify(mail, times(2)).send(eq("anna@x.test"), any(), notContainsToken());
    verify(wa).sendText(eq("meta"), eq(WhatsappJid.of("34555@s.whatsapp.net")), any());
  }

  private static String notContainsToken() {
    return argThat(body -> !body.contains("token="));
  }

  @Test void dashboardUnlinkIsIdempotentAndLeavesEmployeeThreadAlone() {
    Link old = new Link(A, PHONE, NOW, NOW, null);
    Bot bot = Bot.create(BotId.of("shop"), A, "Shop", "p", NOW);
    bot.linkAdminPhone("34888", NOW);
    when(bots.findByOwner(A)).thenReturn(List.of(bot));
    when(links.unlink(eq(A), isNull(), any())).thenAnswer(inv -> {
      inv.<Consumer<Link>>getArgument(2).accept(old);
      return Optional.of(old);
    }).thenReturn(Optional.empty());
    service.unlink(A);
    service.unlink(A);
    verify(threads).findByBotIdAndJid(bot.id(), WhatsappJid.ofManager(PHONE));
    verify(threads, never()).findAllByBotIdAndKind(any(), any());
    assertThat(bot.adminPhone()).contains("34888");
    verify(links, never()).unlink(eq(B), any(), any());
  }

  @Test void employeeTakesPriorityAndCannotBeReplacedByAnotherAccountsLink() {
    Bot bot = Bot.create(BotId.of("shop"), A, "Shop", "p", NOW);
    bot.attachWhatsappPhoneNumber("pn", null, NOW);
    bot.linkAdminPhone("34888", NOW);
    var jid = WhatsappJid.of("34888@s.whatsapp.net");
    var employee = Conversation.start(ConversationId.of("employee"), bot.id(), jid, NOW);
    employee.markOwnerAdmin();
    when(threads.findByBotIdAndJid(bot.id(), jid)).thenReturn(Optional.of(employee));
    when(links.byUser(A)).thenReturn(Optional.of(new Link(A, PHONE, NOW, NOW, null)));
    assertThat(lines.live(bot)).contains(employee);
    assertThat(lines.open(bot, new Link(B, "34999", NOW, NOW, null))).isEmpty();
    var manager = Conversation.startManager(ConversationId.of("mgr"), bot.id(),
        WhatsappJid.ofManager(PHONE), NOW);
    when(threads.findByBotIdAndJid(bot.id(), manager.jid())).thenReturn(Optional.of(manager));
    assertThat(lines.notificationTarget(bot, manager)).contains(employee);
    assertThat(lines.notificationSources(bot, employee)).containsExactly(employee, manager);
    when(links.byUser(A)).thenReturn(Optional.empty());
    assertThat(lines.notificationTarget(bot, manager)).isEmpty();
    assertThat(lines.notificationSources(bot, employee)).containsExactly(employee);
    when(threads.findAllByBotIdAndKind(eq(bot.id()), any())).thenReturn(List.of(employee, manager));
    new OwnerPhoneTeardown(threads, reminders, new ProposalDecisions(proposals,
        mock(OwnerActionLogRepository.class), () -> "l"), tasks).run(bot, NOW);
    verify(reminders, never()).deletePendingByConversation(manager.id());
    verify(reminders).deletePendingByConversation(employee.id());
  }

  @Test void deliveryChecksCurrentPhoneAndReservesSpaceOnEveryChunkAndButton() {
    var bot = Bot.create(BotId.of("a1"), A, "A*\nB", "p", NOW);
    var sibling = Bot.create(BotId.of("a2"), A, "Second", "p", NOW);
    var foreign = Bot.create(BotId.of("b1"), B, "Other", "p", NOW);
    var thread = Conversation.startManager(ConversationId.of("mgr"), bot.id(),
        WhatsappJid.ofManager(PHONE), NOW);
    when(bots.findByOwner(A)).thenReturn(List.of(bot, sibling, foreign));
    when(links.byUser(A)).thenReturn(Optional.of(new Link(A, PHONE, NOW, NOW, null)));
    assertThat(lines.waba(bot, thread)).isEmpty();
    assertThat(delivery.reachable(bot, thread, NOW.plusSeconds(86400))).isFalse();
    assertThat(delivery.reachable(bot, thread, NOW)).isTrue();
    var jid = WhatsappJid.of("34555@s.whatsapp.net");
    when(wa.sendText(eq("meta"), eq(jid), any())).thenReturn("text");
    when(wa.sendReplyButtons(eq("meta"), eq(jid), any(), any())).thenReturn("buttons");
    delivery.post(bot, thread, "message", NOW, false);
    assertThat(thread.messages().get(0).content()).isEqualTo("message");
    var buttons = new OwnerProposalButtons(delivery, new ProposalDecisions(proposals,
        mock(OwnerActionLogRepository.class), () -> "l"), id -> true, () -> NOW);
    for (int length : new int[]{1024, 4096}) {
      var proposal = com.expressai.domain.entity.AssistantProposal.pending("p" + length,
          bot.id(), thread.id(), com.expressai.domain.entity.AssistantProposal.Kind.SEND_EMAIL,
          java.util.Map.of(), "x".repeat(length), NOW);
      buttons.show(bot, thread, List.of(proposal));
    }
    var text = ArgumentCaptor.forClass(String.class);
    verify(wa, times(4)).sendText(eq("meta"), eq(jid), text.capture());
    for (String part : text.getAllValues()) {
      assertThat(part).startsWith("*A B*\n");
      assertThat(part.length()).isLessThanOrEqualTo(4096);
    }
    var body = ArgumentCaptor.forClass(String.class);
    verify(wa, times(2)).sendReplyButtons(eq("meta"), eq(jid), body.capture(), any());
    assertThat(body.getValue()).startsWith("*A B*\n");
    assertThat(body.getValue().length()).isLessThanOrEqualTo(1024);
    when(links.byUser(A)).thenReturn(Optional.empty());
    assertThatThrownBy(() -> delivery.send(bot, thread, "private")).isInstanceOf(
        java.util.NoSuchElementException.class);
    verify(wa, never()).sendText(any(), any(), contains("private"));
  }

  @Test void typedYesTracksTheLastSendAcrossAssistants() {
    var a = Bot.create(BotId.of("first"), A, "First", "p", NOW);
    var b = Bot.create(BotId.of("second"), A, "Second", "p", NOW);
    var jid = WhatsappJid.ofManager(PHONE);
    var ta = Conversation.startManager(ConversationId.of("ta"), a.id(), jid, NOW);
    var tb = Conversation.startManager(ConversationId.of("tb"), b.id(), jid, NOW);
    when(bots.findByOwner(A)).thenReturn(List.of(a, b));
    when(links.byUser(A)).thenReturn(Optional.of(new Link(A, PHONE, NOW, NOW, b.id())));
    when(wa.sendReplyButtons(any(), any(), any(), any())).thenReturn("out-b", "out-a");
    var time = new java.util.concurrent.atomic.AtomicReference<>(NOW);
    var buttons = new OwnerProposalButtons(delivery, new ProposalDecisions(proposals,
        mock(OwnerActionLogRepository.class), () -> "l"), id -> true, time::get);
    var pa = AssistantProposal.pending("pa", a.id(), ta.id(), AssistantProposal.Kind.SEND_EMAIL,
        java.util.Map.of(), "first", NOW);
    var pb = AssistantProposal.pending("pb", b.id(), tb.id(), AssistantProposal.Kind.SEND_EMAIL,
        java.util.Map.of(), "second", NOW);
    buttons.show(b, tb, List.of(pb));
    buttons.show(a, ta, List.of(pa));
    time.set(NOW.plusSeconds(10));
    assertThat(buttons.wasShown(pb, tb, time.get())).isFalse();
    assertThat(buttons.wasShown(pa, ta, time.get())).isTrue();
    delivery.send(b, tb, "another question");
    assertThat(buttons.wasShown(pa, ta, time.get())).isFalse();
  }

  @Test void managerReplyPersistsTheProviderIdForDeliveryStatus() {
    var bot = Bot.create(BotId.of("a1"), A, "A", "p", NOW);
    var thread = Conversation.startManager(ConversationId.of("mgr"), bot.id(),
        WhatsappJid.ofManager(PHONE), NOW);
    when(links.byUser(A)).thenReturn(Optional.of(new Link(A, PHONE, NOW, NOW, null)));
    when(wa.sendText(any(), any(), any())).thenReturn("reply");
    delivery.post(bot, thread, "message", NOW, false);
    verify(threads).attachWabaMessageId(MessageId.of("m"), "reply");
  }

  @Test void revokedEmployeeCannotReceiveFreeFormOrTemplateDelivery() {
    var bot = Bot.create(BotId.of("employee"), A, "Assistant", "p", NOW);
    bot.attachWhatsappPhoneNumber("pn", null, NOW);
    bot.linkAdminPhone(PHONE, NOW);
    var thread = Conversation.start(ConversationId.of("employee"), bot.id(),
        WhatsappJid.of(PHONE + "@s.whatsapp.net"), NOW);
    thread.markOwnerAdmin();
    when(links.admitEmployee(bot.id(), "pn", PHONE, NOW)).thenReturn(false);
    assertThatThrownBy(() -> delivery.send(bot, thread, "report"))
        .isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(() -> delivery.send(bot, thread, "alert",
        new WhatsappGateway.TemplateMessage("owner_reminder", "en", List.of(), List.of("note"))))
        .isInstanceOf(IllegalStateException.class);
    verifyNoInteractions(wa);
  }
}
