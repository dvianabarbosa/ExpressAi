package com.expressai.application.service;

import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ImageGenerationGateway;
import com.expressai.application.port.out.ImageGenerationGateway.GeneratedImage;
import com.expressai.application.port.out.ImageGenerationGateway.ImageRequest;
import com.expressai.application.port.out.ImageGenerationGateway.InputImage;
import com.expressai.application.port.out.ImageGenerationGateway.Kind;
import com.expressai.application.port.out.InstagramCreativeGateway;
import com.expressai.application.port.out.InstagramCreativeGateway.BriefRequest;
import com.expressai.application.port.out.InstagramCreativeRenderer;
import com.expressai.application.port.out.InstagramCreativeRenderer.RenderRequest;
import com.expressai.application.port.out.InstagramPostRepository;
import com.expressai.application.port.out.ObjectStorageGateway;
import com.expressai.application.port.out.ObjectStorageGateway.StoredObject;
import com.expressai.application.port.out.ObjectStorageGateway.StoredObjectRequest;
import com.expressai.application.service.support.BotKnowledgeLoader;
import com.expressai.application.spend.SpendAttribution;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.InstagramPost;
import com.expressai.domain.enums.DesignMode;
import com.expressai.domain.enums.InstagramPostStatus;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.InstagramPostId;
import com.expressai.domain.instagram.CarouselBrief;
import com.expressai.domain.instagram.CarouselBrief.SlideCopy;
import com.expressai.domain.instagram.CreativeBrief;
import com.expressai.domain.instagram.InstagramTemplates;
import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Service;

/** Runs one Instagram Lab generation off the request thread: the model's brief, an illustration
 *  per photo slide, a render per slide, the uploads, and finally the row the owner reviews.
 *
 *  <p>Everything here is slow and failable — a creative model call, up to ten image-model calls
 *  and ten Chromium renders — which is exactly why {@link GenerateInstagramPostService} keeps
 *  only the guards and hands this off. The owner is watching a {@code GENERATING} row while it
 *  runs, so this class has one hard obligation: <b>{@link #run} never throws</b>. It runs on a
 *  pool thread where an escaping exception is a swallowed stack trace and a row that stays
 *  {@code GENERATING} forever; every failure must instead land on the row as {@code FAILED} with
 *  a reason the owner can read.
 *
 *  <p>Order matters twice over. Illustrations are generated <em>before</em> any render, because a
 *  render needs its photo inline (as a data URL) and because an image-model failure should cost
 *  no Chromium time. Uploads happen after every render succeeds, so a deck that dies halfway
 *  leaves fewer objects behind. Whatever this run did upload is deleted best-effort when the run
 *  fails — an orphaned object is a cost bug, but an orphan referenced by nothing is worse than
 *  none.
 *
 *  <p>The one failure this class deliberately does <em>not</em> compensate is a failed save of an
 *  otherwise-complete post: that save may or may not have committed, and deleting its images to
 *  tidy up would break the draft in the case where it did. The stuck-row sweeper is the net for
 *  a row left {@code GENERATING} that way. */
@Service
public final class InstagramGenerationWorker {

  private static final Logger log =
      System.getLogger(InstagramGenerationWorker.class.getName());

  private static final int RECENT_HEADLINES_LIMIT = 5;

  /** The model-written mood words for a photo slide's illustration. Rides the slide's fields —
   *  see {@link InstagramTemplates} — and stays there, so the composer can show the owner the
   *  words their picture came from and regenerate it from an edited version. */
  static final String FIELD_IMAGE_BRIEF = "image_brief";

  private final BotRepository bots;
  private final InstagramPostRepository posts;
  private final InstagramCreativeGateway creative;
  private final InstagramCreativeRenderer renderer;
  private final ImageGenerationGateway images;
  private final ObjectStorageGateway storage;
  private final BotKnowledgeLoader knowledge;
  private final AiDesignTextRepairService textRepair;
  private final Clock clock;

  public InstagramGenerationWorker(
      BotRepository bots,
      InstagramPostRepository posts,
      InstagramCreativeGateway creative,
      InstagramCreativeRenderer renderer,
      ImageGenerationGateway images,
      ObjectStorageGateway storage,
      BotKnowledgeLoader knowledge,
      AiDesignTextRepairService textRepair,
      Clock clock) {
    this.bots = Objects.requireNonNull(bots, "bots");
    this.posts = Objects.requireNonNull(posts, "posts");
    this.creative = Objects.requireNonNull(creative, "creative");
    this.renderer = Objects.requireNonNull(renderer, "renderer");
    this.images = Objects.requireNonNull(images, "images");
    this.storage = Objects.requireNonNull(storage, "storage");
    this.knowledge = Objects.requireNonNull(knowledge, "knowledge");
    this.textRepair = Objects.requireNonNull(textRepair, "textRepair");
    this.clock = Objects.requireNonNull(clock, "clock");
  }

  /** Generates the post {@code postId} points at. Never throws: a row that cannot be loaded or
   *  is no longer {@code GENERATING} is logged and left alone, and any failure in the pipeline
   *  is recorded on the row itself. */
  public void run(InstagramPostId postId) {
    InstagramPost post;
    try {
      Optional<InstagramPost> found = posts.findById(postId);
      if (found.isEmpty()) {
        log.log(Level.WARNING,
            "instagram-lab: generation " + postId.value() + " has no row — deleted meanwhile?");
        return;
      }
      post = found.get();
    } catch (RuntimeException ex) {
      log.log(Level.ERROR,
          "instagram-lab: generation " + postId.value() + " could not load its row", ex);
      return;
    }
    // Not an error: a retry, a redelivered task or a sweeper that already failed this row out
    // can all put a non-GENERATING row in front of us, and generating over it would overwrite
    // creative the owner may already be looking at.
    if (post.status() != InstagramPostStatus.GENERATING) {
      log.log(Level.INFO, "instagram-lab: generation " + postId.value() + " skipped — the row is "
          + post.status() + ", not GENERATING");
      return;
    }

    List<String> uploadedKeys = new ArrayList<>();
    try {
      // The row was stamped when it was created, which is also when it was queued. Under a burst
      // that queue wait can be minutes of doing nothing, and the stuck-row sweeper would charge
      // every second of it against a run that has not started yet. Restamping here is what makes
      // the sweep measure work rather than queue. Inside the try on purpose: a save that fails
      // here lands on the row as FAILED like any other failure, rather than escaping the pool
      // thread — see this class's never-throws obligation.
      post.refreshGenerationStart(clock.now());
      posts.save(post);
      Bot bot = bots.findById(post.botId())
          .orElseThrow(() -> new BotNotFoundException(post.botId()));
      try (var spend = SpendAttribution.forBot(bot.id().value())) {
        generateInto(post, bot, uploadedKeys);
      }
    } catch (RuntimeException ex) {
      log.log(Level.ERROR, "instagram-lab: generation " + postId.value() + " failed", ex);
      deleteQuietly(uploadedKeys);
      failQuietly(post, ex);
      return;
    }
    try {
      posts.save(post);
    } catch (RuntimeException ex) {
      // The creative is done and its objects are in the bucket, but the row still reads
      // GENERATING. Deleting those objects now would break the draft if this save did commit
      // after all, so leave them: the stuck-row sweeper fails the row out either way.
      log.log(Level.ERROR, "instagram-lab: generation " + postId.value()
          + " completed but could not be saved — the sweeper will fail it out", ex);
    }
  }

  /** The pipeline itself. Mutates {@code uploadedKeys} as objects land so the caller can undo
   *  exactly this run's uploads, and completes {@code post} in memory — the caller saves it. */
  private void generateInto(InstagramPost post, Bot bot, List<String> uploadedKeys) {
    BotId botId = post.botId();
    InstagramPostId postId = post.id();
    Instant now = clock.now();

    List<InstagramPost> recent = posts.findRecentPublished(botId, RECENT_HEADLINES_LIMIT);
    List<String> recentHeadlines = recent.stream()
        .map(p -> p.slides().get(0).fields().get("headline"))
        .filter(Objects::nonNull)
        .toList();
    // The anti-repetition signal covers the LOOK as well as the words: without the style list the
    // model picked the same template and palette four days running.
    List<String> recentStyles = recent.stream()
        .map(p -> p.slides().get(0).templateKey() + "/" + p.palette())
        .distinct()
        .toList();

    // The business-material digest is loaded only on a note-less generation: it exists so the
    // model can dig up its own angle when the owner gave none, not to pad every prompt.
    boolean hasNote = post.ownerNote().filter(note -> !note.isBlank()).isPresent();
    String businessMaterial = hasNote
        ? null
        : InstagramLabContext.businessMaterial(
            knowledge.loadKnowledgeDocs(bot), bot.capabilities());

    BriefRequest request = new BriefRequest(
        bot.name(),
        bot.personality(),
        bot.language(),
        post.ownerNote().orElse(null),
        InstagramLabContext.todayContext(bot, now),
        recentHeadlines,
        recentStyles,
        bot.brandColors().isPresent(),
        contactChannelFor(bot),
        post.designNote().orElse(null),
        businessMaterial);

    if (post.designMode() == DesignMode.AI) {
      generateAiDesignInto(post, bot, request, uploadedKeys);
      return;
    }

    // A single post is a one-slide deck from here on: the illustration, render and upload steps
    // are identical for both shapes, and only the model call differs.
    String palette;
    List<SlideCopy> copies;
    String caption;
    List<String> hashtags;
    if (post.carouselRequested()) {
      CarouselBrief brief = creative.generateCarousel(request);
      palette = brief.palette();
      copies = brief.slides();
      caption = brief.caption();
      hashtags = brief.hashtags();
    } else {
      CreativeBrief brief = creative.generate(request);
      palette = brief.palette();
      copies = List.of(new SlideCopy(brief.templateKey(), brief.fields()));
      caption = brief.caption();
      hashtags = brief.hashtags();
    }

    int total = copies.size();
    String[] photoKeys = new String[total];
    String[] photoMimes = new String[total];
    List<String> paletteHexes = InstagramSlideRenderSupport.paletteHexesFor(palette, bot);
    for (int i = 0; i < total; i++) {
      SlideCopy copy = copies.get(i);
      String imageBrief = copy.fields().get(FIELD_IMAGE_BRIEF);
      // Only a template with a photo slot, and only when the model actually wrote a brief for
      // it: a stray brief on a text-only artboard must never spend an image generation.
      if (!InstagramTemplates.isPhotoTemplate(copy.templateKey())
          || imageBrief == null || imageBrief.isBlank()) {
        continue;
      }
      GeneratedImage image;
      try {
        image = images.generate(ImageRequest.decorative(imageBrief, paletteHexes));
      } catch (com.expressai.application.spend.AiSpendRefusedException refused) {
        // No Gemini allowance or key: the template still renders, with its photo slot empty.
        continue;
      }
      String mime = InstagramSlideRenderSupport.normalizeMime(image.mimeType());
      StoredObject stored = storage.upload(new StoredObjectRequest(
          image.bytes(), mime,
          InstagramImageKeys.photoKeySuffix(
              botId, postId, i + 1, 1, InstagramSlideRenderSupport.extensionFor(mime))));
      uploadedKeys.add(stored.key());
      photoKeys[i] = stored.key();
      photoMimes[i] = mime;
    }

    Map<String, String> brandColors = InstagramSlideRenderSupport.brandColorsFor(palette, bot);
    String avatarUrl = bot.avatarUrl().orElse(null);
    List<byte[]> jpegs = new ArrayList<>();
    for (int i = 0; i < total; i++) {
      SlideCopy copy = copies.get(i);
      RenderRequest.PageNumber page = InstagramSlideRenderSupport.declaresPageNumber(copy.templateKey())
          ? new RenderRequest.PageNumber(i + 1, total) : null;
      String photoDataUrl = photoKeys[i] == null
          ? null : InstagramSlideRenderSupport.dataUrl(photoMimes[i], storage.get(photoKeys[i]));
      jpegs.add(renderer.renderJpeg(new RenderRequest(
          copy.templateKey(), palette, copy.fields(), avatarUrl, brandColors, page,
          photoDataUrl)));
    }

    List<InstagramPost.Slide> slides = new ArrayList<>();
    for (int i = 0; i < total; i++) {
      StoredObject stored = storage.upload(new StoredObjectRequest(
          jpegs.get(i), "image/jpeg",
          InstagramImageKeys.slideKeySuffix(botId, postId, i + 1, 1)));
      uploadedKeys.add(stored.key());
      // The image brief stays in the slide's fields on purpose: it round-trips to the composer,
      // where the owner edits those words and regenerates the picture from them.
      slides.add(new InstagramPost.Slide(
          copies.get(i).templateKey(), copies.get(i).fields(), stored.key(), false,
          photoKeys[i]));
    }

    post.completeGeneration(palette, slides, caption, hashtags);
  }

  /** The AI design branch of {@link #generateInto}: every slide is a fully composed poster the
   *  image model lays out itself, rather than copy poured into one of our own artboards. Each
   *  call carries the bot's logo (when it has one) and, from the second slide on, the previous
   *  slide's own image as a reference — a style chain so the deck reads as one coherent set
   *  rather than four unrelated posters. Completes {@code post} in memory and returns — same
   *  contract as {@link #generateInto} itself: the caller saves it. Deliberately does not save
   *  here: a save that throws after committing would otherwise be caught by {@link #run}'s
   *  failure handler, which deletes this run's uploads out from under an already-durable DRAFT —
   *  exactly the broken-draft case this class's javadoc rules out. */
  private void generateAiDesignInto(
      InstagramPost post, Bot bot, BriefRequest request, List<String> uploadedKeys) {
    CarouselBrief brief = creative.generateAiDesign(request, post.carouselRequested());
    List<String> paletteHexes = InstagramSlideRenderSupport.paletteHexesFor(brief.palette(), bot);
    InputImage logo = InstagramSlideRenderSupport.avatarInput(bot);
    GeneratedImage previous = null;
    List<InstagramPost.Slide> slides = new ArrayList<>();
    for (int i = 0; i < brief.slides().size(); i++) {
      SlideCopy slide = brief.slides().get(i);
      List<InputImage> refs = new ArrayList<>();
      if (logo != null) refs.add(logo);
      if (previous != null) refs.add(new InputImage(previous.bytes(), previous.mimeType()));
      List<String> exactText = InstagramSlideRenderSupport.exactTextOf(slide.fields());
      GeneratedImage image = images.generate(new ImageRequest(
          Kind.DESIGN, exactText,
          slide.fields().get("design_brief"), null, paletteHexes, List.copyOf(refs)));
      // Proofread-and-repair before anything is stored: image models misspell painted text —
      // Spanish diacritics especially — and the repaired take is what the owner should review.
      image = textRepair.withVerifiedText(image, exactText);
      byte[] jpeg = PostImageNormalizer.toPostJpeg(image.bytes());
      StoredObject stored = storage.upload(new StoredObjectRequest(jpeg, "image/jpeg",
          InstagramImageKeys.slideKeySuffix(post.botId(), post.id(), i + 1, 1)));
      uploadedKeys.add(stored.key());
      slides.add(new InstagramPost.Slide("ai-design", slide.fields(), stored.key(), false));
      // Chain the RAW model output, not the normalized/cropped JPEG: the model reasons better
      // over its own native output as a style reference than over a copy we already reframed.
      previous = image;
    }
    post.completeGeneration(brief.palette(), slides, brief.caption(), brief.hashtags());
  }

  /** Records the failure on the row. Swallows everything, including a failed save: this is the
   *  last thing that runs before {@link #run} returns, and the sweeper is the net behind it. */
  private void failQuietly(InstagramPost post, RuntimeException cause) {
    try {
      post.markGenerationFailed(InstagramFailureReason.sanitize(
          cause.getMessage(), "the generation failed without a reason"));
      posts.save(post);
    } catch (RuntimeException ex) {
      log.log(Level.ERROR, "instagram-lab: generation " + post.id().value()
          + " could not be marked failed — the sweeper will fail it out", ex);
    }
  }

  /** Best-effort: an orphan object is a cost bug, not a correctness bug, and one delete failing
   *  must not stop the others. */
  private void deleteQuietly(List<String> keys) {
    for (String key : keys) {
      try {
        storage.delete(key);
      } catch (RuntimeException ex) {
        log.log(Level.WARNING, "instagram-lab: could not delete orphaned object " + key, ex);
      }
    }
  }

  /** A short, human-readable string naming the bot's actual contact channel(s) — e.g.
   *  {@code "WhatsApp +34 600 000 000"}, {@code "Instagram @examplebiz"}, or both joined — for
   *  the creative gateway to ground a carousel's closing CTA in. Null when the bot has neither a
   *  WhatsApp display number nor a connected Instagram username to offer. */
  private static String contactChannelFor(Bot bot) {
    List<String> channels = new ArrayList<>();
    bot.whatsappNumber().ifPresent(number -> channels.add("WhatsApp " + number));
    bot.instagramUsername().ifPresent(username -> channels.add("Instagram @" + username));
    return channels.isEmpty() ? null : String.join(", ", channels);
  }
}
