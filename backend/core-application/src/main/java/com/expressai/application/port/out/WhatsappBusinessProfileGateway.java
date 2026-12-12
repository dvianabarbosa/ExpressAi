package com.expressai.application.port.out;

import java.util.Optional;

/**
 * Reads and writes the WhatsApp Business profile photo of a connected phone number via Meta's
 * Cloud API. All image plumbing (download, square-crop, JPEG re-encode, resumable upload) lives in
 * the adapter; the application layer only exchanges avatar URLs — either regular http(s) URLs or
 * the compact {@code data:image/jpeg;base64,...} form the dashboard stores in
 * {@code bots.avatar_url}.
 */
public interface WhatsappBusinessProfileGateway {

  /**
   * Fetches the number's current profile photo and re-encodes it as a compact JPEG data URL.
   * Empty when the number has no profile photo set.
   */
  Optional<String> fetchProfilePictureDataUrl(String phoneNumberId);

  /**
   * Sets the number's profile photo from a bot avatar — a http(s) URL or a base64 image data URL.
   *
   * @throws IllegalArgumentException when the avatar can't be fetched/decoded or Meta rejects it
   */
  void setProfilePicture(String phoneNumberId, String avatarUrl);
}
