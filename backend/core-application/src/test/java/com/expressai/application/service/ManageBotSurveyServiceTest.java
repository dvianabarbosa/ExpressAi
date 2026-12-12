package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.ManageBotSurveyUseCase.Command;
import com.expressai.application.port.in.ManageBotSurveyUseCase.Query;
import com.expressai.application.port.in.ManageBotSurveyUseCase.SurveyCommand;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.WhatsappCommandGateway;
import com.expressai.application.port.out.WhatsappFlowGateway;
import com.expressai.application.port.out.WhatsappFlowGateway.PublishSurveyFlowCommand;
import com.expressai.application.port.out.WhatsappFlowGateway.PublishedFlow;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.exception.BotOwnershipException;
import com.expressai.domain.exception.CapabilityNotProvisionedException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.SurveyQuestion;
import com.expressai.domain.valuetype.SurveySettings;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class ManageBotSurveyServiceTest {

  private static final Instant NOW = Instant.parse("2026-07-02T08:00:00Z");
  private static final BotId BOT_ID = BotId.of("b_1");
  private static final UserId OWNER = UserId.of("u_1");

  private BotRepository bots;
  private WhatsappFlowGateway flows;
  private WhatsappCommandGateway commands;
  private IdGenerator ids;
  private ManageBotSurveyService service;

  @BeforeEach
  void setUp() {
    bots = mock(BotRepository.class);
    flows = mock(WhatsappFlowGateway.class);
    commands = mock(WhatsappCommandGateway.class);
    ids = mock(IdGenerator.class);
    when(ids.newId()).thenReturn("sv-1", "sv-2");
    service = new ManageBotSurveyService(bots, flows, commands, ids, () -> NOW);
  }

  private Bot surveyBot() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Casa Ejemplo", "friendly", NOW.minusSeconds(3600));
    bot.setCapabilities(List.of(Bot.CAPABILITY_SURVEYS), NOW.minusSeconds(3600));
    bot.setWhatsappBusinessAccountId("WABA_1", NOW.minusSeconds(3600));
    return bot;
  }

  private static SurveySettings draft(boolean enabled, List<SurveyQuestion> questions) {
    return new SurveySettings(
        "pending", "Encuesta producto", enabled, "/opinion", "Empezar", null, "Cuéntanos",
        null, null, questions);
  }

  private static List<SurveyQuestion> twoQuestions() {
    return List.of(
        new SurveyQuestion("¿Cómo valoras el servicio?", SurveyQuestion.Type.SINGLE_CHOICE, true,
            List.of("Muy bueno", "Normal", "Malo")),
        new SurveyQuestion("¿Algo que mejorar?", SurveyQuestion.Type.TEXT, false, null));
  }

  @Test
  void createWithQuestionsPublishesFlowAndAssignsAnId() {
    Bot bot = surveyBot();
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(bots.save(any())).thenAnswer(i -> i.getArgument(0));
    when(flows.publishSurveyFlow(any())).thenReturn(new PublishedFlow("FLOW_9", "SURVEY"));

    SurveySettings saved = service.create(new Command(OWNER, BOT_ID, draft(true, twoQuestions())));

    ArgumentCaptor<PublishSurveyFlowCommand> captor =
        ArgumentCaptor.forClass(PublishSurveyFlowCommand.class);
    verify(flows).publishSurveyFlow(captor.capture());
    assertThat(captor.getValue().wabaId()).isEqualTo("WABA_1");
    assertThat(captor.getValue().questions()).hasSize(2);
    assertThat(saved.id()).isEqualTo("sv-1");
    assertThat(saved.flowId()).isEqualTo("FLOW_9");
    assertThat(saved.ready()).isTrue();
    assertThat(bot.surveys()).hasSize(1);
    verify(bots).save(bot);
  }

  @Test
  void secondSurveyWithADifferentTriggerCoexists() {
    Bot bot = surveyBot();
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(bots.save(any())).thenAnswer(i -> i.getArgument(0));
    when(flows.publishSurveyFlow(any()))
        .thenReturn(new PublishedFlow("FLOW_1", "SURVEY"), new PublishedFlow("FLOW_2", "SURVEY"));

    service.create(new Command(OWNER, BOT_ID, draft(true, twoQuestions())));
    SurveySettings second = service.create(new Command(OWNER, BOT_ID, new SurveySettings(
        "pending", "Encuesta entrega", true, "/entrega", null, null, null, null, null,
        twoQuestions())));

    assertThat(second.id()).isEqualTo("sv-2");
    assertThat(bot.surveys()).hasSize(2);
  }

  @Test
  void rejectsASecondSurveyWithTheSameTriggerCommand() {
    Bot bot = surveyBot();
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(bots.save(any())).thenAnswer(i -> i.getArgument(0));
    when(flows.publishSurveyFlow(any())).thenReturn(new PublishedFlow("FLOW_1", "SURVEY"));

    service.create(new Command(OWNER, BOT_ID, draft(true, twoQuestions())));

    assertThatThrownBy(() ->
        service.create(new Command(OWNER, BOT_ID, draft(false, twoQuestions()))))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("/opinion");
  }

  @Test
  void chromeOnlyUpdateKeepsTheExistingFlow() {
    Bot bot = surveyBot();
    bot.putSurvey(draft(true, twoQuestions()).withId("sv-9").withFlow("FLOW_1", "SURVEY"), NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(bots.save(any())).thenAnswer(i -> i.getArgument(0));

    SurveySettings incoming = new SurveySettings(
        "pending", "Otro nombre", true, "/feedback", "Abrir", "Hola", "Nuevo texto", null, null,
        twoQuestions());
    SurveySettings saved = service.update(new SurveyCommand(OWNER, BOT_ID, "sv-9", incoming));

    verifyNoInteractions(flows);
    assertThat(saved.id()).isEqualTo("sv-9");
    assertThat(saved.flowId()).isEqualTo("FLOW_1");
    assertThat(saved.triggerCommand()).isEqualTo("/feedback");
  }

  @Test
  void editedQuestionsPublishReplacementAndDeprecateOldFlow() {
    Bot bot = surveyBot();
    bot.putSurvey(draft(true, twoQuestions()).withId("sv-9").withFlow("FLOW_1", "SURVEY"), NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(bots.save(any())).thenAnswer(i -> i.getArgument(0));
    when(flows.publishSurveyFlow(any())).thenReturn(new PublishedFlow("FLOW_2", "SURVEY"));

    List<SurveyQuestion> edited = List.of(
        new SurveyQuestion("¿Volverías a pedir?", SurveyQuestion.Type.SINGLE_CHOICE, true,
            List.of("Sí", "No")));
    SurveySettings saved =
        service.update(new SurveyCommand(OWNER, BOT_ID, "sv-9", draft(true, edited)));

    verify(flows).deprecateFlow("FLOW_1");
    assertThat(saved.flowId()).isEqualTo("FLOW_2");
    assertThat(saved.questions()).hasSize(1);
  }

  @Test
  void failedDeprecationOfTheReplacedFlowDoesNotFailTheSave() {
    Bot bot = surveyBot();
    bot.putSurvey(draft(true, twoQuestions()).withId("sv-9").withFlow("FLOW_1", "SURVEY"), NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(bots.save(any())).thenAnswer(i -> i.getArgument(0));
    when(flows.publishSurveyFlow(any())).thenReturn(new PublishedFlow("FLOW_2", "SURVEY"));
    doThrow(new IllegalArgumentException("boom")).when(flows).deprecateFlow("FLOW_1");

    List<SurveyQuestion> edited = List.of(
        new SurveyQuestion("¿Volverías?", SurveyQuestion.Type.TEXT, false, null));
    SurveySettings saved =
        service.update(new SurveyCommand(OWNER, BOT_ID, "sv-9", draft(true, edited)));

    assertThat(saved.flowId()).isEqualTo("FLOW_2");
  }

  @Test
  void emptyingQuestionsRetiresTheFlow() {
    Bot bot = surveyBot();
    bot.putSurvey(draft(true, twoQuestions()).withId("sv-9").withFlow("FLOW_1", "SURVEY"), NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(bots.save(any())).thenAnswer(i -> i.getArgument(0));

    SurveySettings saved =
        service.update(new SurveyCommand(OWNER, BOT_ID, "sv-9", draft(false, List.of())));

    verify(flows).deprecateFlow("FLOW_1");
    verify(flows, never()).publishSurveyFlow(any());
    assertThat(saved.flowId()).isNull();
    assertThat(saved.ready()).isFalse();
  }

  @Test
  void deleteRemovesTheSurveyAndDeprecatesItsFlow() {
    Bot bot = surveyBot();
    bot.putSurvey(draft(true, twoQuestions()).withId("sv-9").withFlow("FLOW_1", "SURVEY"), NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(bots.save(any())).thenAnswer(i -> i.getArgument(0));

    service.delete(new SurveyCommand(OWNER, BOT_ID, "sv-9", null));

    verify(flows).deprecateFlow("FLOW_1");
    assertThat(bot.surveys()).isEmpty();
    verify(bots).save(bot);
  }

  @Test
  void deleteOfUnknownSurveyIsANoOp() {
    Bot bot = surveyBot();
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));

    service.delete(new SurveyCommand(OWNER, BOT_ID, "nope", null));

    verifyNoInteractions(flows);
    verify(bots, never()).save(any());
  }

  @Test
  void updateOfUnknownSurveyIsRejected() {
    Bot bot = surveyBot();
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));

    assertThatThrownBy(() ->
        service.update(new SurveyCommand(OWNER, BOT_ID, "nope", draft(true, twoQuestions()))))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("unknown survey");
    verifyNoInteractions(flows);
  }

  @Test
  void createSyncsTheSlashMenuPreservingForeignCommands() {
    Bot bot = surveyBot();
    bot.attachWhatsappPhoneNumber("PN_1", "+34600000001", NOW.minusSeconds(3600));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(bots.save(any())).thenAnswer(i -> i.getArgument(0));
    when(flows.publishSurveyFlow(any())).thenReturn(new PublishedFlow("FLOW_9", "SURVEY"));
    when(commands.listCommands("PN_1")).thenReturn(List.of(
        new WhatsappCommandGateway.Command("menu", "lista de menu diario"),
        new WhatsappCommandGateway.Command("opinion", "stale entry from a previous edit")));

    service.create(new Command(OWNER, BOT_ID, draft(true, twoQuestions())));

    @SuppressWarnings("unchecked")
    ArgumentCaptor<List<WhatsappCommandGateway.Command>> captor =
        ArgumentCaptor.forClass((Class) List.class);
    verify(commands).replaceCommands(org.mockito.ArgumentMatchers.eq("PN_1"), captor.capture());
    List<WhatsappCommandGateway.Command> replaced = captor.getValue();
    // "menu" (foreign) is preserved; the stale "opinion" entry is rebuilt from the survey.
    assertThat(replaced).containsExactly(
        new WhatsappCommandGateway.Command("menu", "lista de menu diario"),
        new WhatsappCommandGateway.Command("opinion", "Encuesta producto"));
  }

  @Test
  void deleteDropsTheSurveyCommandFromTheSlashMenu() {
    Bot bot = surveyBot();
    bot.attachWhatsappPhoneNumber("PN_1", "+34600000001", NOW.minusSeconds(3600));
    bot.putSurvey(draft(true, twoQuestions()).withId("sv-9").withFlow("FLOW_1", "SURVEY"), NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(bots.save(any())).thenAnswer(i -> i.getArgument(0));
    when(commands.listCommands("PN_1")).thenReturn(List.of(
        new WhatsappCommandGateway.Command("menu", "lista de menu diario"),
        new WhatsappCommandGateway.Command("opinion", "Encuesta producto")));

    service.delete(new SurveyCommand(OWNER, BOT_ID, "sv-9", null));

    @SuppressWarnings("unchecked")
    ArgumentCaptor<List<WhatsappCommandGateway.Command>> captor =
        ArgumentCaptor.forClass((Class) List.class);
    verify(commands).replaceCommands(org.mockito.ArgumentMatchers.eq("PN_1"), captor.capture());
    assertThat(captor.getValue()).containsExactly(
        new WhatsappCommandGateway.Command("menu", "lista de menu diario"));
  }

  @Test
  void commandSyncFailureDoesNotFailTheSave() {
    Bot bot = surveyBot();
    bot.attachWhatsappPhoneNumber("PN_1", "+34600000001", NOW.minusSeconds(3600));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(bots.save(any())).thenAnswer(i -> i.getArgument(0));
    when(flows.publishSurveyFlow(any())).thenReturn(new PublishedFlow("FLOW_9", "SURVEY"));
    when(commands.listCommands("PN_1")).thenThrow(new IllegalArgumentException("graph down"));

    SurveySettings saved = service.create(new Command(OWNER, BOT_ID, draft(true, twoQuestions())));

    assertThat(saved.flowId()).isEqualTo("FLOW_9");
  }

  @Test
  void rejectsBotsWithoutTheSurveysCapabilityBeforeAnyGraphCall() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Casa Ejemplo", "friendly", NOW.minusSeconds(3600));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));

    assertThatThrownBy(() -> service.create(new Command(OWNER, BOT_ID, draft(true, twoQuestions()))))
        .isInstanceOf(CapabilityNotProvisionedException.class);
    verifyNoInteractions(flows);
  }

  @Test
  void rejectsPublishingWithoutAConnectedWaba() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Casa Ejemplo", "friendly", NOW.minusSeconds(3600));
    bot.setCapabilities(List.of(Bot.CAPABILITY_SURVEYS), NOW.minusSeconds(3600));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));

    assertThatThrownBy(() -> service.create(new Command(OWNER, BOT_ID, draft(true, twoQuestions()))))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Business Account");
    verifyNoInteractions(flows);
  }

  @Test
  void rejectsWhenRequesterDoesNotOwnBot() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(surveyBot()));

    assertThatThrownBy(() -> service.list(new Query(UserId.of("intruder"), BOT_ID)))
        .isInstanceOf(BotOwnershipException.class);
  }
}
