package com.expressai.application.service.support;

import com.expressai.domain.entity.Integration;
import com.expressai.domain.enums.IntegrationType;
import com.expressai.domain.valuetype.Email;
import java.util.List;

/**
 * What the assistant can do through the owner's Google account and mailbox, read from the bot's
 * integrations. Calendar and Gmail are tools (integrations), never customer channels.
 *
 * <p>{@code sender} mirrors {@link BotEmailSender#transportFor}: an SMTP account with IMAP wins
 * outright, then Gmail, then a plain SMTP account. {@code mailbox} is that SMTP account's from
 * address, set only when {@code sender} is {@link Sender#MAILBOX}.
 */
public record GoogleTools(
    boolean calendarConnected, boolean gmailConnected, Sender sender, String mailbox) {

  public enum Sender { GMAIL, MAILBOX, NONE }

  public static GoogleTools of(List<Integration> all) {
    Integration calendar = enabled(all, IntegrationType.GOOGLE_CALENDAR);
    Integration gmail = enabled(all, IntegrationType.GMAIL);
    Integration smtp = enabled(all, IntegrationType.SMTP);
    boolean smtpWins = smtp != null && smtp.imapEndpoint().isPresent();
    Sender sender;
    if (smtpWins) sender = Sender.MAILBOX;
    else if (gmail != null) sender = Sender.GMAIL;
    else if (smtp != null) sender = Sender.MAILBOX;
    else sender = Sender.NONE;
    String mailbox = sender == Sender.MAILBOX
        ? smtp.smtpCredentials().map(c -> c.fromAddress()).map(Email::value).orElse(null)
        : null;
    return new GoogleTools(calendar != null, gmail != null, sender, mailbox);
  }

  /** Google asks for nothing more: Calendar is on and email goes out one way or another. */
  public boolean complete() {
    return calendarConnected && sender != Sender.NONE;
  }

  private static Integration enabled(List<Integration> all, IntegrationType type) {
    return all.stream().filter(i -> i.type() == type && i.isEnabled()).findFirst().orElse(null);
  }
}
