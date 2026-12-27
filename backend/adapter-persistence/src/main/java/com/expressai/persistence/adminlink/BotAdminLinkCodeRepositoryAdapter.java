package com.expressai.persistence.adminlink;

import com.expressai.application.port.out.BotAdminLinkCodeRepository;
import com.expressai.domain.id.BotId;
import java.time.Instant;
import java.util.Optional;
import org.springframework.stereotype.Repository;

@Repository
public class BotAdminLinkCodeRepositoryAdapter implements BotAdminLinkCodeRepository {

  private final JpaBotAdminLinkCodeRepository jpa;

  public BotAdminLinkCodeRepositoryAdapter(JpaBotAdminLinkCodeRepository jpa) {
    this.jpa = jpa;
  }

  @Override
  public void put(BotId botId, String code, Instant expiresAt) {
    BotAdminLinkCodeJpaEntity row = jpa.findById(botId.value())
        .orElseGet(() -> new BotAdminLinkCodeJpaEntity(botId.value(), code, expiresAt));
    row.setCode(code);
    row.setExpiresAt(expiresAt);
    // A fresh mint restarts the whole handshake: any staged confirmation dies with the old code.
    row.setPendingPhone(null);
    row.setConfirmTokenHash(null);
    row.setConfirmExpiresAt(null);
    jpa.save(row);
  }

  @Override
  public boolean isActiveCode(BotId botId, String code, Instant now) {
    return jpa.findById(botId.value())
        .filter(row -> row.getCode().equals(code) && row.getExpiresAt().isAfter(now))
        .isPresent();
  }

  @Override
  public void consumeCode(BotId botId, Instant now) {
    jpa.findById(botId.value()).ifPresent(row -> {
      row.setExpiresAt(now);
      jpa.save(row);
    });
  }

  @Override
  public void putPending(
      BotId botId, String phoneDigits, String tokenHash, Instant confirmExpiresAt) {
    // Only ever called right after the bot's live code matched, so the row must exist.
    BotAdminLinkCodeJpaEntity row = jpa.findById(botId.value()).orElseThrow(
        () -> new IllegalStateException("no live link code for bot " + botId.value()));
    row.setPendingPhone(phoneDigits);
    row.setConfirmTokenHash(tokenHash);
    row.setConfirmExpiresAt(confirmExpiresAt);
    jpa.save(row);
  }

  @Override
  public Optional<PendingConfirmation> findPendingByTokenHash(String tokenHash, Instant now) {
    return jpa.findByConfirmTokenHashAndConfirmExpiresAtAfter(tokenHash, now)
        .map(row -> new PendingConfirmation(
            BotId.of(row.getBotId()), row.getPendingPhone()));
  }

  @Override
  public void delete(BotId botId) {
    jpa.deleteById(botId.value());
  }

  @Override
  @org.springframework.transaction.annotation.Transactional
  public boolean consumePending(PendingConfirmation pending, String hash, Instant now) {
    return jpa.consumePending(pending.botId().value(), pending.phoneDigits(), hash, now) == 1;
  }
}
