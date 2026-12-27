package com.expressai.application.service.support;

import com.expressai.domain.exception.AssistantConflictException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public record ManagerNumber(String phoneId, String number, String wabaId) {
  public ManagerNumber(
      @Value("${expressai.manager.phone-number-id:}") String phoneId,
      @Value("${expressai.manager.number:}") String number,
      @Value("${expressai.manager.waba-id:}") String wabaId) {
    phoneId = phoneId.strip();
    number = number.strip();
    this.phoneId = phoneId;
    this.number = number;
    this.wabaId = wabaId.strip();
    if (phoneId.isEmpty() != number.isEmpty()) {
      throw new IllegalArgumentException(
          "Set MANAGER_WHATSAPP_PHONE_NUMBER_ID and MANAGER_WHATSAPP_NUMBER together");
    }
    if (!number.isEmpty() && !number.matches("[1-9][0-9]{1,14}")) {
      throw new IllegalArgumentException("MANAGER_WHATSAPP_NUMBER must be international digits");
    }
  }

  public boolean available() {
    return !phoneId.isEmpty();
  }

  public boolean matches(String id) {
    return available() && id != null && phoneId.equals(id.strip());
  }

  public void requireAssistantNumber(String id) {
    if (matches(id)) {
      throw new AssistantConflictException("manager_number_reserved",
          "This number is reserved for account management.");
    }
  }
}
