package com.expressai.persistence.integration;

import com.expressai.application.port.out.IntegrationRepository;
import com.expressai.application.port.out.SecretCipher;
import com.expressai.domain.entity.Integration;
import com.expressai.domain.entity.Integration.OAuthTokens;
import com.expressai.domain.entity.Integration.SmtpCredentials;
import com.expressai.domain.entity.Integration.SmtpSecurity;
import com.expressai.domain.enums.IntegrationType;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.IntegrationId;
import com.expressai.domain.valuetype.Email;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Repository;

@Repository
public class IntegrationRepositoryAdapter implements IntegrationRepository {

  private static final String KEY_ACCESS = "accessToken";
  private static final String KEY_REFRESH = "refreshToken";
  private static final String KEY_EXPIRES = "expiresAt";

  private static final String KEY_HOST = "host";
  private static final String KEY_PORT = "port";
  private static final String KEY_USERNAME = "username";
  private static final String KEY_PASSWORD = "password";
  private static final String KEY_FROM = "fromAddress";
  private static final String KEY_SECURITY = "security";

  private static final String KEY_IMAP_HOST = "imapHost";
  private static final String KEY_IMAP_PORT = "imapPort";
  private static final String KEY_IMAP_SECURITY = "imapSecurity";
  private static final String KEY_IMAP_WATERMARK = "imapWatermark";

  private final JpaIntegrationRepository jpa;
  private final SecretCipher cipher;

  public IntegrationRepositoryAdapter(JpaIntegrationRepository jpa, SecretCipher cipher) {
    this.jpa = jpa;
    this.cipher = cipher;
  }

  @Override
  public Optional<Integration> findById(IntegrationId id) {
    return jpa.findById(id.value()).map(this::toDomain);
  }

  @Override
  public Optional<Integration> findByBotIdAndType(BotId botId, IntegrationType type) {
    return jpa.findByBotIdAndType(botId.value(), type).map(this::toDomain);
  }

  @Override
  public List<Integration> findByBotId(BotId botId) {
    return jpa.findByBotId(botId.value()).stream()
        .map(this::toDomain)
        .toList();
  }

  @Override
  public Integration save(Integration integration) {
    IntegrationJpaEntity row = jpa.findById(integration.id().value())
        .orElseGet(() -> new IntegrationJpaEntity(
            integration.id().value(), integration.botId().value(), integration.type()));
    row.setEnabled(integration.isEnabled());
    row.setConfig(configFor(integration));
    row.setCalendarId(integration.calendarId().orElse(null));
    row.setCalendarName(integration.calendarName().orElse(null));
    jpa.save(row);
    return integration;
  }

  private Map<String, Object> configFor(Integration integration) {
    if (integration.smtpCredentials().isPresent()) {
      Map<String, Object> map = smtpToMap(integration.smtpCredentials().get());
      integration.imapEndpoint().ifPresent(imap -> {
        map.put(KEY_IMAP_HOST, imap.host());
        map.put(KEY_IMAP_PORT, imap.port());
        map.put(KEY_IMAP_SECURITY, imap.security().name());
      });
      integration.imapWatermark().ifPresent(w -> map.put(KEY_IMAP_WATERMARK, w));
      return map;
    }
    return integration.tokens().map(this::tokensToMap).orElse(null);
  }

  Integration toDomain(IntegrationJpaEntity row) {
    Integration integration =
        Integration.placeholder(IntegrationId.of(row.getId()), BotId.of(row.getBotId()), row.getType());
    if (row.isEnabled() && row.getConfig() != null) {
      if (row.getType() == IntegrationType.SMTP) {
        integration.connectSmtp(mapToSmtp(row.getConfig()));
        Map<String, Object> config = row.getConfig();
        if (config.get(KEY_IMAP_HOST) != null) {
          integration.enableImap(new Integration.ImapEndpoint(
              (String) config.get(KEY_IMAP_HOST),
              ((Number) config.get(KEY_IMAP_PORT)).intValue(),
              SmtpSecurity.valueOf((String) config.get(KEY_IMAP_SECURITY))));
          if (config.get(KEY_IMAP_WATERMARK) != null) {
            integration.advanceImapWatermark((String) config.get(KEY_IMAP_WATERMARK));
          }
        }
      } else {
        integration.connect(mapToTokens(row.getConfig()));
      }
    }
    // The choice only means something on a connected Google Calendar row; disconnect() clears it
    // on the way out, and the domain refuses it on any other type.
    if (integration.isEnabled() && row.getType() == IntegrationType.GOOGLE_CALENDAR
        && row.getCalendarId() != null && !row.getCalendarId().isBlank()) {
      integration.chooseCalendar(row.getCalendarId(), row.getCalendarName());
    }
    return integration;
  }

  private Map<String, Object> tokensToMap(OAuthTokens tokens) {
    Map<String, Object> map = new HashMap<>();
    String access = tokens.accessToken();
    map.put(KEY_ACCESS, access == null || access.isBlank() ? null : cipher.encrypt(access));
    String refresh = tokens.refreshToken();
    map.put(KEY_REFRESH, refresh == null || refresh.isBlank() ? null : cipher.encrypt(refresh));
    map.put(KEY_EXPIRES, tokens.expiresAt().toString());
    return map;
  }

  private OAuthTokens mapToTokens(Map<String, Object> map) {
    return OAuthTokens.of(
        cipher.readStored((String) map.get(KEY_ACCESS)),
        cipher.readStored((String) map.get(KEY_REFRESH)),
        Instant.parse((String) map.get(KEY_EXPIRES)));
  }

  private Map<String, Object> smtpToMap(SmtpCredentials creds) {
    Map<String, Object> map = new HashMap<>();
    map.put(KEY_HOST, creds.host());
    map.put(KEY_PORT, creds.port());
    map.put(KEY_USERNAME, creds.username());
    map.put(KEY_PASSWORD, cipher.encrypt(creds.password()));
    map.put(KEY_FROM, creds.fromAddress().value());
    map.put(KEY_SECURITY, creds.security().name());
    return map;
  }

  private SmtpCredentials mapToSmtp(Map<String, Object> map) {
    return new SmtpCredentials(
        (String) map.get(KEY_HOST),
        ((Number) map.get(KEY_PORT)).intValue(),
        (String) map.get(KEY_USERNAME),
        cipher.decrypt((String) map.get(KEY_PASSWORD)),
        Email.of((String) map.get(KEY_FROM)),
        SmtpSecurity.valueOf((String) map.get(KEY_SECURITY)));
  }
}
