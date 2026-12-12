package com.expressai.application.port.out;

import com.expressai.domain.entity.VerificationToken;
import com.expressai.domain.valuetype.Email;
import java.util.Optional;

public interface VerificationTokenRepository {

  Optional<VerificationToken> findByEmailAndToken(Email email, String token);

  VerificationToken save(VerificationToken token);

  void delete(Email email, String token);

  /** Removes every outstanding token for the identifier — used by resend-verification
   *  and forgot-password to invalidate prior issuances before minting a fresh one. */
  void deleteAllByIdentifier(Email email);
}
