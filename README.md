# Retrieve

**On-device lecture search for Android.** Retrieve makes lecture slides, PDFs and recordings
searchable on the phone, so a student can type what they remember and land on the right slide or the
exact word in a recording. Nothing leaves the device: the release app has no internet permission at all.

**Stack:** Kotlin · Jetpack Compose · C++17 (JNI) · PyTorch · LiteRT · Whisper · Media3 · Gemma 3 1B · ML Kit · Room · WorkManager

[Website](https://retrieve-cs9.pages.dev) · [Privacy policy](https://retrieve-cs9.pages.dev/privacy) · Google Play (closed testing)

<a href="https://mideyy7.github.io/assets/retrieve-demo.mp4">
  <img src="docs/demo/retrieve-demo-poster.jpg" alt="Watch the 45-second Retrieve demo" width="720">
</a>

*▶ [Watch the 45-second demo](https://mideyy7.github.io/assets/retrieve-demo.mp4): the release build on a
Galaxy Tab A7 with MIT OpenCourseWare 6.0001 material. It shows search by meaning (121 ms), the matching
slide with the search words highlighted, a jump to 37:02 in a lecture, a filtered search (2 ms), and Ask.*

## Highlights

- **A C++ search engine called from Kotlin over JNI**: an inverted index with positional postings, BM25
  ranking, and a query language with a hand-written lexer, parser and planner. The planner makes the
  median query **about 21× faster** than naive execution (8.9 µs vs 171 µs), and both return
  bit-identical results on 1,000 random queries.
- **An embedding model distilled to fit on a phone**: I trained a 3-layer student from all-MiniLM-L6-v2
  in PyTorch and quantised it to int8. It went from **90.1 MB to 11.2 MB** and runs **3× faster** on the
  device (270 ms to 89 ms), with no measurable loss in recall.
- **Hybrid retrieval**: BM25 and meaning-based results are merged with reciprocal rank fusion. That
  gives the best recall@5 of any method I measured (86.8%).
- **Ask**: answers questions with Gemma 3 1B running on the device and cites the exact slide or
  recording moment. Every citation is checked against the passages the model was given, and questions
  the material doesn't cover get "Not in your materials" (8 of 8 off-topic questions refused).
- **Recordings with a synced transcript**: import an audio file and Whisper turns it into words on the
  phone. You can press play straight away: each word is highlighted as it's said, tapping one jumps to
  it, and skipping ahead moves transcription there first.
- **Recite, an open-source library**: the synced transcript is a [separate Kotlin library](recite/README.md)
  for any Media3 player, with its own tests, API check and sample app.
- **Built for real phones**: image-only pages are read with on-device OCR, and indexing runs as a
  resumable foreground job. The 584 MB language model ships as an on-demand Play AI pack, so it isn't
  part of the app's own download.

## How it works

```mermaid
flowchart LR
  subgraph Import
    PDF[PDF / slides] --> X[Text per page<br/>ML Kit OCR fallback]
    VTT[.vtt captions] --> T[~30 s chunks with word times]
    AUD[Recording] --> W[Whisper, 30 s at a time<br/>part being played first] --> T
    X --> C[Chunks in Room<br/>module · week · page / time]
    T --> C
  end
  C --> IDX[C++ inverted index]
  C --> EMB[Embeddings<br/>int8 student, LiteRT]

  Q[Query] --> P[Lexer → parser → planner<br/>C++ via JNI]
  P --> IDX --> K[BM25 top-k]
  Q --> QE[Query embedding] --> S[Cosine top-k]
  EMB --> S
  K --> F[Reciprocal rank fusion]
  S --> F
  F --> R[Slide page or exact word<br/>in the recording]
  F --> A[Ask: Gemma 3 1B<br/>answer with checked citations]
```

The heavy work happens once, at import time. A search only touches the prepared index and embeddings.

| Directory | Contents |
| --- | --- |
| `app/` | Kotlin and Compose UI, Room, background import, LiteRT embedding runner, LiteRT-LM answering, rank fusion |
| `speech/` | Whisper (whisper.cpp) over JNI, audio decoding, word times |
| `recite-core/`, `recite-media3/`, `recite-compose/` | [Recite](recite/README.md), the synced-transcript library, and `recite-sample/` |
| `native/` | C++17 tokenizer, index, BM25, query lexer, parser, planner and executor, JNI bridge, desktop CLI |
| `ml/` | Test set, distillation, LiteRT export, int8 quantisation, one evaluation harness for every method |
| `web/` | Landing page (Cloudflare Pages) |

## Query language

```
module:COMP26120 week:4..6 "amortised" NOT tutorial
```

Plain words work like any search box. `module:`, `week:` (single weeks or ranges) and `type:` filter
results, `"quotes"` match a phrase, and `AND`, `OR`, `NOT` and parentheses combine terms. The planner
applies filters first and looks up the rarest terms first, the same idea a database query planner uses.
The full grammar is in [docs/query-language.md](docs/query-language.md).

## Results

Each number below comes from a CSV in [`docs/results/`](docs/results/), and
[docs/results/README.md](docs/results/README.md) gives the command that produced each one. On-device
figures are CPU-only medians on a Galaxy Tab A7 (Snapdragon 662, 3 GB RAM).

**Retrieval quality**: 121 held-out questions (101 answered by a slide, 20 by a moment in a recording),
all scored with the same harness. The 95% confidence intervals come from 10,000 bootstrap resamples.

| Method | Recall@5 | MRR@10 |
| --- | --- | --- |
| BM25 (C++ engine) | 0.835 [0.769, 0.901] | 0.676 |
| Meaning search (student, int8) | 0.826 [0.760, 0.893] | 0.649 |
| **Hybrid (shipped)** | **0.868** [0.810, 0.926] | 0.683 |

**Distillation and quantisation**

| Model | Parameters | Size | Latency on the tablet |
| --- | --- | --- | --- |
| Teacher (all-MiniLM-L6-v2) | 22.6 M | 90.1 MB | 269.9 ms |
| **Student, int8 (shipped)** | 10.4 M | **11.2 MB** | **88.6 ms** |

The student keeps teacher layers 0, 3 and 5 and a vocabulary pruned from 30,522 to 13,164 tokens.
Its agreement with the teacher's embeddings rose from 0.558 to 0.915 cosine similarity during
distillation. The LiteRT export matches PyTorch to within 1.7e-7.

## Building

Requirements: Android Studio with the NDK and CMake 3.22 or newer, JDK 21, and an arm64 device running
Android 10 or later. The ML pipeline needs Python 3.11.

```sh
scripts/install_speech_model.sh        # Whisper tiny.en (32 MB), needed to import audio
./gradlew :app:installDebug            # app and native libraries
./gradlew testDebugUnitTest :recite-core:test   # JVM and Robolectric UI tests

# C++ engine on the desktop (tests also pass under ASan and UBSan)
cmake -S native -B native/build && cmake --build native/build && ctest --test-dir native/build

# ML pipeline
pip install -r ml/requirements.txt
python ml/distill.py --name student-l3 --layers 0,3,5
python ml/quantize.py --name student-l3
python ml/eval.py --method hybrid --model models/student-l3/model_int8.tflite --split test
```

Model files aren't committed. Without the embedding model the app still builds and searches by keyword
only; without the speech model it still imports PDFs and captions. The lecture slides used for evaluation are
university copyright, so they aren't in the repo either, but the labelled questions are
([`ml/data/questions.json`](ml/data/questions.json)).

## Design decisions

- **Privacy enforced by the OS**: there's no account, no server and no analytics. The network
  permissions ML Kit adds are removed in the manifest.
- **Captions first, audio when you have it**: caption files still import in seconds and cost no battery.
  An earlier version stopped there. Whisper earned its place once a transcript could follow the audio
  word by word, so recordings without captions work too, and captions can be given their audio later.
  Then the caption text stays as it was and only the word times change.
- **One word at a time, cheaply**: the current word is read only while drawing, so a new word recomposes
  nothing, even in an hour-long transcript.
- **Measured honestly**: one harness scores every method, the test split is frozen, and thresholds
  are tuned only on the dev split. Results come with confidence intervals, and I don't claim gains
  that aren't statistically significant.

## Credits

[Whisper](https://github.com/openai/whisper) and [whisper.cpp](https://github.com/ggml-org/whisper.cpp) (MIT),
[all-MiniLM-L6-v2](https://huggingface.co/sentence-transformers/all-MiniLM-L6-v2) (Apache 2.0), Gemma 3 1B
(Gemma terms of use), [LiteRT](https://ai.google.dev/edge/litert), [ML Kit](https://developers.google.com/ml-kit),
[PdfBox-Android](https://github.com/TomRoush/PdfBox-Android), [GoogleTest](https://github.com/google/googletest).
