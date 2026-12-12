package com.expressai.application.service;

import com.expressai.application.port.out.ConversationRepository;
import com.expressai.domain.id.BotId;
import com.expressai.domain.valuetype.E164Phone;
import java.time.Instant;

/** Spec 2026-09-09-muted-contacts: the pause/resume-on-contact-flag logic shared by the owner's
 *  manual directory ({@link BotContactsService}) and the phone sync ({@link
 *  SyncPhoneContactsService}) — both mute a live thread the moment a number becomes muted, and
 *  unmute it the moment it stops being muted, rather than waiting for the next inbound message. */
final class ContactThreads {

  private ContactThreads() {}

  /** Pauses the number's existing thread with the contact flag (decision 4: live edits apply
   *  now, not on the next message). No thread → nothing to do; the ingest guard covers it. */
  static void mute(ConversationRepository conversations, BotId botId, E164Phone phone, Instant now) {
    conversations.findByBotIdAndJid(botId, BotContactsService.jidOf(phone)).ifPresent(thread -> {
      if (!thread.isPausedByContact()) {
        thread.pauseForContact(now);
        conversations.save(thread);
      }
    });
  }

  /** Resumes ONLY a thread paused by the contact flag; a handoff or manual pause is the
   *  operator's and stays. */
  static void unmute(ConversationRepository conversations, BotId botId, E164Phone phone, Instant now) {
    conversations.findByBotIdAndJid(botId, BotContactsService.jidOf(phone)).ifPresent(thread -> {
      if (thread.isPausedByContact()) {
        thread.resumeBot(now);
        conversations.save(thread);
      }
    });
  }
}
