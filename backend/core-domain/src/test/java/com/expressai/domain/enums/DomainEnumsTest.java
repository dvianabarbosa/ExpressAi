package com.expressai.domain.enums;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/**
 * Locks down the enum values that have to match the persistence schema. Adding/removing
 * values must be a deliberate, reviewed change — these tests guard against accidental drift.
 */
class DomainEnumsTest {

  @Test
  void botStatusValuesAreCreatedConnectedAndDisconnected() {
    // WABA numbers are pre-provisioned in Meta Business Manager, so a bot goes CREATED → CONNECTED
    // on attach; DISCONNECTED is the explicit reverse when an owner unbinds their number.
    assertThat(BotStatus.values())
        .extracting(Enum::name)
        .containsExactly("CREATED", "CONNECTED", "DISCONNECTED");
  }

  @Test
  void replyModeValuesMatchPrismaSchema() {
    assertThat(ReplyMode.values())
        .extracting(Enum::name)
        .containsExactly("ALL", "SELF_ONLY", "WHITELIST");
  }

  @Test
  void integrationTypeValuesMatchPrismaSchema() {
    assertThat(IntegrationType.values())
        .extracting(Enum::name)
        .containsExactly("GOOGLE_CALENDAR", "GMAIL", "SMTP");
  }

  @Test
  void messageRoleValuesMatchPrismaSchema() {
    assertThat(MessageRole.values())
        .extracting(Enum::name)
        .containsExactly("USER", "ASSISTANT", "OWNER");
  }

  @Test
  void botAssetTypeValuesMatchAssetTypeCheckConstraint() {
    // Must stay in lockstep with bot_assets.asset_type CHECK constraint (V10 added CATALOG +
    // DOCUMENT; V11 added PAYMENT, V110 dropped it again).
    assertThat(BotAssetType.values())
        .extracting(Enum::name)
        .containsExactly("CATALOG", "DOCUMENT");
  }

  @Test
  void catalogItemTypeValuesMatchPersistedTypes() {
    assertThat(CatalogItemType.values())
        .extracting(Enum::name)
        .containsExactly("IMAGE");
  }
}
