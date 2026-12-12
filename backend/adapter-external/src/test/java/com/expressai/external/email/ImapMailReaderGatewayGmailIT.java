package com.expressai.external.email;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.application.port.out.MailReaderGateway.MailQuery;
import com.expressai.application.port.out.MailReaderGateway.MessageHeader;
import com.expressai.domain.entity.Integration.ImapCredentials;
import com.expressai.domain.entity.Integration.SmtpSecurity;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/** Manual, env-gated verification of Gmail X-GM-RAW search against a live account. GreenMail
 *  cannot emulate X-GM-RAW (it is a Gmail-only IMAP extension), so this is not exercised by
 *  {@link ImapMailReaderGatewayTest}. Run once by hand with a Gmail app password:
 *
 *  <pre>
 *  GMAIL_IMAP_TEST_USER=you@gmail.com GMAIL_IMAP_TEST_PASSWORD=xxxx-xxxx-xxxx-xxxx \
 *      mvn test -pl adapter-external \
 *      -Dtest=ImapMailReaderGatewayGmailIT -Dsurefire.failIfNoSpecifiedTests=false
 *  </pre>
 *
 *  Never commit credentials; this class must stay SKIPPED (not failed) in every normal run. */
@EnabledIfEnvironmentVariable(named = "GMAIL_IMAP_TEST_PASSWORD", matches = ".+")
class ImapMailReaderGatewayGmailIT {

  @Test
  void gmailRawSearchWorksAgainstLiveAccount() {
    ImapCredentials creds = new ImapCredentials(
        "imap.gmail.com", 993, SmtpSecurity.SSL,
        System.getenv("GMAIL_IMAP_TEST_USER"), System.getenv("GMAIL_IMAP_TEST_PASSWORD"));
    List<MessageHeader> hits = new ImapMailReaderGateway()
        .search(creds, new MailQuery("in:inbox", null, null, null), 5);
    assertThat(hits).isNotEmpty();
  }
}
