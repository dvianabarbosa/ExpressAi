package com.expressai.application.service;

import com.expressai.application.port.out.ImageGenerationGateway;
import com.expressai.application.port.out.ImageGenerationGateway.GeneratedImage;
import com.expressai.application.port.out.ImageGenerationGateway.ImageRequest;
import com.expressai.application.port.out.ImageGenerationGateway.InputImage;
import com.expressai.application.port.out.ImageGenerationGateway.Kind;
import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/** The verify-and-repair pass every AI-designed poster goes through before it is stored: read
 *  the rendered text back off the image, and when any of the exact strings came out misspelled —
 *  image models paint glyphs rather than typeset, and Spanish diacritics are where they slip —
 *  spend one targeted EDIT call to fix exactly those strings, then proofread once more for the
 *  log.
 *
 *  <p>Strictly best-effort, bounded at one repair per image: the proofread is fail-open at the
 *  gateway (an errored check reads as "nothing to fix"), a repair call that throws falls back to
 *  the original image, and a repair that still misses is kept anyway — it was produced from the
 *  full exact-strings list against the corrupted original, so it is the better bet of the two.
 *  Nothing in here ever fails a generation over spelling; the worst case is always just the
 *  pre-verification status quo, an unchecked poster the owner reviews in the composer. */
@Service
public class AiDesignTextRepairService {

  private static final Logger log =
      System.getLogger(AiDesignTextRepairService.class.getName());

  private final ImageGenerationGateway images;

  public AiDesignTextRepairService(ImageGenerationGateway images) {
    this.images = Objects.requireNonNull(images, "images");
  }

  /** Returns {@code image} when its text proofreads clean (or carries no text to check), else
   *  the one repaired take. Never throws. */
  public GeneratedImage withVerifiedText(GeneratedImage image, List<String> exactText) {
    if (exactText == null || exactText.isEmpty()) {
      return image;
    }
    List<String> corrupted;
    try {
      corrupted = images.misrenderedText(
          new InputImage(image.bytes(), image.mimeType()), exactText);
    } catch (RuntimeException e) {
      // The gateway is fail-open by contract, but a belt here costs nothing: verification must
      // never take a finished poster down with it.
      log.log(Level.WARNING, "instagram-lab: text proofread threw — keeping the poster as is", e);
      return image;
    }
    if (corrupted.isEmpty()) {
      return image;
    }
    log.log(Level.INFO, "instagram-lab: repairing " + corrupted.size()
        + " misrendered string(s) on an AI slide");
    GeneratedImage repaired;
    try {
      repaired = images.generate(new ImageRequest(
          Kind.EDIT, exactText,
          null, repairInstruction(corrupted), List.of(),
          List.of(new InputImage(image.bytes(), image.mimeType()))));
    } catch (RuntimeException e) {
      log.log(Level.WARNING,
          "instagram-lab: text repair failed — keeping the original poster", e);
      return image;
    }
    try {
      List<String> still = images.misrenderedText(
          new InputImage(repaired.bytes(), repaired.mimeType()), exactText);
      if (!still.isEmpty()) {
        log.log(Level.WARNING, "instagram-lab: " + still.size()
            + " string(s) still misrendered after the one repair — the owner reviews it in the"
            + " composer");
      }
    } catch (RuntimeException e) {
      log.log(Level.WARNING, "instagram-lab: post-repair proofread threw — keeping the repair", e);
    }
    return repaired;
  }

  private static String repairInstruction(List<String> corrupted) {
    return "Fix the corrupted text: these strings are rendered with misspellings, missing or "
        + "wrong letters, or wrong accents, and must be corrected to read exactly as quoted: "
        + corrupted.stream().map(s -> "\"" + s.replace("\"", "\\\"") + "\"")
            .collect(Collectors.joining(", "));
  }
}
