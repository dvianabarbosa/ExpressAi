package com.expressai.persistence.manager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.ManagerMessagesUseCase.Incoming;
import com.expressai.application.port.in.ManagerStartUseCase.Result;
import com.expressai.application.port.out.AccountSecurityNotifier;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.ManagerInvites;
import com.expressai.application.port.out.ManagerLinks;
import com.expressai.application.port.out.ManagerPool;
import com.expressai.application.port.out.ManagerPool.Line;
import com.expressai.application.port.out.ManagerStarts;
import com.expressai.application.port.out.ProcessedMessageStore;
import com.expressai.application.port.out.UserRepository;
import com.expressai.application.port.out.WhatsappGateway;
import com.expressai.application.port.out.WhatsappGateway.TemplateMessage;
import com.expressai.application.port.out.WhatsappTemplateGateway;
import com.expressai.application.port.out.WhatsappTemplateGateway.TemplateSummary;
import com.expressai.application.service.ManagerInviteService;
import com.expressai.application.service.ManagerLinkService;
import com.expressai.application.service.ManagerMessagesService;
import com.expressai.application.service.ManagerSetup;
import com.expressai.application.service.ManagerStartService;
import com.expressai.application.service.support.ManagerAllocation;
import com.expressai.application.service.support.ManagerNumber;
import com.expressai.application.service.support.ManagerWelcome;
import com.expressai.application.service.support.OwnerLines;
import com.expressai.application.service.support.OwnerThreadDelivery;
import com.expressai.domain.entity.User;
import com.expressai.domain.exception.AssistantConflictException;
import com.expressai.domain.exception.WhatsappSendException;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.Email;
import com.expressai.persistence.AbstractPostgresIntegrationTest;
import com.expressai.persistence.bot.BotRepositoryAdapter;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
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

/** The whole way in from the landing page, on the real tables. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({JdbcManagerStarts.class, JdbcManagerInvites.class, JdbcManagerLinks.class, JdbcManagerPool.class,
    BotRepositoryAdapter.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class ManagerStartIT extends AbstractPostgresIntegrationTest {
  private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");
  private static final String PHONE = "34600123456";
  private static final String OTHER = "34600123457";
  private static final String LINE = "start-pn";
  private static final String BASE = "https://app.test/";
  @Autowired JdbcTemplate db;
  @Autowired ManagerLinks root;
  @Autowired ManagerInvites invites;
  @Autowired ManagerStarts starts;
  @Autowired ManagerPool pool;
  @Autowired BotRepository bots;

  private final WhatsappGateway wa = mock(WhatsappGateway.class);
  private final WhatsappTemplateGateway templates = mock(WhatsappTemplateGateway.class);
  private final AccountSecurityNotifier mail = mock(AccountSecurityNotifier.class);
  private final Set<String> seen = new HashSet<>();
  private Instant now = NOW;
  private int messageId;
  private ManagerInviteService invitations;
  private ManagerStartService service;
  private ManagerMessagesService messages;

  @BeforeEach void seed() {
    clean();
    when(mail.available()).thenReturn(true);
    when(wa.sendTemplateClassified(any(), any(), any())).thenAnswer(i -> UUID.randomUUID().toString());
    approve("manager_welcome", "manager_start");
    var users = mock(UserRepository.class);
    when(users.findById(any())).thenAnswer(i -> find("id", i.<UserId>getArgument(0).value()));
    when(users.findByEmail(any())).thenAnswer(i -> find("email", i.<Email>getArgument(0).value()));
    var processed = mock(ProcessedMessageStore.class);
    when(processed.recordIfAbsent(anyString())).thenAnswer(i -> seen.add(i.getArgument(0)));
    var threads = mock(ConversationRepository.class);
    when(threads.save(any())).thenAnswer(i -> i.getArgument(0));
    var allocation = new ManagerAllocation(pool, mail, "ops@x.test", BASE);
    var number = new ManagerNumber("start-sales", "34999", "sales-waba", "start-assistant", allocation);
    var lines = new OwnerLines(root, number, bots, threads, () -> now, () -> "thread");
    var delivery = new OwnerThreadDelivery(threads, wa, processed, () -> "m", lines, number);
    var linking = new ManagerLinkService(number, root, bots, users, mail, null, null, delivery, () -> now, BASE);
    var welcome = new ManagerWelcome(templates, root, number, () -> now);
    invitations = new ManagerInviteService(invites, number, bots, welcome, delivery, linking, () -> now, BASE);
    service = new ManagerStartService(starts, invites, pool, allocation, number, root, bots, users,
        email -> users.findByEmail(email).orElseGet(() -> {
          db.update("INSERT INTO users (id,email,created_at,updated_at) VALUES (?,?,now(),now())",
              "start-" + email.value(), email.value());
          return users.findByEmail(email).orElseThrow();
        }), welcome, delivery, linking, () -> now, BASE);
    messages = new ManagerMessagesService(number, processed, root, linking, null, delivery, null, null, null,
        null, () -> now, invitations, new ManagerSetup(null, BASE), service);
  }

  private Optional<User> find(String column, String value) {
    return db.query("SELECT id,email FROM users WHERE " + column + "=?", (r, i) ->
        User.newSignup(UserId.of(r.getString(1)), Email.of(r.getString(2)), NOW), value).stream().findFirst();
  }

  private void approve(String... names) {
    when(templates.listTemplates(anyString())).thenReturn(java.util.Arrays.stream(names)
        .map(n -> new TemplateSummary("id", n, "APPROVED", "UTILITY", "es_ES")).toList());
  }

  @AfterEach void clean() {
    db.update("DELETE FROM manager_starts");
    db.update("DELETE FROM manager_invitation_sends");
    db.update("DELETE FROM manager_invitation_blocks");
    db.update("DELETE FROM users WHERE id LIKE 'start-%'");
    db.update("DELETE FROM manager_routes WHERE phone_id LIKE 'start-%'");
    db.update("DELETE FROM manager_link_intervals WHERE phone_id LIKE 'start-%'");
    db.update("DELETE FROM manager_additions");
    db.update("DELETE FROM manager_numbers WHERE phone_id LIKE 'start-%'");
  }

  private void add(String id, String digits) {
    var line = new Line(id, digits, "waba");
    pool.reserve(line);
    pool.publish(line, 1, null);
  }

  private void receive(String phone, String text, String action) {
    messages.receive(LINE, new Incoming("in-" + ++messageId, phone, text, null, action, null, now));
  }

  private List<String> buttons() {
    var sent = ArgumentCaptor.forClass(TemplateMessage.class);
    verify(wa, atLeastOnce()).sendTemplateClassified(any(), any(), sent.capture());
    return sent.getValue().quickReplyPayloads();
  }

  private String said() {
    var text = ArgumentCaptor.forClass(String.class);
    verify(wa, atLeastOnce()).sendText(eq(LINE), any(), text.capture());
    return text.getValue();
  }

  private String code(String email) {
    var subject = ArgumentCaptor.forClass(String.class);
    verify(mail, atLeastOnce()).send(eq(email), subject.capture(), contains("código"));
    return subject.getAllValues().stream().filter(s -> s.startsWith("ExpressAi: ")).reduce((a, b) -> b)
        .orElseThrow().substring("ExpressAi: ".length());
  }

  private Optional<ManagerLinks.Link> linked(String phone) {
    return root.on(LINE).byPhone(phone);
  }

  private int accounts() {
    return db.queryForObject("SELECT count(*) FROM users WHERE id LIKE 'start-%'", Integer.class);
  }

  private void refused(String code, Runnable work) {
    assertThatThrownBy(work::run).isInstanceOfSatisfying(AssistantConflictException.class,
        e -> assertThat(e.code()).isEqualTo(code));
  }

  @Test void phoneThenEmailThenCodeMakesTheAccount() {
    add(LINE, "34910000001");
    assertThat(service.start("+34 600-123-456", "v")).isEqualTo(Result.SENT);
    receive(PHONE, "hola", null);
    assertThat(said()).contains("Sí, empezar");
    var buttons = buttons();
    receive(PHONE, null, buttons.getFirst());
    assertThat(said()).contains("¿Cuál es tu email?");
    receive(PHONE, "no lo sé", null);
    assertThat(said()).contains("ana@negocio.com");
    receive(PHONE, "es Ana@Negocio.com, gracias", null);
    assertThat(said()).contains("ana@negocio.com");
    assertThat(accounts()).isZero();
    String code = code("ana@negocio.com");
    receive(PHONE, "ABCDE-FGH23", null);
    assertThat(said()).contains("no es el código");
    assertThat(linked(PHONE)).isEmpty();
    receive(PHONE, "aquí va: " + code.toLowerCase(java.util.Locale.ROOT), null);
    assertThat(linked(PHONE)).get().extracting(l -> l.userId().value()).isEqualTo("start-ana@negocio.com");
    assertThat(said()).contains("¿Cómo se llama tu negocio?");
    assertThat(pool.assigned(UserId.of("start-ana@negocio.com"))).get()
        .extracting(Line::phoneId).isEqualTo(LINE);
    assertThat(service.hasAccount("ANA@negocio.com")).isTrue();
    assertThat(db.queryForObject("SELECT count(*) FROM manager_starts", Integer.class)).isZero();
    // The same phone again is a customer: nothing is sent, and the page says what it would to anyone.
    clearInvocations(wa);
    now = NOW.plusSeconds(7200);
    assertThat(service.start(PHONE, "v")).isEqualTo(Result.WAITING);
    add("start-pn2", "34910000002");
    assertThat(service.start(PHONE, "v")).isEqualTo(Result.SENT);
    verify(wa, never()).sendTemplateClassified(any(), any(), any());
  }

  @Test void codesAreBoundToThePhoneExpireAndCanBeAskedAgain() {
    add(LINE, "34910000001");
    for (String phone : List.of(PHONE, OTHER)) {
      service.start(phone, "v");
      receive(phone, null, buttons().getFirst());
      receive(phone, "ana@negocio.com", null);
    }
    String others = code("ana@negocio.com");
    receive(PHONE, others, null);
    assertThat(linked(PHONE)).isEmpty();
    now = NOW.plusSeconds(901);
    receive(OTHER, others, null);
    assertThat(linked(OTHER)).isEmpty();
    // Pressed again, the button does not void a code already mailed.
    receive(OTHER, "tercera@negocio.com", null);
    receive(OTHER, null, buttons().getFirst());
    assertThat(said()).contains("Escribe aquí el código");
    assertThat(accounts()).isZero();
    receive(OTHER, "otra@negocio.com", null);
    receive(OTHER, code("otra@negocio.com"), null);
    assertThat(linked(OTHER)).isPresent();
    assertThat(accounts()).isEqualTo(1);
  }

  @Test void theSecondToFinishKeepsTheAccountAndWaitsForTheNextNumber() {
    add(LINE, "34910000001");
    service.start(PHONE, "v");
    String mine = buttons().getFirst();
    service.start(OTHER, "w");
    receive(OTHER, null, buttons().getFirst());
    receive(OTHER, "first@x.test", null);
    receive(OTHER, code("first@x.test"), null);
    receive(PHONE, null, mine);
    receive(PHONE, "second@x.test", null);
    receive(PHONE, code("second@x.test"), null);
    assertThat(said()).contains("Estamos preparando tu número");
    assertThat(linked(PHONE)).isEmpty();
    verify(mail).send(eq("ops@x.test"), anyString(), anyString());
    clearInvocations(wa);
    invitations.tick();
    verify(wa, never()).sendTemplateClassified(any(), any(), any());
    add("start-pn2", "34910000002");
    invitations.tick();
    verify(wa).sendTemplateClassified(eq("start-pn2"), any(), any());
  }

  @Test void withoutANumberOrApprovalVisitorsWaitInOrder() {
    assertThat(service.available()).isFalse();
    refused("manager_unavailable", () -> service.start(PHONE, "v"));
    add("start-full", "34910000009");
    db.update("INSERT INTO users (id,email,created_at,updated_at) VALUES ('start-a','a@x.test',now(),now())");
    pool.assign(UserId.of("start-a"), "start-full");
    db.update("INSERT INTO manager_invitation_blocks VALUES (?)",
        com.expressai.application.service.support.LinkTokens.sha256Hex("34600999999"));
    assertThat(service.start(PHONE, "v")).isEqualTo(Result.WAITING);
    assertThat(service.start("34600999999", "w")).isEqualTo(Result.WAITING);
    assertThat(service.start(PHONE, "v")).isEqualTo(Result.WAITING);
    assertThat(service.start(OTHER, "v")).isEqualTo(Result.WAITING);
    verify(mail, times(1)).send(eq("ops@x.test"), anyString(), anyString());
    approve("manager_welcome");
    add(LINE, "34910000001");
    service.tick();
    verify(wa, never()).sendTemplateClassified(any(), any(), any());
    approve("manager_start");
    service.tick();
    service.tick();
    verify(wa, times(1)).sendTemplateClassified(eq(LINE),
        eq(com.expressai.domain.valuetype.WhatsappJid.of(PHONE + "@s.whatsapp.net")), any());
    verify(wa, times(1)).sendTemplateClassified(any(), any(), any());
    now = NOW.plusSeconds(3601);
    service.tick();
    verify(wa, times(2)).sendTemplateClassified(any(), any(), any());
  }

  @Test void notMeBlocksAndNothingElseHappens() {
    add(LINE, "34910000001");
    service.start(PHONE, "v");
    receive(PHONE, null, buttons().getLast());
    assertThat(said()).contains("No volveremos");
    receive(PHONE, null, buttons().getFirst());
    now = NOW.plusSeconds(7200);
    clearInvocations(wa);
    assertThat(service.start(PHONE, "v")).isEqualTo(Result.SENT);
    verify(wa, never()).sendTemplateClassified(any(), any(), any());
  }

  @Test void limitsHold() {
    add(LINE, "34910000001");
    refused("manager_invalid_phone", () -> service.start("abc", "x"));
    service.start(PHONE, "v0");
    service.start(PHONE, "v0");
    verify(wa, times(1)).sendTemplateClassified(any(), any(), any());
    for (int i = 1; i <= 4; i++) {
      now = now.plusSeconds(3601);
      assertThat(service.start(PHONE, "v" + i)).isEqualTo(Result.SENT);
    }
    verify(wa, times(5)).sendTemplateClassified(any(), any(), any());
    now = now.plusSeconds(3601);
    refused("manager_phone_limit", () -> service.start(PHONE, "v9"));
    for (int i = 0; i < 5; i++) service.start("3461111111" + i, "same");
    refused("manager_start_busy", () -> service.start("34611111119", "same"));
    for (int i = 0; i < 40; i++) service.start("346222222" + (10 + i), "a" + i);
    refused("manager_start_busy", () -> service.start("34633333333", "last"));
  }

  @Test void anotherBotOnThatLineIsNotAnsweredForEver() {
    add(LINE, "34910000001");
    service.start(PHONE, "v");
    for (int i = 0; i < 10; i++) receive(PHONE, "Gracias por contactar", null);
    verify(wa, times(3)).sendText(eq(LINE), any(), anyString());
    receive(PHONE, null, buttons().getFirst());
    for (int i = 0; i < 40; i++) receive(PHONE, "Gracias por contactar", null);
    verify(wa, times(30)).sendText(eq(LINE), any(), anyString());
  }

  @Test void refusalsAndFailedMailCanBeTriedAgain() {
    add(LINE, "34910000001");
    when(wa.sendTemplateClassified(any(), any(), any()))
        .thenThrow(new WhatsappSendException(400, 131026, "refused", null)).thenReturn("ok", "late");
    assertThat(service.start(PHONE, "v")).isEqualTo(Result.FAILED);
    assertThat(service.start(PHONE, "v")).isEqualTo(Result.SENT);
    messages.deliveryFailed(LINE, "ok", "131042: No payment");
    assertThat(service.start(PHONE, "v")).isEqualTo(Result.SENT);
    receive(PHONE, null, buttons().getFirst());
    doThrow(new IllegalStateException()).when(mail).send(eq("ana@x.test"), anyString(), anyString());
    receive(PHONE, "ana@x.test", null);
    assertThat(said()).contains("No hemos podido enviar");
    receive(PHONE, "ABCDE-FGH23", null);
    assertThat(said()).contains("Escribe tu email");
  }

  @Test void aPhoneOverItsLimitDoesNotHoldTheQueueNorTheChat() {
    add("start-full", "34910000009");
    db.update("INSERT INTO users (id,email,created_at,updated_at) VALUES ('start-a','a@x.test',now(),now())");
    pool.assign(UserId.of("start-a"), "start-full");
    service.start(PHONE, "v");
    service.start(OTHER, "v");
    spend(PHONE, 5);
    add(LINE, "34910000001");
    service.tick();
    verify(wa).sendTemplateClassified(any(),
        eq(com.expressai.domain.valuetype.WhatsappJid.of(OTHER + "@s.whatsapp.net")), any());
    spend(OTHER, 4);
    receive(OTHER, null, buttons().getFirst());
    receive(OTHER, "ana@x.test", null);
    pool.assign(find("email", "a@x.test").map(u -> {
      db.update("INSERT INTO users (id,email,created_at,updated_at) VALUES ('start-b','b@x.test',now(),now())");
      return UserId.of("start-b");
    }).orElseThrow(), LINE);
    receive(OTHER, code("ana@x.test"), null);
    assertThat(said()).contains("Termina desde el panel");
  }

  private void spend(String phone, int sends) {
    for (int i = 0; i < sends; i++) {
      db.update("INSERT INTO manager_invitation_sends(invitation_id,phone_hash,phone_id,token_hash,"
          + "opted_in_at,claimed_at) VALUES (?,?,'x',?,?,?)", 900000L + ++messageId,
          com.expressai.application.service.support.LinkTokens.sha256Hex(phone), UUID.randomUUID().toString(),
          java.sql.Timestamp.from(now), java.sql.Timestamp.from(now));
    }
  }

  @Test void anAccountAlreadyRunningIsNotTakenOver() {
    add(LINE, "34910000001");
    db.update("INSERT INTO users (id,email,created_at,updated_at) VALUES ('start-old','old@x.test',now(),now())");
    db.update("INSERT INTO bots (id,user_id,name,personality,created_at,updated_at)"
        + " VALUES ('start-old','start-old','Bot','p',now(),now())");
    service.start(PHONE, "v");
    receive(PHONE, null, buttons().getFirst());
    receive(PHONE, "old@x.test", null);
    receive(PHONE, code("old@x.test"), null);
    assertThat(said()).contains("ya tiene una cuenta");
    assertThat(linked(PHONE)).isEmpty();
    assertThat(pool.free()).isPresent();
  }
}
