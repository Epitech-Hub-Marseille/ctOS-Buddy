#!/bin/sh
# Renders the web console logos to the PNGs of the app. Run it again when the logos change.
# Usage: CHROME=<path to chrome or chrome-headless-shell> scripts/render-brand.sh [path to ctOS]
set -eu

cd "$(dirname "$0")/.."
BRAND_DIR="$(cd "${1:-../ctOS}/public/brand" && pwd)"
OUTPUT_DIR="$PWD/app/src/main/res/drawable-nodpi"
CHROME="${CHROME:?set CHROME to a chrome or chrome-headless-shell binary}"

render() {
    "$CHROME" --headless --no-sandbox --hide-scrollbars --default-background-color=00000000 \
        --window-size="$3" --screenshot="$OUTPUT_DIR/$2.png" "file://$BRAND_DIR/$1.svg"
}

mkdir -p "$OUTPUT_DIR"
render ctos-wordmark ctos_wordmark 816,208
render ctos-wordmark-dark ctos_wordmark_dark 816,208
render ctos-emblem ctos_emblem 1024,1024
render ctznos-wordmark ctznos_wordmark 1128,316
render ctznos-network ctznos_network 1280,800
cp "$BRAND_DIR/ctos-icon-512.png" "$OUTPUT_DIR/ic_launcher.png"
