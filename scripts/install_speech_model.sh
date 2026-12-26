#!/usr/bin/env bash
# Puts the speech model (Whisper tiny.en, 5-bit, 32 MB, MIT licence) into the app. It ships inside
# the base APK so recordings can be transcribed with no internet. Checks its SHA-256.
set -euo pipefail
cd "$(dirname "$0")/.."
NAME=ggml-tiny.en-q5_1.bin
DST=speech/src/main/assets/speech/$NAME
WANT=c77c5766f1cef09b6b7d47f21b546cbddd4157886b3b5d6d4f709e91e66c7c2b
if [[ ! -f $DST ]]; then
    mkdir -p "$(dirname "$DST")"
    if [[ $# -gt 0 ]]; then cp "$1" "$DST.part"; else
        curl -fL --progress-bar -o "$DST.part" "https://huggingface.co/ggerganov/whisper.cpp/resolve/5359861c739e955e79d9a303bcbc70fb988958b1/$NAME"
    fi
    mv "$DST.part" "$DST"
fi
GOT=$(shasum -a 256 "$DST" | cut -d' ' -f1)
[[ $GOT == "$WANT" ]] || { rm -f "$DST"; echo "sha256 mismatch: $GOT, expected $WANT" >&2; exit 1; }
echo "installed $DST"
