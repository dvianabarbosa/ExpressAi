package com.expressai.web.security;

import com.expressai.application.port.out.UserRepository;
import com.expressai.domain.entity.User;
import com.expressai.domain.valuetype.Email;
import java.util.List;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

@Service
public class UserDetailsServiceImpl implements UserDetailsService {

  private final UserRepository users;

  public UserDetailsServiceImpl(UserRepository users) {
    this.users = users;
  }

  @Override
  public AuthenticatedUser loadUserByUsername(String email) throws UsernameNotFoundException {
    Email parsed;
    try {
      parsed = Email.of(email);
    } catch (IllegalArgumentException e) {
      throw new UsernameNotFoundException("invalid email: " + email);
    }
    User user = users.findByEmail(parsed)
        .orElseThrow(() -> new UsernameNotFoundException("user not found: " + email));
    if (user.passwordHash().isEmpty()) {
      throw new UsernameNotFoundException("user has no password set: " + email);
    }
    return new AuthenticatedUser(
        user.id(), user.email().value(), user.passwordHash().get(), user.hasVerifiedEmail(), List.of());
  }
}
