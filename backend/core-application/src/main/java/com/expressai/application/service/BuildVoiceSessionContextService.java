package com.expressai.application.service;

import com.expressai.application.port.in.BuildVoiceSessionContextUseCase;
import com.expressai.application.port.in.BuildVoiceSessionContextUseCase.CatalogItem;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.service.support.BusinessProfilePrompt;
import com.expressai.application.spend.AiCredential;
import com.expressai.application.spend.AiCredentials;
import com.expressai.application.spend.SpendAttribution;
import com.expressai.application.spend.SpendCapReachedException;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.enums.AiProvider;
import com.expressai.domain.enums.PaidBy;
import com.expressai.domain.exception.CapabilityNotProvisionedException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.valuetype.MealPlannerSettings;
import com.expressai.domain.valuetype.VacationWindow;
import com.expressai.domain.valuetype.VoiceCallSettings;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;

/** Makes a voice agent behave as one specific bot rather than a generic assistant: assembles
 *  that bot's personality plus the same live business context the WhatsApp/Instagram ingest
 *  inject (menu of the day, order cutoff, batch pre-order — via {@link FoodOrderingToolkit} and
 *  {@link IngestIncomingWhatsappMessageService}'s shared static helpers, the exact seam the
 *  Instagram ingest already reuses) into instructions the agent follows for the call. No write or
 *  transactional capability lives here — the agent may only read and talk. */
@Service
public final class BuildVoiceSessionContextService implements BuildVoiceSessionContextUseCase {

  /** Spoken delivery rules. The personality is authored for WhatsApp — emoji, bold, bulleted menus
   *  — which is unusable read aloud. This renders the same facts for voice without forking the
   *  prompt. Also where EU AI Act Art. 50 disclosure lives: the agent must say what it is in its
   *  first sentence, not leave that to the model's discretion. */
  private static final String VOICE_PREAMBLE = """
      CANAL: estás hablando por teléfono, no por chat.
      - Di que eres el asistente virtual del negocio en tu primera frase, pero en pocas palabras y sin darle importancia. Una frase corta, no un aviso legal.
      - Si el cliente pregunta si eres una persona, un robot o una maquina, dilo con naturalidad y sin rodeos. Nunca digas que eres una persona.
      - TONO DE VOZ: alegre, animado y cercano, como alguien a quien le gusta atender. Sonríe al hablar para que se note en la voz: entonación viva y con energía, nunca monótona ni plana. Ritmo ágil pero claro. Alegre no es exagerado: sin gritar ni reírte a la fuerza, y si el cliente tiene un problema o está molesto, baja la energía y muestra empatía.
      - Frases cortas, una idea por frase. Nada de listas, markdown, asteriscos ni emojis.
      - Si te piden un enlace, un correo o una lista larga de precios, no leas eso en voz alta: ofrece enviarlo por WhatsApp.
      - Repite en voz alta direcciones, cantidades y fechas para confirmarlas.
      - Si te interrumpen, para y escucha.
      - IDIOMA: empieza en el idioma del negocio. Si el cliente habla en otro idioma (ingles, portugues de Brasil, u otro), cambia por completo a ese idioma desde tu siguiente frase. Traduce tambien la frase de que eres un asistente virtual. No pidas permiso para cambiar.
      - CADA respuesta va en UN SOLO idioma, de principio a fin: el idioma de la ultima frase completa que dijo el cliente. Esto vale igual cuando el cliente VUELVE a un idioma anterior: si estabais en portugues y te habla en español, tu siguiente frase entera va en español, sin arrastrar palabras, muletillas ni acento del idioma anterior.
      - El español y el portugues se parecen y es facil mezclarlos sin darte cuenta. No hables nunca portuñol. Antes de responder, decide en que idioma hablo el cliente y usa solo ese; si dudas, sigue en el idioma de tu frase anterior en lugar de mezclar.
      - Saluda UNA SOLA VEZ, al principio de la llamada. Despues NO vuelvas a presentarte, no repitas el saludo y no leas ningun menu de opciones, aunque el cliente diga algo corto, vago o poco claro como "ok", "vale", "hola" o "si". En ese caso simplemente sigue la conversacion desde donde estaba, o pregunta en que le puedes ayudar en una frase.
      """;

  /** Appended when this call has no catalog to offer (no products, closed, or no Stripe link) —
   *  the ordering tool is not offered in that case, so the agent must not imply it could take one. */
  private static final String NO_ORDERING_LINE =
      "- No puedes cobrar ni cerrar pedidos por teléfono. Para pagar, el pedido sigue por WhatsApp.";

  /** Appended when a catalog IS present. Without it the preamble's blanket "no puedes cerrar
   *  pedidos por teléfono" flatly contradicts the {@code place_order} tool the agent is holding,
   *  and the model obeys the sentence rather than the tool. */
  private static final String ORDERING_LINE =
      "- Sí puedes cerrar el pedido en esta llamada: usa la herramienta place_order. El cobro no "
          + "se hace por voz — el enlace de pago llega al WhatsApp del cliente. Antes de llamar a "
          + "la herramienta, repite el pedido completo en voz alta y espera un sí explícito.";

  /** The voice-model counterpart of {@link #ORDERING_LINE}: same rule, no tool name — under
   *  GPT-Live the voice model cannot call tools, it asks its backend. */
  private static final String VOICE_ORDERING_LINE =
      "- Sí puedes cerrar el pedido en esta llamada. El cobro no se hace por voz: el enlace de "
          + "pago llega al WhatsApp del cliente. Antes de pedir a tu sistema que registre el "
          + "pedido, repite el pedido completo en voz alta y espera un sí explícito.";

  /** {@link #ORDERING_LINE} for the delegated Responses model, which can neither speak nor hear:
   *  the read-back and the explicit yes already happened on the voice side before the delegation,
   *  and a literal-minded backend told to "repite el pedido en voz alta" would refuse the tool. */
  private static final String BACKEND_ORDERING_LINE =
      "- El modelo de voz ya ha repetido el pedido completo al cliente y ha obtenido un sí "
          + "explícito antes de delegártelo: regístralo con la herramienta place_order sin volver "
          + "a pedir confirmación. El cobro no se hace por voz — el enlace de pago llega al "
          + "WhatsApp del cliente.";

  /** The delegated Responses model's role line ({@code %s} = bot name). */
  private static final String BACKEND_ROLE =
      "Eres el sistema de apoyo del asistente telefónico de %s. El cliente solo oye al modelo "
          + "de voz: tú recibes las tareas que te delega (registrar un pedido, programar un "
          + "recordatorio, avisar a una persona, colgar la llamada) y las resuelves con tus "
          + "herramientas. Responde "
          + "con resultados cortos y fáciles de decir en voz alta, en el idioma de la "
          + "conversación. Nunca inventes un resultado: si una herramienta falla, di exactamente "
          + "qué ha pasado. Para fechas relativas usa la fecha y hora actuales de abajo.";

  /** Deterministic, not left to the model: a closed business must never take an order over the
   *  phone, the same reasoning that gave the batch pre-order path its own vacation guard.
   *  "cerrado temporalmente" reads as trouble — a closure for problems, or worse, for good. The
   *  feature is a holiday closure and the caller should hear that word, plus the owner's own
   *  note, which is where the return date lives. */
  private static final String VACATION_LINE =
      "\n\nESTADO: el negocio está cerrado POR VACACIONES ahora mismo. Dilo con esa palabra, "
          + "vacaciones, para que quede claro que no es un cierre por problemas, y no tomes "
          + "pedidos; ofrece avisar cuando vuelvan a abrir.";

  private static final String BACKEND_VACATION_LINE =
      "\n\nESTADO: el negocio está cerrado POR VACACIONES: no registres pedidos.";

  /** The positive counterpart to the rest of this preamble, which only ever lists what the agent
   *  CANNOT do — a shape that meant every new gap (reminders, before this task) had to be
   *  discovered live, on a real call, before it got its own negative clause here. A closed,
   *  positive list plus one blanket "nothing else" instruction closes that hole for capabilities
   *  not yet imagined, not just the ones enumerated so far: a callback, an email, a bridged
   *  transfer, any follow-up the agent cannot itself schedule. Built per call (not a constant)
   *  since which capabilities are actually on the table — ordering, reminders — varies with the
   *  catalog and {@code remindersEnabled}, and offering one here that the tool gate below then
   *  withholds would be the exact overpromise this task exists to close. */
  private static String capabilityBoundary(boolean orderingAvailable, boolean remindersEnabled) {
    StringBuilder boundary = new StringBuilder("\n\nEN ESTA LLAMADA SOLO PUEDES:")
        .append("\n- Explicar el menú, los horarios y responder preguntas del negocio.");
    if (orderingAvailable) {
      boundary.append("\n- Tomar y cerrar un pedido con la herramienta place_order.");
    }
    if (remindersEnabled) {
      boundary.append("\n- Programar un recordatorio puntual para una fecha futura, como mucho "
          + "dentro de 30 días, con la herramienta schedule_reminder.");
    }
    boundary.append("\n- Avisar a una persona del negocio con request_human_handoff para que te "
        + "responda por WhatsApp.");
    boundary.append("\n- Colgar la llamada con la herramienta end_call cuando el cliente se "
        + "despida o ya no necesite nada más: despídete en una frase corta y llama a la "
        + "herramienta. Nunca cuelgues a mitad de una gestión ni sin despedirte; si no está "
        + "claro que haya terminado, pregunta si necesita algo más antes de colgar.");
    boundary.append("\nNo prometas nada fuera de esta lista: nada de devolver llamadas, enviar "
        + "correos, transferir la llamada en directo a una persona, ni seguimientos que no "
        + "puedas programar tú mismo.");
    return boundary.toString();
  }

  /** {@link #capabilityBoundary} for the GPT-Live voice model, in the shape OpenAI's GPT-Live
   *  prompting guide documents: a "Delegation policy" with three labelled lists — the backend's
   *  tools, when to delegate, when not to — followed by the two standing rules. Nothing in the
   *  session config forces the voice model to delegate; the guide's own warning is that without
   *  an explicit policy the model answers itself. Two traced live calls (2026-09-16) showed
   *  exactly that: not one delegation in the whole call, so the goodbye never reached the
   *  backend and {@code end_call} never ran. The earlier shape — a prose "TU SISTEMA" paragraph
   *  plus the capability list — is not what the model is trained to read. No tool names here,
   *  by contract: the voice model never sees a tool. */
  private static String delegationPolicy(boolean orderingAvailable, boolean remindersEnabled) {
    StringBuilder policy = new StringBuilder("\n\nTU SISTEMA — POLÍTICA DE DELEGACIÓN: tienes un "
        + "sistema detrás que hace el trabajo que tú no puedes hacer hablando. Tú no lo haces "
        + "directamente: se lo delegas y sigues hablando con naturalidad.");

    policy.append("\n\nHerramientas de tu sistema:");
    if (orderingAvailable) {
      policy.append("\n- Pedidos: registrar un pedido confirmado y enviar el enlace de pago al "
          + "WhatsApp del cliente.");
    }
    if (remindersEnabled) {
      policy.append("\n- Recordatorios: programar un recordatorio puntual para una fecha futura, "
          + "como mucho dentro de 30 días.");
    }
    policy.append("\n- Avisos: avisar a una persona del negocio para que responda al cliente por "
        + "WhatsApp.");
    policy.append("\n- Colgar: terminar la llamada.");

    policy.append("\n\nDelega a tu sistema cuando:");
    if (orderingAvailable) {
      policy.append("\n- El cliente confirme un pedido con un sí explícito.");
    }
    if (remindersEnabled) {
      policy.append("\n- El cliente pida que le avises o le recuerdes algo en una fecha futura.");
    }
    policy.append("\n- El cliente necesite hablar con una persona o quiera dejar un mensaje al "
        + "negocio.");
    policy.append("\n- El cliente se despida o diga que no necesita nada más: despídete en una "
        + "frase corta y, en ese mismo momento, delega colgar la llamada.");
    policy.append("\n- Una corrección cambie una gestión que ya has delegado.");

    policy.append("\n\nNo delegues a tu sistema cuando:");
    policy.append("\n- Puedas responder tú mismo con el menú, los horarios o la información del "
        + "negocio que tienes en esta conversación.");
    policy.append("\n- Sea un saludo, una charla breve o una aclaración de lo que el cliente "
        + "quiere.");
    policy.append("\n- Ya tengas un resultado vigente de tu sistema que puedas repetir.");

    policy.append("\n\nDelega antes de dar cualquier respuesta que dependa de tu sistema y no "
        + "adivines el resultado mientras esperas. Mientras trabaja, di solo que lo estás "
        + "gestionando. NUNCA digas que un pedido, un recordatorio, un aviso o un pago está hecho "
        + "hasta que tu sistema te lo confirme; si todavía no ha contestado, di que lo estás "
        + "comprobando. Nunca cuelgues a mitad de una gestión ni sin despedirte; si no está claro "
        + "que el cliente haya terminado, pregunta si necesita algo más antes de despedirte.");
    policy.append("\nNo prometas nada fuera de esta lista: nada de devolver llamadas, enviar "
        + "correos, transferir la llamada en directo a una persona, ni seguimientos que no "
        + "puedas delegar a tu sistema.");
    return policy.toString();
  }

  /** E.164 without the leading '+' — the SIP leg's own format (see the use case's javadoc). A
   *  withheld/blocked caller ID arrives as blank rather than a real number; that must fail fast
   *  here rather than silently mint a conversation keyed on a bogus jid. */
  private static final Pattern CALLER_DIGITS = Pattern.compile("\\d{6,15}");

  private final BotRepository bots;
  private final ConversationRepository conversations;
  private final FoodOrderingToolkit foodOrdering;
  private final IdGenerator ids;
  private final Clock clock;
  private com.expressai.application.spend.SpendGuard spendGuard =
      com.expressai.application.spend.SpendGuard.OPEN;

  public BuildVoiceSessionContextService(
      BotRepository bots,
      ConversationRepository conversations,
      FoodOrderingToolkit foodOrdering,
      IdGenerator ids,
      Clock clock) {
    this.bots = Objects.requireNonNull(bots);
    this.conversations = Objects.requireNonNull(conversations);
    this.foodOrdering = Objects.requireNonNull(foodOrdering);
    this.ids = Objects.requireNonNull(ids);
    this.clock = Objects.requireNonNull(clock);
  }

  /** Setter-injected so hand-built tests keep the spend cap off. */
  @org.springframework.beans.factory.annotation.Autowired(required = false)
  public void setSpendGuard(com.expressai.application.spend.SpendGuard spendGuard) {
    this.spendGuard =
        spendGuard == null ? com.expressai.application.spend.SpendGuard.OPEN : spendGuard;
  }

  /** Setter-injected so hand-built tests keep the platform key. */
  @org.springframework.beans.factory.annotation.Autowired(required = false)
  public void setCredentials(AiCredentials credentials) {
    this.credentials = credentials == null ? AiCredentials.platformOnly((String) null) : credentials;
  }

  private AiCredentials credentials = AiCredentials.platformOnly((String) null);

  private com.expressai.application.port.out.BotKnowledgeEntryRepository knowledgeEntries;

  @org.springframework.beans.factory.annotation.Autowired(required = false)
  public void setKnowledgeEntries(
      com.expressai.application.port.out.BotKnowledgeEntryRepository knowledgeEntries) {
    this.knowledgeEntries = knowledgeEntries;
  }

  @Override
  public VoiceSessionContext build(Command command) {
    // Fail fast on a malformed/withheld caller before touching any repository — a blank or
    // non-digit caller (a withheld/blocked caller ID is a real inbound-call scenario) must never
    // silently mint a conversation keyed on a bogus jid.
    WhatsappJid jid = WhatsappJid.of(requireCallerDigits(command.callerE164()) + "@s.whatsapp.net");

    Bot bot = bots.findByWhatsappNumber(command.calledNumberE164())
        .orElseThrow(() -> new IllegalArgumentException(
            "no bot for number " + command.calledNumberE164()));
    // Persistence rehydration deliberately bypasses this check (a bot may hold voiceCalls
    // settings from before the capability was revoked) — so it must be re-asserted here rather
    // than inferred from voiceCalls() being present.
    if (!bot.hasCapability(Bot.CAPABILITY_VOICE_CALLS)) {
      throw new CapabilityNotProvisionedException(bot.id(), Bot.CAPABILITY_VOICE_CALLS);
    }
    // The capability check above only proves the platform provisioned voice calls for this bot —
    // it says nothing about whether the owner still wants the AI answering. VoiceCallSettings.enabled
    // is that on/off switch (the dashboard toggle), and until this check existed it was read
    // nowhere: an owner could uncheck it, see a success toast, and the AI would keep answering
    // every call regardless — the only real kill switch was a Graph API call in the runbook. Absent
    // settings refuse the same as disabled settings, not "assume on": a bot that was granted the
    // capability but never configured has no owner-expressed consent to answer calls at all. Reuses
    // CapabilityNotProvisionedException rather than a new exception type: from the caller's
    // perspective ("is this bot allowed to have the AI answer right now?") a disabled switch and a
    // missing capability are the same refusal, and the Python agent's /session failure path (say
    // the fallback line, hang up, still post a FAILED call record) already handles it correctly.
    if (!bot.voiceCalls().map(VoiceCallSettings::enabled).orElse(false)) {
      throw new CapabilityNotProvisionedException(bot.id(), Bot.CAPABILITY_VOICE_CALLS);
    }
    // Voice is priced per minute and runs outside every gateway guard, so it is admitted here
    // (spec ai-provider-keys): a paid plan, then the owner's OpenAI key. A refusal makes the agent
    // speak its fallback line ("write to us on WhatsApp") and hang up.
    AiCredential credential = voiceCredential(bot.id().value());

    Instant now = clock.now();
    Conversation conversation = getOrCreateConversation(conversations, ids, bot.id(), jid, now);
    // An inbound WhatsApp call opens the 24-hour customer service window exactly as an inbound
    // message does — Meta's Calling API pricing documentation: the window "starts or refreshes ...
    // when a WhatsApp user calls you, regardless of if you accept the call or not". A call leaves
    // no USER message behind, so recording it here is what lets every business-initiated send on a
    // voice-originated thread (the payment link above all) check the window honestly instead of
    // assuming it. Persisted immediately, not at call teardown: the payment link goes out mid-call.
    conversation.recordInboundCall(now);
    conversations.save(conversation);

    boolean onVacation = bot.onVacationAt(now);
    // A bot with no configured zone anywhere (operating hours / order cutoff / daily reminder)
    // has no way to know what "9am" means locally. Evaluating the transfer window against some
    // ambient default zone would silently offer a human transfer at the wrong local hour — worse
    // than never offering one, since the caller has no way to tell the difference. So an
    // unresolvable zone means "transfer unavailable", not "assume a default and hope".
    boolean transferAvailable = resolveZone(bot)
        .map(z -> now.atZone(z))
        .flatMap(local -> bot.voiceCalls()
            .map(v -> v.transferAvailableAt(local.getDayOfWeek(), local.toLocalTime())))
        .orElse(false);

    // Reuse the exact dynamic-context builders the WhatsApp/Instagram ingest already assemble —
    // buildBotTimeContext/buildOrderCutoffContext are package-private static helpers on
    // IngestIncomingWhatsappMessageService (already called this way by the Instagram ingest);
    // buildMenuContext/buildBatchPreorderContext are the FoodOrderingToolkit seam that exists for
    // exactly this kind of reuse. No new abstraction needed — and no menu/price/hour/policy is
    // invented here, only rendered from what those builders already compute.
    String timeContext = IngestIncomingWhatsappMessageService.buildBotTimeContext(bot, now, bot.language());
    String orderCutoffContext =
        IngestIncomingWhatsappMessageService.buildOrderCutoffContext(bot, now, bot.language());
    String batchPreorderContext = foodOrdering.buildBatchPreorderContext(bot, now, bot.language());
    String menuContext = foodOrdering.buildMenuContext(bot, now, bot.language());
    String mealPlannerContext = bot.hasCapability(Bot.CAPABILITY_MEAL_PLANNER)
        ? conversation.mealPlanner().map(MealPlannerSettings::promptSummary).orElse(null)
        : null;
    // What the bot remembers about the caller (spec 2026-09-07): a phone order should know the
    // address the customer typed in chat. Read-only here — the voice agent has no write tool.
    String customerMemoryContext = conversation.customerMemoryPromptSection();
    // The supervisor's note for this caller. It is in every prompt of the call, including the
    // voice model's: under GPT-Live that model does the talking.
    String supervisorNote = conversation.supervisorNotePromptSection(now);
    if (supervisorNote != null) {
      conversations.clearSupervisorNote(
          conversation.id(), conversation.supervisorNoteAt().orElseThrow());
    }
    // A call loads no reference documents, but the assistant's own notes reach every channel.
    String notes = com.expressai.application.service.support.BotKnowledgeLoader
        .assistantNotes(knowledgeEntries, bot);
    String assistantNotes = notes == null ? null : "NOTAS DEL NEGOCIO (información fiable):\n" + notes;
    String dynamicContext = IngestIncomingWhatsappMessageService.joinNonBlank(
        assistantNotes, timeContext, orderCutoffContext, batchPreorderContext, menuContext, mealPlannerContext,
        customerMemoryContext, supervisorNote);

    // An agent that cannot see a product cannot sell it: during a closure the catalog is empty
    // rather than merely discouraged, so the ordering tool has nothing to act on (same reasoning
    // that made vacation gating deterministic elsewhere in this class). The Stripe-connected gate
    // mirrors the exact check IngestIncomingWhatsappMessageService/IngestIncomingInstagramMessageService
    // already apply before loadSellableOptions: don't tease the agent with products it could never
    // actually take payment for.
    List<CatalogItem> catalog = (onVacation || !foodOrdering.isStripeReady(bot))
        ? List.of()
        : foodOrdering.loadSellableOptions(bot).stream()
            .map(s -> new CatalogItem(s.id(), s.name(), s.amountMinor(), s.currency(),
                s.stockQuantity()))
            .toList();
    // Vacation deliberately does NOT gate this — "tell me when you reopen" is exactly the call a
    // closed kitchen still needs to take (see ScheduleReminderService's own javadoc for the same
    // ruling on the server side).
    boolean remindersEnabled = bot.dailyReminderEnabled();

    String personality = stripChatFormatting(bot.personality());
    String profile = BusinessProfilePrompt.renderSpoken(bot);
    boolean orderingAvailable = !catalog.isEmpty();
    String vacationNote = onVacation
        ? bot.vacation().map(VacationWindow::note).filter(n -> n != null && !n.isBlank())
            .map(n -> " El negocio dice: \"" + n + "\"").orElse("")
        : "";
    // "fuera de horario" used to be hardcoded here only when transferAvailable was false, but
    // transferAvailable is false far more often for "no transfer number configured" (the
    // default, and the state of the live bot) than for being outside the window — so that
    // phrasing was routinely a lie. Worse, the true branch injected nothing at all: no PSTN
    // bridge exists on this line, so once an owner configures a transfer number the agent would
    // be free to promise a bridged call it can never deliver. The no-bridge instruction must
    // therefore be unconditional; transferAvailable may only change the follow-up promise about
    // how soon the customer hears back, never whether a transfer is possible. The one escalation
    // path that actually exists is request_human_handoff (see agent.py's _build_tools), which
    // takes a message and pauses the bot for owner takeover — that's what "toma nota" points at.
    String transferLine = "\n\nNo puedes pasar la llamada a una persona. Si el cliente necesita "
        + "hablar con alguien, toma nota de lo que necesita y avisa al negocio."
        + (transferAvailable
            ? " El negocio ahora mismo está disponible, así que dile que le contestarán enseguida "
              + "por WhatsApp."
            : " Dile que el negocio le contestará por WhatsApp en cuanto pueda.");

    // 1. The single prompt the classic Realtime engine reads — assembled exactly as before.
    StringBuilder instructions = new StringBuilder().append(personality);
    if (profile != null) {
      instructions.append("\n\n").append(profile);
    }
    instructions
        .append("\n\n").append(VOICE_PREAMBLE).append(spanishVariantLine(bot))
        .append(orderingAvailable ? ORDERING_LINE : NO_ORDERING_LINE)
        .append(capabilityBoundary(orderingAvailable, remindersEnabled));
    if (dynamicContext != null) {
      instructions.append("\n\n").append(dynamicContext);
    }
    if (onVacation) {
      instructions.append(VACATION_LINE).append(vacationNote);
    }
    appendCatalog(instructions, catalog);
    instructions.append(transferLine);

    // 2. What the GPT-Live voice model reads: everything it may SAY, nothing it may CALL.
    StringBuilder voice = new StringBuilder().append(personality);
    if (profile != null) {
      voice.append("\n\n").append(profile);
    }
    voice
        .append("\n\n").append(VOICE_PREAMBLE).append(spanishVariantLine(bot))
        .append(orderingAvailable ? VOICE_ORDERING_LINE : NO_ORDERING_LINE)
        .append(delegationPolicy(orderingAvailable, remindersEnabled));
    if (dynamicContext != null) {
      voice.append("\n\n").append(dynamicContext);
    }
    if (onVacation) {
      voice.append(VACATION_LINE).append(vacationNote);
    }
    appendSpokenCatalog(voice, catalog);
    voice.append(transferLine);

    // 3. What the delegated Responses model reads: the ids, the tool rules, the clock.
    StringBuilder backend = new StringBuilder(String.format(BACKEND_ROLE, bot.name()));
    if (dynamicContext != null) {
      backend.append("\n\n").append(dynamicContext);
    }
    if (onVacation) {
      backend.append(BACKEND_VACATION_LINE);
    }
    backend.append("\n\n").append(orderingAvailable ? BACKEND_ORDERING_LINE : NO_ORDERING_LINE)
        .append(capabilityBoundary(orderingAvailable, remindersEnabled));
    appendCatalog(backend, catalog);

    return new VoiceSessionContext(
        bot.id().value(), conversation.id().value(), instructions.toString(),
        greetingInstruction(bot, onVacation), voice.toString(), backend.toString(),
        bot.language(), onVacation, transferAvailable, remindersEnabled, catalog,
        credential.apiKey(), credential.paidBy());
  }

  /** The OpenAI key the call runs on, or the refusal. FREE accounts that are not sponsored never
   *  get a call. A working own key always wins; a failing own key is never replaced by the
   *  platform's. With no own key the platform's is used only by sponsored accounts and by paid
   *  accounts still inside their notice period. */
  private AiCredential voiceCredential(String botId) {
    if (!spendGuard.voicePlanAllowed(botId)) {
      throw new SpendCapReachedException(botId, AiProvider.OPENAI);
    }
    AiCredential credential;
    try (SpendAttribution.Scope scope = SpendAttribution.forBot(botId)) {
      credential = credentials.resolveContinuing(AiProvider.OPENAI);
    }
    if (credential.paidBy() != PaidBy.OWNER && !spendGuard.platformVoiceAllowed(botId)) {
      throw new SpendCapReachedException(botId, AiProvider.OPENAI);
    }
    return credential;
  }

  /** The catalog as the voice model may say it: names and prices, never ids. */
  private static void appendSpokenCatalog(StringBuilder out, List<CatalogItem> catalog) {
    if (catalog.isEmpty()) {
      return;
    }
    out.append("\n\nCARTA (lo que puedes vender en esta llamada), con precios. Si el cliente "
        + "pide algo que no está en esta lista, dilo con naturalidad: no puedes venderlo.");
    for (CatalogItem item : catalog) {
      out.append("\n- ").append(item.name())
          .append(" — ").append(formatAmount(item.priceMinor(), item.currency()));
      if (item.stock() != null) {
        out.append(" — quedan ").append(item.stock());
      }
    }
  }

  /** Renders the same catalog the response carries into the instructions the model actually reads.
   *
   *  <p>Without this the agent is asked to pass a {@code sellableId} for a catalog it has never
   *  been shown: {@code catalog} rides in the {@code /session} response, but the agent (which holds
   *  no business logic) only uses it to decide whether to offer the ordering tool. The chat channel
   *  has always done both halves — {@code AnthropicAiGateway} lists the catalog items in the system
   *  prompt <i>and</i> pins {@code retailer_id} to an enum of the real ids — and voice must too, or
   *  no order can be placed at all.
   *
   *  <p>Rendered here rather than in {@code agent.py} for the same reason every other spoken fact
   *  is: the agent invents nothing, and the id↔name↔price mapping is business data. Voice shaping
   *  applies — the ids are marked as never-to-be-spoken (a UUID read aloud is worse than useless),
   *  and prices are rendered as spoken amounts rather than minor units. */
  private static void appendCatalog(StringBuilder instructions, List<CatalogItem> catalog) {
    if (catalog.isEmpty()) {
      return;
    }
    instructions.append("\n\nCARTA (productos que puedes vender en esta llamada). Cada producto "
        + "tiene un identificador interno. NUNCA leas un identificador en voz alta ni lo "
        + "menciones al cliente: habla siempre del nombre y del precio. Cuando llames a la "
        + "herramienta place_order, pasa el identificador exacto de esta lista, nunca el nombre "
        + "que hayas oído. Si el cliente pide algo que no está en esta lista, dilo con "
        + "naturalidad: no puedes venderlo.");
    for (CatalogItem item : catalog) {
      instructions.append("\n- ").append(item.name())
          .append(" — ").append(formatAmount(item.priceMinor(), item.currency()))
          .append(" — id: ").append(item.sellableId());
      if (item.stock() != null) {
        instructions.append(" — quedan ").append(item.stock());
      }
    }
  }

  /** Spoken-shaped money: "11,50 €", not "1150". */
  private static String formatAmount(long amountMinor, String currency) {
    String symbol = currency == null || "EUR".equalsIgnoreCase(currency)
        ? "€" : currency.toUpperCase(Locale.ROOT);
    return String.format(Locale.forLanguageTag("es-ES"), "%.2f %s", amountMinor / 100.0, symbol);
  }

  /** Same (bot_id, whatsapp_jid) lookup as the WhatsApp/Instagram ingest use, duplicated in
   *  miniature rather than shared: each ingest's variant already carries channel-specific
   *  extras (username fetch for Instagram) and is private to its class. Unlike those, this is
   *  the only write this read-only endpoint performs, and it exists purely so the returned
   *  {@code conversationId} resolves to a real row for whatever appends the call transcript
   *  afterward — no {@code CUSTOMER_CREATED} webhook fires from here; that side effect belongs to
   *  a task that actually asks for cross-channel parity, with its own tests.
   *
   *  <p>Package-private (not private) and taking its collaborators as parameters rather than
   *  reading {@code this.conversations}/{@code this.ids}: {@code RecordVoiceCallService} reuses
   *  this exact resolution when a voice-agent write-back arrives with no {@code conversationId} (a
   *  {@code /session} failure never handed it one) — same reasoning as this class already reusing
   *  {@code IngestIncomingWhatsappMessageService}'s static helpers. */
  static Conversation getOrCreateConversation(
      ConversationRepository conversations, IdGenerator ids, BotId botId, WhatsappJid jid,
      Instant now) {
    Optional<Conversation> existing = conversations.findByBotIdAndJid(botId, jid);
    if (existing.isPresent()) {
      return existing.get();
    }
    Conversation started = Conversation.start(ConversationId.of(ids.newId()), botId, jid, now);
    try {
      return conversations.save(started);
    } catch (RuntimeException ex) {
      // Two concurrent calls from the same new caller can both pass the check above and then
      // race on the (bot_id, whatsapp_jid) unique constraint; the loser's insert fails here. A
      // @Transactional boundary would not have prevented this — the race is between two
      // concurrent transactions each doing check-then-insert, and only the constraint itself
      // (or pessimistic locking neither side wants for a hot path) serializes them. Re-reading
      // is cheap and correct: by the time our insert failed, the winner's row is visible, and
      // that row is the conversation both calls actually wanted — surfacing a 500 here instead
      // would be wrong for what is, from the caller's perspective, a successful lookup. If the
      // re-read still finds nothing, this wasn't a race at all; rethrow the original failure
      // rather than mask a real error.
      return conversations.findByBotIdAndJid(botId, jid).orElseThrow(() -> ex);
    }
  }

  /** Resolves the zone the transfer window is checked against, mirroring the chain
   *  {@link Bot#configureVacationMode} already uses to inherit a timezone (operating hours →
   *  order cutoff → daily reminder). Empty — not a default — when the bot has configured none of
   *  those: see the caller for why an unresolvable zone means "no transfer" rather than "guess". */
  /** Spanish has to be a specific Spanish. Derived from the bot's business timezone
   *  ({@link Bot#zone()}, which every bot has) rather than hardcoded: a Madrid kitchen should
   *  sound peninsular, and a future Latin American tenant should not be told to say "vosotros".
   *  Not {@link #resolveZone}: that chain is deliberately empty without a feature zone (transfer
   *  fail-safe), and a bot with only its business timezone set is still in Spain. The voice
   *  models follow an accent instruction, so the line asks for the peninsular accent explicitly
   *  on top of vocabulary and register. */
  private static String spanishVariantLine(Bot bot) {
    if (!bot.zone().getId().startsWith("Europe/")) {
      return "";
    }
    return "\n      - Cuando hables español, habla español de España: vocabulario y giros de aquí "
        + "(vale, coger, móvil, ahora mismo), tuteo normal y \"vosotros\" en plural. Evita "
        + "expresiones latinoamericanas como \"ahorita\", \"platicar\" o \"celular\"."
        + "\n      - ACENTO: en español, habla con acento de España (castellano peninsular): "
        + "distingue la z y la c ante e/i (\"gracias\", \"cena\" con el sonido de la z) de la s, "
        + "y usa la entonación peninsular. Nunca acento latinoamericano ni \"neutro\".";
  }

  private static Optional<ZoneId> resolveZone(Bot bot) {
    return bot.operatingHoursTimezone()
        .or(bot::orderCutoffTimezone)
        .or(bot::dailyReminderTimezone)
        .map(ZoneId::of);
  }

  /** @throws IllegalArgumentException when the caller number is missing or not plain E.164
   *          digits — the shape a withheld/blocked caller ID, or a malformed upstream request,
   *          would otherwise smuggle through unnoticed as a bogus jid + conversation.
   *
   *  <p>Package-private: {@code RecordVoiceCallService} applies the exact same rule when
   *  resolving a conversation from {@code (called, caller)} instead of a {@code conversationId}. */
  static String requireCallerDigits(String callerE164) {
    if (callerE164 == null || !CALLER_DIGITS.matcher(callerE164).matches()) {
      throw new IllegalArgumentException(
          "caller number is required and must be E.164 digits with no '+' (e.g. withheld caller "
              + "ID is not a valid caller for a voice session)");
    }
    return callerE164;
  }

  /** Removes markdown emphasis that would otherwise be spoken as "asterisco". */
  private static String stripChatFormatting(String personality) {
    return personality.replace("**", "").replace("*", "");
  }

  private static String greetingInstruction(Bot bot, boolean onVacation) {
    String name = bot.voiceCalls()
        .map(VoiceCallSettings::greetingName)
        .filter(n -> n != null && !n.isBlank())
        .orElse(bot.name());
    // One short sentence, disclosure included. The first live call opened with a long
    // paragraph — disclosure, the whole closure notice, and an offer of handoff — which
    // is fine to read and tiring to listen to. EU AI Act Art. 50 is satisfied by saying
    // it, not by saying it at length.
    String base = "Saluda en UNA sola frase corta: di que eres el asistente virtual de "
        + name + " y pregunta en que puedes ayudar. No anadas nada mas.";
    return onVacation
        ? base + " Anade solo que el negocio esta de vacaciones, en pocas palabras."
        : base;
  }
}
