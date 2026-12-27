package com.expressai.application.service.support;

import com.expressai.application.port.in.UpdateBotSettingsUseCase.Command;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.valuetype.BusinessProfile;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Flat, allowlisted values only. Keep the patch sparse through approval. */
public record ManagerSettings(Map<String, String> values, List<Map<String, String>> changes) {
  private static final List<String> FIELDS = List.of("name", "language", "timezone", "website",
      "description", "street", "city", "postalCode", "phone", "instagram", "mapsUrl");

  private static Map<String, String> parse(Object input) {
    if (!(input instanceof Map<?, ?> raw) || raw.isEmpty()) {
      throw new IllegalArgumentException("Supply a nonempty values object.");
    }
    Map<String, String> values = new LinkedHashMap<>();
    for (var entry : raw.entrySet()) {
      String key = String.valueOf(entry.getKey());
      if (!FIELDS.contains(key)) {
        throw new IllegalArgumentException("Change " + key + " in the dashboard only.");
      }
      if (!(entry.getValue() instanceof String value) || value.indexOf('\0') >= 0) {
        throw new IllegalArgumentException("Supply a text value for " + key + ".");
      }
      values.put(key, value);
    }
    return values;
  }

  public static ManagerSettings propose(Bot bot, Object input, Instant now) {
    Map<String, String> requested = parse(input);
    Bot copy = bot.previewCopy();
    Map<String, String> values = new LinkedHashMap<>();
    var changes = new ArrayList<Map<String, String>>();
    for (String field : FIELDS) {
      if (!requested.containsKey(field)) continue;
      String value = requested.get(field);
      try {
        switch (field) {
          case "name" -> copy.rename(value, now);
          case "language" -> copy.setLanguage(value, now);
          case "timezone" -> copy.setTimezone(value, now);
          default -> copy.setBusinessProfile(merge(copy.businessProfile(), Map.of(field, value)), now);
        }
      } catch (IllegalArgumentException invalid) {
        throw new IllegalArgumentException("Invalid " + field + ". Check the value and try again.");
      }
      String before = read(bot, field);
      String after = read(copy, field);
      if (!before.equals(after)) {
        values.put(field, after);
        changes.add(Map.of("field", field, "before", before, "after", after));
      }
    }
    if (changes.isEmpty()) throw new IllegalArgumentException("Choose a setting that changes.");
    return new ManagerSettings(Map.copyOf(values), List.copyOf(changes));
  }

  /** The approved values, valid only while every field still has the value the owner was shown. */
  public static Command command(Bot bot, Map<String, Object> payload) {
    var values = parse(payload.get("values"));
    var shown = new LinkedHashMap<String, String>();
    if (payload.get("changes") instanceof List<?> changes) {
      for (Object item : changes) {
        if (item instanceof Map<?, ?> change) {
          shown.put(String.valueOf(change.get("field")), String.valueOf(change.get("before")));
        }
      }
    }
    if (!shown.keySet().equals(values.keySet())) {
      throw new IllegalArgumentException("The proposal does not match what was shown.");
    }
    Command command = new Command(bot.ownerId(), bot.id()).expectedValues(shown);
    if (values.containsKey("name")) command.name(values.remove("name"));
    if (values.containsKey("language")) command.language(values.remove("language"));
    if (values.containsKey("timezone")) command.timezone(values.remove("timezone"));
    return command.profileChanges(values);
  }

  /** Absent keeps the current value; blank clears it. */
  public static BusinessProfile merge(BusinessProfile p, Map<String, String> values) {
    return new BusinessProfile(pick(values, "website", p.website()),
        pick(values, "description", p.description()), pick(values, "street", p.street()),
        pick(values, "city", p.city()), pick(values, "postalCode", p.postalCode()),
        pick(values, "phone", p.phone()), pick(values, "instagram", p.instagram()),
        pick(values, "mapsUrl", p.mapsUrl()));
  }

  private static String pick(Map<String, String> values, String field, String current) {
    String value = values.get(field);
    if (value == null) return current;
    return value.isBlank() ? null : value;
  }

  /** The current value, or "" when unset. */
  public static String read(Bot bot, String field) {
    BusinessProfile p = bot.businessProfile();
    String value = switch (field) {
      case "name" -> bot.name();
      case "language" -> bot.language();
      case "timezone" -> bot.timezone();
      case "website" -> p.website();
      case "description" -> p.description();
      case "street" -> p.street();
      case "city" -> p.city();
      case "postalCode" -> p.postalCode();
      case "phone" -> p.phone();
      case "instagram" -> p.instagram();
      case "mapsUrl" -> p.mapsUrl();
      default -> throw new IllegalArgumentException("Unknown field");
    };
    return value == null ? "" : value;
  }
}
