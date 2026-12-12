package com.expressai.external.parking;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.application.port.out.ParkingZoneLookup.ZoneMatch;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Exercises the bundled Castelló dataset with real coordinates (vertices sampled from the
 *  GeoJSON itself, so the expected distances are exact regardless of future re-digitizing of
 *  neighbouring streets). */
class GeoJsonParkingZoneLookupTest {

  private final GeoJsonParkingZoneLookup lookup = new GeoJsonParkingZoneLookup(new ObjectMapper());

  @Test
  void pointOnCalleMadridMatchesTariff2() {
    Optional<ZoneMatch> match = lookup.nearestZone(39.9881891, -0.033407);

    assertThat(match).isPresent();
    assertThat(match.get().street()).isEqualTo("Calle Madrid");
    assertThat(match.get().zona()).isEqualTo("azul");
    assertThat(match.get().tarifa()).isEqualTo(2);
    assertThat(match.get().distanceMeters()).isLessThan(2.0);
  }

  @Test
  void pointOnNotarioMasMatchesTariff1() {
    Optional<ZoneMatch> match = lookup.nearestZone(39.9876699, -0.0409756);

    assertThat(match).isPresent();
    assertThat(match.get().street()).isEqualTo("Calle Notario Mas");
    assertThat(match.get().tarifa()).isEqualTo(1);
    assertThat(match.get().distanceMeters()).isLessThan(2.0);
  }

  @Test
  void offsetPointReportsItsDistance() {
    // ~20 m north of the Notario Mas vertex above (0.00018° of latitude).
    Optional<ZoneMatch> match = lookup.nearestZone(39.9878499, -0.0409756);

    assertThat(match).isPresent();
    assertThat(match.get().distanceMeters()).isBetween(1.0, 40.0);
  }

  @Test
  void farAwayPointIsFarFromEverySegment() {
    // The Grao / port area, ~4 km east of the ORA perimeter.
    Optional<ZoneMatch> match = lookup.nearestZone(39.97, 0.01);

    assertThat(match).isPresent();
    assertThat(match.get().distanceMeters()).isGreaterThan(3000.0);
  }

  @Test
  void typedStreetWithPrefixMatches() {
    Optional<ZoneMatch> match = lookup.matchStreetName("¿Puedo aparcar en la Calle Madrid?");

    assertThat(match).isPresent();
    assertThat(match.get().street()).isEqualTo("Calle Madrid");
    assertThat(match.get().tarifa()).isEqualTo(2);
  }

  @Test
  void ambiguousNameWithoutContextDoesNotMatch() {
    assertThat(lookup.matchStreetName("mañana me voy a Madrid en tren")).isEmpty();
    assertThat(lookup.matchStreetName("el Real Madrid juega hoy")).isEmpty();
  }

  @Test
  void ambiguousNameWithParkingIntentMatches() {
    Optional<ZoneMatch> match = lookup.matchStreetName("estoy aparcado en madrid 21");

    assertThat(match).isPresent();
    assertThat(match.get().street()).isEqualTo("Calle Madrid");
  }

  @Test
  void abbreviatedPrefixAndAccentsAreNormalized() {
    Optional<ZoneMatch> match = lookup.matchStreetName("C/ Peñíscola, 12");

    assertThat(match).isPresent();
    assertThat(match.get().street()).isEqualTo("Calle Peñíscola");
  }

  @Test
  void distinctiveNameMatchesWithoutPrefix() {
    Optional<ZoneMatch> match = lookup.matchStreetName("estoy en cardona vives ahora mismo");

    assertThat(match).isPresent();
    assertThat(match.get().street()).isEqualTo("Plaza Cardona Vives");
  }

  @Test
  void valencianVariantMatches() {
    Optional<ZoneMatch> match = lookup.matchStreetName("ronda del millars");

    assertThat(match).isPresent();
    assertThat(match.get().street()).isEqualTo("Ronda Mijares");
    assertThat(match.get().tarifa()).isEqualTo(2);
  }

  @Test
  void unrelatedTextDoesNotMatch() {
    assertThat(lookup.matchStreetName("hola, ¿qué horario tenéis?")).isEmpty();
  }

  @Test
  void typoInLongStreetNameStillMatches() {
    // Real prod miss (2026-07-16): "gobernado" (missing final r) fell through to the LLM.
    Optional<ZoneMatch> match =
        lookup.matchStreetName("Quiero aparcar en la calle gobernado , 10");

    assertThat(match).isPresent();
    assertThat(match.get().street()).isEqualTo("Calle Gobernador");
  }

  @Test
  void twoTypoBudgetOnlyForVeryLongNames() {
    assertThat(lookup.matchStreetName("aparcar en gobernad 10")).isPresent(); // 10 letters, d=2
    assertThat(lookup.matchStreetName("aparcar en peniscol 3")).isPresent();  // 9 letters, d=1
  }

  @Test
  void shortNamesStayExactSoSimilarStreetsDoNotCollide() {
    // Carrer del Compositor Vicent Asensio is a different, unregulated street.
    assertThat(lookup.matchStreetName("aparcar en la calle asensio")).isEmpty();
    assertThat(lookup.matchStreetName("aparcar en la calle asensi")).isPresent();
  }
}
