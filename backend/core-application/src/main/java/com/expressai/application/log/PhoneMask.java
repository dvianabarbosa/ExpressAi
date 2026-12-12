package com.expressai.application.log;

/** Masks a phone number for logs: keeps the leading "+" and the last three digits. */
public final class PhoneMask {

  private PhoneMask() {}

  public static String mask(String phone) {
    if (phone == null || phone.isBlank()) {
      return "***";
    }
    String digits = phone.replaceAll("\\D", "");
    if (digits.length() <= 3) {
      return "***";
    }
    return "+•••" + digits.substring(digits.length() - 3);
  }
}
