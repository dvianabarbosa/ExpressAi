package com.expressai.persistence.contact;

import com.expressai.application.port.out.BotContactRepository;
import com.expressai.domain.entity.BotContact;
import com.expressai.domain.entity.BotContact.Source;
import com.expressai.domain.id.BotId;
import com.expressai.domain.valuetype.E164Phone;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class BotContactRepositoryAdapter implements BotContactRepository {

  private final JpaBotContactRepository jpa;

  public BotContactRepositoryAdapter(JpaBotContactRepository jpa) {
    this.jpa = jpa;
  }

  @Override
  public List<BotContact> findByBotId(BotId botId) {
    return jpa.findByBotIdOrdered(botId.value()).stream()
        .map(BotContactRepositoryAdapter::toDomain)
        .toList();
  }

  @Override
  public Optional<BotContact> find(BotId botId, E164Phone phone) {
    return jpa.findById(new BotContactId(botId.value(), phone.value()))
        .map(BotContactRepositoryAdapter::toDomain);
  }

  @Override
  public Optional<BotContact> findForUpdate(BotId botId, E164Phone phone) {
    return jpa.findForUpdate(new BotContactId(botId.value(), phone.value()))
        .map(BotContactRepositoryAdapter::toDomain);
  }

  @Override
  public boolean isMuted(BotId botId, E164Phone phone) {
    return jpa.existsMuted(botId.value(), phone.value());
  }

  @Override
  @Transactional
  public void save(BotContact contact) {
    BotContactId id = new BotContactId(contact.botId().value(), contact.phone().value());
    BotContactJpaEntity row = jpa.findById(id).orElse(null);
    if (row == null) {
      jpa.save(new BotContactJpaEntity(id, contact.name(), contact.source().name(),
          contact.muted(), contact.createdAt(), contact.updatedAt()));
      return;
    }
    row.setName(contact.name());
    row.setSource(contact.source().name());
    row.setMuted(contact.muted());
    row.setUpdatedAt(contact.updatedAt());
    jpa.save(row);
  }

  @Override
  @Transactional
  public void delete(BotId botId, E164Phone phone) {
    BotContactId id = new BotContactId(botId.value(), phone.value());
    if (jpa.existsById(id)) {
      jpa.deleteById(id);
    }
  }

  @Override
  public int countByBotId(BotId botId) {
    return (int) jpa.countByIdBotId(botId.value());
  }

  static BotContact toDomain(BotContactJpaEntity row) {
    return new BotContact(
        BotId.of(row.getId().getBotId()),
        E164Phone.of(row.getId().getPhone()),
        row.getName(),
        Source.valueOf(row.getSource()),
        row.isMuted(),
        row.getCreatedAt(),
        row.getUpdatedAt());
  }
}
