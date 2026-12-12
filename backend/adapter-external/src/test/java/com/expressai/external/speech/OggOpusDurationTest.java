package com.expressai.external.speech;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.time.Duration;
import org.junit.jupiter.api.Test;

class OggOpusDurationTest {

  /** Two minimal Ogg pages: a first page with granule 0 and a last page carrying {@code
   *  lastGranule}. Only the capture pattern and the 64-bit little-endian granule position at
   *  offset 6 matter to the parser; the rest of each 27-byte header is zero. */
  static byte[] oggWithLastGranule(long lastGranule) {
    return ByteBuffer.allocate(2 * 27 + 8)
        .order(ByteOrder.LITTLE_ENDIAN)
        .put(page(0))
        .put(new byte[] {1, 2, 3, 4, 5, 6, 7, 8}) // "audio" between pages
        .put(page(lastGranule))
        .array();
  }

  private static byte[] page(long granule) {
    ByteBuffer header = ByteBuffer.allocate(27).order(ByteOrder.LITTLE_ENDIAN);
    header.put((byte) 'O').put((byte) 'g').put((byte) 'g').put((byte) 'S');
    header.put((byte) 0);   // stream structure version
    header.put((byte) 0);   // header type
    header.putLong(granule); // granule position, offset 6
    return header.array();
  }

  @Test
  void readsTheDurationFromTheLastPagesGranuleAt48kHz() {
    assertThat(OggOpusDuration.of(oggWithLastGranule(48_000L * 15 + 24_000)))
        .isEqualTo(Duration.ofMillis(15_500));
  }

  @Test
  void aStreamWithoutAnOggPageIsRejected() {
    assertThatThrownBy(() -> OggOpusDuration.of("RIFF....WAVE".getBytes()))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Ogg");
  }

  @Test
  void aTruncatedLastPageIsRejected() {
    byte[] truncated = new byte[] {'O', 'g', 'g', 'S', 0, 0, 1, 2};
    assertThatThrownBy(() -> OggOpusDuration.of(truncated))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
