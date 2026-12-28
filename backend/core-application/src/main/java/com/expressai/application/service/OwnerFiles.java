package com.expressai.application.service;

import static com.expressai.application.service.DashboardActions.require;

import com.expressai.application.port.in.IngestIncomingWhatsappMessageUseCase.MediaKind;
import com.expressai.application.port.in.IngestIncomingWhatsappMessageUseCase.MediaPayload;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.WhatsappGateway;
import com.expressai.application.service.support.OwnerLines;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.enums.ConversationChannel;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.UserId;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Transient input only. No chat attachment, object-store URL or file identifier in proposals. */
@Component
public final class OwnerFiles {
  private static final int MB = 1024 * 1024;
  private static final Set<String> DOCUMENTS = Set.of("application/pdf", "text/plain", "text/csv",
      "text/markdown", "text/x-markdown");
  private final Map<Line, Slot> slots = new HashMap<>();
  private final OwnerLines lines;
  private final Clock clock;
  private final WhatsappGateway whatsapp;

  public OwnerFiles(OwnerLines lines, Clock clock, WhatsappGateway whatsapp) {
    this.lines = lines;
    this.clock = clock;
    this.whatsapp = whatsapp;
  }

  private record Line(UserId user, BotId bot, ConversationId thread, Instant verified, String source) {}
  private record Slot(Instant received, Upload file) {}

  record Upload(String name, String mime, byte[] bytes, String digest) {
    String description() {
      return name + " · " + mime + " · " + bytes.length + " bytes · #" + digest.substring(0, 12);
    }
    boolean image() { return mime.startsWith("image/"); }
  }

  private Line line(Bot bot, Conversation thread) {
    require(thread.isOwnerAdmin() && bot.id().equals(thread.botId()) && lines.bound(bot, thread));
    if (thread.isManager()) {
      var link = lines.manager(bot, thread).orElseThrow();
      return new Line(bot.ownerId(), bot.id(), thread.id(), link.verifiedAt(), lines.sender(link));
    }
    require(thread.channel() == ConversationChannel.WHATSAPP && !bot.inboundRelayOnly());
    return new Line(bot.ownerId(), bot.id(), thread.id(), bot.adminPhoneVerifiedAt().orElseThrow(),
        bot.whatsappPhoneNumberId().orElseThrow());
  }

  boolean receive(Bot bot, Conversation thread, String source, Instant verified,
      Instant sent, MediaPayload media) {
    try {
      Line line = line(bot, thread);
      require(line.source().equals(source) && line.verified().equals(verified)
          && sent != null && sent.plusSeconds(1).isAfter(verified)
          && !sent.isAfter(clock.now().plusSeconds(5)) && fresh(sent));
      Slot pending = new Slot(sent, null);
      synchronized (this) {
        purge();
        var last = slots.get(line);
        require(last == null || !last.received().isAfter(sent));
        slots.put(line, pending);
      }
      String mime = media.mimetype().split(";", 2)[0].strip();
      boolean image = Set.of("image/jpeg", "image/png").contains(mime);
      require(image || (media.kind() == MediaKind.DOCUMENT && DOCUMENTS.contains(mime)));
      int limit = image ? 5 * MB : 10 * MB;
      var download = whatsapp.fetchOwnerMedia(source, media.mediaId(), mime, limit);
      byte[] bytes = download.bytes();
      require(mime.equals(download.mimetype()) && bytes.length > 0 && bytes.length <= limit);
      validate(mime, bytes);
      String name = media.filename();
      if (name == null || name.isBlank()) name = image ? (mime.endsWith("png") ? "image.png" : "image.jpg")
          : mime.equals("application/pdf") ? "file.pdf" : "file.txt";
      require(name.length() <= 180 && !name.matches("(?s).*[\\p{C}/\\\\].*"));
      Upload file = new Upload(name, mime, bytes, DashboardChanges.digest(bytes));
      require(line.equals(line(bot, thread)));
      synchronized (this) {
        purge();
        long used = bytes.length;
        long mine = bytes.length;
        for (var slot : slots.entrySet()) {
          if (slot.getValue().file() == null) continue;
          int size = slot.getValue().file().bytes().length;
          used += size;
          if (slot.getKey().user().equals(line.user())) mine += size;
        }
        require(slots.get(line) == pending && used <= 64L * MB && mine <= 16L * MB);
        slots.put(line, new Slot(sent, file));
      }
      return true;
    } catch (Exception rejected) {
      return false;
    }
  }

  private static void validate(String mime, byte[] bytes) throws java.io.IOException {
    switch (mime) {
      case "image/jpeg" -> require(bytes.length >= 3 && bytes[0] == -1 && bytes[1] == -40 && bytes[2] == -1);
      case "image/png" -> require(ByteBuffer.wrap(bytes).getLong() == 0x89504e470d0a1a0aL);
      case "application/pdf" -> require(new String(bytes, 0, 5, StandardCharsets.US_ASCII).equals("%PDF-"));
      default -> {
        for (byte b : bytes) require(b != 0);
        StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes));
      }
    }
  }

  Upload last(Bot bot, Conversation thread) {
    Line line = line(bot, thread);
    synchronized (this) {
      Slot slot = slots.get(line);
      require(slot != null && fresh(slot.received()) && slot.file() != null);
      return slot.file();
    }
  }

  private boolean fresh(Instant at) { return at.plusSeconds(3600).isAfter(clock.now()); }

  @Scheduled(fixedDelay = 30000)
  synchronized void purge() {
    slots.values().removeIf(slot -> !fresh(slot.received()));
  }
}
