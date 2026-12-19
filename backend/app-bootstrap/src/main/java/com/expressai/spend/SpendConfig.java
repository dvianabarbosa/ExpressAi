package com.expressai.spend;

import com.expressai.application.plan.PlanResolver;
import com.expressai.application.port.in.GetSpendReportUseCase;
import com.expressai.application.port.out.AiKeyRemovalNotices;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.OwnerSpendNotifier;
import com.expressai.application.port.out.SpendAlertNotifier;
import com.expressai.application.port.out.SpendAlertRepository;
import com.expressai.application.port.out.SpendBudgetRepository;
import com.expressai.application.port.out.SpendReportRepository;
import com.expressai.application.port.out.UsageEventRepository;
import com.expressai.application.port.out.UsageMeter;
import com.expressai.application.spend.AiCredentials;
import com.expressai.application.spend.AiCredentialsService;
import com.expressai.application.spend.AiKeyRemovalNoticeService;
import com.expressai.application.spend.MeterUsageService;
import com.expressai.application.spend.ModelPrice;
import com.expressai.application.spend.SpendAlertService;
import com.expressai.application.spend.SpendBudgetService;
import com.expressai.application.spend.SpendPricing;
import com.expressai.application.spend.SpendReportService;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Wires the spend monitor's application services from {@link SpendProperties}. */
@Configuration
@EnableConfigurationProperties(SpendProperties.class)
public class SpendConfig {

  private static final Logger log = LoggerFactory.getLogger(SpendConfig.class);

  @Bean
  SpendPricing spendPricing(SpendProperties props) {
    Map<String, ModelPrice> prices = new LinkedHashMap<>();
    props.getPrices().forEach((model, p) -> prices.put(model, new ModelPrice(
        p.getInputPerMtok(), p.getOutputPerMtok(), p.getCacheReadPerMtok(),
        p.getCacheWritePerMtok(), p.getUnitUsd())));
    return new SpendPricing(prices, props.getWebSearchUsd());
  }

  @Bean
  UsageMeter usageMeter(UsageEventRepository events, SpendPricing pricing, Clock clock,
      SpendBudgetService budgets) {
    return new MeterUsageService(events, pricing, clock, budgets);
  }

  /** Also the {@link com.expressai.application.spend.SpendGuard} every capped entry point and
   *  gateway asks (specs 2026-10-06-spend-cap and ai-allowance). A blank plan setting means the
   *  operator set nothing: the service then applies the hosted default when billing is
   *  configured, and no allowance otherwise. */
  @Bean
  SpendBudgetService spendBudgets(SpendBudgetRepository repository, SpendAlertRepository alerts,
      OwnerSpendNotifier notifier, Clock clock, SpendProperties props,
      PlanResolver planResolver) {
    Map<String, Long> caps = new LinkedHashMap<>();
    props.getMonthlyCapsUsd().forEach((plan, usd) -> {
      if (usd != null && !usd.isBlank()) {
        caps.put(plan.toUpperCase(Locale.ROOT), Math.round(parseUsd(plan, usd) * 1_000_000));
      }
    });
    SpendBudgetService service = new SpendBudgetService(repository, alerts, notifier, clock,
        ZoneId.of(props.getZone()), caps, planResolver.billingConfigured(),
        props.getVoiceUsdPerMinute(), props.getDashboardUrl());
    service.setPlanResolver(planResolver);
    log.info("[spend] {}", service.describeAllowances());
    return service;
  }

  private static double parseUsd(String plan, String usd) {
    try {
      return Double.parseDouble(usd.trim());
    } catch (NumberFormatException ex) {
      throw new IllegalStateException("SPEND_CAP_" + plan.toUpperCase(Locale.ROOT)
          + "_USD must be a number of US dollars, or blank; got " + usd, ex);
    }
  }

  /** The key every paid gateway call uses: the instance's own, once the account's allowance
   *  admits the call. Every paid gateway takes its key from here. */
  @Bean
  AiCredentials aiCredentials(SpendBudgetService budgets,
      @Value("${expressai.ai.anthropic.api-key:}") String anthropicKey,
      @Value("${expressai.ai.openai.api-key:}") String openAiKey,
      @Value("${expressai.instagram-lab.gemini-api-key:}") String geminiKey) {
    return new AiCredentialsService(budgets, provider -> switch (provider) {
      case ANTHROPIC -> anthropicKey;
      case OPENAI -> openAiKey;
      case GEMINI -> geminiKey;
    });
  }

  /** One "your AI key was deleted, revoke it" email per owner who had one (spec
   *  credential-storage). Needs platform mail: without {@code MAIL_FROM} the rows wait. */
  @Bean
  AiKeyRemovalNoticeService aiKeyRemovalNotices(AiKeyRemovalNotices notices,
      OwnerSpendNotifier notifier, Clock clock, @Value("${expressai.mail.from:}") String mailFrom) {
    return new AiKeyRemovalNoticeService(notices, notifier, clock, !mailFrom.isBlank());
  }

  @Bean
  GetSpendReportUseCase spendReport(SpendReportRepository repository, Clock clock,
      SpendProperties props) {
    return new SpendReportService(repository, clock, ZoneId.of(props.getZone()),
        props.getVoiceUsdPerMinute());
  }

  @Bean
  SpendAlertService spendAlerts(GetSpendReportUseCase reports, SpendAlertRepository alerts,
      SpendAlertNotifier notifier, SpendProperties props) {
    SpendProperties.Alerts a = props.getAlerts();
    boolean recipient = !a.getTo().isBlank();
    if (a.isEnabled() && !recipient) {
      log.info("SPEND_ALERTS_TO is not set: spend threshold emails and the daily digest are"
          + " skipped (thresholds are still recorded in spend_alerts).");
    }
    return new SpendAlertService(reports, alerts, notifier, ZoneId.of(props.getZone()),
        new SpendAlertService.Settings(a.isEnabled(), Math.round(a.getDailyUsd() * 1_000_000),
            Math.round(a.getMonthlyUsd() * 1_000_000), recipient));
  }
}
