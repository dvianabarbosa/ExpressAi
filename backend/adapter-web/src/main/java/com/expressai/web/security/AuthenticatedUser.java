package com.expressai.web.security;

import com.expressai.domain.id.UserId;
import java.util.Collection;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

/** Spring Security principal carrying our domain {@link UserId} alongside the credentials. */
public final class AuthenticatedUser implements UserDetails {

  private final UserId userId;
  private final String email;
  private final String passwordHash;
  private final boolean enabled;
  private final Collection<? extends GrantedAuthority> authorities;

  public AuthenticatedUser(
      UserId userId,
      String email,
      String passwordHash,
      boolean enabled,
      Collection<? extends GrantedAuthority> authorities) {
    this.userId = userId;
    this.email = email;
    this.passwordHash = passwordHash;
    this.enabled = enabled;
    this.authorities = authorities;
  }

  public UserId userId() {
    return userId;
  }

  public String email() {
    return email;
  }

  @Override public String getUsername() { return email; }
  @Override public String getPassword() { return passwordHash; }
  @Override public Collection<? extends GrantedAuthority> getAuthorities() { return authorities; }
  @Override public boolean isAccountNonExpired() { return true; }
  @Override public boolean isAccountNonLocked() { return true; }
  @Override public boolean isCredentialsNonExpired() { return true; }
  @Override public boolean isEnabled() { return enabled; }
}
