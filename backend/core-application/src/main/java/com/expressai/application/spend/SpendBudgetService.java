package com.expressai.application.spend;

import com.expressai.application.plan.PlanResolver;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.OwnerSpendNotifier;
import com.expressai.application.port.out.SpendAlertRepository;
import com.expressai.application.port.out.SpendBudgetRepository;
import com.expressai.application.port.out.SpendBudgetRepository.AccountMonth;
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
import java.util.stream.Collectors;

/** The monthly AI allowance (specs 2026-10-06-spend-cap and ai-allowance): what an account may
 *  spend per calendar month on the instance's keys, whether a bot is over it, and the owner's
 *  80 % / 100 % emails.
 *
 *  <p>The allowance resolves in this order: {@code users.spend_cap_micros} when set (negative =
 *  uncapped, the sponsor override); the amount the operator set for the plan; the built-in hosted
 *  amount ({@link #HOSTED_DEFAULTS_MICROS}) when billing is configured; otherwise uncapped. A plan
 *  with no entry of its own uses the FREE entry, so no plan is uncapped by accident.
 *
 *  <p>Spend is MEASURED ledger cost paid by the platform plus voice minutes priced like the admin
 *  report — the V117 estimates and calls recorded as paid by the owner never count. */
public final class SpendBudgetService implements SpendGuard {

  private static final Logger log = System.getLogger(SpendBudgetService.class.getName());
  /** How long one "is this bot capped?" answer is reused. Bounds the overshoot to a minute of
   *  traffic while keeping the ledger sum off the per-call hot path. */
  static final Duration CACHE_TTL = Duration.ofSeconds(60);
  /** The plan whose allowance a plan without its own entry uses. */
  static final String FALLBACK_PLAN = "FREE";
  /** The hosted service's allowance per plan, used when billing is configured and the operator
   *  set none: about 15-20 % of each plan's list price. Configuration overrides them. */
  static final Map<String, Long> HOSTED_DEFAULTS_MICROS = Map.of(
      "FREE", 2_000_000L, "BASIC", 5_000_000L, "PRO", 15_000_000L, "BUSINESS", 40_000_000L);
  private static final List<String> PLAN_ORDER = List.of("FREE", "BASIC", "PRO", "BUSINESS");
  static final String KIND_WARN = "CAP_80";
  static final String KIND_REACHED = "CAP_100";
  static final int WARN_PERCENT = 80;

  private record Cached(Instant at, boolean reached, double fraction) {}

  private final SpendBudgetRepository repository;
  private final SpendAlertRepository alerts;
  private final OwnerSpendNotifier notifier;
  private final Clock clock;
  private final ZoneId zone;
  private final Map<String, Long> operatorCapsMicros;
  private final boolean billingConfigured;
  private final double voiceUsdPerMinute;
  private final String dashboardUrl;
  private final Map<String, Cached> cache = new ConcurrentHashMap<>();
  private PlanResolver planResolver;

  /** @param operatorCapsMicros the allowances the operator set, keyed by upper-case plan; a plan
   *      the operator left blank is absent
   *  @param billingConfigured whether this instance sells plans (see
   *      {@link PlanResolver#billingConfigured()}) */
  public SpendBudgetService(SpendBudgetRepository repository, SpendAlertRepository alerts,
      OwnerSpendNotifier notifier, Clock clock, ZoneId zone, Map<String, Long> operatorCapsMicros,
      boolean billingConfigured, double voiceUsdPerMinute, String dashboardUrl) {
    this.repository = Objects.requireNonNull(repository, "repository");
    this.alerts = Objects.requireNonNull(alerts, "alerts");
    this.notifier = Objects.requireNonNull(notifier, "notifier");
    this.clock = Objects.requireNonNull(clock, "clock");
    this.zone = Objects.requireNonNull(zone, "zone");
    this.operatorCapsMicros = Map.copyOf(operatorCapsMicros);
    this.billingConfigured = billingConfigured;
    this.voiceUsdPerMinute = voiceUsdPerMinute;
    this.dashboardUrl = Objects.requireNonNull(dashboardUrl, "dashboardUrl");
  }

  public void setPlanResolver(PlanResolver planResolver) {
    this.planResolver = planResolver;
  }

  /** One line for the startup log: the allowance each plan gets on this instance. */
  public String describeAllowances() {
    if (PLAN_ORDER.stream().allMatch(plan -> planCap(plan) == null)) {
      return "AI allowance: uncapped (no billing)";
    }
    return "AI allowance per month: " + PLAN_ORDER.stream()
        .map(plan -> plan + " " + (planCap(plan) == null ? "uncapped" : usd(planCap(plan))))
        .collect(Collectors.joining(", "));
  }

  @Override
  public boolean platformCapReached(String botId) {
    return read(botId).reached();
  }

  @Override
  public double usedFraction(String botId) {
    return botId == null ? 0 : read(botId).fraction();
  }

  @Override
  public boolean voicePlanAllowed(String botId) {
    return voiceAccount(botId)
        .map(a -> sponsored(a) || (planResolver == null ? hasPaidPlan(a) : isEffectiveNonFree(a)))
        .orElse(true);
  }

  /** True when the stored plan is one with a paid tier behind it (not FREE, not missing). Only
   *  for a service built without a {@link PlanResolver}: {@code users.plan} is the Instagram Lab
   *  tier, so with a resolver the effective plan alone decides. */
  private static boolean hasPaidPlan(AccountMonth account) {
    return account.plan() != null
        && !FALLBACK_PLAN.equals(account.plan().toUpperCase(Locale.ROOT));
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

  /** The owner emails, each claimed once (spec ai-allowance): 80 % and 100 % of the allowance,
   *  once a month, for accounts that have one. Returns the emails sent. */
  public int notifyOwners() {
    Instant now = clock.now();
    ZonedDateTime month = monthStart(now);
    int sent = 0;
    for (AccountMonth account : repository.owners(month.toInstant())) {
      SpendBudget budget = budget(account, month);
      if (budget.email() == null || !budget.capped()) {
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
    return sent;
  }

  /** Does this instance let owners buy a plan? Decides whether the emails say "upgrade". */
  private boolean checkoutOffered() {
    return planResolver != null && !planResolver.checkoutPlans().isEmpty();
  }

  private boolean send(SpendBudget budget, boolean reached) {
    boolean english = "en".equals(budget.language());
    boolean upgrade = checkoutOffered();
    String cap = usd(budget.capMicros());
    String spent = usd(budget.spentMicros());
    String resets = DateTimeFormatter.ISO_LOCAL_DATE.format(budget.resetsAt().atZone(zone));
    String subject;
    String body;
    if (english) {
      subject = reached
          ? "Your ExpressAi assistant has paused its AI replies for this month"
          : "You've used " + budget.percentUsed() + "% of your monthly AI allowance";
      body = (reached
          ? "Your account has used its monthly AI allowance of " + cap + " (" + spent
              + " spent). Until " + resets + " your assistant stops generating AI replies: "
              + "customers who write get one short notice, and you can keep answering them "
              + "yourself from WhatsApp or the dashboard. Commands, catalog and checkout keep "
              + "working.\n\n"
          : "Your account has used " + spent + " of its " + cap + " monthly AI allowance. When "
              + "it runs out, AI replies pause until " + resets + ".\n\n")
          + (upgrade
              ? "To get a bigger allowance, upgrade your plan: "
              : "The allowance resets on " + resets + ". Billing page: ")
          + dashboardUrl + "\n\n— The ExpressAi team";
    } else {
      subject = reached
          ? "Tu bot de ExpressAi ha pausado sus respuestas con IA este mes"
          : "Has usado el " + budget.percentUsed() + "% de tu asignación mensual de IA";
      body = (reached
          ? "Tu cuenta ha usado su asignación mensual de IA de " + cap + " (" + spent
              + " gastados). Hasta el " + resets + " tu asistente deja de generar respuestas "
              + "con IA: los clientes que escriban reciben un aviso breve, y tú puedes seguir "
              + "respondiéndoles desde WhatsApp o el panel. Los comandos, el catálogo y el pago "
              + "siguen funcionando.\n\n"
          : "Tu cuenta ha gastado " + spent + " de su asignación mensual de IA de " + cap
              + ". Al agotarse, las respuestas con IA se pausan hasta el " + resets + ".\n\n")
          + (upgrade
              ? "Para tener una asignación mayor, mejora tu plan: "
              : "La asignación se renueva el " + resets + ". Página de facturación: ")
          + dashboardUrl + "\n\n— El equipo de ExpressAi";
    }
    return deliver(budget.email(), budget.userId(), subject, body);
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
        month.plusMonths(1).toInstant());
  }

  /** The account's allowance in micro-USD, or null when uncapped. The plan is the account's
   *  effective plan (spec account-plans), never {@code users.plan}, which is the Instagram Lab
   *  tier and is not what Stripe sets. A plan that cannot be read leaves the account uncapped
   *  for this read: the guard fails open rather than silencing a paying account at the FREE
   *  amount. */
  private Long capOf(AccountMonth account) {
    Long override = account.capOverrideMicros();
    if (override != null) {
      return override < 0 ? null : override;
    }
    if (planResolver == null) {
      // Built by hand (tests): no resolver, so the stored plan is the only plan there is.
      return planCap(account.plan() == null ? null : account.plan().toUpperCase(Locale.ROOT));
    }
    Optional<Plan> plan = effectivePlan(account);
    return plan.isEmpty() ? null : planCap(plan.get().name());
  }

  /** The account's effective plan, or empty when it cannot be read (logged). */
  private Optional<Plan> effectivePlan(AccountMonth account) {
    if (account.userId() == null || account.userId().isBlank()) {
      return Optional.of(planResolver.defaultPlan());
    }
    try {
      return Optional.of(planResolver.effectivePlan(UserId.of(account.userId())));
    } catch (RuntimeException ex) {
      log.log(Level.WARNING, "[spend-cap] plan read failed for account " + account.userId()
          + ", leaving it uncapped for now: " + ex.getMessage());
      return Optional.empty();
    }
  }

  /** The allowance of {@code plan} on this instance: the operator's amount, else the hosted
   *  default when billing is configured, else null (uncapped). A plan with no entry of its own
   *  resolves as {@link #FALLBACK_PLAN}. */
  private Long planCap(String plan) {
    String key = plan != null && HOSTED_DEFAULTS_MICROS.containsKey(plan) ? plan : FALLBACK_PLAN;
    Long operator = operatorCapsMicros.get(key);
    if (operator != null) {
      return operator;
    }
    return billingConfigured ? HOSTED_DEFAULTS_MICROS.get(key) : null;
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
