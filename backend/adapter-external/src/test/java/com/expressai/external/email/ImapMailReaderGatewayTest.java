package com.expressai.external.email;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.expressai.application.port.out.MailReaderGateway;
import com.expressai.application.port.out.MailReaderGateway.MailQuery;
import com.expressai.application.port.out.MailReaderGateway.MessageBody;
import com.expressai.application.port.out.MailReaderGateway.MessageHeader;
import com.expressai.application.port.out.MailReaderGateway.SinceResult;
import com.expressai.domain.entity.Integration.ImapCredentials;
import com.expressai.domain.entity.Integration.SmtpSecurity;
import com.icegreen.greenmail.junit5.GreenMailExtension;
import com.icegreen.greenmail.util.GreenMailUtil;
import com.icegreen.greenmail.util.ServerSetupTest;
import jakarta.mail.internet.MimeMessage;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

class ImapMailReaderGatewayTest {

  @RegisterExtension
  static GreenMailExtension greenMail =
      new GreenMailExtension(ServerSetupTest.SMTP_IMAP).withConfiguration(
          com.icegreen.greenmail.configuration.GreenMailConfiguration.aConfig()
              .withUser("bot@example.com", "s3cr3t"));

  private final ImapMailReaderGateway gateway = new ImapMailReaderGateway();

  private ImapCredentials credentials() {
    return new ImapCredentials(
        ServerSetupTest.IMAP.getBindAddress(), ServerSetupTest.IMAP.getPort(),
        SmtpSecurity.NONE, "bot@example.com", "s3cr3t");
  }

  private void deliver(String from, String subject, String body, String... headers)
      throws Exception {
    MimeMessage msg = GreenMailUtil.createTextEmail(
        "bot@example.com", from, subject, body, greenMail.getSmtp().getServerSetup());
    for (int i = 0; i + 1 < headers.length; i += 2) msg.setHeader(headers[i], headers[i + 1]);
    GreenMailUtil.sendMimeMessage(msg);
    greenMail.waitForIncomingEmail(5000, 1);
  }

  @Test
  void searchBySubjectReturnsNewestFirstCapped() throws Exception {
    deliver("a@example.com", "Pedido harina", "b1");
    deliver("b@example.com", "Otra cosa", "b2");
    deliver("c@example.com", "Re: Pedido harina", "b3");

    List<MessageHeader> hits = gateway.search(
        credentials(), new MailQuery(null, null, "Pedido", null), 15);

    assertThat(hits).hasSize(2);
    assertThat(hits.get(0).subject()).isEqualTo("Re: Pedido harina"); // newest first
    assertThat(hits.get(0).from()).contains("c@example.com");
    assertThat(hits.get(0).ref()).matches("\\d+:\\d+");
    assertThat(hits.get(0).messageId()).isNotBlank();
  }

  /** F3: a SearchTerm hit list must be sliced to the newest `limit` entries BEFORE the FETCH, not
   *  after — otherwise a big mailbox match means FETCHing envelopes for every hit inside the owner
   *  turn. This asserts the still-correct outward behaviour (capped, newest-first) with a hit count
   *  that exceeds the limit, which the existing 2-hits/limit-15 test above does not exercise. */
  @Test
  void searchWithMoreHitsThanLimitReturnsOnlyTheNewestCapped() throws Exception {
    for (int i = 1; i <= 6; i++) deliver("a@example.com", "Pedido " + i, "b" + i);

    List<MessageHeader> hits = gateway.search(
        credentials(), new MailQuery(null, null, "Pedido", null), 3);

    assertThat(hits).hasSize(3);
    assertThat(hits).extracting(MessageHeader::subject)
        .containsExactly("Pedido 6", "Pedido 5", "Pedido 4"); // newest first, capped
  }

  @Test
  void emptyQueryReturnsLatestMessages() throws Exception {
    for (int i = 1; i <= 4; i++) deliver("a@example.com", "m" + i, "b");
    List<MessageHeader> hits = gateway.search(credentials(), new MailQuery(null, null, null, null), 3);
    assertThat(hits).extracting(MessageHeader::subject).containsExactly("m4", "m3", "m2");
  }

  @Test
  void fetchReturnsBodyAndHonoursTruncation() throws Exception {
    deliver("a@example.com", "Hello", "x".repeat(5000));
    MessageHeader h = gateway.search(credentials(), new MailQuery(null, null, "Hello", null), 1).get(0);

    MessageBody full = gateway.fetch(credentials(), h.ref(), 10_000).orElseThrow();
    assertThat(full.truncated()).isFalse();
    assertThat(full.text()).hasSize(5000);

    MessageBody cut = gateway.fetch(credentials(), h.ref(), 100).orElseThrow();
    assertThat(cut.truncated()).isTrue();
    assertThat(cut.text()).hasSize(100);
  }

  @Test
  void fetchWithStaleUidValidityReturnsEmpty() throws Exception {
    deliver("a@example.com", "Hello", "b");
    MessageHeader h = gateway.search(credentials(), new MailQuery(null, null, null, null), 1).get(0);
    String staleRef = "999999:" + h.ref().split(":")[1];
    assertThat(gateway.fetch(credentials(), staleRef, 100)).isEmpty();
  }

  @Test
  void sinceWithNullWatermarkReturnsNothingButFreshWatermark() throws Exception {
    deliver("a@example.com", "old mail", "b");
    SinceResult result = gateway.since(credentials(), null, 100);
    assertThat(result.headers()).isEmpty();          // never re-scan history
    assertThat(result.newWatermark()).matches("\\d+:\\d+");

    deliver("b@example.com", "new mail", "b", "In-Reply-To", "<abc@x>",
        "References", "<root@x> <abc@x>");
    SinceResult next = gateway.since(credentials(), result.newWatermark(), 100);
    assertThat(next.headers()).hasSize(1);
    assertThat(next.headers().get(0).subject()).isEqualTo("new mail");
    assertThat(next.headers().get(0).referencedIds())
        .containsExactlyInAnyOrder("<abc@x>", "<root@x>");
    assertThat(next.newWatermark()).isNotEqualTo(result.newWatermark());

    // idle mailbox: watermark stable, no phantom redelivery of the last message
    SinceResult idle = gateway.since(credentials(), next.newWatermark(), 100);
    assertThat(idle.headers()).isEmpty();
    assertThat(idle.newWatermark()).isEqualTo(next.newWatermark());
  }

  /** F2: maxUid must not advance past the last message actually returned. Before the fix, maxUid
   *  was maxed over EVERY message the IMAP range fetched, even ones dropped for exceeding `limit`
   *  — so the watermark jumped straight past the unexamined tail and those messages were skipped
   *  forever. This delivers limit+2 messages after a watermark and proves the tail survives into a
   *  second `since` call. */
  @Test
  void sinceStopsTheWatermarkBeforeMessagesDroppedForExceedingTheLimit() throws Exception {
    deliver("a@example.com", "old mail", "b");
    SinceResult baseline = gateway.since(credentials(), null, 100);

    int limit = 3;
    for (int i = 1; i <= limit + 2; i++) deliver("a@example.com", "reply " + i, "b" + i);

    SinceResult first = gateway.since(credentials(), baseline.newWatermark(), limit);
    assertThat(first.headers()).hasSize(limit);
    assertThat(first.headers()).extracting(
        com.expressai.application.port.out.MailReaderGateway.ReplyHeader::subject)
        .containsExactly("reply 1", "reply 2", "reply 3");

    SinceResult second = gateway.since(credentials(), first.newWatermark(), 100);
    assertThat(second.headers()).hasSize(2);
    assertThat(second.headers()).extracting(
        com.expressai.application.port.out.MailReaderGateway.ReplyHeader::subject)
        .containsExactly("reply 4", "reply 5");
  }

  @Test
  void sinceWithInvalidatedWatermarkResetsWithoutRedelivery() throws Exception {
    deliver("a@example.com", "mail", "b");
    SinceResult result = gateway.since(credentials(), "999999:1", 100);
    assertThat(result.headers()).isEmpty();
    assertThat(result.newWatermark()).doesNotStartWith("999999:");
  }

  @Test
  void verifyConnectionFailsFastOnBadPassword() {
    ImapCredentials bad = new ImapCredentials(
        ServerSetupTest.IMAP.getBindAddress(), ServerSetupTest.IMAP.getPort(),
        SmtpSecurity.NONE, "bot@example.com", "wrong");
    assertThatThrownBy(() -> gateway.verifyConnection(bad))
        .isInstanceOf(MailReaderGateway.MailReadException.class);
  }
}
