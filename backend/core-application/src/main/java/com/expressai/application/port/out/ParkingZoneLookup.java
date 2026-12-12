package com.expressai.application.port.out;

import java.util.Optional;

/** Resolves a GPS point against the regulated-parking (zona azul / ORA) street dataset. The
 *  adapter owns the zone geometry (currently a bundled GeoJSON of Castelló de la Plana's ORA
 *  street segments, digitized from the municipal ordinance + the operator's zone map); the
 *  application layer only reasons about the nearest match and its distance. */
public interface ParkingZoneLookup {

  /** Nearest regulated street segment to the given point, or empty when the dataset is empty.
   *  Always returns the closest segment regardless of distance — the caller decides what counts
   *  as "inside" (GPS shares are imprecise, so zone membership is a threshold, not a boolean). */
  Optional<ZoneMatch> nearestZone(double latitude, double longitude);

  /** Matches a typed message against the regulated street names (accent- and case-insensitive,
   *  Spanish and Valencian variants). Names that are also place names ("Madrid", "Tarragona")
   *  only match with context — a street-type prefix ("calle …", "c/ …", "ronda …") or a parking
   *  intent word in the message — so ordinary sentences never hijack the AI turn. A match has
   *  {@code distanceMeters} 0: it identifies the street, not a point on it. */
  Optional<ZoneMatch> matchStreetName(String text);

  /** {@code tarifa} is {@code null} when the operator does not publish which fee tier the street
   *  belongs to (the reply then shows both). {@code zona} is the zone colour, e.g. "azul". */
  record ZoneMatch(String street, String zona, Integer tarifa, double distanceMeters) {}
}
