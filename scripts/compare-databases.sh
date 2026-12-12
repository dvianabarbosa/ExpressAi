#!/usr/bin/env bash
# Compares two PostgreSQL databases the way a migration squash is proved equivalent
# (docs/self-hosting/operating.md): the normalised schema-only dumps must match, and so must the
# data-only dumps. flyway_schema_history is excluded, because a squash changes it by design.
#
#   scripts/compare-databases.sh <database A uri> <database B uri>
#   scripts/compare-databases.sh postgresql://postgres:pw@localhost:5501/app postgresql://postgres:pw@localhost:5502/app
#
# Use the same pg_dump major version for both. Exits 0 when both diffs are empty.
set -euo pipefail

if [ $# -ne 2 ]; then
  echo "usage: $0 <database A uri> <database B uri>" >&2
  exit 2
fi

work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT

normalise() {
  # Drop the random \restrict keys. pg_dump also writes ANY ((ARRAY[...])::text[]) for a CHECK
  # that the same text re-reads as ANY (ARRAY[(...)::text, ...]); rewrite the first form into the
  # second so that round trip does not show up as a difference.
  grep -v -E '^\\(un)?restrict ' | perl -0pe 's/ANY \(\(ARRAY\[(.*?)\]\)::text\[\]\)/"ANY (ARRAY[" . join(", ", map { "($_)::text" } split(m{, (?=\x27)}, $1)) . "])"/ge'
}


dump() { # <uri> <pg_dump kind flag>
  pg_dump "$1" "$2" --no-owner --no-privileges --no-comments -T flyway_schema_history | normalise
}

status=0
for kind in schema data; do
  dump "$1" "--$kind-only" > "$work/a-$kind.sql"
  dump "$2" "--$kind-only" > "$work/b-$kind.sql"
  if diff -u "$work/a-$kind.sql" "$work/b-$kind.sql" > "$work/$kind.diff"; then
    echo "$kind: identical"
  else
    echo "$kind: DIFFERENT" >&2
    cat "$work/$kind.diff" >&2
    status=1
  fi
done
exit $status
