"""Serve the built UI and deterministic guest-session responses for Selenium."""

import argparse
import json
from functools import partial
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer


class GuestPreview(SimpleHTTPRequestHandler):
    def do_GET(self):
        if self.path not in {"/api/auth/me", "/api/admin/me", "/api/admin/auth/me"}:
            super().do_GET()
            return
        response = json.dumps({"authenticated": False}).encode("utf-8")
        self.send_response(401)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(response)))
        self.end_headers()
        self.wfile.write(response)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("directory", help="Vite output directory")
    parser.add_argument("--port", type=int, default=4173)
    arguments = parser.parse_args()
    handler = partial(GuestPreview, directory=arguments.directory)
    with ThreadingHTTPServer(("127.0.0.1", arguments.port), handler) as server:
        server.serve_forever()
