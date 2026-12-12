package com.expressai.application.automation;

import com.expressai.application.port.out.AnnouncementScheduleRepository;
import com.expressai.domain.automation.AutomationAvailability;
import com.expressai.domain.automation.AutomationCategory;
import com.expressai.domain.automation.AutomationDefinition;
import com.expressai.domain.automation.AutomationTrigger;
import com.expressai.domain.entity.AnnouncementSchedule;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.enums.BotCategory;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** Recurring announcements: the owner's saved templates go out automatically on the configured
 *  local days-of-week + time. Generalist (any bot category) but gated by the
 *  SCHEDULED_ANNOUNCEMENTS capability. No generic config schema: picking a template, its variable
 *  values and an audience needs the dedicated panel, so configuration lives there. */
@Component
public final class ScheduledAnnouncementsAutomation implements Automation {

  private static final AutomationDefinition DEFINITION = new AutomationDefinition(
      AutomationKeys.SCHEDULED_ANNOUNCEMENTS,
      "Scheduled announcements",
      "Sends an approved template to the chosen contacts automatically on the days of the week"
          + " and time you pick; contacts who unsubscribed are always skipped and every run gets"
          + " a delivery report.",
      AutomationCategory.MARKETING,
      BotCategory.GENERAL,
      Optional.of(Bot.CAPABILITY_SCHEDULED_ANNOUNCEMENTS),
      AutomationAvailability.CATALOG,
      AutomationTrigger.SCHEDULED);

  private final AnnouncementScheduleRepository schedules;

  public ScheduledAnnouncementsAutomation(AnnouncementScheduleRepository schedules) {
    this.schedules = Objects.requireNonNull(schedules, "schedules");
  }

  @Override
  public AutomationDefinition definition() {
    return DEFINITION;
  }

  @Override
  public AutomationState read(Bot bot) {
    List<AnnouncementSchedule> list = schedules.findByBotId(bot.id());
    // Read-only summary for the catalog card; editing happens in the dedicated panel.
    Map<String, Object> config = new LinkedHashMap<>();
    config.put("scheduleCount", list.size());
    boolean anyEnabled = list.stream().anyMatch(AnnouncementSchedule::enabled);
    return new AutomationState(anyEnabled, config);
  }
}
