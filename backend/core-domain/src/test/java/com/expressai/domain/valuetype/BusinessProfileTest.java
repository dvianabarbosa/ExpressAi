package com.expressai.domain.valuetype;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class BusinessProfileTest {

  @Test
  void blankFieldsNormaliseToNullAndTheEmptyProfileIsEmpty() {
    BusinessProfile p = new BusinessProfile("  ", "", null, " ", "", "", "", "");
    assertThat(p).isEqualTo(BusinessProfile.EMPTY);
    assertThat(p.isEmpty()).isTrue();
    assertThat(p.websiteHost()).isEmpty();
  }

  @Test
  void trimsAndKeepsValues() {
    BusinessProfile p = new BusinessProfile(" https://ana.example ", " Meal prep ", " C/ Major 12 ",
        " Castelló ", " 12001 ", " +34964123456 ", " ana ", " https://maps.app.goo.gl/x ");
    assertThat(p.website()).isEqualTo("https://ana.example");
    assertThat(p.description()).isEqualTo("Meal prep");
    assertThat(p.street()).isEqualTo("C/ Major 12");
    assertThat(p.city()).isEqualTo("Castelló");
    assertThat(p.postalCode()).isEqualTo("12001");
    assertThat(p.phone()).isEqualTo("+34964123456");
    assertThat(p.instagram()).isEqualTo("ana");
    assertThat(p.mapsUrl()).isEqualTo("https://maps.app.goo.gl/x");
    assertThat(p.websiteHost()).contains("ana.example");
    assertThat(p.isEmpty()).isFalse();
  }

  @Test
  void websiteMustBeAnHttpUrlWithAHost() {
    assertThatThrownBy(() -> new BusinessProfile("ftp://x.example", null, null, null, null, null, null, null))
        .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("website");
    assertThatThrownBy(() -> new BusinessProfile("not a url", null, null, null, null, null, null, null))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new BusinessProfile(null, null, null, null, null, null, null, "javascript:alert(1)"))
        .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("mapsUrl");
  }

  @Test
  void instagramHandleDropsTheAtSignAndRejectsJunk() {
    BusinessProfile p = new BusinessProfile(null, null, null, null, null, null, "@Ana.Marmitas_", null);
    assertThat(p.instagram()).isEqualTo("Ana.Marmitas_");
    assertThatThrownBy(() -> new BusinessProfile(null, null, null, null, null, null, "has space", null))
        .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("instagram");
  }

  @Test
  void phoneMustBeE164() {
    assertThatThrownBy(() -> new BusinessProfile(null, null, null, null, null, "964 12 34 56", null, null))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void descriptionIsCappedAt500() {
    String long501 = "x".repeat(501);
    assertThatThrownBy(() -> new BusinessProfile(null, long501, null, null, null, null, null, null))
        .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("description");
  }
}
