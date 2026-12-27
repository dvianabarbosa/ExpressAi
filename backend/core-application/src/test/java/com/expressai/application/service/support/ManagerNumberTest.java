package com.expressai.application.service.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.expressai.domain.valuetype.WhatsappJid;
import org.junit.jupiter.api.Test;

class ManagerNumberTest {
  @Test void bothOrNeither() {
    assertThat(new ManagerNumber("", " ", "").available()).isFalse();
    assertThatThrownBy(() -> new ManagerNumber("meta", "", ""))
        .hasMessageContaining("MANAGER_WHATSAPP_NUMBER");
    assertThatThrownBy(() -> new ManagerNumber("", "34555", ""))
        .hasMessageContaining("MANAGER_WHATSAPP_PHONE_NUMBER_ID");
    assertThat(new ManagerNumber("meta", "34555", "").matches("meta")).isTrue();
  }

  @Test void managerAddressIsNeverAPhone() {
    WhatsappJid jid = WhatsappJid.ofManager("34555");
    assertThat(WhatsappJid.of("34555@manager")).isEqualTo(jid);
    assertThatThrownBy(jid::toE164).isInstanceOf(IllegalStateException.class);
  }
}
