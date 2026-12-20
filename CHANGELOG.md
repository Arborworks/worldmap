# Changelog

## Unreleased

- **Upgrade note:** a server that shows the detailed 3D tiles must now set `mode=surface` or `mode=full`. The default, `heightmap`, shows only
  the coarse map, as documented; before, it served the 3D tiles too. The mod says so at start when it finds such tiles.
- Security: `mode=heightmap` (the default) now really hides the voxel `tiles/` folder (before, the mode was only logged); symlinks out of the data folder, NUL bytes and files above 8 MiB are refused; GET only; at most 64 concurrent requests and 16 event streams; a slow browser can no longer block the game thread (events go through a bounded queue and a stream that falls behind is dropped); a warning is logged when `bind` is not loopback.
- Fixed: player names and dimension ids are now escaped in event JSON (a backslash in a name broke the JSON).
- Privacy: new config `show-players` and `hide-players`; no marker work when nobody watches. README lists what is exposed.
- Stability: live tiles are written atomically (no half-written PNG after a crash or full disk); `/worldmap snapshot` is capped at 1500 chunks; after stop the command answers instead of failing.
- Viewer: keyboard zoom/turn/arrow-pan, a pan/orbit button for touch, wrapped HUD on phones, a clear retrying message when the server is down, bad events no longer throw.
- Checks: the Java checks now run in `gradle check` (they were never wired in); new `WorldmapServerTest`. The tile encoders, the manifest and heightmap mode of `mca2tiles` are now tested against docs/FORMAT.md.
- Docs: the README now says that `mca2tiles` and `synth_world.py` need `numpy`, and that the mod does not serve the viewer page. docs/FORMAT.md no longer calls the server policy `worldmap` a kill switch (the mod cannot read it), and describes the whole manifest and which events the mod sends.

## 0.2.0 (2026-12-15)

- Fixed: no error when a tick arrives after the server has stopped.
- Fixed: the jar had no `META-INF/services` entry, so Arbor never found the mod, and `/worldmap` was never registered (a literal-only command needs `.register()`); both found by the real-server check.
- Live tiles (requires Arbor 0.8.0; real-server check: `scripts/run-server-test.sh`): `/worldmap snapshot [radius]` writes a PNG per loaded chunk near each player using Arbor's new `Server.chunkSurface` (Arbor 0.8.0 or later; the mod still loads on 0.7.0 and says so). `BlockColors` ports the offline colour table from a generated resource (`tools/gen_block_colors.py`, checked by `tests/test_block_colors.py`). See docs/FORMAT.md, "Live tiles".
- A Gradle wrapper (the README's `./gradlew -p mod jar` now works), the Gradle cache is no longer tracked, and a `check` workflow is run by localci (mod jar + the tile format tests in a throwaway venv; `python3 tests/test_roundtrip.py` also runs them without pytest).

## 0.1.0 (2026-12-13)

- First release, a first slice. Requires Arbor 0.7.0 for the mod.
- `tools/mca2tiles` (region files to tiles and a manifest), `tools/synth_world.py` (a synthetic test world), `tools/devserver.py` (serves the viewer and tiles, with a fake player stream), `viewer/` (WebGL2 3D map).
- `mod/`: an Arbor server mod that serves the tiles and live player markers over HTTP; off by default (`enabled=false`), with the server policy `worldmap` as a kill switch. It reads no chunks from the running server yet (see `ChunkSource`).
