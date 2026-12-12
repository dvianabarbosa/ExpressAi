package com.expressai.application.port.out;

import com.expressai.domain.valuetype.Email;

/** User-impersonating mail send (Gmail API in the MVP). */
public interface MailGateway {

  void sendEmail(String accessToken, Email to, String subject, String body);
}
