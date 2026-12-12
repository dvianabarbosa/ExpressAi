package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

/** {@link PostImageNormalizer} turns whatever the AI design gateway hands back — any size,
 *  any aspect, with or without alpha — into exactly the post artboard's frame: a
 *  1080x1350 opaque JPEG, cover-cropped from the center rather than squashed. */
class PostImageNormalizerTest {

  @Test
  void aWidePngBecomesExactly1080x1350Jpeg() throws Exception {
    byte[] jpeg = PostImageNormalizer.toPostJpeg(pngOf(1600, 900));

    BufferedImage out = ImageIO.read(new ByteArrayInputStream(jpeg));

    assertThat(out.getWidth()).isEqualTo(1080);
    assertThat(out.getHeight()).isEqualTo(1350);
    assertThat(jpeg[0] & 0xFF).isEqualTo(0xFF); // JPEG magic
    assertThat(jpeg[1] & 0xFF).isEqualTo(0xD8);
  }

  @Test
  void aWideImageIsCoverCroppedNotSquashed() throws Exception {
    // 4000x1000, left/right thirds red and the middle third green: cover-cropping to 4:5
    // keeps only a 800px-wide band centered in the source, which sits entirely inside the
    // green middle third. A squash (rather than a crop) would instead show red at the edges.
    byte[] jpeg = PostImageNormalizer.toPostJpeg(stripedPng(4000, 1000));

    BufferedImage out = ImageIO.read(new ByteArrayInputStream(jpeg));

    assertThat(isGreenish(out.getRGB(5, 675))).isTrue();
    assertThat(isGreenish(out.getRGB(1074, 675))).isTrue();
  }

  @Test
  void transparencyFlattensInsteadOfFailing() throws Exception {
    byte[] jpeg = PostImageNormalizer.toPostJpeg(transparentPngOf(1080, 1350));

    assertThat(ImageIO.read(new ByteArrayInputStream(jpeg))).isNotNull();
  }

  @Test
  void garbageIsRefusedLoudly() {
    assertThatThrownBy(() -> PostImageNormalizer.toPostJpeg(new byte[] {1, 2, 3}))
        .isInstanceOf(IllegalStateException.class);
  }

  /** A solid-color opaque PNG at the given size. */
  private static byte[] pngOf(int width, int height) {
    BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
    var g = image.createGraphics();
    try {
      g.setColor(Color.BLUE);
      g.fillRect(0, 0, width, height);
    } finally {
      g.dispose();
    }
    return encodePng(image);
  }

  /** An opaque PNG whose left and right thirds (by width) are red and whose middle third is
   *  green — used to prove a crop keeps the center band rather than squashing the whole
   *  image down to the target aspect. */
  private static byte[] stripedPng(int width, int height) {
    BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
    var g = image.createGraphics();
    try {
      int thirdWidth = width / 3;
      g.setColor(Color.RED);
      g.fillRect(0, 0, width, height);
      g.setColor(Color.GREEN);
      g.fillRect(thirdWidth, 0, width - 2 * thirdWidth, height);
    } finally {
      g.dispose();
    }
    return encodePng(image);
  }

  /** A fully transparent PNG at the given size — decodes fine, but has no opaque pixel at
   *  all, so the normalizer must flatten it onto an RGB canvas rather than fail or leave
   *  garbage alpha bytes behind in a format that has no alpha channel. */
  private static byte[] transparentPngOf(int width, int height) {
    BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
    var g = image.createGraphics();
    try {
      g.setColor(new Color(0, 0, 0, 0));
      g.fillRect(0, 0, width, height);
    } finally {
      g.dispose();
    }
    return encodePng(image);
  }

  private static byte[] encodePng(BufferedImage image) {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    try {
      ImageIO.write(image, "png", out);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    return out.toByteArray();
  }

  private static boolean isGreenish(int rgb) {
    int r = (rgb >> 16) & 0xFF;
    int g = (rgb >> 8) & 0xFF;
    int b = rgb & 0xFF;
    return g > r + 40 && g > b + 40;
  }
}
