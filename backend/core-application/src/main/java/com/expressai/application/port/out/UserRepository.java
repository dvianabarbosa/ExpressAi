package com.expressai.application.port.out;

import com.expressai.domain.entity.User;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.Email;
import java.util.Optional;

public interface UserRepository {

  Optional<User> findById(UserId id);

  Optional<User> findByEmail(Email email);

  User save(User user);
}
