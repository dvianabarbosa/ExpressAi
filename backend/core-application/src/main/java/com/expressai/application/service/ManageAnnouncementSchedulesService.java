package com.expressai.application.service;

import com.expressai.application.port.in.ManageAnnouncementSchedulesUseCase;
import com.expressai.application.port.out.AnnouncementScheduleRepository;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.domain.entity.AnnouncementSchedule;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.exception.CapabilityNotProvisionedException;
import com.expressai.domain.id.AnnouncementScheduleId;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Service;

/** CRUD over a bot's recurring announcement schedules. Every call asserts ownership; mutations
 *  additionally require the {@code SCHEDULED_ANNOUNCEMENTS} capability (mirroring the Surveys
 *  panel). Value validation — non-blank template, at least one weekday, hour/minute ranges, a
 *  known timezone — is enforced by the {@link AnnouncementSchedule} entity itself. */
@Service
public final class ManageAnnouncementSchedulesService
    implements ManageAnnouncementSchedulesUseCase {

  private final BotRepository bots;
  private final AnnouncementScheduleRepository schedules;
  private final IdGenerator ids;
  private final Clock clock;

  public ManageAnnouncementSchedulesService(
      BotRepository bots,
      AnnouncementScheduleRepository schedules,
      IdGenerator ids,
      Clock clock) {
    this.bots = Objects.requireNonNull(bots, "bots");
    this.schedules = Objects.requireNonNull(schedules, "schedules");
    this.ids = Objects.requireNonNull(ids, "ids");
    this.clock = Objects.requireNonNull(clock, "clock");
  }

  @Override
  public List<AnnouncementSchedule> list(Query query) {
    requireOwnedBot(query.botId(), query.requesterId());
    return schedules.findByBotId(query.botId());
  }

  @Override
  public AnnouncementSchedule create(CreateCommand command) {
    Bot bot = requireScheduleBot(command.botId(), command.requesterId());
    Draft d = command.draft();
    AnnouncementSchedule schedule = AnnouncementSchedule.create(
        AnnouncementScheduleId.of(ids.newId()), bot.id(), d.name(), d.templateName(),
        d.language(), d.headerParams(), d.bodyParams(), d.quickReplyPayloads(),
        d.recipientConversationIds(), d.sendDays(), d.sendHour(), d.sendMinute(), d.timezone(),
        d.enabled(), clock.now());
    return schedules.save(schedule);
  }

  @Override
  public AnnouncementSchedule update(UpdateCommand command) {
    requireScheduleBot(command.botId(), command.requesterId());
    AnnouncementSchedule schedule = requireBotSchedule(command.botId(), command.scheduleId());
    Draft d = command.draft();
    schedule.update(
        d.name(), d.templateName(), d.language(), d.headerParams(), d.bodyParams(),
        d.quickReplyPayloads(), d.recipientConversationIds(), d.sendDays(), d.sendHour(),
        d.sendMinute(), d.timezone(), d.enabled(), clock.now());
    return schedules.save(schedule);
  }

  @Override
  public void delete(DeleteCommand command) {
    requireScheduleBot(command.botId(), command.requesterId());
    schedules.findById(command.scheduleId())
        .filter(s -> s.botId().equals(command.botId()))
        .ifPresent(s -> schedules.delete(s.id()));
  }

  private Bot requireOwnedBot(BotId botId, UserId requesterId) {
    Bot bot = bots.findById(botId).orElseThrow(() -> new BotNotFoundException(botId));
    bot.assertOwnedBy(requesterId);
    return bot;
  }

  private Bot requireScheduleBot(BotId botId, UserId requesterId) {
    Bot bot = requireOwnedBot(botId, requesterId);
    if (!bot.hasCapability(Bot.CAPABILITY_SCHEDULED_ANNOUNCEMENTS)) {
      throw new CapabilityNotProvisionedException(
          bot.id(), Bot.CAPABILITY_SCHEDULED_ANNOUNCEMENTS);
    }
    return bot;
  }

  private AnnouncementSchedule requireBotSchedule(BotId botId, AnnouncementScheduleId scheduleId) {
    return schedules.findById(scheduleId)
        .filter(s -> s.botId().equals(botId))
        .orElseThrow(() ->
            new IllegalArgumentException("unknown announcement schedule: " + scheduleId.value()));
  }
}
