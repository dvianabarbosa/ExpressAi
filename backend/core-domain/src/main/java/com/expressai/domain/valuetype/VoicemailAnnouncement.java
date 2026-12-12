package com.expressai.domain.valuetype;

/** The announcement a caller hears when nothing answers the bot's number. Rendered, never
 *  owner-typed: it must say the caller reached an assistant, promise a WhatsApp reply, and stay
 *  well under Meta's 60-second limit at the agent's speaking pace. "tu asistente" rather than
 *  "el/la asistente" so no gendered article is guessed for a name. Generalises the first hand-written
 *  script of 2026-08-06 one for one; {@code voice/voicemail/generate-announcement.sh} carries
 *  the same two templates for the ops fallback. */
public final class VoicemailAnnouncement {

  private VoicemailAnnouncement() {}

  public static String render(String language, String businessName, String greetingName) {
    String business = businessName == null ? "" : businessName.strip();
    String name = greetingName == null || greetingName.isBlank() ? business : greetingName.strip();
    if ("en".equalsIgnoreCase(language == null ? "" : language.strip())) {
      return "Hi, you've reached " + business + ". I'm " + name + ", the virtual assistant, "
          + "and I can't take your call right now. Leave a message and I'll get back to you on "
          + "WhatsApp as soon as possible. If you prefer, just text me here and I'll answer "
          + "straight away. Thanks!";
    }
    return "Hola, has llamado a " + business + ". Soy " + name + ", tu asistente virtual, "
        + "y ahora mismo no puedo atenderte. Deja tu mensaje y te respondo por WhatsApp lo "
        + "antes posible. Si lo prefieres, escríbeme por aquí y te contesto al momento. "
        + "¡Gracias!";
  }
}
