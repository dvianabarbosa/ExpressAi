package com.expressai.domain.valuetype;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class VoicemailAnnouncementTest {

  @Test
  void spanish_script_names_the_business_and_the_assistant() {
    String script = VoicemailAnnouncement.render("es", "Casa Ejemplo", "Ana");
    assertThat(script)
        .startsWith("Hola, has llamado a Casa Ejemplo. Soy Ana, tu asistente virtual")
        .contains("te respondo por WhatsApp")
        .endsWith("¡Gracias!");
  }

  @Test
  void english_script_names_the_business_and_the_assistant() {
    String script = VoicemailAnnouncement.render("en", "Bay Physio", "Ana");
    assertThat(script)
        .startsWith("Hi, you've reached Bay Physio. I'm Ana, the virtual assistant")
        .contains("on WhatsApp")
        .endsWith("Thanks!");
  }

  @Test
  void a_blank_greeting_name_falls_back_to_the_business_name() {
    assertThat(VoicemailAnnouncement.render("es", "Casa Ejemplo", "  "))
        .contains("Soy Casa Ejemplo, tu asistente virtual");
    assertThat(VoicemailAnnouncement.render("es", "Casa Ejemplo", null))
        .contains("Soy Casa Ejemplo, tu asistente virtual");
  }

  @Test
  void an_unknown_language_falls_back_to_spanish() {
    assertThat(VoicemailAnnouncement.render("fr", "Ana", "Ana")).startsWith("Hola, has llamado a Ana.");
    assertThat(VoicemailAnnouncement.render(null, "Ana", "Ana")).startsWith("Hola, has llamado a Ana.");
  }

  @Test
  void every_script_fits_the_stored_column() {
    String longName = "A".repeat(120);
    assertThat(VoicemailAnnouncement.render("en", longName, longName).length())
        .isLessThanOrEqualTo(VoicemailProvisioning.MAX_SCRIPT_CHARS);
  }
}
