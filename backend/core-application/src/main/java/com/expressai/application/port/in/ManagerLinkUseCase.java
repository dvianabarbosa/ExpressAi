package com.expressai.application.port.in;

import com.expressai.domain.id.UserId;
import java.time.Instant;
import java.util.Optional;

public interface ManagerLinkUseCase {
  record Status(boolean available, String number, boolean confirmationEmailAvailable,
      boolean linked, String maskedPhone, Instant verifiedAt) {}
  record Code(String code, Instant expiresAt) {}
  record Preview(String accountEmail, String maskedPhone) {}

  Status status(UserId user);
  Code mint(UserId user);
  void unlink(UserId user);
  Optional<Preview> preview(String token);
  Optional<Preview> confirm(String token);
}
