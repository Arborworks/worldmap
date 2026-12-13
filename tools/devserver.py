#!/usr/bin/env python3
"""Dev server: viewer/ at /, a tiles directory at /data/, and (optionally) a fake SSE stream at /events.

  python3 tools/devserver.py --data OUT_DIR --port 25708 [--fake-players]
A plain `python3 -m http.server` also works for the static part; the viewer then reports "events: offline".
"""
import argparse, functools, http.server, json, math, os, socketserver, time

HERE = os.path.dirname(os.path.abspath(__file__))


class H(http.server.SimpleHTTPRequestHandler):
    data = None; fake = False; center = (0, 0)

    def translate_path(self, path):
        p = path.split('?', 1)[0]
        if p.startswith('/data/'): return os.path.join(self.data, p[6:])
        return super().translate_path(path)

    def log_message(self, *a): pass

    def do_GET(self):
        if self.path.split('?', 1)[0] != '/events': return super().do_GET()
        self.send_response(200); self.send_header('Content-Type', 'text/event-stream'); self.send_header('Cache-Control', 'no-cache'); self.end_headers()
        w = lambda ev, d: (self.wfile.write(('event: %s\ndata: %s\n\n' % (ev, json.dumps(d))).encode()), self.wfile.flush())
        try:
            w('hello', {'version': 1, 'policy': 'on'})
            t = 0
            while True:
                if self.fake:
                    cx, cz = self.center
                    ps = [{'id': 'a1', 'name': 'Wren', 'x': cx + 40 * math.cos(t / 3), 'y': 80, 'z': cz + 40 * math.sin(t / 3), 'yaw': 0},
                          {'id': 'b2', 'name': 'Otto', 'x': cx - 30 + 6 * t % 60, 'y': 85, 'z': cz + 20, 'yaw': 90}]
                    w('players', {'players': ps})
                time.sleep(0.25); t += 0.25
        except (BrokenPipeError, ConnectionResetError): pass


class S(socketserver.ThreadingMixIn, http.server.HTTPServer):
    daemon_threads = True; allow_reuse_address = True


if __name__ == '__main__':
    ap = argparse.ArgumentParser(); ap.add_argument('--data', required=True); ap.add_argument('--port', type=int, default=25708)
    ap.add_argument('--fake-players', action='store_true'); a = ap.parse_args()
    H.data = os.path.abspath(a.data); H.fake = a.fake_players
    m = json.load(open(os.path.join(H.data, 'manifest.json'))); d = next(iter(m['dimensions'].values())); H.center = tuple(d.get('center', (0, 0)))
    h = functools.partial(H, directory=os.path.join(HERE, '..', 'viewer'))
    S(('127.0.0.1', a.port), h).serve_forever()
