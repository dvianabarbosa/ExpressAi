package com.expressai.application.port.in;

import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.InstructionVersion.Source;
import com.expressai.domain.enums.BotCategory;
import com.expressai.domain.enums.ReplyMode;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.BrandColors;
import com.expressai.domain.valuetype.BusinessProfile;
import com.expressai.domain.valuetype.E164Phone;
import com.expressai.domain.valuetype.Email;
import com.expressai.domain.valuetype.PetLook;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Updates a bot's mutable settings without resetting conversations. */
public interface UpdateBotSettingsUseCase {

  Bot update(Command command);

  /** Mutable, fluent partial-update request. Each setter overrides the corresponding
   *  field; un-set fields are left {@link Patch#unchanged()}. */
  final class Command {

    private final UserId requesterId;
    private final BotId botId;
    private String expectedBaseHash;
    private Map<String, String> expectedValues = Map.of();
    private Source source = Source.OWNER;
    private Map<String, String> profileChanges = Map.of();
    private Patch<String> name = Patch.unchanged();
    private Patch<String> personality = Patch.unchanged();
    private Patch<String> avatarUrl = Patch.unchanged();
    /** Set = the pet wearing that look becomes the avatar, replacing any earlier look as a whole;
     *  {@link #avatarUrl} must then be set to its JPEG render. Never cleared on its own: a photo or
     *  removal through {@link #avatarUrl} drops the pet (spec assistant-appearance). */
    private Patch<PetLook> avatarPet = Patch.unchanged();
    private Patch<BrandColors> brandColors = Patch.unchanged();
    private Patch<ReplyMode> replyMode = Patch.unchanged();
    private Patch<List<E164Phone>> whitelistNumbers = Patch.unchanged();
    private Patch<Integer> dailyMessageLimit = Patch.unchanged();
    private Patch<String> language = Patch.unchanged();
    private Patch<String> timezone = Patch.unchanged();
    private Patch<Email> notificationEmail = Patch.unchanged();
    private Patch<List<Email>> emailAllowlist = Patch.unchanged();
    private Patch<String> whatsappBusinessAccountId = Patch.unchanged();
    private Patch<BotCategory> category = Patch.unchanged();
    private Patch<BusinessProfile> businessProfile = Patch.unchanged();

    public Command(UserId requesterId, BotId botId) {
      this.requesterId = Objects.requireNonNull(requesterId, "requesterId");
      this.botId = Objects.requireNonNull(botId, "botId");
    }

    public Command expectedBaseHash(String hash) {
      this.expectedBaseHash = Objects.requireNonNull(hash);
      return this;
    }

    /** Refuse the change unless these manager settings still have the values the owner was shown. */
    public Command expectedValues(Map<String, String> values) {
      this.expectedValues = Map.copyOf(values);
      return this;
    }

    public Command source(Source source) {
      this.source = Objects.requireNonNull(source);
      return this;
    }

    public Command profileChanges(Map<String, String> changes) {
      this.profileChanges = Map.copyOf(changes);
      return this;
    }

    public String expectedBaseHash() { return expectedBaseHash; }
    public Map<String, String> expectedValues() { return expectedValues; }
    public Source source() { return source; }
    public Map<String, String> profileChanges() { return profileChanges; }
    public Command name(String value) { this.name = Patch.set(value); return this; }
    public Command personality(String value) { this.personality = Patch.set(value); return this; }
    public Command avatarUrl(String value) { this.avatarUrl = Patch.set(value); return this; }
    public Command clearAvatarUrl() { this.avatarUrl = Patch.clear(); return this; }
    public Command avatarPet(PetLook value) { this.avatarPet = Patch.set(value); return this; }
    public Command brandColors(BrandColors value) { this.brandColors = Patch.set(value); return this; }
    public Command clearBrandColors() { this.brandColors = Patch.clear(); return this; }
    public Command replyMode(ReplyMode value) { this.replyMode = Patch.set(value); return this; }

    public Command whitelistNumbers(List<E164Phone> value) {
      this.whitelistNumbers = Patch.set(List.copyOf(value));
      return this;
    }

    public Command dailyMessageLimit(int value) {
      this.dailyMessageLimit = Patch.set(value);
      return this;
    }

    public Command clearDailyMessageLimit() {
      this.dailyMessageLimit = Patch.clear();
      return this;
    }

    public Command language(String value) { this.language = Patch.set(value); return this; }
    public Command timezone(String value) { this.timezone = Patch.set(value); return this; }

    public Command notificationEmail(Email value) {
      this.notificationEmail = Patch.set(value);
      return this;
    }

    public Command clearNotificationEmail() {
      this.notificationEmail = Patch.clear();
      return this;
    }

    public Command emailAllowlist(List<Email> value) {
      this.emailAllowlist = Patch.set(List.copyOf(value));
      return this;
    }

    public Command whatsappBusinessAccountId(String value) {
      this.whatsappBusinessAccountId = Patch.set(value);
      return this;
    }

    public Command clearWhatsappBusinessAccountId() {
      this.whatsappBusinessAccountId = Patch.clear();
      return this;
    }

    public Command category(BotCategory value) { this.category = Patch.set(value); return this; }
    public Command businessProfile(BusinessProfile value) {
      this.businessProfile = Patch.set(value);
      return this;
    }

    public UserId requesterId() { return requesterId; }
    public BotId botId() { return botId; }
    public Patch<String> name() { return name; }
    public Patch<String> personality() { return personality; }
    public Patch<String> avatarUrl() { return avatarUrl; }
    public Patch<PetLook> avatarPet() { return avatarPet; }
    public Patch<BrandColors> brandColors() { return brandColors; }
    public Patch<ReplyMode> replyMode() { return replyMode; }
    public Patch<List<E164Phone>> whitelistNumbers() { return whitelistNumbers; }
    public Patch<Integer> dailyMessageLimit() { return dailyMessageLimit; }
    public Patch<String> language() { return language; }
    public Patch<String> timezone() { return timezone; }
    public Patch<Email> notificationEmail() { return notificationEmail; }
    public Patch<List<Email>> emailAllowlist() { return emailAllowlist; }
    public Patch<String> whatsappBusinessAccountId() { return whatsappBusinessAccountId; }
    public Patch<BotCategory> category() { return category; }
    public Patch<BusinessProfile> businessProfile() { return businessProfile; }
  }
}
