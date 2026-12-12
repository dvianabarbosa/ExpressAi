package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.out.ImageGenerationGateway;
import com.expressai.application.port.out.ImageGenerationGateway.GeneratedImage;
import com.expressai.application.port.out.ImageGenerationGateway.ImageRequest;
import com.expressai.application.port.out.ImageGenerationGateway.Kind;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** The proofread-and-repair pass. Its one hard property: nothing in here ever fails a
 *  generation — every failure path returns an image the caller can store. */
class AiDesignTextRepairServiceTest {

  private static final GeneratedImage ORIGINAL =
      new GeneratedImage(new byte[] {1, 2, 3}, "image/png");
  private static final GeneratedImage REPAIRED =
      new GeneratedImage(new byte[] {4, 5, 6}, "image/png");
  private static final List<String> EXACT =
      List.of("Reserva desde el chat", "sincroniza tu agenda");

  private ImageGenerationGateway images;
  private AiDesignTextRepairService service;

  @BeforeEach
  void setUp() {
    images = mock(ImageGenerationGateway.class);
    service = new AiDesignTextRepairService(images);
  }

  @Test
  void aCleanProofreadReturnsTheOriginalWithoutSpendingARepairCall() {
    when(images.misrenderedText(any(), any())).thenReturn(List.of());

    assertThat(service.withVerifiedText(ORIGINAL, EXACT)).isSameAs(ORIGINAL);
    verify(images, never()).generate(any());
  }

  @Test
  void anImageWithNoTextIsNotEvenProofread() {
    assertThat(service.withVerifiedText(ORIGINAL, List.of())).isSameAs(ORIGINAL);
    verify(images, never()).misrenderedText(any(), any());
  }

  @Test
  void aCorruptedStringTriggersOneTargetedEditNamingIt() {
    when(images.misrenderedText(any(), any()))
        .thenReturn(List.of("sincroniza tu agenda"))
        // The post-repair proofread comes back clean.
        .thenReturn(List.of());
    when(images.generate(any())).thenReturn(REPAIRED);

    GeneratedImage result = service.withVerifiedText(ORIGINAL, EXACT);

    assertThat(result).isSameAs(REPAIRED);
    ArgumentCaptor<ImageRequest> request = ArgumentCaptor.forClass(ImageRequest.class);
    verify(images).generate(request.capture());
    // An in-place EDIT of the corrupted poster, carrying the full exact list plus an
    // instruction naming exactly what to fix.
    assertThat(request.getValue().kind()).isEqualTo(Kind.EDIT);
    assertThat(request.getValue().exactText()).isEqualTo(EXACT);
    assertThat(request.getValue().editInstruction()).contains("sincroniza tu agenda");
    assertThat(request.getValue().referenceImages()).hasSize(1);
    assertThat(request.getValue().referenceImages().get(0).bytes()).isEqualTo(ORIGINAL.bytes());
  }

  @Test
  void aRepairThatStillMissesIsKeptAnyway() {
    // Bounded at one repair: the repaired take was produced from the full exact list against
    // the corrupted original, so it is the better bet of the two — and the owner reviews it.
    when(images.misrenderedText(any(), any()))
        .thenReturn(List.of("sincroniza tu agenda"))
        .thenReturn(List.of("sincroniza tu agenda"));
    when(images.generate(any())).thenReturn(REPAIRED);

    assertThat(service.withVerifiedText(ORIGINAL, EXACT)).isSameAs(REPAIRED);
  }

  @Test
  void aFailedRepairCallFallsBackToTheOriginal() {
    when(images.misrenderedText(any(), any())).thenReturn(List.of("sincroniza tu agenda"));
    when(images.generate(any())).thenThrow(new IllegalStateException("gemini down"));

    assertThat(service.withVerifiedText(ORIGINAL, EXACT)).isSameAs(ORIGINAL);
  }

  @Test
  void aProofreadThatThrowsIsSwallowedAndKeepsThePoster() {
    when(images.misrenderedText(any(), any())).thenThrow(new IllegalStateException("boom"));

    assertThat(service.withVerifiedText(ORIGINAL, EXACT)).isSameAs(ORIGINAL);
    verify(images, never()).generate(any());
  }
}
