package com.expressai.application.parking;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.application.parking.ParkingZoneMessages.ParkingReply;
import com.expressai.application.parking.ParkingZoneMessages.Selection;
import com.expressai.application.port.out.ParkingZoneLookup.ZoneMatch;
import com.expressai.application.port.out.WhatsappGateway.ListRow;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class ParkingZoneMessagesTest {

  /** Tuesday 10:30 in Madrid — inside the Mon–Fri morning ORA window. */
  private static final Instant ACTIVE_NOW =
      ZonedDateTime.of(2026, 7, 14, 10, 30, 0, 0, ParkingZoneMessages.ORA_TIMEZONE).toInstant();
  /** Sunday noon — ORA never applies. */
  private static final Instant SUNDAY_NOW =
      ZonedDateTime.of(2026, 7, 12, 12, 0, 0, 0, ParkingZoneMessages.ORA_TIMEZONE).toInstant();

  @Test
  void insideZoneWhileActiveOffersDurationPicker() {
    ParkingReply reply = ParkingZoneMessages.replyForPoint(
        Optional.of(new ZoneMatch("Calle Madrid", "azul", 2, 8.0)), ACTIVE_NOW);

    assertThat(reply.text())
        .contains("Zona azul: SÍ")
        .contains("Calle Madrid")
        .contains("100 minutos")
        .contains("activa ahora mismo")
        .doesNotContainIgnoringCase("easypark");
    assertThat(reply.hasPicker()).isTrue();
    List<ListRow> rows = reply.durationPicker().sections().get(0).rows();
    assertThat(rows).hasSize(4);
    assertThat(rows.get(0).id()).isEqualTo("PARK:15:2");
    assertThat(rows.get(0).title()).isEqualTo("15 minutos");
    assertThat(rows.get(0).description()).contains("0,20 €");
    assertThat(rows.get(3).id()).isEqualTo("PARK:100:2");
    assertThat(rows.get(3).description()).contains("1,10 €");
  }

  @Test
  void insideZoneOutsideScheduleSaysFreeAndOffersNoPicker() {
    ParkingReply reply = ParkingZoneMessages.replyForPoint(
        Optional.of(new ZoneMatch("Calle Madrid", "azul", 2, 8.0)), SUNDAY_NOW);

    assertThat(reply.text()).contains("NO hace falta pagar").doesNotContainIgnoringCase("easypark");
    assertThat(reply.hasPicker()).isFalse();
  }

  @Test
  void unknownTariffQuotesTariff1WithCaveat() {
    ParkingReply reply = ParkingZoneMessages.replyForPoint(
        Optional.of(new ZoneMatch("Calle Navarra", "azul", null, 5.0)), ACTIVE_NOW);

    assertThat(reply.hasPicker()).isTrue();
    List<ListRow> rows = reply.durationPicker().sections().get(0).rows();
    assertThat(rows.get(2).id()).isEqualTo("PARK:60:0");
    assertThat(rows.get(2).description()).contains("0,95 €").contains("tarifa 2 es menos");
  }

  @Test
  void nearZoneHedgesButStillOffersPicker() {
    ParkingReply reply = ParkingZoneMessages.replyForPoint(
        Optional.of(new ZoneMatch("Calle Trinidad", "azul", null, 52.0)), ACTIVE_NOW);

    assertThat(reply.text()).contains("muy cerca").contains("Calle Trinidad").contains("50 m");
    assertThat(reply.hasPicker()).isTrue();
  }

  @Test
  void outsideZoneNamesTheNearestStreet() {
    ParkingReply reply = ParkingZoneMessages.replyForPoint(
        Optional.of(new ZoneMatch("Calle Asensi", "azul", null, 240.0)), ACTIVE_NOW);

    assertThat(reply.text()).contains("Zona azul: NO").contains("Calle Asensi").contains("240 m");
    assertThat(reply.hasPicker()).isFalse();
  }

  @Test
  void beyondCoverageExplainsScope() {
    ParkingReply reply = ParkingZoneMessages.replyForPoint(
        Optional.of(new ZoneMatch("Calle Asensi", "azul", null, 8000.0)), ACTIVE_NOW);

    assertThat(reply.text()).contains("solo cubro").contains("Castelló de la Plana");
    assertThat(reply.hasPicker()).isFalse();
  }

  @Test
  void emptyDatasetExplainsScope() {
    assertThat(ParkingZoneMessages.replyForPoint(Optional.empty(), ACTIVE_NOW).text())
        .contains("solo cubro");
  }

  @Test
  void typedStreetReplyHedgesWithSignpostedStretches() {
    ParkingReply reply = ParkingZoneMessages.replyForStreet(
        new ZoneMatch("Calle Madrid", "azul", 2, 0), ACTIVE_NOW);

    assertThat(reply.text())
        .contains("Calle Madrid")
        .contains("tramos señalizados")
        .doesNotContain("ubicación actual");
    assertThat(reply.hasPicker()).isTrue();
  }

  @Test
  void selectionDecodesAndPricesFromTheTable() {
    Optional<Selection> pick = ParkingZoneMessages.decodeSelection("PARK:60:2");

    assertThat(pick).isPresent();
    assertThat(pick.get().minutes()).isEqualTo(60);
    assertThat(pick.get().priceCents()).isEqualTo(65);
  }

  @Test
  void selectionWithUnknownTariffPricesAsTariff1() {
    assertThat(ParkingZoneMessages.decodeSelection("PARK:100:0").get().priceCents())
        .isEqualTo(160);
  }

  @Test
  void foreignOrMalformedPayloadsDoNotDecode() {
    assertThat(ParkingZoneMessages.decodeSelection("ACT:PLEDGE:3")).isEmpty();
    assertThat(ParkingZoneMessages.decodeSelection("PARK:45:1")).isEmpty();
    assertThat(ParkingZoneMessages.decodeSelection("PARK:abc:1")).isEmpty();
    assertThat(ParkingZoneMessages.decodeSelection(null)).isEmpty();
  }

  @Test
  void paymentReplyRecapsPlateAndLinks() {
    String reply = ParkingZoneMessages.paymentReply(
        new Selection(60, 2), "1234BCD", "ps-1", "https://app.expressai.bot/");

    assertThat(reply)
        .contains("60 minutos")
        .contains("0,65 €")
        .contains("Matrícula 1234BCD")
        .contains("https://app.expressai.bot/checkout/parking?min=60&tarifa=2&amount=65"
            + "&plate=1234BCD&sid=ps-1")
        .doesNotContainIgnoringCase("easypark");
  }

  @Test
  void askPlateReplyExplainsWhy() {
    String reply = ParkingZoneMessages.askPlateReply(new Selection(60, 2));

    assertThat(reply).contains("matrícula").contains("0,65 €").contains("control");
  }

  @Test
  void pickerRespectsMetaFieldLengthLimits() {
    // Meta rejects the whole send otherwise (#131009) — e.g. section titles are capped at 24.
    for (ZoneMatch match : List.of(
        new ZoneMatch("Calle Germà Colón (antes Arquitecto Traver)", "azul", null, 5.0),
        new ZoneMatch("Calle Madrid", "azul", 2, 5.0))) {
      var picker = ParkingZoneMessages.durationPicker(match);
      assertThat(picker.headerText().length()).isLessThanOrEqualTo(60);
      assertThat(picker.buttonText().length()).isLessThanOrEqualTo(20);
      for (var section : picker.sections()) {
        assertThat(section.title().length()).isLessThanOrEqualTo(24);
        for (ListRow row : section.rows()) {
          assertThat(row.id().length()).isLessThanOrEqualTo(200);
          assertThat(row.title().length()).isLessThanOrEqualTo(24);
          assertThat(row.description().length()).isLessThanOrEqualTo(72);
        }
      }
    }
  }

  @Test
  void oraScheduleBoundaries() {
    assertThat(active(2026, 7, 14, 8, 59)).isFalse();  // Tue before opening
    assertThat(active(2026, 7, 14, 9, 0)).isTrue();    // Tue opening
    assertThat(active(2026, 7, 14, 14, 0)).isFalse();  // Tue siesta
    assertThat(active(2026, 7, 14, 17, 0)).isTrue();   // Tue evening window
    assertThat(active(2026, 7, 14, 20, 0)).isFalse();  // Tue after closing
    assertThat(active(2026, 7, 18, 10, 0)).isTrue();   // Sat morning
    assertThat(active(2026, 7, 18, 18, 0)).isFalse();  // Sat has no evening window
    assertThat(active(2026, 7, 12, 10, 0)).isFalse();  // Sunday
  }

  private static boolean active(int y, int m, int d, int h, int min) {
    return ParkingZoneMessages.oraActiveNow(
        ZonedDateTime.of(y, m, d, h, min, 0, 0, ParkingZoneMessages.ORA_TIMEZONE));
  }
}
