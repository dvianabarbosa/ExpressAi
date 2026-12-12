package com.expressai.web.admin;

import com.expressai.application.port.in.GetSpendReportUseCase;
import com.expressai.application.port.in.GetSpendReportUseCase.AccountSpend;
import com.expressai.application.port.in.GetSpendReportUseCase.Amounts;
import com.expressai.application.port.in.GetSpendReportUseCase.SpendReport;
import com.expressai.web.security.AuthenticatedUser;
import java.time.Instant;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** {@code GET /api/admin/spend} — every account's metered spend, operator only
 *  (spec 2026-09-25-account-spend-monitor §5). Amounts go out in USD. */
@RestController
@RequestMapping("/api/admin/spend")
public class AdminSpendController {

  private final GetSpendReportUseCase reports;
  private final Set<String> adminEmails;

  public AdminSpendController(GetSpendReportUseCase reports,
      @Value("${expressai.admin.emails:}") String adminEmails) {
    this.reports = reports;
    this.adminEmails = Arrays.stream(adminEmails.split(","))
        .map(e -> e.trim().toLowerCase(Locale.ROOT))
        .filter(e -> !e.isEmpty())
        .collect(Collectors.toUnmodifiableSet());
  }

  record AmountsResponse(double today, double last7, double last30, double monthToDate) {
    static AmountsResponse of(Amounts a) {
      return new AmountsResponse(usd(a.today()), usd(a.last7()), usd(a.last30()),
          usd(a.monthToDate()));
    }
  }

  /** {@code estimated} is the backfilled part of {@code total} (replies before metering). */
  record AccountResponse(String userId, String email, String plan, List<String> bots,
      AmountsResponse total, AmountsResponse estimated, Map<String, Double> byFeature30d,
      long voiceMinutes30d, AmountsResponse ownerPaid) {}

  /** {@code ownerPaid} is what owners' own AI keys paid; it is in none of the other figures. */
  record SpendResponse(Instant generatedAt, AmountsResponse platform,
      AmountsResponse estimated, AmountsResponse unattributed, List<AccountResponse> accounts,
      AmountsResponse ownerPaid) {}

  @GetMapping
  public SpendResponse get(@AuthenticationPrincipal AuthenticatedUser user) {
    if (user == null || !adminEmails.contains(user.email().toLowerCase(Locale.ROOT))) {
      throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    }
    SpendReport report = reports.report();
    return new SpendResponse(report.generatedAt(), AmountsResponse.of(report.platform()),
        AmountsResponse.of(report.estimated()), AmountsResponse.of(report.unattributed()),
        report.accounts().stream().map(AdminSpendController::toResponse).toList(),
        AmountsResponse.of(report.ownerPaid()));
  }

  private static AccountResponse toResponse(AccountSpend a) {
    Map<String, Double> byFeature = new LinkedHashMap<>();
    a.byFeature().entrySet().stream()
        .sorted(Map.Entry.<String, Long>comparingByValue().reversed())
        .forEach(e -> byFeature.put(e.getKey(), usd(e.getValue())));
    return new AccountResponse(a.userId(), a.email(), a.plan(), a.botNames(),
        AmountsResponse.of(a.total()), AmountsResponse.of(a.estimated()), byFeature,
        Math.round(a.voiceSeconds30d() / 60d), AmountsResponse.of(a.ownerPaid()));
  }

  private static double usd(long micros) {
    return Math.round(micros / 10_000d) / 100d; // cents precision
  }
}
