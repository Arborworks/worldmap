# Changelog

## 0.1.0 (2026-12-13)

- First release, a first slice. Requires Arbor 0.7.0 for the mod.
- `tools/mca2tiles` (region files to tiles and a manifest), `tools/synth_world.py` (a synthetic test world), `tools/devserver.py` (serves the viewer and tiles, with a fake player stream), `viewer/` (WebGL2 3D map).
- `mod/`: an Arbor server mod that serves the tiles and live player markers over HTTP; off by default (`enabled=false`), with the server policy `worldmap` as a kill switch. It reads no chunks from the running server yet (see `ChunkSource`).
