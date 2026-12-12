package com.expressai.application.port.out;

import java.util.List;

/** Reads which phone numbers a WhatsApp Business Account holds, with the platform system-user
 *  token. Maps to {@code GET /<waba-id>/phone_numbers}. Used to prove an operator-typed
 *  (WABA id, phone number id) pair is real and still shared with us before a bot is bound to it —
 *  a wrong id or a lost share would otherwise be saved as a CONNECTED bot that never answers. */
public interface WabaPhoneNumberDirectory {

  /** Every number on the WABA. Throws {@link WabaLookupException} carrying Meta's message when
   *  Graph refuses (wrong id, WABA no longer shared with our token) or does not answer. */
  List<WabaPhoneNumber> listPhoneNumbers(String wabaId);

  /** {@code onBusinessApp} is Meta's {@code is_on_biz_app}: the number also lives on the WhatsApp
   *  Business app (Coexistence), so it must never be PIN-registered. */
  record WabaPhoneNumber(
      String id, String displayPhoneNumber, String verifiedName, boolean onBusinessApp) {}
}
