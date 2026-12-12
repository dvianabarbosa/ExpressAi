package com.expressai.application.service;

import java.util.OptionalInt;

/** Reads the EXIF Orientation tag (0x0112) out of a JPEG's APP1 segment, if there is one.
 *
 *  <p>Exists because {@code ImageReader.getWidth/getHeight} report the stored (SOF) dimensions
 *  and ignore EXIF entirely — a file stored as 1080x1350 but tagged Orientation 6 displays, and
 *  publishes, rotated. ImageIO's standard JPEG metadata does not surface EXIF, so this is a
 *  minimal segment walk: find APP1 {@code "Exif\0\0"}, read the TIFF byte order, walk IFD0 for
 *  tag 0x0112.
 *
 *  <p>Deliberately forgiving: anything malformed or absent answers {@link OptionalInt#empty()},
 *  never an exception — a broken EXIF block is ignored by browsers and by Instagram alike, so
 *  refusing the file over it would reject images that would have published upright. */
final class JpegExifOrientation {

  private JpegExifOrientation() {}

  static OptionalInt of(byte[] jpeg) {
    try {
      return scan(jpeg);
    } catch (RuntimeException ex) {
      return OptionalInt.empty();
    }
  }

  private static OptionalInt scan(byte[] b) {
    if (b.length < 4 || (b[0] & 0xFF) != 0xFF || (b[1] & 0xFF) != 0xD8) {
      return OptionalInt.empty();
    }
    int i = 2;
    while (i + 4 <= b.length && (b[i] & 0xFF) == 0xFF) {
      int marker = b[i + 1] & 0xFF;
      if (marker == 0xDA || marker == 0xD9) {
        break; // start of scan / end of image: no APP1 is coming any more
      }
      int length = ((b[i + 2] & 0xFF) << 8) | (b[i + 3] & 0xFF);
      if (length < 2 || i + 2 + length > b.length) {
        return OptionalInt.empty();
      }
      if (marker == 0xE1) {
        OptionalInt found = readApp1(b, i + 4, length - 2);
        if (found.isPresent()) {
          return found;
        }
      }
      i += 2 + length;
    }
    return OptionalInt.empty();
  }

  /** {@code offset} points just past the APP1 length bytes; {@code size} is the payload size. */
  private static OptionalInt readApp1(byte[] b, int offset, int size) {
    byte[] exif = {'E', 'x', 'i', 'f', 0, 0};
    if (size < exif.length + 8) {
      return OptionalInt.empty();
    }
    for (int k = 0; k < exif.length; k++) {
      if (b[offset + k] != exif[k]) {
        return OptionalInt.empty();
      }
    }
    int tiff = offset + exif.length;
    boolean littleEndian;
    if (b[tiff] == 'I' && b[tiff + 1] == 'I') {
      littleEndian = true;
    } else if (b[tiff] == 'M' && b[tiff + 1] == 'M') {
      littleEndian = false;
    } else {
      return OptionalInt.empty();
    }
    long ifdOffset = read(b, tiff + 4, 4, littleEndian);
    long entryCountAt = tiff + ifdOffset;
    if (entryCountAt < offset || entryCountAt + 2 > offset + size) {
      return OptionalInt.empty();
    }
    long entries = read(b, (int) entryCountAt, 2, littleEndian);
    for (int e = 0; e < entries; e++) {
      int entry = (int) entryCountAt + 2 + e * 12;
      if (entry + 12 > offset + size) {
        return OptionalInt.empty();
      }
      long tag = read(b, entry, 2, littleEndian);
      if (tag == 0x0112) {
        return OptionalInt.of((int) read(b, entry + 8, 2, littleEndian));
      }
    }
    return OptionalInt.empty();
  }

  private static long read(byte[] b, int at, int len, boolean littleEndian) {
    long value = 0;
    for (int k = 0; k < len; k++) {
      int shift = littleEndian ? 8 * k : 8 * (len - 1 - k);
      value |= (long) (b[at + k] & 0xFF) << shift;
    }
    return value;
  }
}
