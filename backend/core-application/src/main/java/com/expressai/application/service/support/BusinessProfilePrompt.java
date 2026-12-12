package com.expressai.application.service.support;

import com.expressai.domain.entity.Bot;
import com.expressai.domain.valuetype.BusinessProfile;
import java.util.ArrayList;
import java.util.List;

/** Renders the BUSINESS PROFILE block for every customer-facing prompt (WhatsApp, Instagram
 *  DMs, voice) from one place, so the three channels never drift on what the business is. */
public final class BusinessProfilePrompt {

  static final String HEADER =
      "BUSINESS PROFILE (authoritative facts about the business you represent):";
  static final String PHONE_RULE =
      " — give it ONLY if the customer explicitly asks for a number to call. Never offer it"
      + " unprompted; this chat is still the way to reach the business.";
  static final String SPOKEN_PHONE_RULE =
      " — give it ONLY if the caller explicitly asks for another number to call back.";

  private BusinessProfilePrompt() {}

  /** Full block for chat channels, or null when the profile is empty. */
  public static String render(Bot bot) {
    return render(bot, false);
  }

  /** Voice variant: no URLs or handles (useless spoken), or null when the profile is empty. */
  public static String renderSpoken(Bot bot) {
    return render(bot, true);
  }

  private static String render(Bot bot, boolean spoken) {
    BusinessProfile p = bot.businessProfile();
    if (p.isEmpty()) {
      return null;
    }
    List<String> lines = new ArrayList<>();
    lines.add("- name: " + bot.name());
    if (p.description() != null) lines.add("- what we do: " + p.description());
    String address = address(p);
    if (address != null) lines.add("- address: " + address);
    if (!spoken && p.website() != null) lines.add("- website: " + p.website());
    if (!spoken && p.instagram() != null) lines.add("- instagram: @" + p.instagram());
    if (!spoken && p.mapsUrl() != null) lines.add("- directions: " + p.mapsUrl());
    if (p.phone() != null) {
      lines.add("- phone for calls: " + p.phone() + (spoken ? SPOKEN_PHONE_RULE : PHONE_RULE));
    }
    return HEADER + "\n" + String.join("\n", lines);
  }

  /** "street, postal city" with whichever parts exist. */
  public static String address(BusinessProfile p) {
    String locality = p.postalCode() != null && p.city() != null
        ? p.postalCode() + " " + p.city()
        : p.postalCode() != null ? p.postalCode() : p.city();
    if (p.street() != null && locality != null) return p.street() + ", " + locality;
    return p.street() != null ? p.street() : locality;
  }
}
