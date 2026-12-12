package com.expressai.domain.valuetype;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.domain.enums.VoicemailStatus;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class VoicemailProvisioningTest {

  private static final Instant T0 = Instant.parse("2026-09-05T10:00:00Z");
  private static final Instant T1 = Instant.parse("2026-09-05T10:00:30Z");

  @Test
  void pending_records_the_script_the_number_and_the_request_time() {
    VoicemailProvisioning p = VoicemailProvisioning.pending("Hola", "PNID_1", T0);
    assertThat(p.status()).isEqualTo(VoicemailStatus.PENDING);
    assertThat(p.script()).isEqualTo("Hola");
    assertThat(p.phoneNumberId()).isEqualTo("PNID_1");
    assertThat(p.requestedAt()).isEqualTo(T0);
    assertThat(p.mediaId()).isNull();
    assertThat(p.error()).isNull();
    assertThat(p.isPending()).isTrue();
  }

  @Test
  void ready_keeps_script_and_number_and_stores_the_media_id() {
    VoicemailProvisioning p = VoicemailProvisioning.pending("Hola", "PNID_1", T0).ready("123", T1);
    assertThat(p.status()).isEqualTo(VoicemailStatus.READY);
    assertThat(p.script()).isEqualTo("Hola");
    assertThat(p.phoneNumberId()).isEqualTo("PNID_1");
    assertThat(p.mediaId()).isEqualTo("123");
    assertThat(p.requestedAt()).isEqualTo(T0);
    assertThat(p.configuredAt()).isEqualTo(T1);
    assertThat(p.error()).isNull();
  }

  @Test
  void failed_keeps_script_and_number_and_caps_the_reason() {
    VoicemailProvisioning p =
        VoicemailProvisioning.pending("Hola", "PNID_1", T0).failed("x".repeat(900), T1);
    assertThat(p.status()).isEqualTo(VoicemailStatus.FAILED);
    assertThat(p.script()).isEqualTo("Hola");
    assertThat(p.phoneNumberId()).isEqualTo("PNID_1");
    assertThat(p.error()).hasSize(VoicemailProvisioning.MAX_ERROR_CHARS);
    assertThat(p.configuredAt()).isNull();
    assertThat(VoicemailProvisioning.pending("Hola", "PNID_1", T0).failed("  ", T1).error())
        .isEqualTo("unknown error");
  }

  @Test
  void a_failed_row_after_ready_forgets_the_media_id() {
    // A re-provisioning that fails leaves no claim that the old media id is what Meta plays:
    // the previous announcement may still be live on Meta, but the row must not present a
    // media id as READY evidence next to a FAILED status.
    VoicemailProvisioning p = VoicemailProvisioning.pending("Hola", "PNID_1", T0).ready("123", T1)
        .failed("boom", T1);
    assertThat(p.mediaId()).isNull();
  }

  @Test
  void is_for_matches_the_same_script_and_number_in_any_state() {
    VoicemailProvisioning pending = VoicemailProvisioning.pending("Hola", "PNID_1", T0);
    assertThat(pending.isFor("Hola", "PNID_1")).isTrue();
    assertThat(pending.ready("m", T1).isFor("Hola", "PNID_1")).isTrue();
    assertThat(pending.failed("x", T1).isFor("Hola", "PNID_1")).isTrue();
    assertThat(pending.isFor("Hello", "PNID_1")).isFalse();
    assertThat(pending.isFor("Hola", "PNID_2")).isFalse();
    assertThat(VoicemailProvisioning.NONE.isFor("Hola", "PNID_1")).isFalse();
    assertThat(VoicemailProvisioning.NONE.isPending()).isFalse();
  }

  @Test
  void pending_caps_the_script() {
    assertThat(VoicemailProvisioning.pending("x".repeat(1000), "PNID_1", T0).script())
        .hasSize(VoicemailProvisioning.MAX_SCRIPT_CHARS);
  }

  @Test
  void disabling_records_the_number_without_a_script() {
    VoicemailProvisioning p = VoicemailProvisioning.disabling("PNID_1", T0);
    assertThat(p.status()).isEqualTo(VoicemailStatus.DISABLING);
    assertThat(p.phoneNumberId()).isEqualTo("PNID_1");
    assertThat(p.script()).isNull();
    assertThat(p.requestedAt()).isEqualTo(T0);
    assertThat(p.isDisabling()).isTrue();
    assertThat(p.isPending()).isFalse();
    assertThat(p.isAwaitingRun()).isTrue();
    assertThat(p.isFor("Hola", "PNID_1")).isFalse();
  }

  @Test
  void only_pending_and_disabling_await_a_run() {
    VoicemailProvisioning pending = VoicemailProvisioning.pending("Hola", "PNID_1", T0);
    assertThat(pending.isAwaitingRun()).isTrue();
    assertThat(pending.ready("m", T1).isAwaitingRun()).isFalse();
    assertThat(pending.failed("x", T1).isAwaitingRun()).isFalse();
    assertThat(VoicemailProvisioning.NONE.isAwaitingRun()).isFalse();
  }

  @Test
  void same_request_compares_kind_script_and_number_but_not_time() {
    VoicemailProvisioning a = VoicemailProvisioning.pending("Hola", "PNID_1", T0);
    assertThat(a.isSameRequestAs(VoicemailProvisioning.pending("Hola", "PNID_1", T1))).isTrue();
    assertThat(a.isSameRequestAs(VoicemailProvisioning.pending("Adiós", "PNID_1", T0))).isFalse();
    assertThat(a.isSameRequestAs(VoicemailProvisioning.pending("Hola", "PNID_2", T0))).isFalse();
    assertThat(a.isSameRequestAs(a.ready("m", T1))).isFalse();
    assertThat(VoicemailProvisioning.disabling("PNID_1", T0)
        .isSameRequestAs(VoicemailProvisioning.disabling("PNID_1", T1))).isTrue();
    assertThat(a.isSameRequestAs(null)).isFalse();
  }
}
