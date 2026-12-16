#!/usr/bin/env bash
# Proves /worldmap snapshot on a real 26.3 server with the arbor agent: a fresh flat world, one scripted bot
# (scripts/join_bot.py in an Arbor checkout), then data/live/<dim>/<cx>/<cz>.png must exist and be a valid PNG.
# Loopback only, offline mode; the server is stopped by its own PID.
#
#   JAVA_HOME=<jdk 25> MC_SERVER_JAR=<official server.jar> ARBOR_REPO=<arbor checkout with Server.chunkSurface> \
#     ARBOR_SERVER_DIR=<empty folder> [ARBOR_PORT=25640] [WORLDMAP_PORT=8123] [ARBOR_ACCEPT_EULA=true] scripts/run-server-test.sh
#
# Build the jar first: ./gradlew -p mod jar -ParborDir=$ARBOR_REPO. An Arbor checkout between releases may report an
# older version than requires-arbor: ARBOR_TEST_REQUIRES=<that version> rewrites requires-arbor in the COPY under test only.
set -euo pipefail
HERE="$(cd "$(dirname "$0")/.." && pwd)"
: "${JAVA_HOME:?set JAVA_HOME to a JDK 25}"
: "${MC_SERVER_JAR:?set MC_SERVER_JAR to the official server jar}"
: "${ARBOR_SERVER_DIR:?set ARBOR_SERVER_DIR to the test server folder}"
: "${ARBOR_REPO:?set ARBOR_REPO to an Arbor checkout}"
ARBOR_REPO="$(cd "$ARBOR_REPO" && pwd)"
DIR="$ARBOR_SERVER_DIR"
PORT="${ARBOR_PORT:-25640}"
WPORT="${WORLDMAP_PORT:-8123}"
source "$ARBOR_REPO/scripts/test-server-lib.sh"
arbor_port_free "$PORT" || { echo "port $PORT is in use; set ARBOR_PORT" >&2; exit 1; }
arbor_port_free "$WPORT" || { echo "port $WPORT is in use; set WORLDMAP_PORT" >&2; exit 1; }
arbor_prepare_dir "$DIR" "$PORT" 1
rm -f "$DIR"/mods/*.jar
cp "$HERE/mod/build/libs/arbor-worldmap.jar" "$DIR/mods/"
if [ -n "${ARBOR_TEST_REQUIRES:-}" ]; then
  python3 -I - "$DIR/mods/arbor-worldmap.jar" "$ARBOR_TEST_REQUIRES" <<'PY'
import sys, zipfile, shutil, re
jar, ver = sys.argv[1], sys.argv[2]
tmp = jar + ".tmp"
with zipfile.ZipFile(jar) as zin, zipfile.ZipFile(tmp, "w", zipfile.ZIP_DEFLATED) as zout:
    for i in zin.infolist():
        data = zin.read(i.filename)
        if i.filename == "arbor-mod.properties":
            data = re.sub(rb"(?m)^requires-arbor=.*$", b"requires-arbor=" + ver.encode(), data)
        zout.writestr(i, data)
shutil.move(tmp, jar)
PY
fi
mkdir -p "$DIR/config"
printf 'enabled=true\nport=%s\n' "$WPORT" > "$DIR/config/arbor-worldmap.properties"
export ARBOR_AGENT="$ARBOR_REPO/build/jars/arbor-agent.jar"
cd "$DIR"
trap arbor_cleanup EXIT
start_server console.log
wait_for 'Done (' 240
python3 -I "$ARBOR_REPO/scripts/join_bot.py" "$PORT" MapBot "$(bot_stay 60)" --events > bot.log 2>&1 &
BOT_PID=$!
wait_for 'MapBot joined the game' 60
sleep 5
echo "worldmap snapshot 2" >&3
wait_for 'worldmap snapshot: [1-9][0-9]* live tiles' 60
echo "tellraw MapBot \"arbor-cue leave\"" >&3
wait "$BOT_PID" || true
stop_server
grep -E 'worldmap' console.log | head
N=$(find . -path '*live*' -name '*.png' | wc -l)
[ "$N" -ge 1 ] || { echo "no live tiles written" >&2; exit 1; }
python3 -I - $(find . -path '*live*' -name '*.png' | head -3) <<'PY'
import sys, struct
for p in sys.argv[1:]:
    d = open(p, "rb").read()
    assert d[:8] == b"\x89PNG\r\n\x1a\n", p
    w, h = struct.unpack(">II", d[16:24])
    assert (w, h) == (16, 16), (p, w, h)
print("PNG tiles ok")
PY
echo "proof: /worldmap snapshot wrote $N valid 16x16 live tiles"
echo "run-server-test: PASS"
