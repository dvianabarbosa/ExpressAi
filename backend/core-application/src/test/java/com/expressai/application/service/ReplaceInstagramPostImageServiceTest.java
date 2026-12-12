package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.ReplaceInstagramPostImageUseCase.Command;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.InstagramPostRepository;
import com.expressai.application.port.out.ObjectStorageGateway;
import com.expressai.application.port.out.ObjectStorageGateway.StoredObject;
import com.expressai.application.port.out.ObjectStorageGateway.StoredObjectRequest;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.InstagramPost;
import com.expressai.domain.enums.DesignMode;
import com.expressai.domain.exception.BotOwnershipException;
import com.expressai.domain.exception.CapabilityNotProvisionedException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.InstagramPostId;
import com.expressai.domain.id.UserId;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Instant;
import javax.imageio.ImageIO;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

class ReplaceInstagramPostImageServiceTest {

  private static final Instant NOW = Instant.parse("2026-08-25T09:00:00Z");
  private static final BotId BOT_ID = BotId.of("b_1");
  private static final UserId OWNER = UserId.of("u_1");
  private static final InstagramPostId POST_ID = InstagramPostId.of("p_1");

  /** See {@code EditInstagramPostServiceTest#STORED_KEY}: the row carries the adapter's
   *  configured prefix, and the next-key computation must not feed it back as a suffix. */
  private static final String KEY_1 = "dailymenu/instagram-lab/b_1/p_1-s1-1.jpg";
  private static final String KEY_2 = "dailymenu/instagram-lab/b_1/p_1-s2-1.jpg";
  private static final String KEY_3 = "dailymenu/instagram-lab/b_1/p_1-s3-1.jpg";

  private BotRepository bots;
  private InstagramPostRepository posts;
  private ObjectStorageGateway storage;
  private ReplaceInstagramPostImageService service;
  private InstagramPost post;

  @BeforeEach
  void setUp() {
    bots = mock(BotRepository.class);
    posts = mock(InstagramPostRepository.class);
    storage = mock(ObjectStorageGateway.class);
    post = existingPost();
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(validBot()));
    when(posts.findById(POST_ID)).thenReturn(Optional.of(post));
    when(posts.save(any())).thenAnswer(i -> i.getArgument(0));
    when(storage.upload(any())).thenReturn(
        new StoredObject("dailymenu/instagram-lab/b_1/p_1-2.jpg", "https://bucket/p_1-2.jpg"));
    service = new ReplaceInstagramPostImageService(bots, posts, storage);
  }

  private Bot validBot() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Casa Ejemplo", "sharp, fast, pro", NOW);
    bot.setCapabilities(List.of(Bot.CAPABILITY_INSTAGRAM_LAB), NOW);
    return bot;
  }

  /** Three slides so the per-slide targeting tests have untargeted neighbors to prove untouched. */
  private InstagramPost existingPost() {
    return InstagramPost.draft(POST_ID, BOT_ID, "signal-green",
        List.of(
            new InstagramPost.Slide("offer-card", Map.of("headline", "Uno"), KEY_1, false),
            new InstagramPost.Slide("offer-card", Map.of("headline", "Dos"), KEY_2, false),
            new InstagramPost.Slide("offer-card", Map.of("headline", "Tres"), KEY_3, false)),
        "Hoy toca postre.", List.of("#benicassim"), null, NOW);
  }

  /** A real JPEG at the artboard's exact size, generated in-memory. */
  private static byte[] jpegBytes() {
    return jpegOf(1080, 1350);
  }

  private static byte[] jpegOf(int width, int height) {
    try {
      BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
      ByteArrayOutputStream out = new ByteArrayOutputStream();
      ImageIO.write(image, "jpg", out);
      return out.toByteArray();
    } catch (IOException ex) {
      throw new UncheckedIOException(ex);
    }
  }

  @Test
  void a_jpeg_upload_replaces_the_image_under_a_new_key_and_marks_it_custom() {
    InstagramPost result = service.replace(new Command(OWNER, BOT_ID, POST_ID, 0, jpegBytes()));

    ArgumentCaptor<StoredObjectRequest> stored = ArgumentCaptor.forClass(StoredObjectRequest.class);
    verify(storage).upload(stored.capture());
    assertThat(stored.getValue().keySuffix()).isEqualTo("instagram-lab/b_1/p_1-s1-2.jpg");
    assertThat(stored.getValue().contentType()).isEqualTo("image/jpeg");
    assertThat(stored.getValue().bytes()).isEqualTo(jpegBytes());
    assertThat(result.slides().get(0).imageKey()).isEqualTo("dailymenu/instagram-lab/b_1/p_1-2.jpg");
    assertThat(result.slides().get(0).customImage()).isTrue();
  }

  @Test
  void the_old_key_is_deleted_only_after_the_new_state_is_saved() {
    service.replace(new Command(OWNER, BOT_ID, POST_ID, 0, jpegBytes()));

    InOrder order = inOrder(posts, storage);
    order.verify(posts).save(any());
    order.verify(storage).delete(KEY_1);
  }

  @Test
  void bytes_without_the_jpeg_signature_are_rejected_before_any_upload() {
    byte[] png = new byte[] {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};

    assertThatThrownBy(() -> service.replace(new Command(OWNER, BOT_ID, POST_ID, 0, png)))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("JPEG");
    verify(storage, never()).upload(any());
    verify(posts, never()).save(any());
  }

  @Test
  void a_payload_over_the_size_cap_is_rejected_before_any_upload() {
    byte[] oversized = new byte[8 * 1024 * 1024 + 1];
    byte[] magic = jpegBytes();
    System.arraycopy(magic, 0, oversized, 0, magic.length);

    assertThatThrownBy(() -> service.replace(new Command(OWNER, BOT_ID, POST_ID, 0, oversized)))
        .isInstanceOf(IllegalArgumentException.class);
    verify(storage, never()).upload(any());
  }

  @Test
  void an_image_that_is_not_the_artboard_size_is_rejected_before_any_upload() {
    byte[] squarish = jpegOf(1080, 1080);

    assertThatThrownBy(() -> service.replace(new Command(OWNER, BOT_ID, POST_ID, 0, squarish)))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("1080")
        .hasMessageContaining("1350");
    verify(storage, never()).upload(any());
  }

  @Test
  void jpeg_magic_bytes_without_a_decodable_image_behind_them_are_rejected() {
    byte[] truncated = new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 1, 2, 3};

    assertThatThrownBy(() -> service.replace(new Command(OWNER, BOT_ID, POST_ID, 0, truncated)))
        .isInstanceOf(IllegalArgumentException.class);
    verify(storage, never()).upload(any());
  }

  @Test
  void an_exif_orientation_that_would_rotate_the_image_is_rejected() {
    byte[] rotated = withExifOrientation(jpegBytes(), 6);

    assertThatThrownBy(() -> service.replace(new Command(OWNER, BOT_ID, POST_ID, 0, rotated)))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("rotat");
    verify(storage, never()).upload(any());
  }

  @Test
  void the_upright_exif_orientation_is_accepted() {
    byte[] upright = withExifOrientation(jpegBytes(), 1);

    service.replace(new Command(OWNER, BOT_ID, POST_ID, 0, upright));

    verify(storage).upload(any());
  }

  /** Splices a minimal EXIF APP1 segment (little-endian TIFF, one IFD0 entry: tag 0x0112 =
   *  {@code orientation}) right after the JPEG SOI marker, the way a camera or export tool
   *  writes it. */
  private static byte[] withExifOrientation(byte[] jpeg, int orientation) {
    byte[] tiff = {
      'I', 'I', 42, 0,          // little-endian TIFF header
      8, 0, 0, 0,               // offset of IFD0
      1, 0,                     // one IFD entry
      0x12, 0x01,               // tag 0x0112 Orientation
      3, 0,                     // type SHORT
      1, 0, 0, 0,               // one value
      (byte) orientation, 0, 0, 0, // the value, padded
      0, 0, 0, 0,               // no next IFD
    };
    byte[] header = {'E', 'x', 'i', 'f', 0, 0};
    int payload = header.length + tiff.length;
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    out.write(0xFF); out.write(0xD8);                       // SOI
    out.write(0xFF); out.write(0xE1);                       // APP1
    out.write((payload + 2) >> 8); out.write((payload + 2) & 0xFF);
    out.write(header, 0, header.length);
    out.write(tiff, 0, tiff.length);
    out.write(jpeg, 2, jpeg.length - 2);                    // the rest after the original SOI
    return out.toByteArray();
  }

  @Test
  void a_post_no_longer_editable_is_refused_before_any_upload() {
    post.markPublishing();

    assertThatThrownBy(() -> service.replace(new Command(OWNER, BOT_ID, POST_ID, 0, jpegBytes())))
        .isInstanceOf(IllegalStateException.class);
    verify(storage, never()).upload(any());
  }

  @Test
  void a_post_belonging_to_another_bot_is_rejected() {
    Bot otherBot = Bot.create(BotId.of("b_2"), OWNER, "Other", "sharp", NOW);
    otherBot.setCapabilities(List.of(Bot.CAPABILITY_INSTAGRAM_LAB), NOW);
    when(bots.findById(BotId.of("b_2"))).thenReturn(Optional.of(otherBot));

    assertThatThrownBy(
            () -> service.replace(new Command(OWNER, BotId.of("b_2"), POST_ID, 0, jpegBytes())))
        .isInstanceOf(IllegalArgumentException.class);
    verify(storage, never()).upload(any());
  }

  @Test
  void a_requester_who_does_not_own_the_bot_is_refused() {
    assertThatThrownBy(() ->
            service.replace(new Command(UserId.of("u_intruder"), BOT_ID, POST_ID, 0, jpegBytes())))
        .isInstanceOf(BotOwnershipException.class);
    verify(storage, never()).upload(any());
  }

  @Test
  void a_bot_without_the_lab_capability_is_refused() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Casa Ejemplo", "sharp, fast, pro", NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));

    assertThatThrownBy(() -> service.replace(new Command(OWNER, BOT_ID, POST_ID, 0, jpegBytes())))
        .isInstanceOf(CapabilityNotProvisionedException.class);
    verify(storage, never()).upload(any());
  }

  @Test
  void replace_targets_the_named_slide_only() {
    InstagramPost result = service.replace(new Command(OWNER, BOT_ID, POST_ID, 1, jpegBytes()));

    assertThat(result.slides().get(0).imageKey()).isEqualTo(KEY_1);
    assertThat(result.slides().get(1).customImage()).isTrue();
    assertThat(result.slides().get(1).imageKey()).isNotEqualTo(KEY_2);
    assertThat(result.slides().get(2).imageKey()).isEqualTo(KEY_3);

    ArgumentCaptor<StoredObjectRequest> stored = ArgumentCaptor.forClass(StoredObjectRequest.class);
    verify(storage).upload(stored.capture());
    assertThat(stored.getValue().keySuffix()).isEqualTo("instagram-lab/b_1/p_1-s2-2.jpg");
    verify(storage).delete(KEY_2);
  }

  @Test
  void an_out_of_range_slide_index_is_refused_before_uploading() {
    assertThatThrownBy(
            () -> service.replace(new Command(OWNER, BOT_ID, POST_ID, 3, jpegBytes())))
        .isInstanceOf(IllegalArgumentException.class);
    verify(storage, never()).upload(any());
    verify(posts, never()).save(any());
  }


  @Test
  void aPostThatNeverFinishedGeneratingCannotBeRetouched() {
    InstagramPost failed =
        InstagramPost.generating(POST_ID, BOT_ID, "nota", false, DesignMode.TEMPLATE, NOW);
    failed.markGenerationFailed("gemini died");
    when(posts.findById(POST_ID)).thenReturn(Optional.of(failed));

    assertThatThrownBy(() ->
            service.replace(new Command(OWNER, BOT_ID, POST_ID, 0, jpegBytes())))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("can no longer be edited");

    verify(storage, never()).upload(any());
    verify(posts, never()).save(any());
  }

  @Test
  void aStillGeneratingPostCannotBeRetouched() {
    when(posts.findById(POST_ID)).thenReturn(
        Optional.of(InstagramPost.generating(
            POST_ID, BOT_ID, "nota", false, DesignMode.TEMPLATE, NOW)));

    assertThatThrownBy(() ->
            service.replace(new Command(OWNER, BOT_ID, POST_ID, 0, jpegBytes())))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("can no longer be edited");

    verify(storage, never()).upload(any());
  }
}
