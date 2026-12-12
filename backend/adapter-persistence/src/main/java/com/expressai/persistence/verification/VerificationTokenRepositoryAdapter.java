package com.expressai.persistence.verification;

import com.expressai.application.port.out.VerificationTokenRepository;
import com.expressai.domain.entity.VerificationToken;
import com.expressai.domain.valuetype.Email;
import java.util.Optional;
import org.springframework.stereotype.Repository;

@Repository
public class VerificationTokenRepositoryAdapter implements VerificationTokenRepository {

  private final JpaVerificationTokenRepository jpa;

  public VerificationTokenRepositoryAdapter(JpaVerificationTokenRepository jpa) {
    this.jpa = jpa;
  }

  @Override
  public Optional<VerificationToken> findByEmailAndToken(Email email, String token) {
    return jpa.findById(new VerificationTokenJpaEntity.Pk(email.value(), token))
        .map(VerificationTokenRepositoryAdapter::toDomain);
  }

  @Override
  public VerificationToken save(VerificationToken token) {
    jpa.save(new VerificationTokenJpaEntity(
        token.identifier().value(), token.token(), token.expiresAt()));
    return token;
  }

  @Override
  public void delete(Email email, String token) {
    jpa.deleteById(new VerificationTokenJpaEntity.Pk(email.value(), token));
  }

  @Override
  public void deleteAllByIdentifier(Email email) {
    jpa.deleteByPkIdentifier(email.value());
  }

  static VerificationToken toDomain(VerificationTokenJpaEntity row) {
    return VerificationToken.issue(
        Email.of(row.getPk().getIdentifier()), row.getPk().getToken(), row.getExpires());
  }
}
