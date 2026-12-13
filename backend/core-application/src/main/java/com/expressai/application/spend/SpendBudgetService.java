package com.expressai.application.spend;

import com.expressai.application.plan.PlanResolver;
import com.expressai.application.port.out.AccountAiKeyRepository.Key;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.OwnerSpendNotifier;
import com.expressai.application.port.out.SpendAlertRepository;
import com.expressai.application.port.out.SpendBudgetRepository;
import com.expressai.application.port.out.SpendBudgetRepository.AccountMonth;
import com.expressai.domain.enums.AiKeyFailureReason;
import com.expressai.domain.enums.AiKeyStatus;
import com.expressai.domain.enums.AiProvider;
import com.expressai.domain.enums.Plan;
import com.expressai.domain.id.UserId;
import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/** The monthly platform AI allowance (specs 2026-10-06-spend-cap and ai-provider-keys): what an
 *  account may spend per calendar month on PLATFORM keys, whether a bot is over it, and the
 *  owner's 80 % / 100 % emails.
 *
 *  <p>The allowance is {@code users.spend_cap_micros} when set (negative = uncapped, the sponsor
 *  override), else the plan's value from {@code expressai.spend.monthly-caps-usd}; a plan with no
 *  entry uses the FREE value, so no plan is uncapped by accident. While
 *  {@code users.platform_ai_grace_until} is in the future the account keeps the rule from before
 *  bring-your-own-keys: only {@link #LEGACY_CAPPED_PLAN} is capped.
 *
 *  <p>Spend is MEASURED ledger cost paid by the platform plus voice minutes priced like the admin
 *  report — the V117 estimates and calls paid with the owner's own key never count. */
public final class SpendBudgetService implements SpendGuard {

  private static final Logger log = System.getLogger(SpendBudgetService.class.getName());
  /** How long one "is this bot capped?" answer is reused. Bounds the overshoot to a minute of
   *  traffic while keeping the ledger sum off the per-call hot path. */
  static final Duration CACHE_TTL = Duration.ofSeconds(60);
  /** The only plan that was capped before every plan got the allowance; what a grace period
   *  keeps. Must match the V132 migration. */
  static final String LEGACY_CAPPED_PLAN = "FREE";
  static final String KIND_WARN = "CAP_80";
  static final String KIND_REACHED = "CAP_100";
  static final String KIND_GRACE_START = "GRACE_START";
  static final String KIND_GRACE_7D = "GRACE_7D";
  static final int WARN_PERCENT = 80;

  private record Cached(Instant at, boolean reached, double fraction) {}

  private final SpendBudgetRepository repository;
  private final SpendAlertRepository alerts;
  private final OwnerSpendNotifier notifier;
  private final Clock clock;
  private final ZoneId zone;
  private final Map<String, Long> planCapsMicros;
  private final OwnerAiKeys ownerKeys;
  private final double voiceUsdPerMinute;
  private final String dashboardUrl;
  private final Map<String, Cached> cache = new ConcurrentHashMap<>();
  private PlanResolver planResolver;

  public SpendBudgetService(SpendBudgetRepository repository, SpendAlertRepository alerts,
      OwnerSpendNotifier notifier, Clock clock, ZoneId zone, Map<String, Long> planCapsMicros,
      OwnerAiKeys ownerKeys, double voiceUsdPerMinute, String dashboardUrl) {
    this.repository = Objects.requireNonNull(repository, "repository");
    this.alerts = Objects.requireNonNull(alerts, "alerts");
    this.notifier = Objects.requireNonNull(notifier, "notifier");
    this.clock = Objects.requireNonNull(clock, "clock");
    this.zone = Objects.requireNonNull(zone, "zone");
    this.planCapsMicros = Map.copyOf(planCapsMicros);
    this.ownerKeys = Objects.requireNonNull(ownerKeys, "ownerKeys");
    this.voiceUsdPerMinute = voiceUsdPerMinute;
    this.dashboardUrl = Objects.requireNonNull(dashboardUrl, "dashboardUrl");
  }

  public void setPlanResolver(PlanResolver planResolver) {
    this.planResolver = planResolver;
  }

  @Override
  public boolean platformCapReached(String botId) {
    return read(botId).reached();
  }

  @Override
  public boolean canSpend(String botId, AiProvider provider) {
    if (botId == null) {
      return true;
    }
    Optional<Key> own = ownerKey(botId, provider);
    if (own.isPresent()) {
      // A working own key is never refused by the platform allowance; a failing one is never
      // replaced by the platform key.
      return own.get().status() == AiKeyStatus.ACTIVE;
    }
    return !platformCapReached(botId);
  }

  @Override
  public double usedFraction(String botId) {
    if (botId == null) {
      return 0;
    }
    boolean ownAnthropic = ownerKey(botId, AiProvider.ANTHROPIC)
        .filter(k -> k.status() == AiKeyStatus.ACTIVE).isPresent();
    return ownAnthropic ? 0 : read(botId).fraction();
  }

  @Override
  public boolean voicePlanAllowed(String botId) {
    return voiceAccount(botId)
        .map(a -> sponsored(a) || !isLegacyCapped(a) || isEffectiveNonFree(a))
        .orElse(true);
  }

  /** Does the account's effective plan (spec account-plans) allow voice? A failed read allows the
   *  call, like {@link #voiceAccount}: the plan check must never be what takes calls down. */
  private boolean isEffectiveNonFree(AccountMonth account) {
    if (planResolver == null || account.userId() == null || account.userId().isBlank()) {
      return false;
    }
    try {
      return planResolver.effectivePlan(UserId.of(account.userId())) != Plan.FREE;
    } catch (RuntimeException ex) {
      log.log(Level.WARNING, "[spend-cap] plan read failed for account " + account.userId()
          + ", allowing the call: " + ex.getMessage());
      return true;
    }
  }

  @Override
  public boolean platformVoiceAllowed(String botId) {
    return voiceAccount(botId)
        .map(a -> sponsored(a) || (inGrace(a) && !isLegacyCapped(a)))
        .orElse(true);
  }

  private Optional<AccountMonth> voiceAccount(String botId) {
    if (botId == null) {
      return Optional.empty();
    }
    try {
      return repository.forBot(botId, monthStart(clock.now()).toInstant());
    } catch (RuntimeException ex) {
      log.log(Level.WARNING, "[spend-cap] account read failed for bot " + botId
          + ", allowing the call: " + ex.getMessage());
      return Optional.empty();
    }
  }

  private static boolean sponsored(AccountMonth account) {
    return account.capOverrideMicros() != null && account.capOverrideMicros() < 0;
  }

  /** True on the plan that has no paid tier behind it (FREE, or no plan at all). */
  private static boolean isLegacyCapped(AccountMonth account) {
    return account.plan() == null
        || LEGACY_CAPPED_PLAN.equals(account.plan().toUpperCase(Locale.ROOT));
  }

  /** The owner's stored key; empty when there is none or the store cannot be read (fail open). */
  private Optional<Key> ownerKey(String botId, AiProvider provider) {
    try {
      return ownerKeys.find(botId, provider);
    } catch (RuntimeException ex) {
      log.log(Level.WARNING, "[spend-cap] owner key lookup failed for bot " + botId
          + ", treating as none: " + ex.getClass().getSimpleName());
      return Optional.empty();
    }
  }

  private Cached read(String botId) {
    Instant now = clock.now();
    if (botId == null) {
      return new Cached(now, false, 0);
    }
    Cached hit = cache.get(botId);
    if (hit != null && hit.at().plus(CACHE_TTL).isAfter(now)) {
      return hit;
    }
    Cached fresh;
    try {
      ZonedDateTime month = monthStart(now);
      fresh = repository.forBot(botId, month.toInstant())
          .map(a -> budget(a, month))
          .map(b -> new Cached(now, b.reached(), fraction(b)))
          .orElseGet(() -> new Cached(now, false, 0));
    } catch (RuntimeException ex) {
      // Fail open: a ledger outage must not silence every bot on the platform.
      log.log(Level.WARNING, "[spend-cap] budget read failed for bot " + botId
          + ", allowing: " + ex.getMessage());
      return new Cached(now, false, 0);
    }
    cache.put(botId, fresh);
    return fresh;
  }

  private static double fraction(SpendBudget budget) {
    if (!budget.capped()) {
      return 0;
    }
    return budget.capMicros() <= 0 ? 1 : (double) budget.spentMicros() / budget.capMicros();
  }

  /** The account's budget this month; uncapped and zero for an unknown account. */
  public SpendBudget forUser(String userId) {
    ZonedDateTime month = monthStart(clock.now());
    return repository.forUser(userId, month.toInstant())
        .map(a -> budget(a, month))
        .orElseGet(() -> new SpendBudget(userId, null, null, 0, null, period(month),
            month.plusMonths(1).toInstant()));
  }

  /** The owner emails, each claimed once (spec ai-provider-keys):
   *  <ul>
   *    <li>80 % and 100 % of the platform allowance, once a month, for accounts with no working
   *        Anthropic key (with one the assistant never stops, so the email would be false);</li>
   *    <li>the notice period: one email at its start and one in its last week;</li>
   *    <li>an own key that stopped working: one email per failure.</li>
   *  </ul>
   *  Returns the emails sent. */
  public int notifyOwners() {
    Instant now = clock.now();
    ZonedDateTime month = monthStart(now);
    int sent = 0;
    List<AccountMonth> owners = repository.owners(month.toInstant());
    for (AccountMonth account : owners) {
      SpendBudget budget = budget(account, month);
      if (budget.email() == null || hasActiveAnthropicKey(budget.userId())) {
        continue;
      }
      sent += notifyGrace(account, budget, now);
      if (!budget.capped()) {
        continue;
      }
      if (budget.reached()) {
        // Crossing straight past 80 % in one interval: the 100 % email says everything, so the
        // warning slot is taken silently rather than sent after it.
        alerts.claim(budget.userId(), KIND_WARN, budget.period(), now);
        if (alerts.claim(budget.userId(), KIND_REACHED, budget.period(), now)
            && send(budget, true)) {
          sent++;
        }
      } else if (budget.percentUsed() >= WARN_PERCENT
          && alerts.claim(budget.userId(), KIND_WARN, budget.period(), now)
          && send(budget, false)) {
        sent++;
      }
    }
    return sent + notifyFailingKeys(owners, month);
  }

  private boolean hasActiveAnthropicKey(String userId) {
    try {
      return ownerKeys.findForAccount(userId, AiProvider.ANTHROPIC)
          .filter(k -> k.status() == AiKeyStatus.ACTIVE).isPresent();
    } catch (RuntimeException ex) {
      return false;
    }
  }

  /** Accounts in their notice period: the start email once, then one in the last 7 days. The
   *  claim period is the notice's end date, so a later notice for the same account is a new one. */
  private int notifyGrace(AccountMonth account, SpendBudget budget, Instant now) {
    Instant until = budget.graceUntil();
    if (until == null || account.capOverrideMicros() != null) {
      return 0;
    }
    String period = DateTimeFormatter.ISO_LOCAL_DATE.format(until.atZone(zone));
    int sent = 0;
    if (alerts.claim(budget.userId(), KIND_GRACE_START, period, now)
        && sendGrace(budget, until, false)) {
      sent++;
    }
    if (!now.isBefore(until.minus(Duration.ofDays(7)))
        && alerts.claim(budget.userId(), KIND_GRACE_7D, period, now)
        && sendGrace(budget, until, true)) {
      sent++;
    }
    return sent;
  }

  private int notifyFailingKeys(List<AccountMonth> owners, ZonedDateTime month) {
    int sent = 0;
    Map<String, AccountMonth> byUser = new java.util.HashMap<>();
    owners.forEach(o -> byUser.put(o.userId(), o));
    for (var failing : ownerKeys.unnotifiedFailing()) {
      AccountMonth account = byUser.get(failing.userId());
      if (account == null || account.email() == null) {
        continue;
      }
      if (ownerKeys.claimFailingNotice(failing.userId(), failing.provider())
          && sendKeyFailing(account, failing.provider(), failing.reason())) {
        sent++;
      }
    }
    return sent;
  }

  private boolean send(SpendBudget budget, boolean reached) {
    boolean english = "en".equals(budget.language());
    String cap = usd(budget.capMicros());
    String spent = usd(budget.spentMicros());
    String resets = DateTimeFormatter.ISO_LOCAL_DATE.format(budget.resetsAt().atZone(zone));
    String subject;
    String body;
    if (english) {
      subject = reached
          ? "Your ExpressAi assistant has paused its AI replies for this month"
          : "You've used " + budget.percentUsed() + "% of your free monthly AI allowance";
      body = (reached
          ? "Your account has used the free monthly AI allowance of " + cap + " that ExpressAi "
              + "covers (" + spent + " spent). Until " + resets + " your assistant stops "
              + "generating AI replies: customers who write get one short notice, and you can "
              + "keep answering them yourself from WhatsApp or the dashboard. Commands, catalog "
              + "and checkout keep working.\n\n"
              + "To bring it back now, add your own Anthropic key: your assistant resumes as "
              + "soon as it is saved, and you pay Anthropic directly for what it uses.\n\n"
          : "Your account has used " + spent + " of the " + cap + " free AI allowance ExpressAi "
              + "covers every month. When it runs out, AI replies pause until " + resets
              + ".\n\nTo keep your assistant going, add your own Anthropic key: you pay "
              + "Anthropic directly for what it uses.\n\n")
          + "Add your AI key: " + dashboardUrl + "\n\n"
          + "— The ExpressAi team";
    } else {
      subject = reached
          ? "Tu bot de ExpressAi ha pausado sus respuestas con IA este mes"
          : "Has usado el " + budget.percentUsed() + "% de tu asignación gratuita de IA";
      body = (reached
          ? "Tu cuenta ha usado la asignación mensual gratuita de IA de " + cap + " que cubre "
              + "ExpressAi (" + spent + " gastados). Hasta el " + resets + " tu asistente deja de "
              + "generar respuestas con IA: los clientes que escriban reciben un aviso breve, y "
              + "tú puedes seguir respondiéndoles desde WhatsApp o el panel. Los comandos, el "
              + "catálogo y el pago siguen funcionando.\n\n"
              + "Para recuperarlo ahora, añade tu propia clave de Anthropic: el asistente vuelve "
              + "en cuanto se guarda, y tú pagas a Anthropic directamente por lo que use.\n\n"
          : "Tu cuenta ha gastado " + spent + " de la asignación gratuita de IA de " + cap
              + " que cubre ExpressAi cada mes. Al agotarse, las respuestas con IA se pausan "
              + "hasta el " + resets + ".\n\nPara que tu asistente siga funcionando, añade tu "
              + "propia clave de Anthropic: tú pagas a Anthropic directamente por lo que use.\n\n")
          + "Añade tu clave de IA: " + dashboardUrl + "\n\n"
          + "— El equipo de ExpressAi";
    }
    return deliver(budget.email(), budget.userId(), subject, body);
  }

  private boolean sendGrace(SpendBudget budget, Instant until, boolean lastWeek) {
    boolean english = "en".equals(budget.language());
    String cap = usd(planCapsMicros.get(LEGACY_CAPPED_PLAN));
    String date = DateTimeFormatter.ISO_LOCAL_DATE.format(until.atZone(zone));
    String subject;
    String body;
    if (english) {
      subject = lastWeek
          ? "Your AI notice period ends on " + date
          : "Add your AI keys before " + date;
      body = "ExpressAi now covers a free AI allowance of " + cap + " per account per month. "
          + "Beyond it, your assistant runs on your own AI keys: Anthropic for replies, OpenAI "
          + "for voice notes and calls, Gemini for AI image designs. You pay each provider "
          + "directly for what you use.\n\n"
          + "Until " + date + " nothing changes for your account. From then on, an account "
          + "without an Anthropic key stops its AI replies once the " + cap + " is used.\n\n"
          + "Add your AI keys: " + dashboardUrl + "\n\n— The ExpressAi team";
    } else {
      subject = lastWeek
          ? "Tu periodo de aviso de IA termina el " + date
          : "Añade tus claves de IA antes del " + date;
      body = "ExpressAi cubre ahora una asignación gratuita de IA de " + cap + " por cuenta y "
          + "mes. Más allá, tu asistente funciona con tus propias claves de IA: Anthropic para "
          + "las respuestas, OpenAI para notas de voz y llamadas, Gemini para los diseños de "
          + "imagen con IA. Pagas a cada proveedor directamente por lo que uses.\n\n"
          + "Hasta el " + date + " no cambia nada en tu cuenta. A partir de entonces, una cuenta "
          + "sin clave de Anthropic deja de responder con IA al agotar los " + cap + ".\n\n"
          + "Añade tus claves de IA: " + dashboardUrl + "\n\n— El equipo de ExpressAi";
    }
    return deliver(budget.email(), budget.userId(), subject, body);
  }

  private boolean sendKeyFailing(AccountMonth account, AiProvider provider,
      AiKeyFailureReason reason) {
    boolean english = "en".equals(account.language());
    String name = switch (provider) {
      case ANTHROPIC -> "Anthropic";
      case OPENAI -> "OpenAI";
      case GEMINI -> "Gemini";
    };
    String subject = english
        ? "Your " + name + " key stopped working"
        : "Tu clave de " + name + " ha dejado de funcionar";
    String why = switch (reason == null ? AiKeyFailureReason.INVALID_KEY : reason) {
      case INVALID_KEY -> english ? "it is no longer valid" : "ya no es válida";
      case NO_CREDIT -> english ? "the account is out of credit" : "la cuenta se ha quedado sin saldo";
      case PERMISSION -> english ? "it is not allowed to make this call" : "no tiene permiso para esta llamada";
    };
    String body = english
        ? name + " refused the key you added: " + why + ". We never switch to the platform's "
            + "key instead, so the " + name + " features of your assistants are paused until "
            + "you replace it. Customers who write get a short notice meanwhile.\n\n"
            + "Replace your key: " + dashboardUrl + "\n\n— The ExpressAi team"
        : name + " ha rechazado la clave que añadiste: " + why + ". Nunca pasamos a la clave "
            + "de la plataforma en su lugar, así que las funciones de " + name + " de tus "
            + "asistentes quedan en pausa hasta que la sustituyas. Los clientes que escriban "
            + "reciben un aviso breve mientras tanto.\n\n"
            + "Sustituye tu clave: " + dashboardUrl + "\n\n— El equipo de ExpressAi";
    return deliver(account.email(), account.userId(), subject, body);
  }

  private boolean deliver(String to, String userId, String subject, String body) {
    try {
      notifier.send(to, subject, body);
      return true;
    } catch (RuntimeException ex) {
      // The claim stays, like the operator alerts: a lost email beats one every interval.
      log.log(Level.WARNING, "[spend-cap] owner email to " + userId + " not sent: "
          + ex.getMessage());
      return false;
    }
  }

  SpendBudget budget(AccountMonth account, ZonedDateTime month) {
    long voiceMicros = Math.round(account.voiceSeconds() / 60d * voiceUsdPerMinute * 1_000_000d);
    return new SpendBudget(account.userId(), account.email(), account.language(),
        account.meteredMicros() + voiceMicros, capOf(account), period(month),
        month.plusMonths(1).toInstant(), inGrace(account) ? account.graceUntil() : null);
  }

  private Long capOf(AccountMonth account) {
    Long override = account.capOverrideMicros();
    if (override != null) {
      return override < 0 ? null : override;
    }
    String plan = account.plan() == null ? "FREE" : account.plan().toUpperCase(Locale.ROOT);
    if (inGrace(account)) {
      // The notice period keeps the rule from before this change: only one plan had a cap.
      return LEGACY_CAPPED_PLAN.equals(plan) ? planCapsMicros.get(LEGACY_CAPPED_PLAN) : null;
    }
    return planCapsMicros.getOrDefault(plan, planCapsMicros.get(LEGACY_CAPPED_PLAN));
  }

  private boolean inGrace(AccountMonth account) {
    return account.graceUntil() != null && account.graceUntil().isAfter(clock.now());
  }

  private ZonedDateTime monthStart(Instant now) {
    return now.atZone(zone).toLocalDate().withDayOfMonth(1).atStartOfDay(zone);
  }

  private static String period(ZonedDateTime month) {
    return month.format(DateTimeFormatter.ofPattern("yyyy-MM"));
  }

  static String usd(long micros) {
    return String.format(Locale.ROOT, "$%.2f", micros / 1_000_000d);
  }
}
