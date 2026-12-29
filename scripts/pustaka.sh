#!/usr/bin/env bash
# Mengunduh pustaka sherpa-onnx ke app/libs dan memeriksa checksum resminya.
set -euo pipefail
cd "$(dirname "$0")/../app"
mkdir -p libs && cd libs
f=sherpa-onnx-2.0.4.aar
[ -f "$f" ] || curl -fL --retry 3 -o "$f" "https://github.com/k2-fsa/sherpa-onnx/releases/download/v2.0.4/$f"
echo "1a0408dd0b315e20c2f7a340476c56e5581e923f44e0dc38e9f7750640905efc  $f" | sha256sum -c
