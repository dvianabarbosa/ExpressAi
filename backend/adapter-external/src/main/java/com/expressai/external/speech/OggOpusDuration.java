package com.expressai.external.speech;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.time.Duration;

/** Length of an Ogg/OPUS stream from the last page's granule position. Opus granules are always
 *  48 kHz regardless of the encoded sample rate (RFC 7845 §4), so no codec header is parsed. The
 *  same dozen lines {@code voice/voicemail/generate-announcement.sh} runs in Python. */
final class OggOpusDuration {

  private static final byte[] CAPTURE = {'O', 'g', 'g', 'S'};
  private static final int GRANULE_OFFSET = 6;
  private static final long OPUS_GRANULE_RATE = 48_000L;

  private OggOpusDuration() {}

  static Duration of(byte[] stream) {
    int page = lastIndexOf(stream, CAPTURE);
    if (page < 0) {
      throw new IllegalArgumentException("Not an Ogg stream: no OggS page found");
    }
    if (page + GRANULE_OFFSET + Long.BYTES > stream.length) {
      throw new IllegalArgumentException("Truncated Ogg page header");
    }
    long granule = ByteBuffer.wrap(stream, page + GRANULE_OFFSET, Long.BYTES)
        .order(ByteOrder.LITTLE_ENDIAN)
        .getLong();
    if (granule < 0) {
      throw new IllegalArgumentException("Ogg page has no granule position");
    }
    return Duration.ofMillis(granule * 1000 / OPUS_GRANULE_RATE);
  }

  private static int lastIndexOf(byte[] haystack, byte[] needle) {
    outer:
    for (int i = haystack.length - needle.length; i >= 0; i--) {
      for (int j = 0; j < needle.length; j++) {
        if (haystack[i + j] != needle[j]) {
          continue outer;
        }
      }
      return i;
    }
    return -1;
  }
}
