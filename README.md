# worldmap

A live 3D world map in the browser, fed by an Arbor server mod. First slice; see docs/FORMAT.md and docs/STRATA.md.

![A synthetic hilly test world: 289 chunks drawn in the viewer, with live player markers](docs/media/overview.png)

- `tools/mca2tiles`: region files -> tiles + manifest. `python3 tools/mca2tiles WORLD OUT [--mode full|surface|heightmap]`
- `tools/synth_world.py OUTDIR [halfwidth]`: a synthetic hilly test world.
- `tools/devserver.py --data OUT --port 25708 [--fake-players]`: serves `viewer/`, tiles and a fake SSE stream.
- `tools/shot.cjs URL out.png`: headless screenshot (export `PLAYWRIGHT_DIR` to your playwright module).
- `viewer/`: WebGL2 viewer. Params: `data`, `dim`, `at=x,z`, `dist`, `r`, `max`, `events`.
- `mod/`: Arbor server mod (compileOnly against the Arbor API jar; `-ParborApi=...`). Off by default; policy `worldmap`.

## Install

The mod requires Arbor 0.8.0 or later; the tools need Python 3 (standard library only).

1. Download `worldmap-0.2.0.tar.gz` from the release: it holds `tools/` and `viewer/`. Run `mca2tiles` on a **copy** of the world, then `devserver.py --data OUT` to look at the tiles in a browser (or serve `viewer/` and the tiles yourself).
2. Optional, first slice: put `arbor-worldmap-0.2.0.jar` in the Arbor mods folder. It is off by default: set `enabled=true` in its config (bind 127.0.0.1, port 8123) to have the server serve tiles from `worldmap-data/` and live player markers. It writes nothing to the world; removing the jar leaves only `worldmap-data/`, which you can delete.

Build the jar: `./gradlew -p mod jar -ParborDir=<Arbor checkout>` (JDK 25; builds `mod/build/libs/arbor-worldmap.jar`). Checks: `python3 -m pytest tests` (needs numpy).

Live tiles (Arbor 0.8.0 or later): with the mod enabled, `/worldmap snapshot [radius]` (permission 2) writes a 16 x 16 PNG per loaded chunk within `radius` (default 8, at most 16) of each player to `worldmap-data/live/<dimension>/<cx>/<cz>.png`, read in one `Server.chunkSurface` call per chunk (never loads a chunk), coloured with the same table as `mca2tiles` (`tools/gen_block_colors.py` keeps `mod/resources/block-colors.txt` in sync; the tests fail when it is stale). On Arbor 0.7.0 the command says it needs 0.8.0.

Always run mca2tiles on a copy of a world. MIT licensed.
