package com.expressai.web.broadcast;

import com.expressai.application.port.in.DeleteBroadcastUseCase;
import com.expressai.application.port.in.GetBroadcastReportUseCase;
import com.expressai.application.port.in.SendAnnouncementUseCase;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.BroadcastId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.UserId;
import com.expressai.web.broadcast.BroadcastDtos.AnnouncementResultResponse;
import com.expressai.web.broadcast.BroadcastDtos.BroadcastReportResponse;
import com.expressai.web.broadcast.BroadcastDtos.CampaignSummaryResponse;
import com.expressai.web.broadcast.BroadcastDtos.SendAnnouncementRequest;
import com.expressai.web.security.CurrentUser;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Owner-facing "send announcement" feature: compose a templated blast to selected contacts and
 *  read the per-recipient delivery/read report. */
@RestController
@RequestMapping("/api/bots/{id}/announcements")
public class BroadcastController {

  private final SendAnnouncementUseCase sendAnnouncement;
  private final GetBroadcastReportUseCase reports;
  private final DeleteBroadcastUseCase deleteBroadcast;

  public BroadcastController(
      SendAnnouncementUseCase sendAnnouncement,
      GetBroadcastReportUseCase reports,
      DeleteBroadcastUseCase deleteBroadcast) {
    this.sendAnnouncement = sendAnnouncement;
    this.reports = reports;
    this.deleteBroadcast = deleteBroadcast;
  }

  @PostMapping
  public AnnouncementResultResponse send(
      @CurrentUser UserId userId,
      @PathVariable("id") String id,
      @Valid @RequestBody SendAnnouncementRequest request) {
    SendAnnouncementUseCase.Result result = sendAnnouncement.run(
        new SendAnnouncementUseCase.Command(
            userId,
            BotId.of(id),
            request.templateName(),
            request.language(),
            request.headerParams(),
            request.bodyParams(),
            request.quickReplyPayloads(),
            request.recipientConversationIds().stream().map(ConversationId::of).toList()));
    return AnnouncementResultResponse.from(result);
  }

  @GetMapping
  public List<CampaignSummaryResponse> list(
      @CurrentUser UserId userId, @PathVariable("id") String id) {
    return reports.list(userId, BotId.of(id)).stream()
        .map(CampaignSummaryResponse::from)
        .toList();
  }

  @GetMapping("/{broadcastId}")
  public BroadcastReportResponse report(
      @CurrentUser UserId userId,
      @PathVariable("id") String id,
      @PathVariable("broadcastId") String broadcastId) {
    return BroadcastReportResponse.from(
        reports.report(userId, BotId.of(id), BroadcastId.of(broadcastId)));
  }

  @DeleteMapping("/{broadcastId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void delete(
      @CurrentUser UserId userId,
      @PathVariable("id") String id,
      @PathVariable("broadcastId") String broadcastId) {
    deleteBroadcast.delete(userId, BotId.of(id), BroadcastId.of(broadcastId));
  }
}
