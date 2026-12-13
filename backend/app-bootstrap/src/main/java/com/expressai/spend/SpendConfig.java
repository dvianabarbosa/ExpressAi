package com.expressai.spend;

import com.expressai.application.plan.PlanResolver;
import com.expressai.application.port.in.GetSpendReportUseCase;
import com.expressai.application.port.out.AccountAiKeyRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.OwnerSpendNotifier;
import com.expressai.application.port.out.SecretCipher;
import com.expressai.application.port.out.SpendAlertNotifier;
import com.expressai.application.port.out.SpendAlertRepository;
import com.expressai.application.port.out.SpendBudgetRepository;
import com.expressai.application.port.out.SpendReportRepository;
import com.expressai.application.port.out.UsageEventRepository;
import com.expressai.application.port.out.UsageMeter;
import com.expressai.application.spend.AiCredentials;
import com.expressai.application.spend.AiCredentialsService;
import com.expressai.application.spend.MeterUsageService;
import com.expressai.application.spend.ModelPrice;
import com.expressai.application.spend.OwnerAiKeys;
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

  /** The owners' own provider keys, cached for a minute (spec ai-provider-keys, design D2). */
  @Bean
  OwnerAiKeys ownerAiKeys(AccountAiKeyRepository repository, SecretCipher cipher, Clock clock) {
    return new OwnerAiKeys(repository, cipher, clock);
  }

  /** Also the {@link com.expressai.application.spend.SpendGuard} every capped entry point and
   *  gateway asks (spec 2026-10-06-spend-cap). */
  @Bean
  SpendBudgetService spendBudgets(SpendBudgetRepository repository, SpendAlertRepository alerts,
      OwnerSpendNotifier notifier, Clock clock, SpendProperties props, OwnerAiKeys ownerKeys,
      PlanResolver planResolver) {
    Map<String, Long> caps = new LinkedHashMap<>();
    props.getMonthlyCapsUsd().forEach((plan, usd) ->
        caps.put(plan.toUpperCase(Locale.ROOT), Math.round(usd * 1_000_000)));
    SpendBudgetService service = new SpendBudgetService(repository, alerts, notifier, clock,
        ZoneId.of(props.getZone()), caps, ownerKeys, props.getVoiceUsdPerMinute(),
        props.getDashboardUrl());
    service.setPlanResolver(planResolver);
    return service;
  }

  /** Which key each paid gateway call uses: the owner's when they have one, else the platform's
   *  below. Every paid gateway takes its key from here. */
  @Bean
  AiCredentials aiCredentials(OwnerAiKeys ownerKeys, SpendBudgetService budgets,
      @Value("${expressai.ai.anthropic.api-key:}") String anthropicKey,
      @Value("${expressai.ai.openai.api-key:}") String openAiKey,
      @Value("${expressai.instagram-lab.gemini-api-key:}") String geminiKey) {
    return new AiCredentialsService(ownerKeys, budgets, provider -> switch (provider) {
      case ANTHROPIC -> anthropicKey;
      case OPENAI -> openAiKey;
      case GEMINI -> geminiKey;
    });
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
