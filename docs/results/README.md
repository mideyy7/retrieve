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

## Search latency

Galaxy Tab A7, 836 chunks, the 210 benchmark queries and 121 test questions, each timed once.

| Claim | Value | CSV | Command |
| --- | --- | --- | --- |
| Plain questions, whole search (embed, both searches, fusion, database) | median 145 ms, P99 161 ms (n = 228) | `search_latency.csv` | `scripts/search_latency.sh` |
| Query-language searches | median 25 ms, P99 40 ms (n = 103) | same | same |
| C++ keyword engine alone, called from Kotlin | median 3.4 ms, P99 22 ms (n = 330) | same | same |

## Recordings

Galaxy Tab A7. Transcribed with Whisper tiny.en from an import with nothing else running, until every
section can be searched. All from one 2:37 recording.

| Claim | Value | CSV | Command |
| --- | --- | --- | --- |
| Transcription speed | 1.5× real time (2:37 recording) | `recordings_device.csv`, `times_real_time` | `scripts/recording_bench.sh <recordings>` |
| Peak memory while transcribing it | 293 MB | `peak_pss_mb` | same |
| Memory with a 1-hour recording | to be measured | `peak_pss_mb` | same, with a 1-hour file and `LISTEN=false` |
| Word to playback | median 174 ms, max 293 ms (21 jumps) | `jump_median_ms`, `jump_max_ms` | same |
| First captions after importing | 18.8 s | `first_caption_s` | same |
| Captions ahead of playback, playing from the start straight away | median 16 s ahead; at worst 8 s behind | `lead_median_s`, `lead_min_s` | same |
| Recompositions when the word changes | 0, over 20 words | (test) | `./gradlew :recite-compose:testDebugUnitTest` (`ReciteTranscriptTest`) |
| Word time error | to be measured | `sync_error.csv` | `scripts/sync_error.py <words.tsv> <labels.txt>` |

For word time error, label about 200 words from 5 recordings by ear. Word to playback runs until the
player's clock moves again, and leaves out the speaker's own delay. Captions fall behind near the start
because the tablet needs about 20 s for each 30 s stretch while it is also playing.

## Caveats

- Q&A v2 was designed after reading v1's answers (looking at the types of failure, not tuning per
  question), so 16 of 30 is a second run on the same 30 questions, not a fresh held-out result. Both
  runs are kept.
- The Q&A answers were judged by an LLM (Claude), each against the full text of the passages the model
  was given. The reason for each judgement is in the row's `notes` column.
- The lecture corpus isn't in the repo because it's university copyright. The questions and labels
  are, keyed by document SHA-256 and page or time range, so the evaluation can be reproduced against
  the same files.
