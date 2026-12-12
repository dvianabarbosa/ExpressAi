package com.expressai.domain.automation;

import com.expressai.domain.enums.BotCategory;
import com.expressai.domain.enums.ConversationChannel;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/** Platform-authored blueprint for one kind of automation. Definitions are code, not data: the
 *  configuration knobs and lifecycle are generic, but the behaviour they describe is implemented by
 *  a paired handler (Phase 2+).
 *
 *  <p>Two taxonomies. {@link #category()} is the <em>functional</em> category (engagement, marketing,
 *  …) — it groups the catalog and applies across all bots. {@link #botCategory()} is the <em>bot
 *  type / subcategory</em>: the vertical this automation is built for, so it's only offered to bots
 *  of that type (e.g. an order-cutoff notice targets {@link BotCategory#FOOD}, not an HR bot). A
 *  {@link BotCategory#GENERAL} automation is generalist and offered to every bot (e.g. operating
 *  hours). {@link #requiredCapability()} is a separate provisioning gate for sensitive features.
 *
 *  <p>{@link #configSchema()} declares the automation's editable fields so the dashboard renders a
 *  generic form rather than bespoke UI. An empty schema means the automation has no generic editor
 *  yet (its config is still edited through its legacy panel).
 *
 *  <p>{@link #channels()} names the messaging channels the automation actually operates on, so the
 *  catalog can badge each card (an owner must see that scheduled announcements never reach
 *  Instagram). Defaults to WhatsApp-only — the historical baseline — so an automation must opt in
 *  to claiming Instagram support.
 *
 *  <p>{@link #advertisedWhenIneligible()} is a deliberate escape hatch from the eligibility rule:
 *  normally an automation the bot has no capability for is simply absent from the catalog, which is
 *  right for bespoke, single-bot work nobody else should know about. An automation we want to
 *  *market* needs the opposite — to appear, locked, for owners who cannot yet use it, so they can
 *  ask for it. It defaults to false, so every existing automation keeps behaving exactly as before;
 *  revealing one is an explicit, per-automation decision. */
public record AutomationDefinition(
    String key,
    String displayName,
    String description,
    AutomationCategory category,
    BotCategory botCategory,
    Optional<String> requiredCapability,
    AutomationAvailability availability,
    AutomationTrigger trigger,
    List<ConfigField> configSchema,
    Set<ConversationChannel> channels,
    boolean advertisedWhenIneligible) {

  /** The historical baseline: automations run on WhatsApp unless they opt in to more. */
  public static final Set<ConversationChannel> WHATSAPP_ONLY =
      Set.of(ConversationChannel.WHATSAPP);

  public static final Set<ConversationChannel> ALL_CHANNELS =
      Set.of(ConversationChannel.WHATSAPP, ConversationChannel.INSTAGRAM);

  public AutomationDefinition {
    key = requireNonBlank(key, "key");
    displayName = requireNonBlank(displayName, "displayName");
    description = Objects.requireNonNull(description, "description");
    Objects.requireNonNull(category, "category");
    Objects.requireNonNull(botCategory, "botCategory");
    Objects.requireNonNull(requiredCapability, "requiredCapability");
    Objects.requireNonNull(availability, "availability");
    Objects.requireNonNull(trigger, "trigger");
    configSchema = List.copyOf(Objects.requireNonNull(configSchema, "configSchema"));
    channels = Set.copyOf(Objects.requireNonNull(channels, "channels"));
    if (channels.isEmpty()) {
      throw new IllegalArgumentException("channels must not be empty");
    }
  }

  /** Full constructor for definitions that do not advertise themselves — the overwhelming
   *  majority. Keeps the pre-flag arity working unchanged. */
  public AutomationDefinition(
      String key,
      String displayName,
      String description,
      AutomationCategory category,
      BotCategory botCategory,
      Optional<String> requiredCapability,
      AutomationAvailability availability,
      AutomationTrigger trigger,
      List<ConfigField> configSchema,
      Set<ConversationChannel> channels) {
    this(key, displayName, description, category, botCategory, requiredCapability, availability,
        trigger, configSchema, channels, false);
  }

  /** Convenience for WhatsApp-only definitions with a generic config schema. */
  public AutomationDefinition(
      String key,
      String displayName,
      String description,
      AutomationCategory category,
      BotCategory botCategory,
      Optional<String> requiredCapability,
      AutomationAvailability availability,
      AutomationTrigger trigger,
      List<ConfigField> configSchema) {
    this(key, displayName, description, category, botCategory, requiredCapability, availability,
        trigger, configSchema, WHATSAPP_ONLY);
  }

  /** Convenience for WhatsApp-only definitions without a generic config schema yet. */
  public AutomationDefinition(
      String key,
      String displayName,
      String description,
      AutomationCategory category,
      BotCategory botCategory,
      Optional<String> requiredCapability,
      AutomationAvailability availability,
      AutomationTrigger trigger) {
    this(key, displayName, description, category, botCategory, requiredCapability, availability,
        trigger, List.of(), WHATSAPP_ONLY);
  }

  /** Convenience for definitions without a generic config schema, naming their channels. */
  public AutomationDefinition(
      String key,
      String displayName,
      String description,
      AutomationCategory category,
      BotCategory botCategory,
      Optional<String> requiredCapability,
      AutomationAvailability availability,
      AutomationTrigger trigger,
      Set<ConversationChannel> channels) {
    this(key, displayName, description, category, botCategory, requiredCapability, availability,
        trigger, List.of(), channels);
  }

  /** True when any bot may install this automation — i.e. it is not gated by a capability. */
  public boolean isUniversal() {
    return requiredCapability.isEmpty();
  }

  /** Whether this automation's bot type matches the given bot category — true for generalist
   *  ({@link BotCategory#GENERAL}) automations and for those built for exactly that type. */
  public boolean appliesTo(BotCategory target) {
    return botCategory == BotCategory.GENERAL || botCategory == target;
  }

  private static String requireNonBlank(String value, String field) {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException(field + " must not be blank");
    }
    return value;
  }
}
