package com.expressai.application.service;

import com.expressai.application.port.in.EditInstagramPostUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.ImageGenerationGateway;
import com.expressai.application.port.out.ImageGenerationGateway.GeneratedImage;
import com.expressai.application.port.out.ImageGenerationGateway.ImageRequest;
import com.expressai.application.port.out.ImageGenerationGateway.InputImage;
import com.expressai.application.port.out.ImageGenerationGateway.Kind;
import com.expressai.application.port.out.InstagramCreativeRenderer;
import com.expressai.application.port.out.InstagramCreativeRenderer.RenderRequest;
import com.expressai.application.port.out.InstagramPostRepository;
import com.expressai.application.port.out.ObjectStorageGateway;
import com.expressai.application.port.out.ObjectStorageGateway.StoredObject;
import com.expressai.application.port.out.ObjectStorageGateway.StoredObjectRequest;
import com.expressai.application.spend.SpendAttribution;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.InstagramPost;
import com.expressai.domain.enums.DesignMode;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.exception.CapabilityNotProvisionedException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.InstagramPostId;
import com.expressai.domain.instagram.CarouselBrief;
import com.expressai.domain.instagram.CreativeBrief;
import com.expressai.domain.instagram.CreativeBriefValidator;
import com.expressai.domain.instagram.InstagramTemplates;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/** Edits a Lab post's whole slide deck — copy, template, palette, order, and which slides even
 *  exist — and, only for the slides that actually need it, their image.
 *
 *  <p>Caption and hashtags are never drawn on the artboard, so a caption-only edit must not touch
 *  Chromium or the object store. Per slide, {@link #edit} re-renders only when the slide is new,
 *  its template/fields/palette differ from the stored slide it came from, or — for a numbered
 *  carousel slide ({@link InstagramSlideRenderSupport#declaresPageNumber}) — the page number the
 *  renderer draws on it moved. An untouched slide keeps its {@code imageKey} and
 *  {@code customImage}, so an owner's retouch survives edits to other slides in the same deck.
 *
 *  <p>A re-rendered slide keeps its <em>source photo</em>: the picture is fetched back out of the
 *  store and inlined into the render, so editing a headline redraws the same illustrated card
 *  rather than a bare one. The photo is dropped only when the edit moves the slide onto a
 *  template with no photo slot, and then its object is superseded along with the render.
 *
 *  <p>An <em>AI-designed</em> post ({@link DesignMode#AI}) has no artboard at all — each slide is
 *  a whole poster the image model composed — so its branch never touches Chromium. A changed
 *  slide is edited <em>in place</em>: the current image goes back to the model as the reference
 *  alongside an instruction naming only what changed, so the poster keeps its layout while its
 *  words (or its styling) move. Everything the AI branch cannot express as an in-place edit —
 *  a different template, a different palette, a brand-new slide — is refused up front rather
 *  than silently reinterpreted, and refused before a single call is spent.
 *
 *  <p>A re-render always writes a brand-new object key rather than overwriting the old one,
 *  because a presigned URL already handed out to the owner (or queued for the scheduler) must
 *  never start resolving to bytes nobody approved. Superseded keys — replaced renders, photos
 *  nothing points at any more, and every key of a stored slide no longer referenced by the edit —
 *  are deleted best-effort only after the new state is durable. */
@Service
public final class EditInstagramPostService implements EditInstagramPostUseCase {

  private static final String ADD_SLIDE_UNSUPPORTED =
      "adding a slide to an AI post is not supported yet — regenerate the design instead";

  private final BotRepository bots;
  private final InstagramPostRepository posts;
  private final InstagramCreativeRenderer renderer;
  private final ImageGenerationGateway images;
  private final ObjectStorageGateway storage;
  private final AiDesignTextRepairService textRepair;

  public EditInstagramPostService(
      BotRepository bots,
      InstagramPostRepository posts,
      InstagramCreativeRenderer renderer,
      ImageGenerationGateway images,
      ObjectStorageGateway storage,
      AiDesignTextRepairService textRepair) {
    this.bots = Objects.requireNonNull(bots, "bots");
    this.posts = Objects.requireNonNull(posts, "posts");
    this.renderer = Objects.requireNonNull(renderer, "renderer");
    this.images = Objects.requireNonNull(images, "images");
    this.storage = Objects.requireNonNull(storage, "storage");
    this.textRepair = Objects.requireNonNull(textRepair, "textRepair");
  }

  @Override
  public InstagramPost edit(Command command) {
    try (var spend = SpendAttribution.forBot(command.botId().value())) {
      return editUnscoped(command);
    }
  }

  private InstagramPost editUnscoped(Command command) {
    BotId botId = command.botId();
    Bot bot = bots.findById(botId).orElseThrow(() -> new BotNotFoundException(botId));
    bot.assertOwnedBy(command.requesterId());
    if (!bot.hasCapability(Bot.CAPABILITY_INSTAGRAM_LAB)) {
      throw new CapabilityNotProvisionedException(botId, Bot.CAPABILITY_INSTAGRAM_LAB);
    }

    InstagramPostId postId = command.postId();
    InstagramPost post = posts.findById(postId)
        .orElseThrow(() -> new IllegalArgumentException("Instagram post not found: " + postId));
    // Never trust the {botId, postId} pair handed in from the path.
    if (!post.botId().equals(botId)) {
      throw new IllegalArgumentException(
          "Instagram post " + postId + " does not belong to bot " + botId);
    }
    // Checked before validating or rendering: a doomed edit must not spend a Chromium render or
    // an S3 upload before the entity itself refuses the mutation. Delegates to the entity's own
    // isEditable() rather than re-deriving the DRAFT/SCHEDULED/FAILED set here, so the two can
    // never drift apart.
    if (!post.isEditable()) {
      throw new IllegalStateException(
          "an Instagram post in " + post.status() + " can no longer be edited");
    }

    List<SlideEdit> requested = command.slides();
    List<InstagramPost.Slide> stored = post.slides();

    // Validate the whole requested deck before any render or model call is spent. A 1-slide
    // request with a single-post template is a single post; anything else follows the carousel
    // rules — and an AI deck follows neither, it has its own bounds.
    boolean ai = post.designMode() == DesignMode.AI;
    if (ai) {
      refuseUnsupportedAiEdit(post, command);
    }
    List<String> violations = ai ? aiValidationViolations(command, post)
        : validationViolations(command);
    if (!violations.isEmpty()) {
      throw new IllegalArgumentException(String.join("; ", violations));
    }
    Set<Integer> seenSourceIndexes = new HashSet<>();
    for (SlideEdit edit : requested) {
      if (edit.sourceIndex() != null
          && (edit.sourceIndex() < 0 || edit.sourceIndex() >= stored.size())) {
        throw new IllegalArgumentException(
            "sourceIndex " + edit.sourceIndex() + " is out of range for a post with "
                + stored.size() + " slides");
      }
      // A stored slide can be the origin of at most one requested slide — otherwise one copy
      // would be kept (reusing the source's imageKey) while the other re-renders and marks that
      // same imageKey as superseded, deleting an object the kept copy still points at.
      if (edit.sourceIndex() != null && !seenSourceIndexes.add(edit.sourceIndex())) {
        throw new IllegalArgumentException(
            "sourceIndex " + edit.sourceIndex() + " is used by more than one requested slide");
      }
    }

    boolean paletteChanged = !post.palette().equals(command.palette());
    int oldTotal = stored.size();
    int newTotal = requested.size();
    // Over renders AND photos: the two share one generation counter, so a re-render can never
    // collide with a photo key an already-issued presigned URL points at, or vice versa.
    List<String> currentKeys = new ArrayList<>();
    for (InstagramPost.Slide slide : stored) {
      currentKeys.add(slide.imageKey());
      if (slide.photoKey() != null) {
        currentKeys.add(slide.photoKey());
      }
    }
    int generation = InstagramImageKeys.nextGeneration(currentKeys);
    String avatarUrl = bot.avatarUrl().orElse(null);

    List<InstagramPost.Slide> next = new ArrayList<>();
    List<String> supersededKeys = new ArrayList<>();
    for (int i = 0; i < newTotal; i++) {
      SlideEdit edit = requested.get(i);
      InstagramPost.Slide source =
          edit.sourceIndex() == null ? null : stored.get(edit.sourceIndex());
      if (ai) {
        // Defense in depth: refuseUnsupportedAiEdit already rejected a null sourceIndex, and it
        // did so before anything was spent. Reaching here would mean spending calls on the
        // slides before this one and then failing, so it must stay impossible.
        if (source == null) {
          throw new IllegalArgumentException(ADD_SLIDE_UNSUPPORTED);
        }
        // Only the words and the design brief matter. An AI poster carries no page number, so a
        // reorder changes nothing about the image — and the palette and template can't have
        // moved, both were refused above.
        String instruction = editInstructionFor(source.fields(), edit.fields());
        if (instruction == null) {
          // The maps differ in a way that names no visible change (an optional field that went
          // from blank to absent, or back). Keep the image — there is nothing to ask the model
          // for — but store the fields the owner sent.
          next.add(source.fields().equals(edit.fields()) ? source
              : new InstagramPost.Slide(edit.templateKey(), edit.fields(), source.imageKey(),
                  source.customImage()));
          continue;
        }
        // TODO: pre-existing, cost-only orphan family — if a LATER slide's EDIT call throws,
        // this loop aborts and post.replaceSlides/posts.save never run, so an earlier slide's
        // fresh upload in this same request is never referenced by the saved post and never
        // reaches supersededKeys either; the object is orphaned in storage rather than deleted.
        List<String> exactText = InstagramSlideRenderSupport.exactTextOf(edit.fields());
        GeneratedImage image = images.generate(new ImageRequest(
            Kind.EDIT, exactText, null, instruction,
            List.of(), List.of(currentImageOf(source))));
        // Proofread-and-repair before storing — same pass every AI generation gets.
        image = textRepair.withVerifiedText(image, exactText);
        byte[] edited = PostImageNormalizer.toPostJpeg(image.bytes());
        StoredObject editedObject = storage.upload(new StoredObjectRequest(
            edited, "image/jpeg",
            InstagramImageKeys.slideKeySuffix(botId, postId, i + 1, generation)));
        next.add(new InstagramPost.Slide(
            edit.templateKey(), edit.fields(), editedObject.key(), false));
        supersededKeys.add(source.imageKey());
        continue;
      }
      boolean contentChanged = source == null || paletteChanged
          || !source.templateKey().equals(edit.templateKey())
          || !source.fields().equals(edit.fields());
      boolean numberMoved =
          InstagramSlideRenderSupport.declaresPageNumber(edit.templateKey()) && source != null
              && (edit.sourceIndex() + 1 != i + 1 || oldTotal != newTotal);
      if (!contentChanged && !numberMoved) {
        next.add(source);
        continue;
      }
      // The slide's source photo rides along unchanged — a re-render redraws the artboard around
      // the same picture, it does not invent a new one. It is dropped only when the edit moved
      // this slide onto a template with no photo slot, and then its object is superseded: nothing
      // points at it any more.
      String photoKey = source != null && source.photoKey() != null
          && InstagramTemplates.isPhotoTemplate(edit.templateKey())
          ? source.photoKey() : null;
      String photoDataUrl = photoKey == null ? null : InstagramSlideRenderSupport.dataUrl(
          InstagramSlideRenderSupport.mimeForKey(photoKey), storage.get(photoKey));
      RenderRequest.PageNumber page =
          InstagramSlideRenderSupport.declaresPageNumber(edit.templateKey())
              ? new RenderRequest.PageNumber(i + 1, newTotal) : null;
      // Resolved inside the render branch, not hoisted: it throws when the brand palette is
      // asked for on a bot with no colours configured, and an edit that renders nothing (a
      // caption-only save) must not start failing on a bot whose colours went missing.
      byte[] jpeg = renderer.renderJpeg(new RenderRequest(
          edit.templateKey(), command.palette(), edit.fields(), avatarUrl,
          InstagramSlideRenderSupport.brandColorsFor(command.palette(), bot), page, photoDataUrl));
      StoredObject storedObject = storage.upload(new StoredObjectRequest(
          jpeg, "image/jpeg",
          InstagramImageKeys.slideKeySuffix(botId, postId, i + 1, generation)));
      next.add(new InstagramPost.Slide(
          edit.templateKey(), edit.fields(), storedObject.key(), false, photoKey));
      if (source != null) {
        supersededKeys.add(source.imageKey());
        if (source.photoKey() != null && !source.photoKey().equals(photoKey)) {
          supersededKeys.add(source.photoKey());
        }
      }
    }
    // Keys of stored slides no entry pointed at (deleted slides) — their photo as well as their
    // render, or a dropped illustrated slide would leave its picture behind forever.
    Set<Integer> referenced = requested.stream()
        .map(SlideEdit::sourceIndex).filter(Objects::nonNull)
        .collect(Collectors.toSet());
    for (int i = 0; i < stored.size(); i++) {
      if (!referenced.contains(i)) {
        supersededKeys.add(stored.get(i).imageKey());
        if (stored.get(i).photoKey() != null) {
          supersededKeys.add(stored.get(i).photoKey());
        }
      }
    }

    post.replaceSlides(command.palette(), next);
    post.replaceCaption(command.caption(), command.hashtags());
    InstagramPost saved = posts.save(post);
    // Defense in depth: never delete a key the saved deck still references, no matter how it got
    // into supersededKeys — the duplicate-sourceIndex guard above should already make this
    // impossible, but a saved key must outrank any bookkeeping mistake.
    Set<String> retainedKeys = new HashSet<>();
    for (InstagramPost.Slide slide : saved.slides()) {
      retainedKeys.add(slide.imageKey());
      if (slide.photoKey() != null) {
        retainedKeys.add(slide.photoKey());
      }
    }
    // Best-effort, and only after the new state is durable — an already-issued presigned URL must
    // never start resolving to bytes nobody approved, and it can't until these deletes run anyway.
    for (String key : supersededKeys) {
      if (!retainedKeys.contains(key)) {
        storage.delete(key);
      }
    }
    return saved;
  }

  /** The three edits the AI branch cannot express as an in-place image edit. Each is refused
   *  here — before validation, before the loop, before anything is spent — rather than being
   *  quietly reinterpreted as something else. */
  private static void refuseUnsupportedAiEdit(InstagramPost post, Command command) {
    for (SlideEdit edit : command.slides()) {
      // An AI slide is a poster the model composed, not copy in one of our artboards: there is
      // no artboard to move it onto, and nothing to redraw it with if there were.
      if (!InstagramTemplates.AI_DESIGN.key().equals(edit.templateKey())) {
        throw new IllegalArgumentException("an AI post's slides cannot change template");
      }
      if (edit.sourceIndex() == null) {
        throw new IllegalArgumentException(ADD_SLIDE_UNSUPPORTED);
      }
    }
    // The palette never reached the image model as a constraint it could re-apply afterwards —
    // it steered the composition once, at generation. Recolouring a finished poster in place is
    // not an edit, it is a new design.
    if (!post.palette().equals(command.palette())) {
      throw new IllegalArgumentException("regenerate the design to change the palette");
    }
  }

  /** An AI deck's bounds: the {@code ai-design} field limits on every slide, the caption and
   *  hashtag ceilings, and a slide-count range of 2..{@link CreativeBriefValidator#MAX_SLIDES}
   *  for a deck the owner asked to be a carousel, or exactly 1..1 for a single AI-designed post —
   *  a single must not be edited into a carousel-sized deck any more than a fresh generation may
   *  be. */
  private static List<String> aiValidationViolations(Command command, InstagramPost post) {
    return CreativeBriefValidator.aiViolations(
        new CarouselBrief(command.palette(),
            command.slides().stream()
                .map(s -> new CarouselBrief.SlideCopy(s.templateKey(), s.fields())).toList(),
            command.caption(), command.hashtags()),
        post.carouselRequested() ? CreativeBriefValidator.MIN_EDIT_SLIDES : 1,
        post.carouselRequested() ? CreativeBriefValidator.MAX_SLIDES : 1);
  }

  /** The in-place edit instruction for one slide: one sentence per field that actually moved,
   *  and nothing about the fields that did not — an EDIT call that re-states unchanged copy
   *  invites the model to redraw it, which is exactly the drift this path exists to avoid. The
   *  copy is quoted as EXACTLY so the model transcribes it rather than paraphrasing.
   *
   *  @return null when nothing visible changed, meaning no call is warranted. */
  private static String editInstructionFor(
      Map<String, String> current, Map<String, String> updated) {
    List<String> parts = new ArrayList<>();
    addTextChange(parts, "headline text", current.get("headline"), updated.get("headline"));
    addTextChange(parts, "supporting text", current.get("body"), updated.get("body"));
    addTextChange(parts, "price text", current.get("price"), updated.get("price"));
    String brief = normalized(updated.get("design_brief"));
    // Policy: a cleared design_brief is dropped from the instruction — it is direction, not
    // drawn text, so there is nothing on the poster to remove and no direction to restyle
    // towards. Only a new brief is worth a call.
    if (!brief.equals(normalized(current.get("design_brief"))) && !brief.isEmpty()) {
      parts.add("restyle the design: " + brief);
    }
    if (parts.isEmpty()) {
      return null;
    }
    return String.join("; ", parts) + "; keep everything else identical";
  }

  /** Compares on the normalized value — a field that went from blank to absent (or gained a
   *  trailing space) is not a change worth a model call — but quotes {@code updated} verbatim,
   *  so the string the instruction demands EXACTLY is character-for-character the one {@link
   *  InstagramSlideRenderSupport#exactTextOf} declares and the one the slide stores. */
  private static void addTextChange(
      List<String> parts, String label, String current, String updated) {
    if (normalized(updated).equals(normalized(current))) {
      return;
    }
    parts.add(normalized(updated).isEmpty()
        ? "remove the " + label
        : "change the " + label + " to EXACTLY \"" + updated + "\"");
  }

  private static String normalized(String value) {
    return value == null || value.isBlank() ? "" : value.trim();
  }

  /** The slide's own current image, fetched back out of the store as the edit's reference. Every
   *  AI slide image is stored as the JPEG {@link PostImageNormalizer} produced (an owner retouch
   *  included), so the type is fixed rather than sniffed. */
  private InputImage currentImageOf(InstagramPost.Slide slide) {
    return new InputImage(storage.get(slide.imageKey()), "image/jpeg");
  }

  private static List<String> validationViolations(Command command) {
    List<SlideEdit> slides = command.slides();
    if (slides == null || slides.isEmpty()) {
      return List.of("a post needs at least one slide");
    }
    boolean carousel = slides.size() > 1
        || InstagramTemplates.isCarouselTemplate(slides.get(0).templateKey());
    if (carousel) {
      // enforceSlotPositions=false: cover-first and CTA-last are the generation contract, not
      // editing rules — an owner dragging any slide anywhere in the deck is allowed to.
      return CreativeBriefValidator.carouselViolations(
          new CarouselBrief(command.palette(),
              slides.stream().map(s -> new CarouselBrief.SlideCopy(s.templateKey(), s.fields()))
                  .toList(),
              command.caption(), command.hashtags()),
          CreativeBriefValidator.MIN_EDIT_SLIDES, false);
    }
    return CreativeBriefValidator.violations(new CreativeBrief(
        slides.get(0).templateKey(), command.palette(), slides.get(0).fields(),
        command.caption(), command.hashtags()));
  }
}
