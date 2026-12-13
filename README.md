# worldmap

A live 3D world map in the browser, fed by an Arbor server mod. First slice; see docs/FORMAT.md and docs/STRATA.md.

![A synthetic hilly test world: 289 chunks drawn in the viewer, with live player markers](docs/media/overview.png)

- `tools/mca2tiles`: region files -> tiles + manifest. `python3 tools/mca2tiles WORLD OUT [--mode full|surface|heightmap]`
- `tools/synth_world.py OUTDIR [halfwidth]`: a synthetic hilly test world.
- `tools/devserver.py --data OUT --port 25708 [--fake-players]`: serves `viewer/`, tiles and a fake SSE stream.
- `tools/shot.cjs URL out.png`: headless screenshot (export `PLAYWRIGHT_DIR` to your playwright module).
- `viewer/`: WebGL2 viewer. Params: `data`, `dim`, `at=x,z`, `dist`, `r`, `max`, `events`.
- `mod/`: Arbor server mod (compileOnly against the Arbor API jar; `-ParborApi=...`). Off by default; policy `worldmap`.

Always run mca2tiles on a copy of a world. MIT licensed.
