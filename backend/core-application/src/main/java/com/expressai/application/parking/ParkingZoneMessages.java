package com.expressai.application.parking;

import com.expressai.application.port.out.ParkingZoneLookup.ZoneMatch;
import com.expressai.application.port.out.WhatsappGateway.ListMessage;
import com.expressai.application.port.out.WhatsappGateway.ListRow;
import com.expressai.application.port.out.WhatsappGateway.ListSection;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** Composes the deterministic WhatsApp replies for the parking automation. Spanish-only for now:
 *  the sole dataset is Castelló de la Plana's ORA (zona azul).
 *
 *  <p>A positive zone verdict while the ORA is active becomes an interactive duration picker
 *  (15/30/60/100 min with their fee); the pick comes back as a {@code PARK:<minutes>:<tarifa>}
 *  payload and is answered with the payment link. Fees are recomputed server-side from the
 *  tables here — the payload is never trusted for money amounts.
 *
 *  <p>Tariffs, max stay and schedule mirror the operator's published figures (verified
 *  2026-07-16) and the municipal ordinance. They are code, not per-bot config, because they
 *  change only by ordinance; revisit when more cities (or the post-ZBE Castellón layout) arrive.
 *  GPS shares are imprecise, so zone membership is phrased "estás en" only within
 *  {@link #IN_ZONE_METERS} and hedged to "muy cerca de" up to {@link #NEAR_ZONE_METERS}. */
public final class ParkingZoneMessages {

  /** The ORA schedule is local municipal time. */
  public static final ZoneId ORA_TIMEZONE = ZoneId.of("Europe/Madrid");

  /** Round-trip payload prefix for a duration pick (interactive list row id). */
  public static final String SELECTION_PREFIX = "PARK:";

  /** Within this distance of a regulated segment the point counts as inside the zone. */
  static final double IN_ZONE_METERS = 30;
  /** Up to this distance the reply hedges ("you are right next to the zone"). */
  static final double NEAR_ZONE_METERS = 75;
  /** Beyond this the point is outside the covered city altogether. */
  static final double COVERAGE_METERS = 5000;

  static final int[] DURATIONS_MINUTES = {15, 30, 60, 100};
  private static final int[] TARIFA_1_CENTS = {25, 50, 95, 160};
  private static final int[] TARIFA_2_CENTS = {20, 35, 65, 110};

  private static final String MAX_STAY = "100 minutos";
  private static final String SCHEDULE =
      "L–V 9:00–14:00 y 17:00–20:00 · sábados 9:00–14:00 · domingos y festivos gratis";
  private static final String SIGNAGE_HINT = "⚠️ Confirma siempre la señalización de la calle.";

  private ParkingZoneMessages() {}

  /** A composed reply: plain text, optionally accompanied by the duration picker. */
  public record ParkingReply(String text, ListMessage durationPicker) {

    public boolean hasPicker() {
      return durationPicker != null;
    }
  }

  /** A decoded duration pick. {@code tarifa} 0 means the street's tariff is unpublished — fees
   *  fall back to tariff 1 (the higher one) so the quote never understates. */
  public record Selection(int minutes, int tarifa) {

    public int priceCents() {
      return feeCents(tarifa == 2 ? 2 : 1, minutes);
    }
  }

  /** Reply to a shared GPS location. */
  public static ParkingReply replyForPoint(Optional<ZoneMatch> nearest, Instant now) {
    if (nearest.isEmpty() || nearest.get().distanceMeters() > COVERAGE_METERS) {
      return new ParkingReply(
          "🚗 De momento solo cubro la zona ORA (zona azul) de Castelló de la Plana y no"
              + " encuentro ninguna calle regulada cerca de tu ubicación.",
          null);
    }
    ZoneMatch match = nearest.get();
    if (match.distanceMeters() <= IN_ZONE_METERS) {
      return zoneReply("📍 Zona azul: SÍ — estás en " + match.street() + ".", match, now);
    }
    if (match.distanceMeters() <= NEAR_ZONE_METERS) {
      return zoneReply(
          "📍 Estás muy cerca de la zona azul de " + match.street() + " (a unos "
              + roundedMeters(match.distanceMeters()) + " m). Si aparcas ahí:",
          match, now);
    }
    return new ParkingReply(
        "📍 Zona azul: NO — no estás en una calle regulada. La más cercana es "
            + match.street() + ", a unos " + roundedMeters(match.distanceMeters()) + " m.\n"
            + SIGNAGE_HINT,
        null);
  }

  /** Reply to a typed street/address naming a regulated street. The zone only covers signposted
   *  stretches, so the verdict hedges with "tramos señalizados" — no exact point is needed. */
  public static ParkingReply replyForStreet(ZoneMatch match, Instant now) {
    return zoneReply(
        "📍 " + match.street() + " tiene zona azul (ORA) en sus tramos señalizados.", match, now);
  }

  private static ParkingReply zoneReply(String verdict, ZoneMatch match, Instant now) {
    boolean active = oraActiveNow(now.atZone(ORA_TIMEZONE));
    StringBuilder text = new StringBuilder(verdict).append('\n');
    text.append("🕐 Máximo ").append(MAX_STAY).append(".\n");
    if (!active) {
      text.append("⏰ Ahora mismo NO hace falta pagar: estás fuera del horario ORA (")
          .append(SCHEDULE).append(").\n");
      text.append(SIGNAGE_HINT);
      return new ParkingReply(text.toString(), null);
    }
    text.append("⏰ La ORA está activa ahora mismo (").append(SCHEDULE).append(").\n");
    text.append(SIGNAGE_HINT).append('\n');
    text.append("👇 Elige cuánto tiempo quieres aparcar y te preparo el pago.");
    return new ParkingReply(text.toString(), durationPicker(match));
  }

  /** The tappable 15/30/60/100-minute rows with their fee. Unpublished tariff quotes tariff 1
   *  (the higher) so the price shown is never below the meter's. */
  static ListMessage durationPicker(ZoneMatch match) {
    int tarifa = match.tarifa() == null ? 0 : match.tarifa();
    int feeTarifa = tarifa == 2 ? 2 : 1;
    List<ListRow> rows = new ArrayList<>();
    for (int minutes : DURATIONS_MINUTES) {
      String description = euros(feeCents(feeTarifa, minutes))
          + (match.tarifa() == null ? " (tarifa 1; en tramos de tarifa 2 es menos)"
              : " · Tarifa " + feeTarifa);
      rows.add(new ListRow(
          SELECTION_PREFIX + minutes + ":" + tarifa,
          truncate(minutes + " minutos", 24),
          truncate(description, 72)));
    }
    // Meta hard limits: header 60, button 20, section title 24, row title 24, row description 72.
    return new ListMessage(
        "🅿️ " + truncate(match.street(), 55),
        "¿Cuánto tiempo quieres aparcar?",
        "Máximo 100 minutos",
        "Elegir tiempo",
        List.of(new ListSection(truncate("Duración", 24), rows)));
  }

  /** Decodes a {@code PARK:<minutes>:<tarifa>} list pick; empty for foreign payloads. */
  public static Optional<Selection> decodeSelection(String payload) {
    if (payload == null || !payload.startsWith(SELECTION_PREFIX)) {
      return Optional.empty();
    }
    String[] parts = payload.substring(SELECTION_PREFIX.length()).split(":");
    if (parts.length != 2) {
      return Optional.empty();
    }
    try {
      int minutes = Integer.parseInt(parts[0].trim());
      int tarifa = Integer.parseInt(parts[1].trim());
      boolean knownDuration = false;
      for (int d : DURATIONS_MINUTES) {
        knownDuration |= d == minutes;
      }
      if (!knownDuration || tarifa < 0 || tarifa > 2) {
        return Optional.empty();
      }
      return Optional.of(new Selection(minutes, tarifa));
    } catch (NumberFormatException ex) {
      return Optional.empty();
    }
  }

  /** Ask for the vehicle registration after a duration pick — the plate is what enforcement
   *  checks against, so a session is not payable without it. */
  public static String askPlateReply(Selection selection) {
    return "🚗 " + selection.minutes() + " minutos — " + euros(selection.priceCents())
        + ". ¿Cuál es la matrícula del vehículo? (ej. 1234 BCD)\n"
        + "La necesita el control de la ORA para comprobar que tu coche está pagado.";
  }

  /** Fallback when a parking bot receives a message it cannot read. WhatsApp's live-location
   *  share arrives as an unreadable type ('unsupported'), so the pointer to the static "current
   *  location" option is the most likely correction the customer needs. */
  public static String unsupportedFallback() {
    return "🤔 No he podido leer ese mensaje. Dime dónde quieres aparcar:\n"
        + "📎 comparte tu ubicación actual (clip → Ubicación → «Enviar tu ubicación actual» —"
        + " la ubicación en tiempo real no me llega), o\n"
        + "✍️ escríbeme el nombre de la calle (ej. «calle Gobernador»).";
  }

  /** Deterministic answer when a plate arrives but no parking operation was started yet. */
  public static String plateWithoutSessionReply(String plate) {
    return "🚗 Matrícula " + plate + " recibida. Ahora dime dónde estás: comparte tu ubicación"
        + " (📎 → Ubicación) o escríbeme la calle, y elige el tiempo de estacionamiento.";
  }

  /** The answer to a completed selection (duration + plate): recap + payment link. The link is
   *  live for concept testing while online payment is being enabled, and the message says so. */
  public static String paymentReply(
      Selection selection, String plate, String sessionId, String appBaseUrl) {
    String base = appBaseUrl.endsWith("/")
        ? appBaseUrl.substring(0, appBaseUrl.length() - 1) : appBaseUrl;
    String link = base + "/checkout/parking?min=" + selection.minutes()
        + "&tarifa=" + selection.tarifa() + "&amount=" + selection.priceCents()
        + "&plate=" + plate + "&sid=" + sessionId;
    return "🅿️ " + selection.minutes() + " minutos de zona azul — " + euros(selection.priceCents())
        + " · Matrícula " + plate
        + "\n👉 Completa el pago aquí: " + link
        + "\nℹ️ El pago online está en pruebas y se activará muy pronto; si no funciona,"
        + " paga en el parquímetro. Si la matrícula no es correcta, escríbeme la buena.";
  }

  /** Mon–Fri 9:00–14:00 and 17:00–20:00, Sat 9:00–14:00, Sun free. National/local holidays are
   *  also free but are not modelled — the reply's schedule line lets the customer judge those. */
  static boolean oraActiveNow(ZonedDateTime local) {
    DayOfWeek day = local.getDayOfWeek();
    if (day == DayOfWeek.SUNDAY) {
      return false;
    }
    int minutes = local.getHour() * 60 + local.getMinute();
    boolean morning = minutes >= 9 * 60 && minutes < 14 * 60;
    boolean evening = minutes >= 17 * 60 && minutes < 20 * 60;
    return day == DayOfWeek.SATURDAY ? morning : morning || evening;
  }

  static int feeCents(int tarifa, int minutes) {
    int[] table = tarifa == 2 ? TARIFA_2_CENTS : TARIFA_1_CENTS;
    for (int i = 0; i < DURATIONS_MINUTES.length; i++) {
      if (DURATIONS_MINUTES[i] == minutes) {
        return table[i];
      }
    }
    throw new IllegalArgumentException("unsupported duration: " + minutes);
  }

  private static String euros(int cents) {
    return String.format(Locale.ROOT, "%d,%02d €", cents / 100, cents % 100);
  }

  private static long roundedMeters(double meters) {
    return Math.max(10, Math.round(meters / 10) * 10);
  }

  private static String truncate(String value, int max) {
    return value.length() <= max ? value : value.substring(0, max - 1) + "…";
  }
}
