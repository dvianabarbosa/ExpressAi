package com.expressai.persistence.manager;

import static com.expressai.application.service.support.LinkTokens.sha256Hex;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.plan.PlanResolver;
import com.expressai.application.port.in.AnnounceChannelUseCase;
import com.expressai.application.port.in.ManagerInviteUseCase.State;
import com.expressai.application.port.in.ManagerMessagesUseCase.Incoming;
import com.expressai.application.port.out.AccountSecurityNotifier;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.IntegrationRepository;
import com.expressai.application.port.out.ManagerInvites;
import com.expressai.application.port.out.ManagerInvites.Hint;
import com.expressai.application.port.out.ManagerInvites.Waiting;
import com.expressai.application.port.out.ManagerLinks;
import com.expressai.application.port.out.ManagerPool;
import com.expressai.application.port.out.ProcessedMessageStore;
import com.expressai.application.port.out.SubscriptionRepository;
import com.expressai.application.port.out.UserRepository;
import com.expressai.application.port.out.WhatsappGateway;
import com.expressai.application.port.out.WhatsappGateway.TemplateMessage;
import com.expressai.application.port.out.WhatsappTemplateGateway;
import com.expressai.application.port.out.WhatsappTemplateGateway.TemplateSummary;
import com.expressai.application.product.ProductFlavorPolicy;
import com.expressai.application.service.CreateBotService;
import com.expressai.application.service.ManagerInviteService;
import com.expressai.application.service.ManagerLinkService;
import com.expressai.application.service.ManagerMessagesService;
import com.expressai.application.service.ManagerSetup;
import com.expressai.application.service.support.ManagerAllocation;
import com.expressai.application.service.support.ManagerNumber;
import com.expressai.application.service.support.ManagerWelcome;
import com.expressai.application.service.support.OwnerLines;
import com.expressai.application.service.support.OwnerThreadDelivery;
import com.expressai.domain.entity.User;
import com.expressai.domain.enums.BotStatus;
import com.expressai.domain.enums.Plan;
import com.expressai.domain.exception.AssistantConflictException;
import com.expressai.domain.exception.WhatsappSendException;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.Email;
import com.expressai.domain.valuetype.WhatsappJid;
import com.expressai.persistence.AbstractPostgresIntegrationTest;
import com.expressai.persistence.bot.BotRepositoryAdapter;
import com.expressai.persistence.integration.IntegrationRepositoryAdapter;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@DataJpaTest(properties = "expressai.manager.phone-number-id=invite-pn")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({JdbcManagerInvites.class, JdbcManagerLinks.class, JdbcManagerPool.class,
    BotRepositoryAdapter.class, IntegrationRepositoryAdapter.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class ManagerInvitesIT extends AbstractPostgresIntegrationTest {
  private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");
  private static final UserId A = UserId.of("invite-a");
  private static final UserId B = UserId.of("invite-b");
  private static final UserId C = UserId.of("invite-c");
  private static final String PHONE = "34600123456";
  private static final String LINE = "invite-pn";
  private static final String BASE = "https://app.test/";
  @Autowired JdbcTemplate db;
  @Autowired ManagerLinks root;
  @Autowired ManagerInvites store;
  @Autowired ManagerPool pool;
  @Autowired BotRepository bots;
  @Autowired IntegrationRepository integrations;

  private final WhatsappGateway wa = mock(WhatsappGateway.class);
  private final WhatsappTemplateGateway templates = mock(WhatsappTemplateGateway.class);
  private final AccountSecurityNotifier mail = mock(AccountSecurityNotifier.class);
  private ConversationRepository threads;
  private Instant now = NOW;
  private final java.util.Set<String> redelivered = new java.util.HashSet<>();
  private ManagerLinks links;
  private ManagerInviteService service;
  private CreateBotService create;
  private ManagerMessagesService messages;

  @BeforeEach void seed() {
    clean();
    for (UserId id : List.of(A, B, C)) {
      db.update("INSERT INTO users (id,email,created_at,updated_at) VALUES (?,?,now(),now())",
          id.value(), id.value() + "@example.test");
    }
    links = root.on(LINE);
    configure(new ManagerNumber(LINE, "34991", "waba"), "EXPRESSAI");
    approval("APPROVED");
    when(wa.sendTemplateClassified(any(), any(), any())).thenAnswer(i -> UUID.randomUUID().toString());
  }

  private void configure(ManagerNumber number, String flavor) {
    var users = mock(UserRepository.class);
    when(users.findById(A)).thenReturn(Optional.of(User.newSignup(A, Email.of("a@x.test"), NOW)));
    var processed = mock(ProcessedMessageStore.class);
    when(processed.recordIfAbsent(anyString())).thenAnswer(i -> !redelivered.contains(i.<String>getArgument(0)));
    threads = mock(ConversationRepository.class);
    when(threads.save(any())).thenAnswer(i -> i.getArgument(0));
    var lines = new OwnerLines(root, number, bots, threads, () -> NOW, () -> "thread");
    var delivery = new OwnerThreadDelivery(threads, wa, processed, () -> "m", lines, number);
    var handshake = new ManagerLinkService(number, root, bots, users, mail, null, null, delivery,
        () -> NOW, BASE);
    service = new ManagerInviteService(store, number, bots, new ManagerWelcome(templates, root, number, () -> NOW),
        delivery, handshake, () -> NOW, BASE);
    create = new CreateBotService(bots, integrations, () -> UUID.randomUUID().toString(),
        () -> NOW, PlanResolver.of(mock(SubscriptionRepository.class), Plan.FREE),
        new ProductFlavorPolicy(flavor), mock(AnnounceChannelUseCase.class), number, root);
    messages = new ManagerMessagesService(number, processed, root, handshake, null, delivery, null,
        null, null, null, () -> now, service, new ManagerSetup(create, BASE),
        mock(com.expressai.application.service.ManagerStartService.class));
  }

  private void approval(String state) {
    when(templates.listTemplates("waba")).thenReturn(List.of(
        new TemplateSummary("id", "manager_welcome", state, "UTILITY", "es_ES")));
  }

  private void ownLine() {
    db.update("""
        INSERT INTO manager_numbers(phone_id,digits) VALUES (?,'34910000001')
        ON CONFLICT (phone_id) DO UPDATE SET digits=excluded.digits
        """, LINE);
  }

  @AfterEach void clean() {
    db.update("DELETE FROM manager_invitation_sends");
    db.update("DELETE FROM manager_invitation_blocks");
    db.update("DELETE FROM manager_invitation_hints");
    db.update("DELETE FROM users WHERE id LIKE 'invite-%'");
    db.update("DELETE FROM manager_routes WHERE phone_id=?", LINE);
    db.update("DELETE FROM manager_link_intervals WHERE phone_id=?", LINE);
    db.update("DELETE FROM manager_numbers WHERE phone_id=?", LINE);
  }

  private void refused(String code, Runnable action) {
    assertThatThrownBy(action::run).isInstanceOfSatisfying(AssistantConflictException.class,
        e -> assertThat(e.code()).isEqualTo(code));
  }

  private void text(String id, String text) {
    assertThat(messages.receive(LINE, new Incoming(id, PHONE, text, null, null, null, NOW))).isTrue();
  }

  private void tap(String id, String action) {
    assertThat(messages.receive(LINE, new Incoming(id, PHONE, null, null, action, null, NOW))).isTrue();
  }

  private List<String> payloads() {
    var message = ArgumentCaptor.forClass(TemplateMessage.class);
    verify(wa).sendTemplateClassified(eq(LINE), eq(WhatsappJid.of(PHONE + "@s.whatsapp.net")),
        message.capture());
    var sent = message.getValue();
    assertThat(sent.name()).isEqualTo("manager_welcome");
    assertThat(sent.languageCode()).isEqualTo("es_ES");
    assertThat(sent.bodyParams()).isEmpty();
    assertThat(sent.headerParams()).isEmpty();
    String token = sent.quickReplyPayloads().getFirst().substring("MANAGER_JOIN:".length());
    assertThat(token).matches("[a-zA-Z0-9_-]{43}");
    assertThat(sent.quickReplyPayloads()).containsExactly("MANAGER_JOIN:" + token,
        "MANAGER_NOT_ME:" + token);
    assertThat(db.queryForObject("SELECT token_hash FROM manager_invitations WHERE user_id=?",
        String.class, A.value())).isEqualTo(sha256Hex(token));
    return sent.quickReplyPayloads();
  }

  @Test void firstLinkAndBothAnswersSurviveRedelivery() {
    assertThat(service.status(A).state()).isEqualTo(State.NONE);
    when(wa.sendTemplateClassified(any(), any(), any())).thenAnswer(call -> {
      assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
      assertThat(store.current(A, NOW).state()).isEqualTo(State.SENT);
      return "out";
    });
    var sent = service.invite(A, "+34 600-123-456");
    assertThat(sent.state()).isEqualTo(State.SENT);
    assertThat(sent.maskedPhone()).isEqualTo("••••456");
    assertThat(sent.toString()).doesNotContain(PHONE);
    assertThat(links.byUser(A)).isEmpty();
    service.invite(A, PHONE);
    var buttons = payloads();
    text("hint", "sí");
    text("hint2", "sí");
    verify(wa).sendText(eq(LINE), any(), contains("botones"));
    tap("accept", buttons.getFirst());
    tap("again", buttons.getFirst());
    tap("too-late", buttons.getLast());
    verify(mail).send(eq("a@x.test"), anyString(), contains("••••456"));
    verify(wa).sendText(eq(LINE), any(), contains("soy tu administrador"));
    assertThat(service.status(A).state()).isEqualTo(State.LINKED);
    assertThat(links.byPhone(PHONE).orElseThrow().inbound()).isEqualTo(NOW);
    refused("manager_already_linked", () -> service.invite(A, "34666"));
    refused("manager_phone_unavailable", () -> service.invite(B, PHONE));
    text("name", "Panadería");
    text("name", "Panadería");
    text("bad-number", "el de la tienda");
    verify(wa).sendText(eq(LINE), any(), contains("No reconozco"));
    ownLine();
    text("admin-number", "910 000 001");
    verify(wa).sendText(eq(LINE), any(), contains("Ese es mi número"));
    text("number", "600 999 888");
    text("number", "600 999 888");
    text("number-again", "600 999 888");
    assertThat(bots.findByOwner(A)).isEmpty();
    text("description", "Pan y pasteles");
    text("description", "Pan y pasteles");
    var bot = bots.findByOwner(A).getFirst();
    assertThat(bots.findByOwner(A)).hasSize(1);
    assertThat(bot.name()).isEqualTo("Panadería");
    assertThat(bot.businessProfile().description()).isEqualTo("Pan y pasteles");
    assertThat(bot.businessProfile().phone()).isEqualTo("+34600999888");
    assertThat(bot.status()).isEqualTo(BotStatus.CREATED);
    assertThat(links.byUser(A).orElseThrow().active()).isEqualTo(bot.id());
    assertThat(integrations.findByBotId(bot.id())).hasSize(2);
    verify(wa).sendText(eq(LINE), any(), contains(BASE + "dashboard/bots/"
        + bot.id().value() + "?connect=whatsapp"));
    // The manager reads its own question back on the next turn.
    var chat = ArgumentCaptor.forClass(com.expressai.domain.entity.Conversation.class);
    verify(threads).saveOwnerPost(chat.capture());
    assertThat(chat.getValue().botId()).isEqualTo(bot.id());
    assertThat(chat.getValue().messages().getLast().content()).contains("¿Cómo quieres que hable");
  }

  @Test void declineBlocksAcrossAccountsAndConsumesOnce() {
    service.invite(A, PHONE);
    var buttons = payloads();
    tap("no", buttons.getLast());
    tap("no-again", buttons.getLast());
    tap("yes", buttons.getFirst());
    assertThat(service.status(A).state()).isEqualTo(State.DECLINED);
    assertThat(links.byPhone(PHONE)).isEmpty();
    verify(wa).sendText(eq(LINE), any(), contains("Lo siento"));
    assertThat(db.queryForList("SELECT * FROM manager_invitation_blocks", String.class))
        .containsExactly(sha256Hex(PHONE));
    refused("manager_phone_unavailable", () -> service.invite(B, PHONE));
    refused("manager_phone_unavailable", () -> service.invite(A, PHONE));
  }

  @Test void declineStillBlocksOnceTheAccountMovedOn() {
    service.invite(A, PHONE);
    String no = payloads().getLast();
    service.invite(A, "34666");
    tap("late-no", no);
    refused("manager_phone_unavailable", () -> service.invite(A, PHONE));
    refused("manager_phone_unavailable", () -> service.invite(B, PHONE));
    assertThat(service.status(A).state()).isEqualTo(State.SENT);
  }

  @Test void gatewayErrorIsNotARefusal() {
    when(wa.sendTemplateClassified(any(), any(), any()))
        .thenThrow(new WhatsappSendException(503, null, "gateway", null));
    assertThat(service.invite(A, PHONE).state()).isEqualTo(State.SENT);
    service.invite(A, PHONE);
    service.tick();
    verify(wa, times(1)).sendTemplateClassified(any(), any(), any());
  }

  @Test void assistantAppearingAfterOptInForcesDashboard() {
    service.invite(A, PHONE);
    String button = payloads().getFirst();
    assistant(A);
    tap("yes", button);
    tap("again", button);
    assertThat(links.byPhone(PHONE)).isEmpty();
    verify(wa).sendText(eq(LINE), any(), contains(BASE + "dashboard/account"));
    refused("manager_has_assistant", () -> service.invite(A, "34666"));
  }

  private void assistant(UserId user) {
    db.update("INSERT INTO bots (id,user_id,name,personality,created_at,updated_at)"
        + " VALUES (?,?,'Bot','p',now(),now())", user.value(), user.value());
  }

  private Waiting waiting(UserId user, String phone) {
    return store.optIn(user, phone, NOW, false).orElseThrow();
  }

  /** Messages this phone already got today, whoever asked for them. */
  private void earlierSends(int count) {
    for (int i = 1; i <= count; i++) {
      db.update("""
          INSERT INTO manager_invitation_sends(invitation_id,phone_hash,phone_id,token_hash,
            opted_in_at,claimed_at) VALUES (?,?,?,?,?,?)
          """, -i, sha256Hex(PHONE), LINE, "earlier-" + i, java.sql.Timestamp.from(NOW),
          java.sql.Timestamp.from(NOW));
    }
  }

  private boolean claim(Waiting item, String token) {
    return store.claim(item, LINE, sha256Hex(token), NOW, () -> true);
  }

  @Test void tripleMatchExpiryEligibilityAndHourlyHint() {
    var item = waiting(A, PHONE);
    assertThat(store.claim(item, LINE, "hash", NOW, () -> false)).isFalse();
    assertThat(claim(item, "token")).isTrue();
    assertThat(store.hint("foreign", PHONE, NOW)).isEqualTo(Hint.NONE);
    assertThat(store.hint(LINE, PHONE, NOW)).isEqualTo(Hint.REMIND);
    assertThat(store.hint(LINE, PHONE, NOW.plusSeconds(3599))).isEqualTo(Hint.SILENT);
    assertThat(store.hint(LINE, PHONE, NOW.plusSeconds(3600))).isEqualTo(Hint.REMIND);
    for (boolean join : List.of(true, false)) {
      String hash = sha256Hex("token");
      assertThat(store.answer("foreign", PHONE, hash, join, null, NOW, NOW, u -> true)).isEmpty();
      assertThat(store.answer(LINE, "34666", hash, join, null, NOW, NOW, u -> true)).isEmpty();
      assertThat(store.answer(LINE, PHONE, "other", join, null, NOW, NOW, u -> true)).isEmpty();
    }
    assertThat(store.answer(LINE, PHONE, sha256Hex("token"), true, null, NOW.plusSeconds(604800), NOW,
        u -> true)).isEmpty();
    assertThat(store.answer(LINE, PHONE, sha256Hex("token"), true, null, NOW, NOW, u -> false)).isEmpty();
    assertThat(store.current(A, NOW.plusSeconds(604800)).state()).isEqualTo(State.NONE);
    assertThat(store.current(A, NOW).state()).isEqualTo(State.SENT);
  }

  /** The code in the last mail to the login address. */
  private String mailedCode(int mails) {
    var subject = ArgumentCaptor.forClass(String.class);
    verify(mail, times(mails)).send(eq("a@x.test"), subject.capture(), contains("no compartas"));
    return subject.getValue().substring("ExpressAi: ".length());
  }

  @Test void theMailedCodeLinksOnlyThePhoneThatAccepted() {
    when(mail.available()).thenReturn(true);
    service.invite(A, PHONE);
    String yes = payloads().getFirst();
    tap("accept", yes);
    tap("double", yes);
    redelivered.add("accept");
    now = NOW.plusSeconds(60);
    tap("accept", yes);
    now = NOW;
    String code = mailedCode(1);
    assertThat(code).matches("[A-Z2-9]{5}-[A-Z2-9]{5}");
    verify(wa, times(1)).sendText(eq(LINE), any(), contains("hemos enviado un código a a•••@x.test"));
    assertThat(links.byUser(A)).isEmpty();
    assertThat(service.status(A).state()).isEqualTo(State.SENT);
    text("plain", "hola");
    text("wrong", "ABCDE-23456");
    verify(wa).sendText(eq(LINE), any(), contains("no es válido"));
    // The same code from another phone is not proof that this phone is the owner's.
    messages.receive(LINE, new Incoming("other", "34666777888", code, null, null, null, NOW));
    assertThat(links.byUser(A)).isEmpty();
    text("code", "Es " + code.toLowerCase());
    assertThat(links.byUser(A).orElseThrow().phone()).isEqualTo(PHONE);
    verify(wa).sendText(eq(LINE), any(), contains("soy tu administrador"));
    assertThat(service.status(A).state()).isEqualTo(State.LINKED);
  }

  @Test void aFailedMailCanBeAskedForAgain() {
    when(mail.available()).thenReturn(true);
    org.mockito.Mockito.doThrow(new IllegalStateException("smtp")).doNothing()
        .when(mail).send(any(), any(), any());
    service.invite(A, PHONE);
    String yes = payloads().getFirst();
    tap("accept", yes);
    verify(wa).sendText(eq(LINE), any(), contains("No hemos podido"));
    tap("again", yes);
    text("code", mailedCode(2));
    assertThat(links.byUser(A)).isPresent();
  }

  @Test void codeMailsAreLimited() {
    when(mail.available()).thenReturn(true);
    service.invite(A, PHONE);
    String yes = payloads().getFirst();
    for (int i = 0; i < 8; i++) {
      now = NOW.plusSeconds(21L * i);
      tap("tap" + i, yes);
    }
    mailedCode(5);
    verify(wa, org.mockito.Mockito.atLeastOnce()).sendText(eq(LINE), any(), contains("demasiados"));
  }

  @Test void aCodeFromTheDashboardStillNeedsTheEmail() {
    when(mail.available()).thenReturn(true);
    links.mint(A, sha256Hex("ABCDE23456"), NOW.plusSeconds(600));
    text("code", "ABCDE-23456");
    assertThat(links.byUser(A)).isEmpty();
    verify(mail).send(eq("a@x.test"), anyString(), contains("/link-confirm?token="));
  }

  @Test void waitForAllocationAndApproval() {
    configure(new ManagerNumber("", "", "", "", new ManagerAllocation(pool, mail, "", BASE)),
        "EXPRESSAI");
    var status = service.invite(A, PHONE);
    assertThat(status.available()).isFalse();
    assertThat(status.state()).isEqualTo(State.WAITING);
    service.tick();
    var line = new ManagerPool.Line(LINE, "34991", "waba");
    pool.reserve(line);
    pool.publish(line, 3, null);
    approval("PENDING");
    org.mockito.Mockito.clearInvocations(templates);
    assertThat(service.status(A).state()).isEqualTo(State.WAITING);
    verify(templates, never()).listTemplates(any());
    service.tick();
    verify(wa, never()).sendTemplateClassified(any(), any(), any());
    refused("manager_template_pending", () -> service.invite(B, "34444"));
    refused("manager_own_number", () -> service.invite(B, "34991"));
    approval("APPROVED");
    service.tick();
    service.tick();
    payloads();
    assertThat(service.status(A).templateReady()).isTrue();
    assertThat(db.queryForObject("SELECT opted_in_at FROM manager_invitation_sends",
        java.sql.Timestamp.class).toInstant()).isEqualTo(NOW);
  }

  @Test void laterRefusalOnlyAppliesToTheMatchingClaim() {
    when(wa.sendTemplateClassified(any(), any(), any())).thenReturn("first", "retry");
    service.invite(A, PHONE);
    messages.deliveryFailed("other", "first", "x");
    assertThat(service.status(A).state()).isEqualTo(State.SENT);
    messages.deliveryFailed(LINE, "first", "131042: No payment method");
    assertThat(service.status(A).state()).isEqualTo(State.FAILED);
    service.invite(A, PHONE);
    messages.deliveryFailed(LINE, "first", "131042: No payment method");
    assertThat(service.status(A).state()).isEqualTo(State.SENT);
  }

  @Test void retryAfterRefusalButNeverRetryUncertainSend() {
    when(wa.sendTemplateClassified(any(), any(), any()))
        .thenThrow(new WhatsappSendException(400, 131026, "refused", null))
        .thenThrow(new WhatsappSendException(0, null, "uncertain", null));
    assertThat(service.invite(A, PHONE).state()).isEqualTo(State.FAILED);
    service.tick();
    assertThat(service.invite(A, PHONE).state()).isEqualTo(State.SENT);
    service.tick();
    verify(wa, times(2)).sendTemplateClassified(any(), any(), any());
  }

  @Test void refusedSendsKeepTheirReasonAndDoNotUseTheBudget() {
    var ids = new java.util.concurrent.atomic.AtomicInteger();
    when(wa.sendTemplateClassified(any(), any(), any())).thenAnswer(x -> "m" + ids.incrementAndGet());
    for (int i = 1; i <= 6; i++) {
      assertThat(service.invite(A, PHONE).state()).isEqualTo(State.SENT);
      messages.deliveryFailed(LINE, "m" + i, "131042: No payment method");
    }
    assertThat(db.queryForList("SELECT DISTINCT refusal FROM manager_invitation_sends", String.class))
        .containsExactly("131042: No payment method");
    // The refusal still counts after the owner moved on to another phone.
    service.invite(A, PHONE);
    service.invite(A, "34111");
    messages.deliveryFailed(LINE, "m7", null);
    assertThat(service.status(A).state()).isEqualTo(State.SENT);
    assertThat(db.queryForObject("SELECT count(*) FROM manager_invitation_sends WHERE refusal IS NULL",
        Integer.class)).isEqualTo(1);
    db.update("UPDATE manager_invitation_sends SET refusal='x'");
    for (int i = 9; i <= 20; i++) {
      service.invite(A, PHONE);
      messages.deliveryFailed(LINE, "m" + i, "x");
    }
    refused("manager_account_limit", () -> service.invite(A, PHONE));
  }

  @Test void directRefusalKeepsMetasCode() {
    when(wa.sendTemplateClassified(any(), any(), any()))
        .thenThrow(new WhatsappSendException(400, 131042, "refused", null));
    service.invite(A, PHONE);
    assertThat(db.queryForObject("SELECT refusal FROM manager_invitation_sends", String.class))
        .isEqualTo("Meta error 131042");
  }

  @Test void firstReasonStaysWithoutThePhoneAndATimeoutStillCounts() {
    when(wa.sendTemplateClassified(any(), any(), any())).thenReturn("m1")
        .thenThrow(new WhatsappSendException(408, null, "timeout", null));
    service.invite(A, PHONE);
    messages.deliveryFailed(LINE, "m1", "131026: " + PHONE + "0000 unreachable");
    messages.deliveryFailed(LINE, "m1", "again");
    assertThat(db.queryForObject("SELECT refusal FROM manager_invitation_sends", String.class))
        .isEqualTo("131026: … unreachable");
    assertThat(service.invite(A, PHONE).state()).isEqualTo(State.SENT);
    assertThat(db.queryForObject("SELECT count(*) FROM manager_invitation_sends WHERE refusal IS NULL",
        Integer.class)).isEqualTo(1);
  }

  @Test void budgetsSurviveReplacementAndAreRecheckedAtClaim() {
    for (String invalid : new String[] {null, "", "+034", "34abc456", "1", "1".repeat(16)}) {
      refused("manager_invalid_phone", () -> service.invite(A, invalid));
    }
    refused("manager_own_number", () -> service.invite(A, "34991"));
    var stale = waiting(A, "34123");
    var late = waiting(C, PHONE);
    for (String phone : List.of("34111", "34222", "34444", "34555", PHONE)) service.invite(A, phone);
    assertThat(claim(stale, "stale")).isFalse();
    refused("manager_account_limit", () -> service.invite(A, "34333"));
    earlierSends(3);
    service.invite(B, PHONE);
    refused("manager_phone_limit", () -> claim(late, "late"));
    assertThat(store.optIn(A, "34333", NOW.plusSeconds(86400), false)).isPresent();
    assertThat(store.optIn(C, PHONE, NOW.plusSeconds(86400), false)).isPresent();
  }

  @Test void staleRulesAreCheckedUnderTheLock() {
    var item = waiting(A, PHONE);
    assistant(A);
    refused("manager_has_assistant", () -> claim(item, "stale"));
    var other = waiting(B, PHONE);
    db.update("INSERT INTO manager_numbers(phone_id,digits) VALUES (?,?)", LINE, PHONE);
    refused("manager_own_number", () -> claim(other, "stale"));
  }

  private void race(Callable<Boolean> first, Callable<Boolean> second) throws Exception {
    var start = new CyclicBarrier(2);
    try (var threads = Executors.newFixedThreadPool(2)) {
      var one = threads.submit(() -> { start.await(); return first.call(); });
      var two = threads.submit(() -> { start.await(); return second.call(); });
      assertThat(one.get(15, TimeUnit.SECONDS)).isNotEqualTo(two.get(15, TimeUnit.SECONDS));
    }
  }

  @Test void dashboardAndSetupCannotBothPassTheFreePlanLimit() throws Exception {
    service.invite(A, PHONE);
    tap("start", payloads().getFirst());
    text("name", "Shop");
    race(() -> createDraft("dashboard"), () -> createDraft("setup"));
    assertThat(bots.findByOwner(A)).hasSize(1);
  }

  @Test void noAssistantBeforeTheAdministrator() {
    refused("manager_link_required", () -> createDraft("early"));
    service.invite(A, PHONE);
    refused("manager_link_required", () -> createDraft("sent"));
    tap("start", payloads().getFirst());
    assertThat(createDraft("linked")).isTrue();
    configure(new ManagerNumber("", "", ""), "EXPRESSAI");
    create.createDraft(new com.expressai.application.port.in.CreateBotUseCase.DraftCommand(
        B, "self-hosted", "description", null));
    assertThat(bots.findByOwner(B)).hasSize(1);
  }

  private boolean createDraft(String name) {
    try {
      create.createDraft(new com.expressai.application.port.in.CreateBotUseCase.DraftCommand(
          A, name, "description", null));
      return true;
    } catch (com.expressai.domain.exception.PlanLimitExceededException limit) {
      return false;
    }
  }

  @Test void twoAccountsRaceForTheLastPhoneSlot() throws Exception {
    earlierSends(3);
    assertThat(claim(waiting(A, PHONE), "first")).isTrue();
    var b = waiting(B, PHONE);
    var c = waiting(C, PHONE);
    race(() -> tryClaim(b), () -> tryClaim(c));
    assertThat(db.queryForObject("SELECT count(*) FROM manager_invitation_sends",
        Integer.class)).isEqualTo(5);
  }

  private boolean tryClaim(Waiting item) {
    try {
      return claim(item, item.user().value());
    } catch (AssistantConflictException limit) {
      assertThat(limit.code()).isEqualTo("manager_phone_limit");
      return false;
    }
  }

  @Test void aDeclineCancelsOtherLiveButtonsAndQueuedSends() {
    var a = waiting(A, PHONE);
    var b = waiting(B, PHONE);
    var c = waiting(C, PHONE);
    assertThat(claim(a, "a")).isTrue();
    assertThat(claim(b, "b")).isTrue();
    assertThat(store.answer(LINE, PHONE, sha256Hex("a"), false, null, NOW, NOW, u -> true)).isPresent();
    assertThat(store.answer(LINE, PHONE, sha256Hex("b"), true, null, NOW, NOW, u -> true)).isEmpty();
    assertThat(claim(c, "stale")).isFalse();
    assertThat(store.waiting()).isEmpty();
  }

  @Test void onlyOneSenderAndOnlyOneAccountCanWin() throws Exception {
    var a = waiting(A, PHONE);
    race(() -> claim(a, "a"), () -> claim(a, "a"));
    assertThat(claim(waiting(B, PHONE), "b")).isTrue();
    race(() -> store.answer(LINE, PHONE, sha256Hex("a"), true, null, NOW, NOW, u -> true).isPresent(),
        () -> store.answer(LINE, PHONE, sha256Hex("b"), true, null, NOW, NOW, u -> true).isPresent());
    var winner = links.byPhone(PHONE).orElseThrow();
    links.unlink(winner.userId(), winner, old -> {});
    assertThat(links.past(PHONE, NOW)).isTrue();
  }

  @Test void resetMediaValidationLanguageAndFlavorLock() {
    configure(new ManagerNumber(LINE, "34991", "waba"), "HR");
    service.invite(A, PHONE);
    tap("start", payloads().getFirst());
    text("switch", "/en");
    verify(wa).sendText(any(), any(), contains("your business"));
    text("long", "a".repeat(101));
    verify(wa).sendText(any(), any(), contains("100 characters"));
    text("name", "Old");
    text("reset", "/reset");
    text("switch2", "/va");
    var voice = new com.expressai.application.port.in.IngestIncomingWhatsappMessageUseCase
        .AudioPayload("id", "audio/ogg");
    var file = new com.expressai.application.port.in.IngestIncomingWhatsappMessageUseCase
        .MediaPayload(com.expressai.application.port.in.IngestIncomingWhatsappMessageUseCase
            .MediaKind.DOCUMENT, "id", "text/plain", "caption", "file");
    messages.receive(LINE, new Incoming("voice", PHONE, null, voice, null, null, NOW));
    messages.receive(LINE, new Incoming("file", PHONE, null, null, null, null, NOW, false, file));
    verify(wa, times(2)).sendText(any(), any(), contains("Respon amb text"));
    text("new", "New");
    text("this", "Este");
    text("long-description", "x".repeat(501));
    assertThat(bots.findByOwner(A)).isEmpty();
    text("valid", "x".repeat(500));
    var draft = bots.findByOwner(A).getFirst();
    assertThat(draft.name()).isEqualTo("New");
    assertThat(draft.personality()).isNotEqualTo("x".repeat(500));
    assertThat(draft.businessProfile().description()).hasSize(500);
    assertThat(draft.businessProfile().phone()).isEqualTo("+" + PHONE);
    verify(wa).sendText(any(), any(), contains("està preparat"));
  }

  @Test void codesAndUnlinkStillWorkDuringSetup() {
    service.invite(A, PHONE);
    tap("start", payloads().getFirst());
    links.mint(B, sha256Hex("ABCDE23456"), NOW.plusSeconds(60));
    text("code", "ABCDE-23456");
    verify(wa).sendText(any(), any(), contains("/desvincular"));
    assertThat(links.setup(links.byUser(A).orElseThrow()).name()).isEmpty();
    text("unlink", "/unlink");
    text("unlink", "/unlink");
    assertThat(links.byUser(A)).isEmpty();
    assertThat(bots.findByOwner(A)).isEmpty();
  }

  @Test void codesSkipEmailOnlyWhenBothConditionsStillHold() {
    links.mint(A, sha256Hex("ABCDE23456"), NOW.plusSeconds(60));
    text("code", "ABCDE-23456");
    assertThat(links.byUser(A)).isPresent();
    verify(mail).send(eq("a@x.test"), anyString(), contains("••••456"));
    links.mint(A, "new", NOW.plusSeconds(60));
    assertThat(links.firstCode("new", "34666", NOW, NOW, u -> true)).isEmpty();
    assertThat(links.stage("new", "34666", "token", NOW, NOW, u -> {})).isTrue();
    assistant(B);
    links.mint(B, "bot", NOW.plusSeconds(60));
    assertThat(links.firstCode("bot", "34777", NOW, NOW, u -> true)).isEmpty();
    assertThat(links.stage("bot", "34777", "token2", NOW, NOW, u -> {})).isTrue();
  }
}
