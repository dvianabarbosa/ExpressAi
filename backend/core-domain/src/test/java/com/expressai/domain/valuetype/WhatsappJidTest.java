package com.expressai.domain.valuetype;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class WhatsappJidTest {

  @Test
  void preservesRawJidValue() {
    WhatsappJid jid = WhatsappJid.of("5511999999999@s.whatsapp.net");

    assertThat(jid.value()).isEqualTo("5511999999999@s.whatsapp.net");
  }

  @Test
  void convertsIndividualJidToE164() {
    WhatsappJid jid = WhatsappJid.of("5511999999999@s.whatsapp.net");

    assertThat(jid.toE164()).isEqualTo(E164Phone.of("+5511999999999"));
  }

  @Test
  void groupJidsHaveNoE164() {
    WhatsappJid groupJid = WhatsappJid.of("120363012345678901@g.us");

    assertThat(groupJid.isGroup()).isTrue();
    assertThatThrownBy(groupJid::toE164).isInstanceOf(IllegalStateException.class);
  }

  @Test
  void instagramJidsCarrySyntheticSuffix() {
    WhatsappJid jid = WhatsappJid.ofInstagram("17841400000000000");

    assertThat(jid.value()).isEqualTo("17841400000000000@instagram");
    assertThat(jid.isInstagram()).isTrue();
    assertThat(jid.isGroup()).isFalse();
    assertThat(jid.instagramScopedId()).isEqualTo("17841400000000000");
    // Round-trips through of() (the persistence rehydration path).
    assertThat(WhatsappJid.of(jid.value())).isEqualTo(jid);
  }

  @Test
  void instagramJidsHaveNoE164() {
    WhatsappJid jid = WhatsappJid.ofInstagram("17841400000000000");

    assertThatThrownBy(jid::toE164).isInstanceOf(IllegalStateException.class);
  }

  @Test
  void nonInstagramJidsRejectInstagramScopedId() {
    WhatsappJid jid = WhatsappJid.of("5511999999999@s.whatsapp.net");

    assertThat(jid.isInstagram()).isFalse();
    assertThatThrownBy(jid::instagramScopedId).isInstanceOf(IllegalStateException.class);
  }

  @Test
  void rejectsMalformedInstagramIds() {
    assertThatThrownBy(() -> WhatsappJid.ofInstagram(null))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> WhatsappJid.ofInstagram(" "))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> WhatsappJid.ofInstagram("123@instagram"))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void rejectsBlankAndNull() {
    assertThatThrownBy(() -> WhatsappJid.of(null)).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> WhatsappJid.of(""))   .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> WhatsappJid.of("   ")).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void rejectsJidWithoutSuffix() {
    assertThatThrownBy(() -> WhatsappJid.of("5511999999999"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("jid");
  }

  @Test
  void webJidRoundTripsItsSessionIdAndHasNoPhone() {
    WhatsappJid jid = WhatsappJid.ofWeb("0b6f3c1e-2a4d-4c6b-9e1f-7a8b9c0d1e2f");

    assertThat(jid.value()).isEqualTo("0b6f3c1e-2a4d-4c6b-9e1f-7a8b9c0d1e2f@web");
    assertThat(jid.isWeb()).isTrue();
    assertThat(jid.isInstagram()).isFalse();
    assertThat(jid.webSessionId()).isEqualTo("0b6f3c1e-2a4d-4c6b-9e1f-7a8b9c0d1e2f");
    assertThat(WhatsappJid.of(jid.value())).isEqualTo(jid);
    assertThatThrownBy(jid::toE164).isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(() -> WhatsappJid.ofWeb("a@b")).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> WhatsappJid.of("5511999999999@s.whatsapp.net").webSessionId())
        .isInstanceOf(IllegalStateException.class);
  }
}
