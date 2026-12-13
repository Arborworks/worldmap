# Switching the viewer to Strata

The viewer currently uses a minimal WebGL2 backend (`viewer/viewer.js` class `Backend`). Strata was not used because:
1. `emcc` is not on PATH in this environment (emsdk at /root/emsdk is not activated; build-kit.sh wants emcc 6.0.11).
2. Strata web builds are app-specific; there is no generic "load meshes from JS" wasm viewer yet. It needs a small C++ scene
   plus a JS bridge, linked against `libstrata.a` (e.g. /root/strata-wt-kit/build-web).

The seam: `viewer/tiles.js` produces backend-neutral meshes `{positions, colors, normals, indices, origin}` with no GL code.
Mapping: chunk mesh -> `strata_add_mesh` with vertex colours; LOD tile -> `strata_set_terrain`; players -> instanced meshes + HTML labels
(unchanged). Replace `Backend` with a class exposing the same add/remove/draw calls.
