#!/usr/bin/env bash
# Pre-fetches the Robolectric Android SDK jars listed in gradle/robolectric-sdks.txt into a flat
# directory. Tests then run with -Drobolectric.dependency.dir=<dir> and never download anything.
#
# Maven Central rate limits shared egress IPs (HTTP 429), so every artifact is tried against each
# mirror in turn and the whole set is retried a few times before giving up.
set -euo pipefail

DEST="${1:?usage: fetch_robolectric_sdks.sh <destination-dir>}"
PROJECT_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
MANIFEST="${PROJECT_ROOT}/gradle/robolectric-sdks.txt"
REPOS="${ROBOLECTRIC_MAVEN_REPOS:-https://repo1.maven.org/maven2 https://maven-central.storage-download.googleapis.com/maven2}"

mkdir -p "$DEST"

# Downloads <path> from the first mirror that serves it, retrying across all mirrors.
fetch() {
  local path="$1"
  local dest="$2"
  local attempt repo
  for attempt in 1 2 3 4 5; do
    for repo in $REPOS; do
      # No curl --retry here: Maven Central answers 429 with a huge Retry-After value and
      # curl would honour it, so failures fall through to the next mirror immediately instead.
      if curl --fail --silent --show-error --location \
        --connect-timeout 20 --max-time 600 \
        --output "$dest" "${repo}/${path}"; then
        return 0
      fi
      echo "warning: ${repo} did not serve ${path} (attempt ${attempt}/5)" >&2
    done
    sleep $((attempt * 5))
  done
  echo "error: could not download ${path} from any of: ${REPOS}" >&2
  return 1
}

entries() {
  grep -vE '^[[:space:]]*(#|$)' "$MANIFEST"
}

manifest_levels="$(entries | awk '{print $1}' | sort -un)"
declared_levels="$(
  grep -rhoE 'sdk[[:space:]]*=[[:space:]]*\[[[:space:]]*[0-9]+' \
    --include='*.kt' "${PROJECT_ROOT}/app/src/test" "${PROJECT_ROOT}"/core/*/src/test 2>/dev/null \
    | grep -oE '[0-9]+$' | sort -un || true
)"
missing_levels="$(comm -23 <(printf '%s\n' "$declared_levels") <(printf '%s\n' "$manifest_levels") | tr '\n' ' ')"
if [[ -n "${missing_levels// /}" ]]; then
  echo "error: unit tests use Robolectric API level(s) ${missing_levels}that are not listed in ${MANIFEST}" >&2
  exit 1
fi

while read -r level version; do
  jar="android-all-instrumented-${version}.jar"
  target="${DEST}/${jar}"
  if [[ -f "$target" ]]; then
    echo "already present: ${jar} ($(wc -c < "$target") bytes)"
    continue
  fi
  path="org/robolectric/android-all-instrumented/${version}/${jar}"
  echo "fetching API ${level}: ${jar}"
  fetch "$path" "${target}.part"
  fetch "${path}.sha512" "${target}.sha512"
  expected="$(cut -d' ' -f1 < "${target}.sha512")"
  actual="$(sha512sum "${target}.part" | cut -d' ' -f1)"
  if [[ "$expected" != "$actual" ]]; then
    echo "error: checksum mismatch for ${jar}" >&2
    rm -f "${target}.part" "${target}.sha512"
    exit 1
  fi
  mv "${target}.part" "$target"
  rm -f "${target}.sha512"
  echo "fetched ${jar} ($(wc -c < "$target") bytes)"
done < <(entries)
