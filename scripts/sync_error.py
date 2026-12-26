#!/usr/bin/env python3
"""How far word times are from words timed by ear -> docs/results/sync_error.csv.

Labels are tab-separated, one word per line: when it starts in seconds, then the word. That is what
Audacity's "Export Labels" writes (its end column is ignored). Label words you can hear start
clearly, spread over the recording, without looking at the app's own times first.

    python3 scripts/sync_error.py build/recordings/talk.ogg.words.tsv talk.labels.txt [more pairs]
    python3 scripts/sync_error.py --dry-run ...     (print only)
"""
import argparse
import csv
import datetime
import os
import re
import statistics
import subprocess

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
FAR_MS = 2000  # further than this from a label, it is a different occurrence of the word


def key(word):
    return re.sub(r"[^\w]", "", word.lower())


def errors(words_path, labels_path):
    with open(words_path) as f:
        words = [(int(s), key(w)) for s, _, w in (line.rstrip("\n").split("\t") for line in f)]
    found, missed = [], 0
    with open(labels_path) as f:
        for line in f:
            if not line.strip():
                continue
            cols = line.rstrip("\n").split("\t")
            at, word = float(cols[0]) * 1000, key(cols[-1])
            near = [s - at for s, w in words if w == word and abs(s - at) <= FAR_MS]
            if near:
                found.append(min(near, key=abs))
            else:
                missed += 1
    return found, missed


def summary(errs, missed):
    size = sorted(abs(e) for e in errs)
    return {
        "labelled": len(errs) + missed, "matched": len(errs), "median_ms": round(statistics.median(size)),
        "mean_ms": round(statistics.mean(size)), "p90_ms": round(size[min(len(size) - 1, int(0.9 * len(size)))]),
        "bias_ms": round(statistics.median(errs)),
    }


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("files", nargs="+", help="word times, labels, word times, labels, ...")
    ap.add_argument("--dry-run", action="store_true")
    args = ap.parse_args()
    if len(args.files) % 2:
        ap.error("give a labels file for each word times file")

    rows, all_errors, all_missed = [], [], 0
    for words, labels in zip(args.files[::2], args.files[1::2]):
        errs, missed = errors(words, labels)
        if not errs:
            raise SystemExit(f"no labelled word in {labels} matches {words}")
        rows.append({"recording": os.path.basename(words).removesuffix(".words.tsv"), **summary(errs, missed)})
        all_errors += errs
        all_missed += missed
    rows.append({"recording": "all", **summary(all_errors, all_missed)})
    for r in rows:
        print(f"{r['recording']}: median {r['median_ms']} ms, 90% within {r['p90_ms']} ms ({r['matched']} of {r['labelled']} words matched)")
    if args.dry_run:
        return

    commit = subprocess.run(["git", "-C", ROOT, "rev-parse", "--short", "HEAD"], capture_output=True, text=True, check=True).stdout.strip()
    meta = {"date": datetime.date.today().isoformat(), "git_commit": commit, "script": "scripts/sync_error.py"}
    out = os.path.join(ROOT, "docs/results/sync_error.csv")
    new = not os.path.exists(out)
    with open(out, "a", newline="") as f:
        w = csv.DictWriter(f, ["date", "git_commit", *rows[0], "script"])
        if new:
            w.writeheader()
        w.writerows({**meta, **r} for r in rows)


if __name__ == "__main__":
    main()
