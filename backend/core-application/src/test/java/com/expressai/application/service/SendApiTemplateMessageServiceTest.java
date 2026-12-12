package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.SendApiTemplateMessageUseCase.Command;
import com.expressai.application.port.in.SendApiTemplateMessageUseCase.QuickReply;
import com.expressai.application.port.in.SendApiTemplateMessageUseCase.Result;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.IdempotencyStore;
import com.expressai.application.port.out.JsonCodec;
import com.expressai.application.port.out.KeyHasher;
import com.expressai.application.port.out.WhatsappGateway;
import com.expressai.application.port.out.WhatsappGateway.TemplateMessage;
import com.expressai.application.port.out.WhatsappTemplateGateway;
import com.expressai.application.port.out.WhatsappTemplateGateway.TemplateSummary;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.exception.CapabilityNotProvisionedException;
import com.expressai.domain.exception.TemplateMessageException;
import com.expressai.domain.exception.TemplateMessageException.Code;
import com.expressai.domain.exception.WhatsappSendException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class SendApiTemplateMessageServiceTest {

  private static final Instant NOW = Instant.parse("2026-10-20T08:00:00Z");
  private static final BotId BOT_ID = BotId.of("bot-1");
  private static final String TEMPLATE = "fl_visit_request";
  private static final String OTP_TEMPLATE = "fl_login_code";

  @Mock private BotRepository bots;
  @Mock private WhatsappGateway whatsapp;
  @Mock private WhatsappTemplateGateway templates;
  @Mock private Clock clock;

  private FakeIdempotencyStore store;
  private SendApiTemplateMessageService service;
  private Bot bot;

  @BeforeEach
  void setUp() {
    store = new FakeIdempotencyStore();
    when(clock.now()).thenReturn(NOW);
    bot = Bot.create(BOT_ID, UserId.of("u-1"), "Demoshop", "p", NOW.minusSeconds(86400));
    bot.attachWhatsappPhoneNumber("PNID_1", "+34999", NOW.minusSeconds(86400));
    bot.setWhatsappBusinessAccountId("WABA_1", NOW.minusSeconds(86400));
    bot.setCapabilities(List.of(Bot.CAPABILITY_INTEGRATIONS), NOW.minusSeconds(86400));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(templates.listTemplates("WABA_1")).thenReturn(List.of(
        summary(TEMPLATE, "APPROVED", "es", 5, List.of("Aceptar", "Rechazar"), null),
        summary("fl_visit_invite", "APPROVED", "es", 2, List.of(), null),
        otpSummary(OTP_TEMPLATE)));
    when(whatsapp.sendTemplateClassified(anyString(), any(), any())).thenReturn("wamid.OUT1");
    service = new SendApiTemplateMessageService(
        bots, whatsapp, templates, store, sha256(), map -> map.toString(), clock, 20);
  }

  // ---- happy path ---------------------------------------------------------------------

  @Test
  void sendsTheTemplateFromTheBotNumberWithPayloadsInButtonOrder() {
    Result result = service.send(BOT_ID, request("key-1"));

    assertThat(result).isEqualTo(new Result("wamid.OUT1", "sent"));
    ArgumentCaptor<TemplateMessage> sent = ArgumentCaptor.forClass(TemplateMessage.class);
    verify(whatsapp).sendTemplateClassified(eq("PNID_1"), any(), sent.capture());
    assertThat(sent.getValue().name()).isEqualTo(TEMPLATE);
    assertThat(sent.getValue().languageCode()).isEqualTo("es");
    assertThat(sent.getValue().bodyParams()).containsExactly("María", "82.5", "Benihome", "mar", "K7QD2M");
    assertThat(sent.getValue().quickReplyPayloads()).containsExactly("accept:K7QD2M", "decline:K7QD2M");
  }

  @Test
  void aTemplateWithoutButtonsSendsWithoutQuickReplies() {
    Command command = new Command("key-2", "+34611222333", "fl_visit_invite", "es",
        List.of("María", "Benihome"), null);
    assertThat(service.send(BOT_ID, command).status()).isEqualTo("sent");
  }

  @Test
  void quickRepliesMayBeOmittedOnAButtonTemplate() {
    Command command = new Command("key-3", "+34611222333", TEMPLATE, "es",
        List.of("a", "b", "c", "d", "e"), List.of());
    assertThat(service.send(BOT_ID, command).status()).isEqualTo("sent");
  }

  @Test
  void theTemplateListIsCachedBetweenSends() {
    service.send(BOT_ID, request("key-a"));
    service.send(BOT_ID, request("key-b"));
    verify(templates, times(1)).listTemplates("WABA_1");
  }

  @Test
  void aJustApprovedTemplateIsPickedUpAfterTheMissRefreshWindow() {
    when(templates.listTemplates("WABA_1")).thenReturn(List.of());
    assertThatCode(() -> service.send(BOT_ID, request("k1"))).isInstanceOf(TemplateMessageException.class);
    when(clock.now()).thenReturn(NOW.plusSeconds(31));
    when(templates.listTemplates("WABA_1")).thenReturn(List.of(
        summary(TEMPLATE, "APPROVED", "es", 5, List.of("Aceptar", "Rechazar"), null)));
    assertThat(service.send(BOT_ID, request("k2")).status()).isEqualTo("sent");
  }

  // ---- idempotency --------------------------------------------------------------------

  @Test
  void theSameKeyAndBodyReplaysTheFirstResponseWithoutSendingAgain() {
    Result first = service.send(BOT_ID, request("dup"));
    Result second = service.send(BOT_ID, request("dup"));

    assertThat(second).isEqualTo(first);
    verify(whatsapp, times(1)).sendTemplateClassified(anyString(), any(), any());
  }

  @Test
  void theSameKeyWithADifferentBodyIsRejected() {
    service.send(BOT_ID, request("dup"));
    Command changed = new Command("dup", "+34611222333", TEMPLATE, "es",
        List.of("OTRO", "82.5", "Benihome", "mar", "K7QD2M"), replies());

    assertCode(() -> service.send(BOT_ID, changed), Code.IDEMPOTENCY_KEY_REUSE);
    verify(whatsapp, times(1)).sendTemplateClassified(anyString(), any(), any());
  }

  @Test
  void theSameKeyOnAnotherRecipientIsAMismatch() {
    service.send(BOT_ID, request("dup"));
    Command other = new Command("dup", "+34699000111", TEMPLATE, "es",
        List.of("María", "82.5", "Benihome", "mar", "K7QD2M"), replies());
    assertCode(() -> service.send(BOT_ID, other), Code.IDEMPOTENCY_KEY_REUSE);
  }

  @Test
  void aRequestWhileAnIdenticalOneIsStuckInProgressAnswersUnavailableAndNeverSends() {
    store.claim(BOT_ID, "stuck", fingerprintOf(request("stuck")), NOW);

    assertCode(() -> service.send(BOT_ID, request("stuck")), Code.UNAVAILABLE);
    verify(whatsapp, never()).sendTemplateClassified(anyString(), any(), any());
  }

  @Test
  void concurrentDuplicatesSendExactlyOnceAndAllGetTheSameBody() throws Exception {
    AtomicInteger sends = new AtomicInteger();
    when(whatsapp.sendTemplateClassified(anyString(), any(), any())).thenAnswer(call -> {
      sends.incrementAndGet();
      Thread.sleep(40);
      return "wamid.ONCE";
    });
    int threads = 16;
    ExecutorService pool = Executors.newFixedThreadPool(threads);
    CountDownLatch go = new CountDownLatch(1);
    List<Future<Result>> futures = new ArrayList<>();
    for (int i = 0; i < threads; i++) {
      futures.add(pool.submit(() -> {
        go.await();
        return service.send(BOT_ID, request("race"));
      }));
    }
    go.countDown();
    for (Future<Result> future : futures) {
      assertThat(future.get()).isEqualTo(new Result("wamid.ONCE", "sent"));
    }
    pool.shutdown();
    assertThat(sends.get()).isEqualTo(1);
  }

  @Test
  void aFailedSendReleasesTheKeySoTheRetrySends() {
    when(whatsapp.sendTemplateClassified(anyString(), any(), any()))
        .thenThrow(new WhatsappSendException(503, null, "x", null))
        .thenReturn("wamid.RETRY");

    assertCode(() -> service.send(BOT_ID, request("retry")), Code.UNAVAILABLE);
    assertThat(service.send(BOT_ID, request("retry")).id()).isEqualTo("wamid.RETRY");
  }

  @Test
  void aTransportFailureKeepsTheClaimBecauseTheOutcomeIsUnknown() {
    when(whatsapp.sendTemplateClassified(anyString(), any(), any()))
        .thenThrow(new WhatsappSendException(0, null, "timeout", null));

    assertCode(() -> service.send(BOT_ID, request("limbo")), Code.UNAVAILABLE);
    assertThat(store.rows).containsKey("bot-1|limbo");
    assertCode(() -> service.send(BOT_ID, request("limbo")), Code.UNAVAILABLE);
    verify(whatsapp, times(1)).sendTemplateClassified(anyString(), any(), any());
  }

  @Test
  void aValidationFailureDoesNotLeaveAClaimBehind() {
    Command bad = new Command("v", "+34611222333", TEMPLATE, "es", List.of("only-one"), replies());
    assertCode(() -> service.send(BOT_ID, bad), Code.INVALID_PARAMS);
    assertThat(store.rows).isEmpty();
  }

  // ---- request validation --------------------------------------------------------------

  @Test
  void aBotWithoutIntegrationsIsForbidden() {
    bot.setCapabilities(List.of(), NOW);
    assertThatThrownBy(() -> service.send(BOT_ID, request("k")))
        .isInstanceOf(CapabilityNotProvisionedException.class);
    verify(whatsapp, never()).sendTemplateClassified(anyString(), any(), any());
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "   "})
  void aBlankIdempotencyKeyIsRejected(String key) {
    assertCode(() -> service.send(BOT_ID, request(key)), Code.INVALID_PARAMS);
  }

  @Test
  void aMissingIdempotencyKeyIsRejected() {
    assertCode(() -> service.send(BOT_ID, request(null)), Code.INVALID_PARAMS);
  }

  @Test
  void anOverlongIdempotencyKeyIsRejected() {
    assertCode(() -> service.send(BOT_ID, request("k".repeat(129))), Code.INVALID_PARAMS);
  }

  @ParameterizedTest
  @ValueSource(strings = {"34611222333", "+0611222333", "+34 611 222 333", "not-a-number", "+1", ""})
  void aRecipientThatIsNotE164IsInvalid(String to) {
    Command c = new Command("k", to, TEMPLATE, "es", List.of("a", "b", "c", "d", "e"), replies());
    assertCode(() -> service.send(BOT_ID, c), Code.INVALID_RECIPIENT);
    verify(whatsapp, never()).sendTemplateClassified(anyString(), any(), any());
  }

  @Test
  void aNullRecipientIsInvalid() {
    Command c = new Command("k", null, TEMPLATE, "es", List.of(), List.of());
    assertCode(() -> service.send(BOT_ID, c), Code.INVALID_RECIPIENT);
  }

  @Test
  void aBlankTemplateNameIsInvalid() {
    assertCode(() -> service.send(BOT_ID,
        new Command("k", "+34611222333", " ", "es", List.of(), List.of())), Code.INVALID_PARAMS);
  }

  @Test
  void aBlankLanguageIsInvalid() {
    assertCode(() -> service.send(BOT_ID,
        new Command("k", "+34611222333", TEMPLATE, null, List.of(), List.of())), Code.INVALID_PARAMS);
  }

  @Test
  void aNullBodyParamIsInvalid() {
    List<String> params = new ArrayList<>(List.of("a", "b", "c", "d"));
    params.add(null);
    assertCode(() -> service.send(BOT_ID,
        new Command("k", "+34611222333", TEMPLATE, "es", params, replies())), Code.INVALID_PARAMS);
  }

  @Test
  void aBlankBodyParamIsInvalid() {
    assertCode(() -> service.send(BOT_ID, new Command("k", "+34611222333", TEMPLATE, "es",
        List.of("a", "b", "c", "d", " "), replies())), Code.INVALID_PARAMS);
  }

  @Test
  void aNullQuickReplyEntryIsInvalid() {
    List<QuickReply> list = new ArrayList<>();
    list.add(null);
    assertCode(() -> service.send(BOT_ID, new Command("k", "+34611222333", TEMPLATE, "es",
        List.of("a", "b", "c", "d", "e"), list)), Code.INVALID_PARAMS);
  }

  @Test
  void aQuickReplyWithoutTitleIsInvalid() {
    assertCode(() -> service.send(BOT_ID, withReplies(new QuickReply("", "p"), new QuickReply("Rechazar", "p"))),
        Code.INVALID_PARAMS);
  }

  @Test
  void aQuickReplyWithoutPayloadIsInvalid() {
    assertCode(() -> service.send(BOT_ID, withReplies(new QuickReply("Aceptar", null), new QuickReply("Rechazar", "p"))),
        Code.INVALID_PARAMS);
  }

  @Test
  void aQuickReplyPayloadOverTheLimitIsInvalid() {
    assertCode(() -> service.send(BOT_ID,
        withReplies(new QuickReply("Aceptar", "x".repeat(257)), new QuickReply("Rechazar", "p"))),
        Code.INVALID_PARAMS);
  }

  // ---- template checks -----------------------------------------------------------------

  @Test
  void anUnknownTemplateIsNotFound() {
    Command c = new Command("k", "+34611222333", "nope", "es", List.of(), List.of());
    assertCode(() -> service.send(BOT_ID, c), Code.TEMPLATE_NOT_FOUND);
    verify(whatsapp, never()).sendTemplateClassified(anyString(), any(), any());
  }

  @ParameterizedTest
  @ValueSource(strings = {"PENDING", "REJECTED", "PAUSED", "DISABLED"})
  void aTemplateThatIsNotApprovedIsNotFound(String status) {
    when(templates.listTemplates("WABA_1")).thenReturn(List.of(
        summary(TEMPLATE, status, "es", 5, List.of("Aceptar", "Rechazar"), null)));
    assertCode(() -> service.send(BOT_ID, request("k")), Code.TEMPLATE_NOT_FOUND);
  }

  @Test
  void aTemplateInAnotherLanguageIsNotFound() {
    Command c = new Command("k", "+34611222333", TEMPLATE, "en", List.of("a", "b", "c", "d", "e"), replies());
    assertCode(() -> service.send(BOT_ID, c), Code.TEMPLATE_NOT_FOUND);
  }

  @Test
  void tooFewBodyParamsIsInvalid() {
    assertCode(() -> service.send(BOT_ID, new Command("k", "+34611222333", TEMPLATE, "es",
        List.of("a", "b", "c", "d"), replies())), Code.INVALID_PARAMS);
  }

  @Test
  void tooManyBodyParamsIsInvalid() {
    assertCode(() -> service.send(BOT_ID, new Command("k", "+34611222333", TEMPLATE, "es",
        List.of("a", "b", "c", "d", "e", "f"), replies())), Code.INVALID_PARAMS);
  }

  @Test
  void aButtonCountMismatchIsInvalid() {
    assertCode(() -> service.send(BOT_ID, withReplies(new QuickReply("Aceptar", "a"))), Code.INVALID_PARAMS);
  }

  @Test
  void aButtonTitleMismatchIsInvalid() {
    assertCode(() -> service.send(BOT_ID,
        withReplies(new QuickReply("Aceptar", "a"), new QuickReply("Cancelar", "b"))), Code.INVALID_PARAMS);
  }

  @Test
  void quickRepliesOnATemplateWithoutButtonsAreInvalid() {
    Command c = new Command("k", "+34611222333", "fl_visit_invite", "es",
        List.of("María", "Benihome"), List.of(new QuickReply("Aceptar", "a")));
    assertCode(() -> service.send(BOT_ID, c), Code.INVALID_PARAMS);
  }

  @Test
  void aTemplateWithATextHeaderVariableIsRefused() {
    when(templates.listTemplates("WABA_1")).thenReturn(List.of(
        new TemplateSummary("1", "hdr", "APPROVED", "UTILITY", "es", 1, 1, "x", List.of(), -1,
            "h {{1}}", null, List.of(), "TEXT")));
    assertCode(() -> service.send(BOT_ID,
        new Command("k", "+34611222333", "hdr", "es", List.of("a"), List.of())), Code.INVALID_PARAMS);
  }

  @Test
  void anUnreadableTemplateListIsTemporary() {
    when(templates.listTemplates("WABA_1")).thenThrow(new IllegalStateException("graph down"));
    assertCode(() -> service.send(BOT_ID, request("k")), Code.UNAVAILABLE);
  }

  @Test
  void aBotWithoutANumberIsUnavailable() {
    Bot bare = Bot.create(BotId.of("bare"), UserId.of("u"), "B", "p", NOW);
    bare.setCapabilities(List.of(Bot.CAPABILITY_INTEGRATIONS), NOW);
    when(bots.findById(BotId.of("bare"))).thenReturn(Optional.of(bare));
    assertCode(() -> service.send(BotId.of("bare"), request("k")), Code.UNAVAILABLE);
  }

  // ---- Meta refusals -------------------------------------------------------------------

  @ParameterizedTest
  @ValueSource(ints = {131026, 131021})
  void metaSaysTheNumberCannotReceiveWhatsapp(int meta) {
    assertMeta(400, meta, Code.INVALID_RECIPIENT);
  }

  @Test
  void metaSaysTheTemplateIsMissing() {
    assertMeta(404, 132001, Code.TEMPLATE_NOT_FOUND);
  }

  @ParameterizedTest
  @ValueSource(ints = {132000, 132012, 132015, 131008})
  void metaSaysTheParametersAreWrong(int meta) {
    assertMeta(400, meta, Code.INVALID_PARAMS);
  }

  @ParameterizedTest
  @ValueSource(ints = {130429, 131056, 80007})
  void metaRateLimitsAreRetryable429(int meta) {
    assertMeta(429, meta, Code.RATE_LIMITED);
    assertThat(Code.RATE_LIMITED.status()).isEqualTo(429);
  }

  @Test
  void anExpiredPlatformTokenIsATemporaryFailureNotACallerError() {
    assertMeta(401, 190, Code.UNAVAILABLE);
  }

  @ParameterizedTest
  @ValueSource(ints = {500, 502, 503})
  void metaBeingDownIsUnavailable(int status) {
    when(whatsapp.sendTemplateClassified(anyString(), any(), any()))
        .thenThrow(new WhatsappSendException(status, null, "x", null));
    assertCode(() -> service.send(BOT_ID, request("k" + status)), Code.UNAVAILABLE);
  }

  @Test
  void anUnknownMetaCodeIsTemporaryRatherThanPermanent() {
    assertMeta(400, 99999, Code.UNAVAILABLE);
  }

  @Test
  void aMissingMessageIdIsNeverReportedAsSent() {
    when(whatsapp.sendTemplateClassified(anyString(), any(), any())).thenReturn(null);
    assertCode(() -> service.send(BOT_ID, request("k")), Code.UNAVAILABLE);
    assertThat(store.rows).isEmpty();
  }

  @Test
  void aBlankMessageIdIsNeverReportedAsSent() {
    when(whatsapp.sendTemplateClassified(anyString(), any(), any())).thenReturn(" ");
    assertCode(() -> service.send(BOT_ID, request("k")), Code.UNAVAILABLE);
  }

  // ---- one-time-code (Authentication) templates ---------------------------------------

  @Test
  void aCodeTemplateIsSentWithTheCodeInTheBodyAndInTheCopyCodeButton() {
    Result result = service.send(BOT_ID, otp("otp-1", List.of("483920"), List.of("483920")));

    assertThat(result).isEqualTo(new Result("wamid.OUT1", "sent"));
    ArgumentCaptor<TemplateMessage> sent = ArgumentCaptor.forClass(TemplateMessage.class);
    verify(whatsapp).sendTemplateClassified(eq("PNID_1"), any(), sent.capture());
    assertThat(sent.getValue().bodyParams()).containsExactly("483920");
    assertThat(sent.getValue().buttonParams()).containsExactly("483920");
    assertThat(sent.getValue().quickReplyPayloads()).isEmpty();
  }

  @Test
  void aCodeTemplateWithoutTheButtonParameterIsInvalid() {
    assertCode(() -> service.send(BOT_ID, otp("otp-2", List.of("483920"), List.of())), Code.INVALID_PARAMS);
    verify(whatsapp, never()).sendTemplateClassified(anyString(), any(), any());
  }

  @Test
  void aButtonCodeThatDiffersFromTheBodyCodeIsInvalid() {
    assertCode(() -> service.send(BOT_ID, otp("otp-3", List.of("483920"), List.of("111111"))), Code.INVALID_PARAMS);
    verify(whatsapp, never()).sendTemplateClassified(anyString(), any(), any());
  }

  @Test
  void moreThanOneButtonParameterIsInvalid() {
    assertCode(() -> service.send(BOT_ID, otp("otp-4", List.of("483920"), List.of("483920", "483920"))),
        Code.INVALID_PARAMS);
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "  "})
  void aBlankButtonParameterIsInvalid(String blank) {
    assertCode(() -> service.send(BOT_ID, otp("otp-5", List.of("483920"), List.of(blank))), Code.INVALID_PARAMS);
  }

  @Test
  void aNullButtonParameterIsInvalid() {
    List<String> params = new ArrayList<>();
    params.add(null);
    assertCode(() -> service.send(BOT_ID, otp("otp-6", List.of("483920"), params)), Code.INVALID_PARAMS);
  }

  @Test
  void aButtonParameterOverMetasLimitIsInvalid() {
    String longCode = "1".repeat(16);
    assertCode(() -> service.send(BOT_ID, otp("otp-7", List.of(longCode), List.of(longCode))), Code.INVALID_PARAMS);
  }

  @Test
  void quickRepliesOnACodeTemplateAreInvalid() {
    Command command = new Command("otp-8", "+34611222333", OTP_TEMPLATE, "es_ES",
        List.of("483920"), List.of(new QuickReply("Aceptar", "a")), List.of("483920"));
    assertCode(() -> service.send(BOT_ID, command), Code.INVALID_PARAMS);
  }

  @Test
  void aButtonParameterOnATemplateWithoutACodeButtonIsInvalid() {
    Command command = new Command("otp-9", "+34611222333", "fl_visit_invite", "es",
        List.of("María", "Benihome"), List.of(), List.of("483920"));
    assertCode(() -> service.send(BOT_ID, command), Code.INVALID_PARAMS);
    verify(whatsapp, never()).sendTemplateClassified(anyString(), any(), any());
  }

  @Test
  void aCodeTemplateWithTwoBodyParametersIsInvalid() {
    assertCode(() -> service.send(BOT_ID, otp("otp-10", List.of("483920", "10"), List.of("483920"))),
        Code.INVALID_PARAMS);
  }

  @Test
  void theSameKeyWithAnotherCodeIsAMismatchNotAReplay() {
    service.send(BOT_ID, otp("otp-11", List.of("483920"), List.of("483920")));
    assertCode(() -> service.send(BOT_ID, otp("otp-11", List.of("111111"), List.of("111111"))),
        Code.IDEMPOTENCY_KEY_REUSE);
  }

  @Test
  void aRetryOfTheSameCodeRequestReplaysWithoutSendingAgain() {
    service.send(BOT_ID, otp("otp-12", List.of("483920"), List.of("483920")));
    assertThat(service.send(BOT_ID, otp("otp-12", List.of("483920"), List.of("483920"))).id())
        .isEqualTo("wamid.OUT1");
    verify(whatsapp, times(1)).sendTemplateClassified(anyString(), any(), any());
  }

  // ---- helpers -------------------------------------------------------------------------

  private static Command otp(String key, List<String> body, List<String> button) {
    return new Command(key, "+34611222333", OTP_TEMPLATE, "es_ES", body, List.of(), button);
  }

  private static TemplateSummary otpSummary(String name) {
    return new TemplateSummary("id-" + name, name, "APPROVED", "AUTHENTICATION", "es_ES", 0, 1,
        "{{1}} es tu código de verificación.", List.of(), -1, null, null, List.of(), null, true);
  }

  private void assertMeta(int http, int meta, Code expected) {
    when(whatsapp.sendTemplateClassified(anyString(), any(), any()))
        .thenThrow(new WhatsappSendException(http, meta, "x", null));
    assertCode(() -> service.send(BOT_ID, request("m" + meta)), expected);
  }

  private static void assertCode(org.assertj.core.api.ThrowableAssert.ThrowingCallable call, Code code) {
    assertThatThrownBy(call).isInstanceOfSatisfying(
        TemplateMessageException.class, e -> assertThat(e.code()).isEqualTo(code));
  }

  private static org.assertj.core.api.AbstractThrowableAssert<?, ? extends Throwable> assertThatCode(
      org.assertj.core.api.ThrowableAssert.ThrowingCallable call) {
    return assertThatThrownBy(call);
  }

  private static List<QuickReply> replies() {
    return List.of(new QuickReply("Aceptar", "accept:K7QD2M"), new QuickReply("Rechazar", "decline:K7QD2M"));
  }

  private static Command request(String key) {
    return new Command(key, "+34611222333", TEMPLATE, "es",
        List.of("María", "82.5", "Benihome", "mar", "K7QD2M"), replies());
  }

  private static Command withReplies(QuickReply... replies) {
    return new Command("k", "+34611222333", TEMPLATE, "es",
        List.of("a", "b", "c", "d", "e"), List.of(replies));
  }

  private static TemplateSummary summary(
      String name, String status, String language, int bodyParams, List<String> buttons, String header) {
    return new TemplateSummary("id-" + name, name, status, "UTILITY", language, 0, bodyParams,
        "body", buttons, -1, header, null, List.of(), null);
  }

  private String fingerprintOf(Command command) {
    // Same canonical form as the service: only needed to pre-seed a matching in-progress claim.
    Map<String, Object> canonical = new java.util.LinkedHashMap<>();
    canonical.put("to", command.to());
    canonical.put("template", command.template());
    canonical.put("language", command.language());
    canonical.put("body_params", command.bodyParams());
    List<Map<String, Object>> list = new ArrayList<>();
    for (QuickReply q : command.quickReplies()) {
      Map<String, Object> entry = new java.util.LinkedHashMap<>();
      entry.put("title", q.title());
      entry.put("payload", q.payload());
      list.add(entry);
    }
    canonical.put("quick_replies", list);
    return sha256().sha256Hex(canonical.toString());
  }

  private static KeyHasher sha256() {
    return raw -> {
      try {
        return HexFormat.of().formatHex(
            MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8)));
      } catch (java.security.NoSuchAlgorithmException e) {
        throw new IllegalStateException(e);
      }
    };
  }

  /** Same contract as the JDBC adapter: an atomic claim keyed by (bot, key). */
  private static final class FakeIdempotencyStore implements IdempotencyStore {
    final ConcurrentHashMap<String, String[]> rows = new ConcurrentHashMap<>();

    @Override
    public Claim claim(BotId botId, String key, String fingerprint, Instant now) {
      String id = botId.value() + "|" + key;
      String[] fresh = {fingerprint, null};
      String[] existing = rows.putIfAbsent(id, fresh);
      if (existing == null) {
        return new Claim(Outcome.CLAIMED, null);
      }
      if (!existing[0].equals(fingerprint)) {
        return new Claim(Outcome.MISMATCH, null);
      }
      return existing[1] == null ? new Claim(Outcome.IN_PROGRESS, null)
          : new Claim(Outcome.REPLAY, existing[1]);
    }

    @Override
    public void complete(BotId botId, String key, String responseId) {
      rows.get(botId.value() + "|" + key)[1] = responseId;
    }

    @Override
    public void release(BotId botId, String key) {
      rows.computeIfPresent(botId.value() + "|" + key, (k, v) -> v[1] == null ? null : v);
    }
  }
}
