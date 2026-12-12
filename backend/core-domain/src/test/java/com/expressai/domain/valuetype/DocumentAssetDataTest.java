package com.expressai.domain.valuetype;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class DocumentAssetDataTest {

  private DocumentAssetData newDoc() {
    return new DocumentAssetData(
        "bots/u_1/menu.pdf",
        "https://bucket.s3.eu-west-1.amazonaws.com/bots/u_1/menu.pdf",
        "application/pdf",
        2048L,
        "menu.pdf",
        "Menu text");
  }

  @Test
  void exposesAllFields() {
    DocumentAssetData doc = newDoc();

    assertThat(doc.storageKey()).isEqualTo("bots/u_1/menu.pdf");
    assertThat(doc.publicUrl())
        .isEqualTo("https://bucket.s3.eu-west-1.amazonaws.com/bots/u_1/menu.pdf");
    assertThat(doc.contentType()).isEqualTo("application/pdf");
    assertThat(doc.sizeBytes()).isEqualTo(2048L);
    assertThat(doc.originalFilename()).isEqualTo("menu.pdf");
    assertThat(doc.extractedText()).isEqualTo("Menu text");
  }

  @Test
  void nullExtractedTextBecomesEmptyString() {
    DocumentAssetData doc =
        new DocumentAssetData("k", "https://u", "application/pdf", 1L, "n.pdf", null);

    assertThat(doc.extractedText()).isEqualTo("");
  }

  @Test
  void rejectsBlankStorageKey() {
    assertThatThrownBy(
            () -> new DocumentAssetData(" ", "https://u", "application/pdf", 1L, "n.pdf", "t"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("storageKey");
  }

  @Test
  void rejectsBlankPublicUrl() {
    assertThatThrownBy(
            () -> new DocumentAssetData("k", " ", "application/pdf", 1L, "n.pdf", "t"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("publicUrl");
  }

  @Test
  void rejectsBlankContentType() {
    assertThatThrownBy(() -> new DocumentAssetData("k", "https://u", " ", 1L, "n.pdf", "t"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("contentType");
  }

  @Test
  void rejectsBlankFilename() {
    assertThatThrownBy(
            () -> new DocumentAssetData("k", "https://u", "application/pdf", 1L, " ", "t"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("originalFilename");
  }

  @Test
  void rejectsNegativeSize() {
    assertThatThrownBy(
            () -> new DocumentAssetData("k", "https://u", "application/pdf", -1L, "n.pdf", "t"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("sizeBytes");
  }

  @Test
  void implementsBotAssetData() {
    BotAssetData data = newDoc();
    assertThat(data).isInstanceOf(DocumentAssetData.class);
  }
}
