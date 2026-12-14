# Changelog

## Unreleased

- A Gradle wrapper (the README's `./gradlew -p mod jar` now works), the Gradle cache is no longer tracked, and a `check` workflow is run by localci (mod jar + the tile format tests in a throwaway venv; `python3 tests/test_roundtrip.py` also runs them without pytest).

## 0.1.0 (2026-12-13)

- First release, a first slice. Requires Arbor 0.7.0 for the mod.
- `tools/mca2tiles` (region files to tiles and a manifest), `tools/synth_world.py` (a synthetic test world), `tools/devserver.py` (serves the viewer and tiles, with a fake player stream), `viewer/` (WebGL2 3D map).
- `mod/`: an Arbor server mod that serves the tiles and live player markers over HTTP; off by default (`enabled=false`), with the server policy `worldmap` as a kill switch. It reads no chunks from the running server yet (see `ChunkSource`).
