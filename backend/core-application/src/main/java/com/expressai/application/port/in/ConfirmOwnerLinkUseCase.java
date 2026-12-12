package com.expressai.application.port.in;

import java.util.Optional;

/** The email half of the owner phone-link handshake: the token from the confirmation email
 *  (staged by the ingest path on code match) is presented back from the web page. {@code preview}
 *  shows what would be linked; {@code confirm} completes the link. Both return empty for an
 *  unknown or expired token — the page can only say "this link is no longer valid". */
public interface ConfirmOwnerLinkUseCase {

  Optional<LinkPreview> preview(String token);

  Optional<LinkPreview> confirm(String token);

  /** Only ever enough to recognize — never the full phone number. */
  record LinkPreview(String botName, String maskedPhone) {}
}
