package com.expressai.persistence.user;

import com.expressai.application.port.out.UserRepository;
import com.expressai.domain.entity.User;
import com.expressai.domain.enums.AccountPlan;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.Email;
import java.util.Optional;
import org.springframework.stereotype.Repository;

@Repository
public class UserRepositoryAdapter implements UserRepository {

  private final JpaUserRepository jpa;

  public UserRepositoryAdapter(JpaUserRepository jpa) {
    this.jpa = jpa;
  }

  @Override
  public Optional<User> findById(UserId id) {
    return jpa.findById(id.value()).map(UserRepositoryAdapter::toDomain);
  }

  @Override
  public Optional<User> findByEmail(Email email) {
    return jpa.findByEmail(email.value()).map(UserRepositoryAdapter::toDomain);
  }

  @Override
  public User save(User user) {
    UserJpaEntity row = jpa.findById(user.id().value()).orElse(null);
    if (row == null) {
      row = new UserJpaEntity(
          user.id().value(),
          user.email().value(),
          user.name().orElse(null),
          user.passwordHash().orElse(null),
          user.emailVerifiedAt().orElse(null),
          user.createdAt(),
          user.updatedAt(),
          user.plan().name());
    } else {
      row.setEmail(user.email().value());
      row.setName(user.name().orElse(null));
      row.setPasswordHash(user.passwordHash().orElse(null));
      row.setEmailVerifiedAt(user.emailVerifiedAt().orElse(null));
      row.setUpdatedAt(user.updatedAt());
      row.setPlan(user.plan().name());
    }
    jpa.save(row);
    return user;
  }

  static User toDomain(UserJpaEntity row) {
    User user = User.rehydrate(
        UserId.of(row.getId()),
        Email.of(row.getEmail()),
        row.getName(),
        row.getPasswordHash(),
        row.getEmailVerifiedAt(),
        row.getCreatedAt(),
        row.getUpdatedAt(),
        AccountPlan.valueOf(row.getPlan()));
    return user;
  }
}
