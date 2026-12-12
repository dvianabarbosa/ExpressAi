package com.expressai.external.email;

import com.expressai.application.port.out.MailReaderGateway;
import com.expressai.domain.entity.Integration.ImapCredentials;
import com.expressai.domain.entity.Integration.SmtpSecurity;
import jakarta.mail.Address;
import jakarta.mail.BodyPart;
import jakarta.mail.FetchProfile;
import jakarta.mail.Folder;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.Multipart;
import jakarta.mail.Part;
import jakarta.mail.Session;
import jakarta.mail.Store;
import jakarta.mail.UIDFolder;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.search.AndTerm;
import jakarta.mail.search.BodyTerm;
import jakarta.mail.search.ComparisonTerm;
import jakarta.mail.search.FromStringTerm;
import jakarta.mail.search.OrTerm;
import jakarta.mail.search.ReceivedDateTerm;
import jakarta.mail.search.SearchTerm;
import jakarta.mail.search.SubjectTerm;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import org.eclipse.angus.mail.imap.IMAPFolder;
import org.springframework.stereotype.Component;

/** Reads a bot's mailbox over IMAP. Like {@link JavaMailSmtpGateway}, builds a fresh session per
 *  call — each bot has its own server, so there is nothing to pool. Timeouts are load-bearing:
 *  the owner agent's TURN_BUDGET assumes a tool call cannot hang (spec 2026-09-01). */
@Component
public class ImapMailReaderGateway implements MailReaderGateway {

  private static final int CONNECT_TIMEOUT_MS = 10_000;
  private static final int READ_TIMEOUT_MS = 10_000;

  @Override
  public List<MessageHeader> search(ImapCredentials creds, MailQuery query, int limit) {
    boolean gmail = isGmail(creds);
    return withInbox(creds, folder -> {
      long validity = folder.getUIDValidity();
      Message[] hits;
      SearchTerm term = toTerm(query, gmail);
      if (term == null) {
        int count = folder.getMessageCount();
        hits = count == 0 ? new Message[0]
            : folder.getMessages(Math.max(1, count - limit + 1), count);
      } else {
        hits = folder.search(term);
        // Slice to the newest `limit` hits BEFORE fetching envelopes: on a big mailbox a search
        // term can match thousands of messages, and FETCHing envelopes for all of them inside the
        // owner turn is a multi-thousand-message round trip the 10s read timeout does not bound
        // against a server that just keeps streaming.
        if (hits.length > limit) {
          hits = Arrays.copyOfRange(hits, Math.max(0, hits.length - limit), hits.length);
        }
      }
      FetchProfile profile = new FetchProfile();
      profile.add(FetchProfile.Item.ENVELOPE);
      profile.add(UIDFolder.FetchProfileItem.UID);
      folder.fetch(hits, profile);
      List<MessageHeader> out = new ArrayList<>();
      for (int i = hits.length - 1; i >= 0 && out.size() < limit; i--) {
        out.add(header(folder, (MimeMessage) hits[i], validity));
      }
      return out;
    });
  }

  @Override
  public Optional<MessageBody> fetch(ImapCredentials creds, String ref, int maxChars) {
    return withInbox(creds, folder -> {
      long[] parsed = parseRef(ref);
      if (parsed == null || folder.getUIDValidity() != parsed[0]) return Optional.empty();
      MimeMessage msg = (MimeMessage) folder.getMessageByUID(parsed[1]);
      if (msg == null) return Optional.empty();
      String text = flatten(msg).strip();
      boolean truncated = text.length() > maxChars;
      return Optional.of(new MessageBody(
          header(folder, msg, parsed[0]), truncated ? text.substring(0, maxChars) : text, truncated));
    });
  }

  @Override
  public SinceResult since(ImapCredentials creds, String watermark, int limit) {
    return withInbox(creds, folder -> {
      long validity = folder.getUIDValidity();
      long lastUid = -1;
      long[] parsed = watermark == null ? null : parseRef(watermark);
      if (parsed != null && parsed[0] == validity) lastUid = parsed[1];
      if (lastUid < 0) {
        // Fresh start or UIDVALIDITY reset: place the watermark at the current end. Never scan
        // history — on a renumbered mailbox that would re-alert the owner about every old reply.
        return new SinceResult(List.of(), validity + ":" + currentEndUid(folder));
      }
      Message[] msgs = folder.getMessagesByUID(lastUid + 1, UIDFolder.LASTUID);
      List<ReplyHeader> headers = new ArrayList<>();
      long maxUid = lastUid;
      for (Message m : msgs) {
        long uid = folder.getUID(m);
        if (uid <= lastUid) continue; // IMAP quirk: "N:*" returns the last message even when N > it
        // Stop BEFORE advancing the watermark past a message we didn't actually include: if more
        // than `limit` messages arrived since the last tick, the watermark must stay behind the
        // unexamined tail so the next `since` call picks it up, instead of skipping it forever.
        if (headers.size() >= limit) break;
        headers.add(replyHeader(folder, (MimeMessage) m, validity, uid));
        maxUid = uid;
      }
      return new SinceResult(headers, validity + ":" + maxUid);
    });
  }

  @Override
  public void verifyConnection(ImapCredentials creds) {
    withInbox(creds, folder -> null);
  }

  // --- helpers ---

  private interface InboxCallback<T> { T apply(IMAPFolder inbox) throws Exception; }

  private static boolean isGmail(ImapCredentials creds) {
    return "imap.gmail.com".equalsIgnoreCase(creds.host());
  }

  private <T> T withInbox(ImapCredentials creds, InboxCallback<T> callback) {
    boolean gmail = isGmail(creds);
    String proto = gmail
        ? (creds.security() == SmtpSecurity.SSL ? "gimaps" : "gimap")
        : (creds.security() == SmtpSecurity.SSL ? "imaps" : "imap");
    // Angus's GmailStore/GmailSSLStore hardcode their store "name" to "gimap"/"gimaps" (see
    // GmailStore's ctor chain), and IMAPProtocol builds its session-property prefix as
    // "mail." + name — so timeouts and starttls flags for the Gmail protocols live under
    // "mail.gimap.*"/"mail.gimaps.*", not "mail.imap.*". They do NOT fall back to the imap.*
    // defaults. Verified by reading org.eclipse.angus:jakarta.mail:2.0.3 sources: IMAPStore's
    // ctor uses "mail." + name for every session property (starttls.enable/required among
    // them), IMAPProtocol passes prefix = "mail." + name to Protocol/SocketFetcher, and
    // SocketFetcher reads connectiontimeout/timeout off that same prefix.
    Properties props = new Properties();
    props.put("mail." + proto + ".connectiontimeout", String.valueOf(CONNECT_TIMEOUT_MS));
    props.put("mail." + proto + ".timeout", String.valueOf(READ_TIMEOUT_MS));
    if (creds.security() == SmtpSecurity.STARTTLS) {
      props.put("mail." + proto + ".starttls.enable", "true");
      props.put("mail." + proto + ".starttls.required", "true");
    }
    Store store = null;
    try {
      store = Session.getInstance(props).getStore(proto);
      store.connect(creds.host(), creds.port(), creds.username(), creds.password());
      IMAPFolder inbox = (IMAPFolder) store.getFolder("INBOX");
      inbox.open(Folder.READ_ONLY);
      try {
        return callback.apply(inbox);
      } finally {
        try { inbox.close(false); } catch (MessagingException ignored) { }
      }
    } catch (Exception e) {
      throw new MailReadException(
          "could not read mailbox on " + creds.host() + ":" + creds.port(), e);
    } finally {
      if (store != null) try { store.close(); } catch (MessagingException ignored) { }
    }
  }

  private static SearchTerm toTerm(MailQuery query, boolean gmail) {
    List<SearchTerm> terms = new ArrayList<>();
    if (query.freeText() != null && !query.freeText().isBlank()) {
      terms.add(gmail
          ? new org.eclipse.angus.mail.gimap.GmailRawSearchTerm(query.freeText())
          : new OrTerm(new SubjectTerm(query.freeText()), new BodyTerm(query.freeText())));
    }
    if (query.from() != null && !query.from().isBlank()) terms.add(new FromStringTerm(query.from()));
    if (query.subject() != null && !query.subject().isBlank()) terms.add(new SubjectTerm(query.subject()));
    if (query.since() != null) {
      terms.add(new ReceivedDateTerm(ComparisonTerm.GE, java.util.Date.from(query.since())));
    }
    if (terms.isEmpty()) return null;
    if (terms.size() == 1) return terms.get(0);
    return new AndTerm(terms.toArray(SearchTerm[]::new));
  }

  private static MessageHeader header(IMAPFolder folder, MimeMessage msg, long validity)
      throws MessagingException {
    return new MessageHeader(
        validity + ":" + folder.getUID(msg), nullSafe(msg.getMessageID()),
        firstFrom(msg), nullSafe(msg.getSubject()), receivedAt(msg));
  }

  private static ReplyHeader replyHeader(IMAPFolder folder, MimeMessage msg, long validity, long uid)
      throws MessagingException {
    Set<String> refs = new LinkedHashSet<>();
    collectIds(msg.getHeader("In-Reply-To"), refs);
    collectIds(msg.getHeader("References"), refs);
    return new ReplyHeader(validity + ":" + uid, nullSafe(msg.getMessageID()),
        firstFrom(msg), nullSafe(msg.getSubject()), receivedAt(msg), List.copyOf(refs));
  }

  private static void collectIds(String[] headerValues, Set<String> out) {
    if (headerValues == null) return;
    for (String value : headerValues) {
      java.util.regex.Matcher m = java.util.regex.Pattern.compile("<[^>]+>").matcher(value);
      while (m.find()) out.add(m.group());
    }
  }

  private static String firstFrom(MimeMessage msg) throws MessagingException {
    Address[] from = msg.getFrom();
    return from == null || from.length == 0 ? "" : from[0].toString();
  }

  private static Instant receivedAt(MimeMessage msg) throws MessagingException {
    java.util.Date date = msg.getReceivedDate() != null ? msg.getReceivedDate() : msg.getSentDate();
    return date == null ? Instant.EPOCH : date.toInstant();
  }

  private static String nullSafe(String s) { return s == null ? "" : s; }

  private static long[] parseRef(String ref) {
    String[] parts = ref.split(":");
    if (parts.length != 2) return null;
    try {
      return new long[] {Long.parseLong(parts[0]), Long.parseLong(parts[1])};
    } catch (NumberFormatException e) {
      return null;
    }
  }

  private static long currentEndUid(IMAPFolder folder) throws MessagingException {
    long next = folder.getUIDNext();
    if (next > 0) return next - 1;
    int count = folder.getMessageCount();
    return count == 0 ? 0 : folder.getUID(folder.getMessage(count));
  }

  private static String flatten(Part part) throws MessagingException, java.io.IOException {
    Object content = part.getContent();
    if (content instanceof String s) {
      return part.isMimeType("text/html") ? stripHtml(s) : s;
    }
    if (content instanceof Multipart mp) {
      String html = null;
      for (int i = 0; i < mp.getCount(); i++) {
        BodyPart bp = mp.getBodyPart(i);
        if (bp.isMimeType("text/plain")) return String.valueOf(bp.getContent());
        if (bp.isMimeType("text/html") && html == null) html = String.valueOf(bp.getContent());
        if (bp.isMimeType("multipart/*")) {
          String nested = flatten(bp);
          if (!nested.isBlank()) return nested;
        }
      }
      return html == null ? "" : stripHtml(html);
    }
    return "";
  }

  private static String stripHtml(String html) {
    return html
        .replaceAll("(?is)<(script|style)[^>]*>.*?</\\1>", " ")
        .replaceAll("(?i)<br\\s*/?>", "\n")
        .replaceAll("(?i)</(p|div|tr|li|h[1-6])>", "\n")
        .replaceAll("<[^>]+>", " ")
        .replace("&nbsp;", " ").replace("&amp;", "&")
        .replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
        .replaceAll("[ \\t\\x0B\\f\\r]+", " ")
        .replaceAll(" *\\n+ *", "\n")
        .strip();
  }
}
