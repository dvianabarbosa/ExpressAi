package com.expressai.web.broadcast;

import com.expressai.application.port.in.ManageAnnouncementSchedulesUseCase;
import com.expressai.domain.id.AnnouncementScheduleId;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.web.broadcast.AnnouncementScheduleDtos.AnnouncementScheduleResponse;
import com.expressai.web.broadcast.AnnouncementScheduleDtos.SaveAnnouncementScheduleRequest;
import com.expressai.web.security.CurrentUser;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Owner-facing recurring announcements: CRUD over a bot's announcement schedules (template,
 *  audience, and the local days-of-week + time each blast goes out). The scheduler dispatches due
 *  schedules through the same campaign path as {@link BroadcastController}'s manual send, so each
 *  run shows up on the announcements report page. */
@RestController
@RequestMapping("/api/bots/{id}/announcement-schedules")
public class AnnouncementScheduleController {

  private final ManageAnnouncementSchedulesUseCase useCase;

  public AnnouncementScheduleController(ManageAnnouncementSchedulesUseCase useCase) {
    this.useCase = useCase;
  }

  @GetMapping
  public List<AnnouncementScheduleResponse> list(
      @CurrentUser UserId userId, @PathVariable("id") String id) {
    return useCase.list(new ManageAnnouncementSchedulesUseCase.Query(userId, BotId.of(id)))
        .stream()
        .map(AnnouncementScheduleResponse::from)
        .toList();
  }

  @PostMapping
  public AnnouncementScheduleResponse create(
      @CurrentUser UserId userId,
      @PathVariable("id") String id,
      @Valid @RequestBody SaveAnnouncementScheduleRequest request) {
    return AnnouncementScheduleResponse.from(useCase.create(
        new ManageAnnouncementSchedulesUseCase.CreateCommand(
            userId, BotId.of(id), request.toDraft())));
  }

  @PutMapping("/{scheduleId}")
  public AnnouncementScheduleResponse update(
      @CurrentUser UserId userId,
      @PathVariable("id") String id,
      @PathVariable("scheduleId") String scheduleId,
      @Valid @RequestBody SaveAnnouncementScheduleRequest request) {
    return AnnouncementScheduleResponse.from(useCase.update(
        new ManageAnnouncementSchedulesUseCase.UpdateCommand(
            userId, BotId.of(id), AnnouncementScheduleId.of(scheduleId), request.toDraft())));
  }

  @DeleteMapping("/{scheduleId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void delete(
      @CurrentUser UserId userId,
      @PathVariable("id") String id,
      @PathVariable("scheduleId") String scheduleId) {
    useCase.delete(new ManageAnnouncementSchedulesUseCase.DeleteCommand(
        userId, BotId.of(id), AnnouncementScheduleId.of(scheduleId)));
  }
}
