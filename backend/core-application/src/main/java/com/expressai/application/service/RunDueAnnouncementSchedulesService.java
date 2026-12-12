package com.expressai.application.service;

import com.expressai.application.port.in.RunDueAnnouncementSchedulesUseCase;
import com.expressai.application.port.in.SendAnnouncementUseCase;
import com.expressai.application.port.out.AnnouncementScheduleRepository;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.domain.entity.AnnouncementSchedule;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.enums.ConversationChannel;
import com.expressai.domain.id.ConversationId;
import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Service;

/** Dispatches every due recurring announcement through {@link SendAnnouncementUseCase}, reusing
 *  the whole manual-send path: campaign recording, per-recipient delivery report, and the
 *  marketing-opt-out / hidden-conversation skips. The scheduler tick is coarse (~15 min), so
 *  "due" follows the daily-reminder shape: an enabled schedule fires once its local weekday +
 *  time have arrived AND it hasn't fired yet that local day ({@code lastSentDate} guard).
 *
 *  <p>The schedule is marked sent <em>before</em> the blast goes out (a claimed local day), so a
 *  crash mid-dispatch can drop a run but never double-send a marketing blast — the safer failure
 *  mode. Sends run as the bot's owner, which satisfies the send use case's ownership check.
 *  Best-effort per schedule: one broken schedule (revoked capability, disconnected number, bad
 *  template) never blocks the others. */
@Service
public final class RunDueAnnouncementSchedulesService
    implements RunDueAnnouncementSchedulesUseCase {

  private static final Logger log =
      System.getLogger(RunDueAnnouncementSchedulesService.class.getName());

  private final AnnouncementScheduleRepository schedules;
  private final BotRepository bots;
  private final ConversationRepository conversations;
  private final SendAnnouncementUseCase sendAnnouncement;
  private final Clock clock;

  public RunDueAnnouncementSchedulesService(
      AnnouncementScheduleRepository schedules,
      BotRepository bots,
      ConversationRepository conversations,
      SendAnnouncementUseCase sendAnnouncement,
      Clock clock) {
    this.schedules = Objects.requireNonNull(schedules, "schedules");
    this.bots = Objects.requireNonNull(bots, "bots");
    this.conversations = Objects.requireNonNull(conversations, "conversations");
    this.sendAnnouncement = Objects.requireNonNull(sendAnnouncement, "sendAnnouncement");
    this.clock = Objects.requireNonNull(clock, "clock");
  }

  @Override
  public Result run() {
    Instant now = clock.now();
    List<AnnouncementSchedule> enabled = schedules.findAllEnabled();
    int run = 0;
    int sent = 0;
    for (AnnouncementSchedule schedule : enabled) {
      try {
        int dispatched = runOne(schedule, now);
        if (dispatched >= 0) {
          run++;
          sent += dispatched;
        }
      } catch (RuntimeException ex) {
        log.log(Level.WARNING,
            "[scheduled-announcement] run failed schedule=" + schedule.id().value() + ": " + ex);
      }
    }
    return new Result(enabled.size(), run, sent);
  }

  /** Returns the number of messages dispatched, or -1 when the schedule was not due / not
   *  runnable. */
  private int runOne(AnnouncementSchedule schedule, Instant now) {
    Bot bot = bots.findById(schedule.botId()).orElse(null);
    // A bot whose capability was revoked keeps its schedules but they stop firing.
    if (bot == null || !bot.hasCapability(Bot.CAPABILITY_SCHEDULED_ANNOUNCEMENTS)) return -1;
    if (VacationOutboundPolicy.suppressed(bot, now)) return -1;
    if (bot.whatsappPhoneNumberId().isEmpty()) return -1;

    ZonedDateTime localNow = now.atZone(schedule.zoneId());
    if (!schedule.isDueAt(localNow)) return -1;

    // Claim today before dispatching: a crash mid-blast must not replay the whole audience on the
    // next tick. (A schedule with no eligible audience still consumes its day — by design.)
    schedule.markSent(localNow.toLocalDate(), now);
    schedules.save(schedule);

    List<ConversationId> recipients = resolveRecipients(schedule, bot);
    if (recipients.isEmpty()) {
      log.log(Level.INFO, "[scheduled-announcement] skip schedule=" + schedule.id().value()
          + " — no eligible recipients");
      return 0;
    }
    SendAnnouncementUseCase.Result result = sendAnnouncement.run(
        new SendAnnouncementUseCase.Command(
            bot.ownerId(), bot.id(), schedule.templateName(), schedule.language(),
            schedule.headerParams(), schedule.bodyParams(), schedule.quickReplyPayloads(),
            recipients));
    return result.sent();
  }

  /** The owner's pinned selection when one exists (the send use case still skips contacts who
   *  opted out or were hidden since), else every currently-eligible contact of the bot. */
  private List<ConversationId> resolveRecipients(AnnouncementSchedule schedule, Bot bot) {
    if (!schedule.recipientConversationIds().isEmpty()) {
      return schedule.recipientConversationIds();
    }
    return conversations.findByBotId(bot.id()).stream()
        .filter(c -> !c.isMarketingOptedOut())
        .filter(c -> !c.isHidden())
        // WhatsApp threads only: announcements are templates and Instagram forbids
        // business-initiated messages.
        .filter(c -> c.channel() == ConversationChannel.WHATSAPP)
        .map(c -> c.id())
        .toList();
  }
}
