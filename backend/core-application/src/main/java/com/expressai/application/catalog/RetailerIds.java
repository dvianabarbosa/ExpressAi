package com.expressai.application.catalog;

import java.text.Normalizer;
import java.util.Locale;

/** Retailer ids are the stable key WhatsApp orders carry back ({@code product_retailer_id}), so
 *  they are generated once from the product name and never change on edit. */
public final class RetailerIds {
  private RetailerIds() {}

  public static String slug(String name) {
    String folded = Normalizer.normalize(name == null ? "" : name, Normalizer.Form.NFD)
        .replaceAll("\\p{M}", "")
        .toLowerCase(Locale.ROOT)
        .replaceAll("[^a-z0-9]+", "-")
        .replaceAll("^-+|-+$", "");
    if (folded.isEmpty()) folded = "item";
    if (folded.length() > 40) folded = folded.substring(0, 40).replaceAll("-+$", "");
    return folded;
  }

  public static String generate(String name, String suffix4) {
    return slug(name) + "-" + suffix4;
  }
}
