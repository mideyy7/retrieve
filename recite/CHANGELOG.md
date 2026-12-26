# Changelog

Recite follows [semantic versioning](https://semver.org). Until 1.0, a minor version may change the
API; the change is listed here.

## 0.1.0 (unreleased)

First version.

- `recite-core`: `Word`, `Transcript` with a fast word-at-a-time lookup, and `TranscriptChunk.join`
  for speech models that work on overlapping stretches of audio.
- `recite-media3`: `ReciteState`, which follows any Media3 `Player`.
- `recite-compose`: `rememberReciteState` and `ReciteTranscript`.
