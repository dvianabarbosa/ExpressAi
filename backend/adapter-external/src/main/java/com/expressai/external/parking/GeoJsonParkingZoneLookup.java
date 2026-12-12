package com.expressai.external.parking;

import com.expressai.application.port.out.ParkingZoneLookup;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/** Point-to-segment matcher over the bundled ORA street dataset
 *  ({@code /parking/castellon-ora.geojson}: LineString features digitized 2026-07-16 from the
 *  Castelló ordinance street list + oracastellon.es plano.pdf, geometries from OpenStreetMap).
 *  The dataset is ~100 short segments, so a linear scan per lookup is plenty; distances use a
 *  local equirectangular projection, accurate to well under a metre at this scale. */
@Component
public final class GeoJsonParkingZoneLookup implements ParkingZoneLookup {

  private static final String DATASET = "/parking/castellon-ora.geojson";
  private static final double METERS_PER_DEGREE_LAT = 110_540d;
  private static final double METERS_PER_DEGREE_LON_AT_EQUATOR = 111_320d;

  private record Segment(
      double lat1, double lon1, double lat2, double lon2,
      String street, String zona, Integer tarifa) {}

  /** Spelling variants per canonical dataset street (normalized: lowercase, no accents). Includes
   *  the Valencian OSM names and pre-rename aliases. Names that are also towns/regions are in
   *  {@link #CONTEXT_REQUIRED} and only match next to a street prefix or a parking-intent word. */
  private static final Map<String, List<String>> STREET_ALIASES = Map.ofEntries(
      Map.entry("Calle Navarra", List.of("navarra")),
      Map.entry("Ronda Mijares", List.of("mijares", "millars")),
      Map.entry("Calle Gobernador",
          List.of("gobernador", "governador", "governador bermudez de castro")),
      Map.entry("Calle Gasset", List.of("gasset")),
      Map.entry("Avenida Rey Don Jaime",
          List.of("rey don jaime", "rei en jaume", "rey d jaime", "rey jaime")),
      Map.entry("Plaza Cardona Vives", List.of("cardona vives")),
      Map.entry("Calle Asensi", List.of("asensi")),
      Map.entry("Plaza del Real", List.of("real")),
      Map.entry("Calle Zaragoza", List.of("zaragoza", "saragossa")),
      Map.entry("Calle Echegaray", List.of("echegaray")),
      Map.entry("Calle Amadeo I", List.of("amadeo i", "amadeu i")),
      Map.entry("Avenida Pérez Galdós", List.of("perez galdos")),
      Map.entry("Calle Tarragona", List.of("tarragona")),
      Map.entry("Paseo Ribalta (impares)", List.of("ribalta")),
      Map.entry("Calle Germà Colón (antes Arquitecto Traver)",
          List.of("germa colon", "arquitecto traver", "arquitecte traver")),
      Map.entry("Calle Trullols", List.of("trullols")),
      Map.entry("Calle Trinidad", List.of("trinidad", "trinitat")),
      Map.entry("Calle Madrid", List.of("madrid")),
      Map.entry("Calle Peñíscola", List.of("peniscola")),
      Map.entry("Calle Notario Mas", List.of("notario mas", "notari mas")),
      Map.entry("Calle Padre Aliaga", List.of("padre aliaga", "pere aliaga", "pare aliaga")),
      Map.entry("Calle Pintor Castell", List.of("pintor castell")));

  /** Aliases that are also ordinary place names — "voy a Madrid mañana" must not trigger. */
  private static final Set<String> CONTEXT_REQUIRED = Set.of(
      "madrid", "zaragoza", "saragossa", "tarragona", "navarra", "trinidad", "trinitat",
      "peniscola", "real", "ribalta", "mijares", "millars");

  /** Street-type words that count as context right before an alias ("." and "/" are stripped by
   *  normalization, so "c/ madrid" arrives as "c madrid"). */
  private static final Set<String> STREET_TYPES = Set.of(
      "calle", "carrer", "c", "av", "avd", "avda", "avenida", "avinguda", "ronda", "paseo",
      "passeig", "plaza", "placa", "pza");

  /** Filler words allowed between the street type and the name ("calle de la trinidad"). */
  private static final Set<String> FILLERS = Set.of("de", "del", "dels", "d", "la", "el", "les", "los");

  private static final Pattern PARKING_INTENT = Pattern.compile(
      "\\b(?:zona azul|zona ora|ora|aparc\\w*|parking|parquimetro|estacionar|estacionamiento)\\b");

  private record StreetAlias(String street, String[] words, boolean needsContext) {}

  private final List<Segment> segments;
  private final List<StreetAlias> streetAliases;
  private final Map<String, Segment> sampleByStreet;

  public GeoJsonParkingZoneLookup(ObjectMapper mapper) {
    this.segments = load(mapper);
    this.sampleByStreet = new LinkedHashMap<>();
    for (Segment s : segments) {
      sampleByStreet.putIfAbsent(s.street(), s);
    }
    List<StreetAlias> aliases = new ArrayList<>();
    for (Map.Entry<String, List<String>> entry : STREET_ALIASES.entrySet()) {
      if (!sampleByStreet.containsKey(entry.getKey())) {
        continue;
      }
      for (String alias : entry.getValue()) {
        aliases.add(new StreetAlias(
            entry.getKey(), alias.split(" "), CONTEXT_REQUIRED.contains(alias)));
      }
    }
    this.streetAliases = List.copyOf(aliases);
  }

  private static List<Segment> load(ObjectMapper mapper) {
    try (InputStream in = GeoJsonParkingZoneLookup.class.getResourceAsStream(DATASET)) {
      if (in == null) {
        throw new IllegalStateException("Missing parking zone dataset " + DATASET);
      }
      JsonNode root = mapper.readTree(in);
      List<Segment> segments = new ArrayList<>();
      for (JsonNode feature : root.path("features")) {
        JsonNode props = feature.path("properties");
        String street = props.path("street").asText("");
        String zona = props.path("zona").asText("azul");
        Integer tarifa = props.hasNonNull("tarifa") ? props.get("tarifa").asInt() : null;
        JsonNode coords = feature.path("geometry").path("coordinates");
        for (int i = 0; i + 1 < coords.size(); i++) {
          // GeoJSON positions are [lon, lat]
          segments.add(new Segment(
              coords.get(i).get(1).asDouble(), coords.get(i).get(0).asDouble(),
              coords.get(i + 1).get(1).asDouble(), coords.get(i + 1).get(0).asDouble(),
              street, zona, tarifa));
        }
      }
      return List.copyOf(segments);
    } catch (IOException e) {
      throw new UncheckedIOException("Failed to read parking zone dataset " + DATASET, e);
    }
  }

  @Override
  public Optional<ZoneMatch> nearestZone(double latitude, double longitude) {
    double metersPerDegreeLon =
        METERS_PER_DEGREE_LON_AT_EQUATOR * Math.cos(Math.toRadians(latitude));
    Segment best = null;
    double bestDistance = Double.MAX_VALUE;
    for (Segment s : segments) {
      double ax = (s.lon1() - longitude) * metersPerDegreeLon;
      double ay = (s.lat1() - latitude) * METERS_PER_DEGREE_LAT;
      double bx = (s.lon2() - longitude) * metersPerDegreeLon;
      double by = (s.lat2() - latitude) * METERS_PER_DEGREE_LAT;
      double dx = bx - ax;
      double dy = by - ay;
      double lengthSq = dx * dx + dy * dy;
      double t = lengthSq == 0 ? 0 : clamp(-(ax * dx + ay * dy) / lengthSq);
      double distance = Math.hypot(ax + t * dx, ay + t * dy);
      if (distance < bestDistance) {
        bestDistance = distance;
        best = s;
      }
    }
    return best == null
        ? Optional.empty()
        : Optional.of(new ZoneMatch(best.street(), best.zona(), best.tarifa(), bestDistance));
  }

  private static double clamp(double t) {
    return Math.max(0, Math.min(1, t));
  }

  @Override
  public Optional<ZoneMatch> matchStreetName(String text) {
    if (text == null || text.isBlank()) {
      return Optional.empty();
    }
    String normalized = normalize(text);
    boolean parkingIntent = PARKING_INTENT.matcher(normalized).find();
    String[] tokens = normalized.isEmpty() ? new String[0] : normalized.split(" ");
    for (StreetAlias alias : streetAliases) {
      for (int i = 0; i + alias.words().length <= tokens.length; i++) {
        if (!windowMatches(tokens, i, alias.words())) {
          continue;
        }
        if (alias.needsContext() && !parkingIntent && !hasStreetTypeBefore(tokens, i)) {
          continue;
        }
        Segment sample = sampleByStreet.get(alias.street());
        return Optional.of(new ZoneMatch(sample.street(), sample.zona(), sample.tarifa(), 0));
      }
    }
    return Optional.empty();
  }

  private static boolean windowMatches(String[] tokens, int start, String[] aliasWords) {
    for (int j = 0; j < aliasWords.length; j++) {
      if (!fuzzyEquals(tokens[start + j], aliasWords[j])) {
        return false;
      }
    }
    return true;
  }

  /** Exact match, or — for long distinctive words only — a small typo budget ("gobernado" →
   *  "gobernador"). Short words stay exact so e.g. "asensio" (a different Castellón street)
   *  never fuzz-matches "asensi", and fuzzy candidates must share the first letter. */
  private static boolean fuzzyEquals(String token, String aliasWord) {
    if (token.equals(aliasWord)) {
      return true;
    }
    int budget = aliasWord.length() >= 10 ? 2 : aliasWord.length() >= 8 ? 1 : 0;
    if (budget == 0 || token.isEmpty() || token.charAt(0) != aliasWord.charAt(0)
        || Math.abs(token.length() - aliasWord.length()) > budget) {
      return false;
    }
    return editDistance(token, aliasWord) <= budget;
  }

  private static int editDistance(String a, String b) {
    int[] prev = new int[b.length() + 1];
    int[] cur = new int[b.length() + 1];
    for (int j = 0; j <= b.length(); j++) {
      prev[j] = j;
    }
    for (int i = 1; i <= a.length(); i++) {
      cur[0] = i;
      for (int j = 1; j <= b.length(); j++) {
        int substitution = prev[j - 1] + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1);
        cur[j] = Math.min(substitution, Math.min(prev[j] + 1, cur[j - 1] + 1));
      }
      int[] swap = prev;
      prev = cur;
      cur = swap;
    }
    return prev[b.length()];
  }

  private static boolean hasStreetTypeBefore(String[] tokens, int start) {
    int k = start - 1;
    while (k >= 0 && FILLERS.contains(tokens[k])) {
      k--;
    }
    return k >= 0 && STREET_TYPES.contains(tokens[k]);
  }

  /** Lowercase, strip accents, collapse punctuation to spaces — so "C/ Peñíscola, 12" becomes
   *  "c peniscola 12" before pattern matching. */
  private static String normalize(String text) {
    String lower = Normalizer.normalize(text.toLowerCase(java.util.Locale.ROOT), Normalizer.Form.NFD)
        .replaceAll("\\p{M}", "");
    return lower.replaceAll("[^a-z0-9]+", " ").trim();
  }
}
