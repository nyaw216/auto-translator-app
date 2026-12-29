#!/usr/bin/env bash
# Mengunduh pustaka sherpa-onnx ke app/libs dan memeriksa checksum resminya.
set -euo pipefail
cd "$(dirname "$0")/../app"
mkdir -p libs && cd libs
f=sherpa-onnx-static-link-onnxruntime-2.0.4.aar
[ -f "$f" ] || curl -fL --retry 3 -o "$f" "https://github.com/k2-fsa/sherpa-onnx/releases/download/v2.0.4/$f"
echo "0a8a733aeec4da28f0a22375606ee1c7d8b9c7125babd707a9a0d4e3a3975087  $f" | sha256sum -c
