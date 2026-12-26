#!/usr/bin/env bash
# Times recordings on the connected device -> docs/results/recordings_device.csv
#
# For each one: transcription speed, peak memory, how fast playback jumps to a word, and how far
# captions stay ahead when it is played straight after importing. Also saves the time of every word
# to build/recordings/, for scripts/sync_error.py.
#
# Use a real device: an emulator runs on this computer's processor. Turn on airplane mode, charge it,
# and close other apps. Never uninstalls the app. Prereq: scripts/install_speech_model.sh
#
# Usage: scripts/recording_bench.sh recording.ogg [more recordings]
#
# Every recording is transcribed twice, the second time while it plays. For a long one, where only
# speed and memory matter, set LISTEN=false to skip the second.
set -euo pipefail
[[ $# -gt 0 ]] || { sed -n '2,15p' "$0"; exit 1; }
ADB="${ADB:-$HOME/Library/Android/sdk/platform-tools/adb}"
APP=com.mideyy7.retrieve.debug
TMP=/data/local/tmp/retrieve-recordings
ROOT="$(cd "$(dirname "$0")/.." && pwd)"

if [[ $("$ADB" shell getprop ro.kernel.qemu | tr -d '\r') == 1 && -z ${ALLOW_EMULATOR:-} ]]; then
    echo "This is an emulator, so the figures would describe this computer. Set ALLOW_EMULATOR=1 to try the script." >&2
    exit 1
fi
(cd "$ROOT" && ./gradlew -q installDebug installDebugAndroidTest)
"$ADB" shell "rm -rf $TMP && mkdir -p $TMP && run-as $APP sh -c 'rm -rf files/recordings && mkdir -p files/recordings'"
for f in "$@"; do "$ADB" push -q "$f" "$TMP/"; done
"$ADB" shell "chmod -R a+rX $TMP && run-as $APP cp -r $TMP/. files/recordings && rm -rf $TMP"

out=$("$ADB" shell am instrument -w -r -e class com.mideyy7.retrieve.recordings.RecordingBenchTest -e recordingBench true -e listen "${LISTEN:-true}" \
      "$APP.test/androidx.test.runner.AndroidJUnitRunner")
grep -qE '^OK \(1 test' <<<"$out" || { echo "$out" | tail -30; exit 1; }

rm -rf "$ROOT/build/recordings" && mkdir -p "$ROOT/build/recordings"
"$ADB" exec-out run-as $APP tar -c -C files/recordings . | tar -x -C "$ROOT/build/recordings" --include '*.tsv' --include '*.jsonl'
"$ADB" shell run-as $APP rm -rf files/recordings
[[ -z ${ALLOW_EMULATOR:-} ]] || { cat "$ROOT/build/recordings/results.jsonl"; echo "Emulator: not saved to docs/results."; exit 0; }
python3 - "$ROOT" "$(git -C "$ROOT" rev-parse --short HEAD)" <<'EOF'
import csv, datetime, json, os, sys
root, commit = sys.argv[1:]
out = os.path.join(root, "docs/results/recordings_device.csv")
cols = ["date", "git_commit", "device", "android", "recording", "audio_s", "transcribe_s", "times_real_time", "peak_pss_mb",
        "jump_median_ms", "jump_max_ms", "first_caption_s", "lead_min_s", "lead_median_s", "script"]
new = not os.path.exists(out)
with open(out, "a", newline="") as f:
    w = csv.DictWriter(f, cols)
    if new: w.writeheader()
    for line in open(os.path.join(root, "build/recordings/results.jsonl")):
        r = json.loads(line)
        w.writerow({**r, "date": datetime.date.today().isoformat(), "git_commit": commit, "script": "scripts/recording_bench.sh"})
        print(f"{r['recording']}: {r['times_real_time']:.1f}x real time, jump {r['jump_median_ms']} ms, "
              f"{r['peak_pss_mb']} MB" + (f", captions at worst {r['lead_min_s']:+.1f} s from playback" if "lead_min_s" in r else ""))
EOF
