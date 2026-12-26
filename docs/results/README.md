# Results

Every headline number in the project README comes from a row in a CSV in this folder. Each row was
written by the script in its `script` column, at the commit in its `git_commit` column. No number is
typed in by hand. Rows are only ever appended, so older runs stay visible.

Devices: laptop figures are from an Apple M1 (8 GB). On-device figures are from a Galaxy Tab A7
(SM-T505N, Snapdragon 662, 3 GB RAM), and every on-device row names its device.

## Query language and planner

| Claim | Value | CSV | Command |
| --- | --- | --- | --- |
| Planned vs naive, median over 210 queries × 101 runs | 8.9 µs vs 171 µs (~21×) | `planner.csv` (one row per query: `planned_us`, `naive_us`, `speedup`) | `python3 scripts/planner_bench.py --runs 101` |
| Planned and naive give identical results | 1,000 random queries, bit-identical | (test) | `ctest --test-dir native/build` (`retrieve_cli equiv`) |

## Distillation and quantisation

| Claim | Value | CSV | Command |
| --- | --- | --- | --- |
| Teacher parameters | 22.6 M (22,565,376) | `embed_latency_laptop.csv`, column `params` | `python ml/baseline.py --model teacher` |
| Student parameters | 10.4 M (10,429,056) | `embed_latency_laptop.csv`, column `params` | `python ml/baseline.py --model ml/checkpoints/student-l3` |
| int8 model size | 11.2 MB (from 42.0 MB fp32) | `quantize.csv` | `python ml/quantize.py --name student-l3` |
| Recall@5 (test, n = 121) | 82.6% student int8, 86.8% hybrid | `recall.csv` | `python ml/eval.py --split test` |
| Latency on the tablet (median, CPU) | 269.9 ms teacher → 88.6 ms student int8 | `embed_latency_device.csv` | `scripts/device_embed_bench.sh` |
| Confidence intervals | e.g. hybrid − BM25 +0.033 [−0.017, +0.083] | `recall_ci.csv` | `python ml/significance.py` |

## Other results

| Claim | Value | CSV | Command |
| --- | --- | --- | --- |
| Hybrid vs BM25 recall@5 (test) | 83.5% → 86.8% (not significant at n = 121) | `recall.csv`, `recall_ci.csv` | `python ml/eval.py`, `python ml/significance.py` |
| Hiding weak meaning-only matches | recall@5 0.868 → 0.860, recall@1 0.545 → 0.570 (test); dev unchanged | `weak_filter.csv` | `python ml/weak_filter.py` |
| Recordings found by timestamp | 20 recording-only test questions, recall@5 0.90 (hybrid) | `recall.csv` | `python ml/eval.py --only recordings` |
| Off-topic questions refused | 8 of 8 (test), 96% of answerable questions answered; threshold 0.4768 tuned on dev | `refusal.csv` | `python ml/refusal.py` |
| Q&A faithfulness | 16 of 30 (v2), 11 of 30 (v1) | `qa_eval_v2.csv`, `qa_eval.csv` | `scripts/qa_eval.sh`, then `python ml/qa_report.py score <csv>` |
| Ask speed (tablet, v2) | 20.3 s to first token, 4.51 tokens/s | `qa_eval_v2.csv` (`ttft_ms`, `decode_tok_s`) | same |
| Language model choice | Gemma 3 1B vs Qwen3-0.6B vs Gemma 270M | `llm_spike.csv` | `spikes/spike1_llm_device.sh` |
| Device vs laptop parity | keyword 40/40 identical; semantic top-1 100/100, top-5 96/100 | `parity.csv` | `scripts/parity_check.py`, `scripts/semantic_parity.py` |
| Indexing resumes after a force-stop | 181 of 181 chunks, no duplicates | `resume_check.csv` | `scripts/resume_check.sh` |

## Recordings

These need a real device, or labels made by ear, and haven't been measured yet. An emulator runs on the
laptop's processor, so its figures aren't used.

| Claim | Value | CSV | Command |
| --- | --- | --- | --- |
| Transcription speed | to be measured | `recordings_device.csv`, `times_real_time` | `scripts/recording_bench.sh <recordings>` |
| Tap to playback | to be measured | `recordings_device.csv`, `jump_median_ms` | same |
| Captions ahead of playback | to be measured | `recordings_device.csv`, `lead_min_s`, `first_caption_s` | same |
| Memory with a 1-hour recording | to be measured | `recordings_device.csv`, `peak_pss_mb` | same, with a 1-hour file |
| Word time error | to be measured | `sync_error.csv` | `scripts/sync_error.py <words.tsv> <labels.txt>` |
| Recompositions when the word changes | 0, over 20 words | (test) | `./gradlew :recite-compose:testDebugUnitTest` (`ReciteTranscriptTest`) |

For word time error, label about 200 words from 5 recordings by ear. Tap to playback runs until the
player's clock moves again, and leaves out the speaker's own delay. Use openly licensed recordings.

## Caveats

- Q&A v2 was designed after reading v1's answers (looking at the types of failure, not tuning per
  question), so 16 of 30 is a second run on the same 30 questions, not a fresh held-out result. Both
  runs are kept.
- The Q&A answers were judged by an LLM (Claude), each against the full text of the passages the model
  was given. The reason for each judgement is in the row's `notes` column.
- The lecture corpus isn't in the repo because it's university copyright. The questions and labels
  are, keyed by document SHA-256 and page or time range, so the evaluation can be reproduced against
  the same files.
