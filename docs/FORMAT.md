# worldmap data format (version 1)

All integers little-endian. Tiles are served raw (HTTP gzip optional; ~3.7 KB raw / 1.2 KB gz per busy chunk).

## URL scheme
- `/data/manifest.json`  top level: `format` (`"worldmap"`), `version`, `mode`, `lodStep`, `generated` (Unix seconds), `dimensions`, `stats`.
  `dimensions` maps `<dim>` to `id`, `yMin`, `chunks` `[cx,cz,bytes,crc32]`, `lod` `[rx,rz,bytes,crc32]`, and (when it has chunks) `bounds` `[x0,z0,x1,z1]` and `center` `[x,z]` in blocks.
  `<dim>` is the short name (`overworld`, `the_nether`, `the_end`); `id` is the full one (`minecraft:overworld`).
- `/data/tiles/<dim>/<cx>/<cz>.bin`  chunk tile (WMT1)
- `/data/lod/<dim>/<rx>/<rz>.bin`    heightmap LOD tile (WML1), one per 512x512 region
- `/events`                          Server-Sent Events

## Chunk tile WMT1
Header 28 bytes `<4sBBHiihHII`: magic `WMT1`, version (1), flags (bit0 hasWater, bit1 surface-only),
paletteCount u16, cx i32, cz i32, ybase i16, ny u16, opaqueQuads u32, waterQuads u32.
Then palette (paletteCount x RGBA u8), then quads, 12 bytes each `<BBHHHHH`:
face (axis*2+plus; axes x,y,z), colourIdx, plane, u0, v0, w, h (u,v = the two remaining axes ascending; chunk-local, y relative to ybase).
Opaque quads first, then water quads (translucent, drawn second). Greedy-meshed, hidden faces culled, 1-block neighbour padding.

## LOD tile WML1
Header 20 bytes `<4sBBHiihH`: magic `WML1`, version, step (blocks per sample), size (samples per side), rx, rz, hMin i16, paletteCount.
Then palette RGBA, then u16 heights (0 = no data, else h-hMin+1; rows by z then x), then u8 colour index per sample.
Tree canopies/logs are skipped so the LOD shows ground.

## Live tiles
`/data/live/<dim with ':' as '_'>/<cx>/<cz>.png`: 16 x 16 RGBA PNG of a loaded chunk's top blocks (the `MOTION_BLOCKING` heightmap, so plants are skipped; air columns are transparent), one pixel per block, pixel (x, z) = block column (x, z) of the chunk. Colours are `tools/mca2tiles/colors.py` (water unshaded); a column higher than its northern neighbour is 10% brighter, lower 10% darker (the chunk's northernmost row, z = 0, is never shaded). Written by `/worldmap snapshot`; a `chunk` event follows each write.

## SSE events (JSON data)
- `hello` `{v:1}`
- `players` `{players:[{id,name,x,y,z,yaw}]}` (about 2 Hz)
- `chunk` `{dim,cx,cz,v}` refetch that tile; `v` is an optional cache-busting value (the mod does not send it)
- `block` `{dim,x,y,z,block}` (optional fast path; reserved: the mod does not send it and the viewer ignores it)
- `policy` `{worldmap:"off"|...}` viewer blanks itself on `off` (the mod does not send it: it cannot read the policy in Arbor 0.8.0)

## Privacy
Off by default: mod config `enabled=false` is the real switch. The server policy `worldmap=off` does not stop the mod, which cannot read it in Arbor 0.8.0. Modes: full, surface (top N blocks),
heightmap (LOD only). Ores are coloured as stone (no x-ray); block entities and containers are never exported. Binds 127.0.0.1 unless configured.
