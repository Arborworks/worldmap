# worldmap

A live 3D world map in the browser, fed by an Arbor server mod. First slice; see docs/FORMAT.md and docs/STRATA.md.

![A synthetic hilly test world: 289 chunks drawn in the viewer, with live player markers](docs/media/overview.png)

- `tools/mca2tiles`: region files -> tiles + manifest. `python3 tools/mca2tiles WORLD OUT [--mode full|surface|heightmap]`
- `tools/synth_world.py OUTDIR [halfwidth]`: a synthetic hilly test world.
- `tools/devserver.py --data OUT --port 25708 [--fake-players]`: serves `viewer/`, tiles and a fake SSE stream.
- `tools/shot.cjs URL out.png`: headless screenshot (export `PLAYWRIGHT_DIR` to your playwright module).
- `viewer/`: WebGL2 viewer. Params: `data`, `dim`, `at=x,z`, `dist`, `r`, `max`, `events`.
- `mod/`: Arbor server mod (compileOnly against the Arbor API jar; `-ParborApi=...`). Off by default.

## Install

The mod requires Arbor 0.8.0 or later; `mca2tiles` and `synth_world.py` need Python 3 with `numpy` (`devserver.py` needs only the standard library).

1. Download `worldmap-0.2.0.tar.gz` from the release: it holds `tools/` and `viewer/`. Run `mca2tiles` on a **copy** of the world, then `devserver.py --data OUT` to look at the tiles in a browser (or serve `viewer/` and the tiles yourself).
2. Optional, first slice: put `arbor-worldmap-0.2.0.jar` in the Arbor mods folder. It is off by default: set `enabled=true` in its config (bind 127.0.0.1, port 8123) to have the server serve tiles from `worldmap-data/` (config `data-dir`) and live player markers. The mod answers only `/data/` and `/events`, not the viewer page: serve `viewer/` from the same address, for example with a reverse proxy in front of both. It writes nothing to the world; removing the jar leaves only `worldmap-data/`, which you can delete.

Build the jar: `./gradlew -p mod jar -ParborDir=<Arbor checkout>` (JDK 25; builds `mod/build/libs/arbor-worldmap.jar`). Checks: `python3 -m pytest tests` (needs pytest and numpy) and `./gradlew -p mod check -ParborDir=<Arbor checkout>`. Give `-ParborDir` an absolute path: a relative one starts from `mod/`.

Live tiles (Arbor 0.8.0 or later): with the mod enabled, `/worldmap snapshot [radius]` (permission 2) writes a 16 x 16 PNG per loaded chunk within `radius` (default 8, at most 16) of each player, looking at no more than 1500 chunks per command, to `worldmap-data/live/<dimension>/<cx>/<cz>.png`, read in one `Server.chunkSurface` call per chunk (never loads a chunk), coloured with the same table as `mca2tiles` (`tools/gen_block_colors.py` keeps `mod/resources/block-colors.txt` in sync; the tests fail when it is stale). On Arbor 0.7.0 the command says it needs 0.8.0.

## Privacy and security (read before turning it on)

The map is a plain web server inside the game server, with **no login**. Anyone who can reach its address sees everything it serves.

- **Address.** `bind` defaults to `127.0.0.1` (only this machine). If you set anything else the mod logs a warning. To share the map, put a reverse proxy with a login in front of it and keep `bind` on loopback.
- **What is shown.** `mode` (default `heightmap`) decides what tiles are served: `heightmap` serves only the coarse level-of-detail tiles, never voxel tiles (even when they are in the data folder); `surface` and `full` also serve the `tiles/` voxel data, so underground rooms and bases in it become visible. Ores are drawn as stone and block entities (chests, signs) are never exported. Live tiles hold only the top surface of loaded chunks.
- **Players.** Live markers show every online player's name, position and height, in real time. Arbor 0.8.0 cannot tell the mod whether a player is a spectator or invisible, so those players are shown too. Config: `show-players=false` shows nobody; `hide-players=Name1,Name2` (names or UUIDs) hides those players.
- **Limits.** GET only; at most 64 requests at once (503 beyond), at most 16 event streams, tile files above 8 MiB and any path that leaves the data folder (including through a symlink) are refused. A browser that stops reading its event stream is dropped, so it cannot slow the game down.
- **Not covered.** There is no rate limit per address and no TLS; use a reverse proxy for either. The server policy `worldmap=off` is advice for Arbor client mods: the server mod cannot read it in Arbor 0.8.0, so `enabled=false` is the real switch.
- **Disk.** `worldmap-data/live/` grows by one small PNG per chunk ever snapshotted (about 1 KiB each); delete the folder to reset it. A full disk makes `/worldmap snapshot` report a failure and never leaves a half-written tile (tiles are written to a temporary file and moved in).

Always run mca2tiles on a copy of a world. MIT licensed.
