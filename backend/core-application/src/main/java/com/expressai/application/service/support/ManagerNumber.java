package com.expressai.application.service.support;

import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.ManagerLinks;
import com.expressai.application.port.out.ManagerPool.Line;
import java.util.List;
import java.util.Optional;
import com.expressai.domain.exception.AssistantConflictException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public record ManagerNumber(String phoneId, String number, String wabaId, String assistantId,
    ManagerAllocation allocation) {
  @Autowired
  public ManagerNumber(
      @Value("${expressai.manager.phone-number-id:}") String phoneId,
      @Value("${expressai.manager.number:}") String number,
      @Value("${expressai.manager.waba-id:}") String wabaId,
      @Value("${expressai.manager.assistant-id:}") String assistantId,
      ManagerAllocation allocation) {
    this.allocation = allocation;
    phoneId = phoneId.strip();
    number = number.strip();
    this.phoneId = phoneId;
    this.number = number;
    this.wabaId = wabaId.strip();
    this.assistantId = assistantId.strip();
    if (phoneId.isEmpty() != number.isEmpty()) {
      throw new IllegalArgumentException(
          "Set MANAGER_WHATSAPP_PHONE_NUMBER_ID and MANAGER_WHATSAPP_NUMBER together");
    }
    if (phoneId.isEmpty() && !this.assistantId.isEmpty()) {
      throw new IllegalArgumentException(
          "MANAGER_WHATSAPP_ASSISTANT_ID needs MANAGER_WHATSAPP_PHONE_NUMBER_ID");
    }
    if (!number.isEmpty() && !number.matches("[1-9][0-9]{1,14}")) {
      throw new IllegalArgumentException("MANAGER_WHATSAPP_NUMBER must be international digits");
    }
  }

  public ManagerNumber(String phoneId, String number, String wabaId, String assistantId) {
    this(phoneId, number, wabaId, assistantId, null);
  }

  @Override public String toString() { return "Manager settings"; }

  public ManagerNumber(String phoneId, String number, String wabaId) {
    this(phoneId, number, wabaId, "");
  }

  /** One assistant answers on this number too, for every phone that is not linked. */
  public boolean shared() {
    return !assistantId.isEmpty();
  }

  public boolean sharedWith(BotId bot) {
    return shared() && bot != null && assistantId.equals(bot.value());
  }

  public boolean available() {
    return !phoneId.isEmpty();
  }

  /** The only account policy. Never allocate as a side effect of routing or sending. */
  public Optional<Line> forAccount(UserId user, BotRepository bots) {
    if (user == null) return Optional.empty();
    if (allocation != null) {
      var assigned = allocation.pool.assigned(user);
      if (assigned.isPresent()) return assigned;
    }
    if (!available() || (shared() && !ownsShared(user, bots))) return Optional.empty();
    return Optional.of(new Line(phoneId, number, wabaId));
  }

  /** The account whose assistant answers on the settings number: it is managed there, always. */
  public boolean ownsShared(UserId user, BotRepository bots) {
    return shared() && bots.findById(BotId.of(assistantId))
        .filter(b -> user.equals(b.ownerId())).isPresent();
  }

  public boolean serves(UserId user, BotRepository bots) {
    return forAccount(user, bots).isPresent();
  }

  public boolean poolEnabled() {
    return allocation != null && (shared() || allocation.pool.configured());
  }

  /** Assistants are created with the administrator already on the owner's phone. Holds wherever
   * the account can have one, also while it waits for its number. */
  public boolean needsLink(UserId user, BotRepository bots, ManagerLinks links) {
    var line = forAccount(user, bots);
    return line.isEmpty() ? poolEnabled()
        : scope(links, line.get().phoneId()).byUser(user).isEmpty();
  }

  public void request(UserId user, BotRepository bots) {
    if (poolEnabled() && !serves(user, bots)) allocation.request(user);
  }

  /** An explicit opt-in can precede the very first pool number. */
  public void requestInvitation(UserId user, BotRepository bots) {
    if (allocation != null && !serves(user, bots)) allocation.request(user);
  }

  public List<String> subscriptions() {
    return allocation == null ? List.of() : allocation.pool.subscriptions();
  }

  public boolean listed(String id) {
    return allocation != null && id != null && allocation.pool.reserved(id.strip());
  }

  public ManagerLinks scope(ManagerLinks links, String id) {
    return id == null || phoneId.equals(id) ? links : links.on(id);
  }

  public boolean matches(String id) {
    return available() && id != null && phoneId.equals(id.strip());
  }

  /** @param bot the assistant asking for the number, or null while it is being created */
  public void requireAssistantNumber(String id, BotId bot) {
    if (listed(id) || (matches(id) && !sharedWith(bot))) {
      throw new AssistantConflictException("manager_number_reserved",
          "This number is reserved for account management.");
    }
  }
}
