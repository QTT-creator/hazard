#!/usr/bin/env bash
# Fetch and verify binary assets that are not committed to the repository.
# Usage: bash scripts/fetch_assets.sh [options]
set -u

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
SOURCE_DIR="${HAZARD_ASSET_SOURCE:-}"
VERIFY_ONLY=0
REQUIRE_MODELS=0

usage() {
  cat <<'EOF'
Usage: bash scripts/fetch_assets.sh [options]

Options:
  --verify-only       Only verify existing files (no download/copy)
  --require-models    Fail if the default model is missing
  --source-dir DIR    Local directory containing model/test assets
  --root DIR          Repository root (default: parent of this script)
  -h, --help          Show this help

Environment:
  HAZARD_ASSET_SOURCE  Same as --source-dir
EOF
}

while [ $# -gt 0 ]; do
  case "$1" in
    --verify-only) VERIFY_ONLY=1 ;;
    --require-models) REQUIRE_MODELS=1 ;;
    --source-dir)
      shift
      if [ $# -eq 0 ]; then echo "ERROR: --source-dir requires a directory" >&2; exit 2; fi
      SOURCE_DIR="$1"
      ;;
    --source-dir=*) SOURCE_DIR="${1#*=}" ;;
    --root)
      shift
      if [ $# -eq 0 ]; then echo "ERROR: --root requires a directory" >&2; exit 2; fi
      ROOT="$1"
      ;;
    --root=*) ROOT="${1#*=}" ;;
    -h|--help) usage; exit 0 ;;
    *) echo "ERROR: unknown option: $1" >&2; usage >&2; exit 2 ;;
  esac
  shift
done

if [ ! -d "$ROOT" ]; then echo "ERROR: root directory not found: $ROOT" >&2; exit 2; fi
ROOT="$(cd "$ROOT" && pwd)"
LOCK="$ROOT/scripts/assets.lock.json"

if [ ! -f "$LOCK" ]; then echo "ERROR: lock file not found: $LOCK" >&2; exit 2; fi

sha256_of() {
  if command -v sha256sum >/dev/null 2>&1; then
    sha256sum "$1" | awk '{print $1}'
  elif command -v shasum >/dev/null 2>&1; then
    shasum -a 256 "$1" | awk '{print $1}'
  else
    echo "ERROR: sha256sum or shasum is required" >&2
    return 1
  fi
}

json_field() {
  printf '%s\n' "$1" | sed -nE "s/.*\"$2\"[[:space:]]*:[[:space:]]*\"([^\"]*)\".*/\1/p" | head -n 1
}

json_bool() {
  printf '%s\n' "$1" | sed -nE "s/.*\"$2\"[[:space:]]*:[[:space:]]*(true|false).*/\1/p" | head -n 1
}

mv_verified() {
  local tmp="$1" dest="$2" expected="$3" actual
  actual="$(sha256_of "$tmp")" || { rm -f "$tmp"; return 1; }
  if [ "$actual" = "$expected" ]; then
    mv -f "$tmp" "$dest"
    return 0
  fi
  echo "  SHA256 mismatch: expected $expected, got $actual"
  rm -f "$tmp"
  return 1
}

copy_from_source() {
  local dest="$1" expected="$2" src tmp
  if [ -z "$SOURCE_DIR" ]; then return 1; fi
  src="$SOURCE_DIR/$(basename "$dest")"
  if [ ! -f "$src" ]; then return 1; fi
  mkdir -p "$(dirname "$dest")"
  tmp="$dest.tmp"
  cp -f "$src" "$tmp" || return 1
  mv_verified "$tmp" "$dest" "$expected"
}

download_asset() {
  local dest="$1" expected="$2" urls="$3" url tmp
  if ! command -v curl >/dev/null 2>&1; then
    echo "  ERROR: curl is required for download" >&2
    return 1
  fi
  tmp="$dest.download"
  mkdir -p "$(dirname "$dest")"
  for url in $urls; do
    echo "Downloading: $url"
    if curl -fsSL --retry 2 --connect-timeout 20 -o "$tmp" "$url"; then
      if mv_verified "$tmp" "$dest" "$expected"; then
        return 0
      fi
    else
      echo "  download failed: $url"
      rm -f "$tmp"
    fi
  done
  return 1
}

DEFAULT_MODEL="$(sed -nE 's/.*"defaultModel"[[:space:]]*:[[:space:]]*"([^"]+)".*/\1/p' "$LOCK" | head -n 1)"
FAILED=0
DOWNLOAD_FAILED=0
MISSING_MODELS=""
OK_COUNT=0
MISSING_MODEL_COUNT=0

while IFS= read -r line; do
  case "$line" in
    *'"path"'*)
      path="$(json_field "$line" path)"
      [ -n "$path" ] || continue
      expected="$(json_field "$line" sha256)"
      kind="$(json_field "$line" kind)"
      required="$(json_bool "$line" required)"
      license_name="$(json_field "$line" license)"
      source_text="$(json_field "$line" source)"
      urls="$(printf '%s\n' "$line" | sed -nE 's/.*"urls"[[:space:]]*:[[:space:]]*\[([^]]*)\].*/\1/p' | grep -oE 'https://[^"]+' || true)"
      dest="$ROOT/$path"

      if [ -f "$dest" ]; then
        actual="$(sha256_of "$dest")"
        if [ "$actual" = "$expected" ]; then
          echo "[OK]      $path"
          OK_COUNT=$((OK_COUNT + 1))
        else
          echo "[FAIL]    $path (SHA256 mismatch)"
          echo "          expected: $expected"
          echo "          actual:   $actual"
          FAILED=1
        fi
        continue
      fi

      if [ "$VERIFY_ONLY" -eq 0 ] && [ -n "$SOURCE_DIR" ]; then
        if copy_from_source "$dest" "$expected"; then
          echo "[COPIED]  $path"
          OK_COUNT=$((OK_COUNT + 1))
          continue
        fi
      fi

      if [ "$VERIFY_ONLY" -eq 0 ] && [ "$kind" = "aar" ] && [ -n "$urls" ]; then
        if download_asset "$dest" "$expected" "$urls"; then
          echo "[FETCHED] $path"
          OK_COUNT=$((OK_COUNT + 1))
          continue
        fi
        echo "[FAIL]    $path (download failed)"
        DOWNLOAD_FAILED=1
        FAILED=1
        continue
      fi

      echo "[MISSING] $path"
      echo "          kind=$kind required=$required license=$license_name"
      if [ -n "$source_text" ]; then echo "          source=$source_text"; fi
      if [ "$required" = "true" ]; then
        FAILED=1
      fi
      if [ "$kind" = "model" ]; then
        MISSING_MODEL_COUNT=$((MISSING_MODEL_COUNT + 1))
        MISSING_MODELS="${MISSING_MODELS}${path}"$'\n'
        if [ "$REQUIRE_MODELS" -eq 1 ] && [ "$path" = "$DEFAULT_MODEL" ]; then
          echo "          required by --require-models"
          FAILED=1
        fi
      fi
      ;;
  esac
done < "$LOCK"

if [ "$VERIFY_ONLY" -eq 0 ] && [ -n "$SOURCE_DIR" ] && [ -d "$SOURCE_DIR/test" ]; then
  test_dst="$ROOT/app/src/main/assets/test"
  mkdir -p "$test_dst"
  copied=0
  for img in "$SOURCE_DIR"/test/*.jpg; do
    [ -f "$img" ] || continue
    cp -f "$img" "$test_dst/"
    copied=$((copied + 1))
  done
  if [ "$copied" -gt 0 ]; then
    echo "[COPIED]  $copied test image(s) -> app/src/main/assets/test/"
  fi
fi

echo ""
if [ "$MISSING_MODEL_COUNT" -gt 0 ]; then
  echo "Missing model file(s):"
  printf '%s' "$MISSING_MODELS" | sed 's/^/  - /'
  echo ""
  echo "Models are not redistributed in this repository."
  echo "Obtain them from the original sources, then run:"
  echo "  bash scripts/fetch_assets.sh --source-dir /path/to/hazard-assets"
  echo "The app can still build without models, but inference will fail at runtime."
fi

if [ "$DOWNLOAD_FAILED" -ne 0 ]; then
  echo "ERROR: one or more downloads failed."
  exit 3
fi
if [ "$FAILED" -ne 0 ]; then
  echo "ERROR: required assets are missing or failed verification."
  exit 2
fi
echo "All checked assets are ready."
exit 0
