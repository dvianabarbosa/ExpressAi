package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.expressai.application.port.out.AccountSecurityNotifier;
import com.expressai.application.port.out.AssistantProposalRepository;
import com.expressai.application.port.out.BotAdminLinkCodeRepository;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.ManagerLinks;
import com.expressai.application.port.out.ManagerLinks.Link;
import com.expressai.application.port.out.ManagerPool;
import com.expressai.application.port.out.ManagerPool.Line;
import com.expressai.application.port.out.ManagerProvisioning;
import com.expressai.application.port.out.OneShotReminderRepository;
import com.expressai.application.port.out.OwnerActionLogRepository;
import com.expressai.application.port.out.OwnerTaskRepository;
import com.expressai.application.port.out.UserRepository;
import com.expressai.application.port.out.WhatsappGateway;
import com.expressai.application.service.support.ManagerAllocation;
import com.expressai.application.service.support.ManagerNumber;
import com.expressai.application.service.support.OwnerLines;
import com.expressai.application.service.support.OwnerPhoneTeardown;
import com.expressai.application.service.support.OwnerThreadDelivery;
import com.expressai.application.service.support.ProposalDecisions;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.exception.AssistantConflictException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.mockito.Mockito;

/** The operator's account keeps the settings number, shared with its assistant; customers get theirs. */
class ManagerPoolServiceTest {
  private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");
  private static final UserId OPERATOR = UserId.of("operator");
  private static final UserId B = UserId.of("b");
  private static final UserId C = UserId.of("c");
  private static final UserId LATE = UserId.of("late");

  private final ManagerPool pool = mock(ManagerPool.class);
  private final ManagerProvisioning meta = mock(ManagerProvisioning.class);
  private final AccountSecurityNotifier mail = mock(AccountSecurityNotifier.class);
  private final BotRepository bots = mock(BotRepository.class);
  private final ConversationRepository threads = mock(ConversationRepository.class);
  private final WhatsappGateway wa = mock(WhatsappGateway.class);
  private final ManagerLinks links = mock(ManagerLinks.class);
  private final ManagerLinks onB = mock(ManagerLinks.class);
  private final ManagerLinks onC = mock(ManagerLinks.class);
  private final ManagerNumber number = new ManagerNumber("9", "34999", "waba", "sales",
      new ManagerAllocation(pool, mail, "ops@x.test, other@x.test", "https://app.test/"));
  private final OwnerLines lines = new OwnerLines(links, number, bots, threads, () -> NOW, () -> "c");
  private final OwnerThreadDelivery delivery =
      new OwnerThreadDelivery(threads, wa, null, () -> "m", lines, number);
  private final ManagerLinkService accounts = new ManagerLinkService(number, links, bots,
      mock(UserRepository.class), mail,
      new OwnerPhoneTeardown(threads, mock(OneShotReminderRepository.class),
          new ProposalDecisions(mock(AssistantProposalRepository.class),
              mock(OwnerActionLogRepository.class), () -> "l"), mock(OwnerTaskRepository.class)),
      mock(BotAdminLinkCodeRepository.class), delivery, () -> NOW, "https://app.test");
  private final ManagerPoolService service = new ManagerPoolService(pool, meta, accounts, number, bots);

  @BeforeEach void setUp() {
    when(mail.available()).thenReturn(true);
    when(bots.findById(BotId.of("sales"))).thenReturn(Optional.of(bot("sales", OPERATOR)));
    when(pool.configured()).thenReturn(true);
    when(pool.assigned(any())).thenReturn(Optional.empty());
    when(pool.assigned(B)).thenReturn(Optional.of(new Line("pn-b", "34911", "waba")));
    when(pool.assigned(C)).thenReturn(Optional.of(new Line("pn-c", "34912", "waba")));
    when(pool.reserved("pn-b")).thenReturn(true);
    when(pool.reserved("pn-c")).thenReturn(true);
    when(links.on("pn-b")).thenReturn(onB);
    when(links.on("pn-c")).thenReturn(onC);
    when(links.byUser(OPERATOR)).thenReturn(Optional.of(new Link(OPERATOR, "34500", NOW, NOW, null, "9")));
    when(onB.byUser(B)).thenReturn(Optional.of(new Link(B, "34501", NOW, NOW, null, "pn-b")));
    when(onC.byUser(C)).thenReturn(Optional.of(new Link(C, "34502", NOW, NOW, null, "pn-c")));
    for (UserId user : List.of(OPERATOR, B, C)) {
      when(bots.findByOwner(user)).thenReturn(List.of(bot("bot-" + user.value(), user)));
    }
  }

  private static Bot bot(String id, UserId owner) {
    return Bot.create(BotId.of(id), owner, "Shop", "p", NOW);
  }

  private void refused(String code, Runnable work) {
    assertThatThrownBy(work::run).isInstanceOfSatisfying(AssistantConflictException.class,
        e -> assertThat(e.code()).isEqualTo(code));
  }

  @Test void eachAccountSeesAndIsAnsweredFromItsOwnNumber() {
    assertThat(accounts.status(OPERATOR).number()).isEqualTo("34999");
    assertThat(accounts.status(B).number()).isEqualTo("34911");
    assertThat(accounts.status(C).number()).isEqualTo("34912");
    assertThat(List.of(OPERATOR, B, C)).allMatch(u -> accounts.status(u).linked());
    verify(pool, never()).request(any());

    var senders = Map.of(OPERATOR, "9", B, "pn-b", C, "pn-c");
    senders.forEach((user, sender) -> {
      Bot bot = bot("bot-" + user.value(), user);
      String phone = lines.account(bot).orElseThrow().phone();
      var thread = Conversation.startManager(ConversationId.of("t-" + user.value()), bot.id(),
          WhatsappJid.ofManager(phone), NOW);
      delivery.send(bot, thread, "Informe");
      verify(wa).sendText(eq(sender), eq(WhatsappJid.of(phone + "@s.whatsapp.net")), contains("Informe"));
    });
    Mockito.verifyNoMoreInteractions(wa);
  }

  @Test void aLinkOnAnotherNumberAuthorizesNothing() {
    assertThat(lines.serves(new Link(B, "34501", NOW, NOW, null, "pn-b"))).isTrue();
    for (String other : List.of("9", "pn-c")) {
      var elsewhere = new Link(B, "34501", NOW, NOW, null, other);
      assertThat(lines.serves(elsewhere)).isFalse();
      assertThat(lines.current(elsewhere)).isFalse();
    }
  }

  @Test void accountWithoutANumberWaitsAndTheOperatorHearsOnce() {
    when(pool.request(LATE)).thenReturn(true, false);
    for (int i = 0; i < 2; i++) {
      var status = accounts.status(LATE);
      assertThat(status.available()).isFalse();
      assertThat(status.number()).isNull();
      assertThat(status.waiting()).isTrue();
    }
    verify(mail).send(eq("ops@x.test"), anyString(), contains("https://app.test/dashboard/admin/manager-numbers"));
    refused("manager_unavailable", () -> accounts.mint(LATE));
  }

  @Test void theOperatorsOwnAccountStaysOnTheSettingsNumber() {
    refused("manager_conflict", () -> service.assign(OPERATOR, "pn-b"));
    refused("manager_conflict", () -> service.add("1", "2", 1, null, OPERATOR));
    verify(pool, never()).assign(any(), any());
    verifyNoInteractions(meta);
    when(pool.accounts()).thenReturn(List.of(new ManagerPool.Account("operator", "o@x.test", null, false),
        new ManagerPool.Account("late", "l@x.test", null, true)));
    assertThat(service.inventory().accounts()).extracting(ManagerPool.Account::userId).containsExactly("late");
  }

  @Test void aFailedRequestBreaksNeitherThePageNorANewAssistant() {
    when(pool.request(LATE)).thenThrow(new IllegalStateException("db"));
    assertThat(accounts.status(LATE).waiting()).isTrue();
    verify(mail, never()).send(any(), any(), any());
  }

  @Test void aFailedNoticeIsSentAgainLater() {
    when(pool.request(LATE)).thenReturn(true);
    doThrow(new IllegalStateException("mail")).when(mail).send(any(), any(), any());
    accounts.status(LATE);
    verify(pool).retryNotice(LATE);
  }

  @Test void withoutAListNobodyWaits() {
    when(pool.configured()).thenReturn(false);
    var plain = new ManagerNumber("9", "34999", "waba", "",
        new ManagerAllocation(pool, mail, "ops@x.test", "https://app.test"));
    plain.request(LATE, bots);
    assertThat(plain.forAccount(LATE, bots).orElseThrow().phoneId()).isEqualTo("9");
    var off = new ManagerNumber("", "", "", "",
        new ManagerAllocation(pool, mail, "ops@x.test", "https://app.test"));
    off.request(LATE, bots);
    assertThat(off.poolEnabled()).isFalse();
    verify(pool, never()).request(any());
  }

  @Test void theSettingsNumberIsNeverListed() {
    refused("manager_number_reserved", () -> service.add("1", "9", 1, null, null));
  }

  @Test void registersANewNumberBeforePublishingIt() {
    when(meta.inspect("1", "2")).thenReturn(new ManagerProvisioning.Phone("34913", false, false));
    refused("manager_pin_required", () -> service.add("1", "2", 1, null, null));
    refused("manager_pin_required", () -> service.add("1", "2", 1, "12345", null));
    verify(pool, never()).reserve(any());
    service.add("1", "2", 1, "135790", LATE);
    var line = new Line("2", "34913", "1");
    InOrder order = Mockito.inOrder(pool, meta);
    order.verify(pool).reserve(line);
    order.verify(meta).register("2", "135790");
    order.verify(meta).subscribe("1");
    order.verify(pool).publish(line, 1, LATE);
    verify(pool, never()).cancel(any());
  }

  @Test void aNumberOnTheAppIsNeverAdded() {
    when(meta.inspect("1", "2")).thenReturn(new ManagerProvisioning.Phone(null, true, false));
    refused("manager_on_app", () -> service.add("1", "2", 1, "135790", null));
    verify(pool, never()).reserve(any());
    verify(meta, never()).register(any(), any());
  }

  @Test void aFailureLeavesNothingReserved() {
    when(meta.inspect("1", "2")).thenReturn(new ManagerProvisioning.Phone("34913", false, true));
    doThrow(new AssistantConflictException("manager_unconfirmed", "x")).when(meta).subscribe("1");
    refused("manager_unconfirmed", () -> service.add("1", "2", 1, null, null));
    verify(pool).cancel("2");
    verify(pool, never()).publish(any(), anyInt(), any());
    verify(meta, never()).register(any(), any());
    verifyNoInteractions(wa);
  }

  @Test void metaIdsAndCapacityAreChecked() {
    for (String id : new String[] {null, "", "0", "a1", "1/2"}) {
      assertThatThrownBy(() -> service.add("1", id, 1, null, null)).isInstanceOf(IllegalArgumentException.class);
      assertThatThrownBy(() -> service.add(id, "2", 1, null, null)).isInstanceOf(IllegalArgumentException.class);
    }
    assertThatThrownBy(() -> service.add("1", "2", 0, null, null)).isInstanceOf(IllegalArgumentException.class);
    verifyNoInteractions(meta);
  }
}
