package com.expressai.web.broadcast;

import com.expressai.application.port.in.GetBroadcastReportUseCase;
import com.expressai.application.port.in.SendAnnouncementUseCase;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import java.time.Instant;
import java.util.List;

public final class BroadcastDtos {

  private BroadcastDtos() {}

  /** Compose an announcement: a chosen approved template, its variable values, and the contacts
   *  (existing conversation ids) to send it to. */
  public record SendAnnouncementRequest(
      @NotBlank String templateName,
      @NotBlank String language,
      List<String> headerParams,
      List<String> bodyParams,
      List<String> quickReplyPayloads,
      @NotEmpty List<String> recipientConversationIds) {

    public List<String> headerParams() {
      return headerParams == null ? List.of() : headerParams;
    }

    public List<String> bodyParams() {
      return bodyParams == null ? List.of() : bodyParams;
    }

    public List<String> quickReplyPayloads() {
      return quickReplyPayloads == null ? List.of() : quickReplyPayloads;
    }
  }

  public record AnnouncementResultResponse(String broadcastId, int totalRecipients, int sent) {

    public static AnnouncementResultResponse from(SendAnnouncementUseCase.Result r) {
      return new AnnouncementResultResponse(r.broadcastId().value(), r.totalRecipients(), r.sent());
    }
  }

  public record CampaignSummaryResponse(
      String broadcastId,
      String templateName,
      String language,
      Instant createdAt,
      int total,
      int sent,
      int delivered,
      int read,
      int failed) {

    public static CampaignSummaryResponse from(GetBroadcastReportUseCase.Summary s) {
      return new CampaignSummaryResponse(
          s.broadcastId(), s.templateName(), s.language(), s.createdAt(),
          s.total(), s.sent(), s.delivered(), s.read(), s.failed());
    }
  }

  public record BroadcastReportResponse(
      String broadcastId,
      String templateName,
      String language,
      Instant createdAt,
      int total,
      int sent,
      int delivered,
      int read,
      int failed,
      List<RecipientRowResponse> recipients) {

    public static BroadcastReportResponse from(GetBroadcastReportUseCase.Report r) {
      return new BroadcastReportResponse(
          r.broadcastId(), r.templateName(), r.language(), r.createdAt(),
          r.total(), r.sent(), r.delivered(), r.read(), r.failed(),
          r.recipients().stream().map(RecipientRowResponse::from).toList());
    }
  }

  public record RecipientRowResponse(
      String conversationId, String label, String status, String failureReason) {

    public static RecipientRowResponse from(GetBroadcastReportUseCase.RecipientRow row) {
      return new RecipientRowResponse(
          row.conversationId(), row.label(), row.status(), row.failureReason());
    }
  }
}
