package com.expressai.application.service;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Iterator;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;

/** Forces any AI-generated design image onto the Instagram Lab post artboard: exactly
 *  {@value #TARGET_WIDTH}x{@value #TARGET_HEIGHT} (4:5), opaque JPEG. The AI gateway can hand
 *  back any size or aspect and may carry an alpha channel (JPEG has none), so this
 *  cover-crops from the center — never squashes — then flattens onto an RGB canvas before
 *  encoding.
 *
 *  <p>Undecodable input is refused loudly rather than surfaced as a mangled render: the JDK's
 *  image readers have historically thrown unchecked exceptions on fuzzed/corrupt headers, so
 *  both {@link IOException} and {@link RuntimeException} from the reader are caught here. */
public final class PostImageNormalizer {

  static final int TARGET_WIDTH = 1080;
  static final int TARGET_HEIGHT = 1350;
  private static final float JPEG_QUALITY = 0.9f;

  private PostImageNormalizer() {}

  public static byte[] toPostJpeg(byte[] imageBytes) {
    BufferedImage source;
    try {
      source = ImageIO.read(new ByteArrayInputStream(imageBytes));
    } catch (IOException | RuntimeException ex) {
      throw new IllegalStateException("the AI-generated image could not be decoded", ex);
    }
    if (source == null) {
      throw new IllegalStateException("the AI-generated image could not be decoded");
    }

    BufferedImage cropped = coverCropTo4x5(source);

    BufferedImage canvas = new BufferedImage(TARGET_WIDTH, TARGET_HEIGHT, BufferedImage.TYPE_INT_RGB);
    Graphics2D g = canvas.createGraphics();
    try {
      // Opaque white backdrop first: drawImage below composites the (possibly transparent)
      // source over it, which is how the alpha channel gets flattened away for a format that
      // has none.
      g.setColor(Color.WHITE);
      g.fillRect(0, 0, TARGET_WIDTH, TARGET_HEIGHT);
      g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
      g.drawImage(cropped, 0, 0, TARGET_WIDTH, TARGET_HEIGHT, null);
    } finally {
      g.dispose();
    }

    return encodeJpeg(canvas);
  }

  /** Crops {@code source} to the largest centered 4:5 region it contains, without resizing. */
  private static BufferedImage coverCropTo4x5(BufferedImage source) {
    int srcWidth = source.getWidth();
    int srcHeight = source.getHeight();
    double targetAspect = (double) TARGET_WIDTH / TARGET_HEIGHT;
    double srcAspect = (double) srcWidth / srcHeight;

    int cropWidth;
    int cropHeight;
    if (srcAspect > targetAspect) {
      // Source is relatively wider than 4:5 — the height is the limiting dimension.
      cropHeight = srcHeight;
      cropWidth = (int) Math.round(srcHeight * targetAspect);
    } else {
      // Source is relatively taller/narrower than 4:5 — the width is the limiting dimension.
      cropWidth = srcWidth;
      cropHeight = (int) Math.round(srcWidth / targetAspect);
    }
    int cropX = (srcWidth - cropWidth) / 2;
    int cropY = (srcHeight - cropHeight) / 2;
    return source.getSubimage(cropX, cropY, cropWidth, cropHeight);
  }

  private static byte[] encodeJpeg(BufferedImage image) {
    Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("jpeg");
    if (!writers.hasNext()) {
      throw new IllegalStateException("no JPEG image writer is registered in this JVM");
    }
    ImageWriter writer = writers.next();
    try {
      ImageWriteParam param = writer.getDefaultWriteParam();
      param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
      param.setCompressionQuality(JPEG_QUALITY);

      ByteArrayOutputStream bytes = new ByteArrayOutputStream();
      try (ImageOutputStream out = ImageIO.createImageOutputStream(bytes)) {
        writer.setOutput(out);
        writer.write(null, new IIOImage(image, null, null), param);
      }
      return bytes.toByteArray();
    } catch (IOException ex) {
      throw new IllegalStateException("the normalized post image could not be encoded", ex);
    } finally {
      writer.dispose();
    }
  }
}
