"""POST /cut-out with a JPEG or PNG and the shared token returns the cut-out as JSON.
"/cut-out?pair=true" expects two hi-hats that overlap.

Meant for a private network. One photo at a time, because each one needs most of the memory.
"""

import hmac
import os
import socket
import subprocess
import sys
import threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

LARGEST = 60_000_000
SECONDS = 300
CUT = [sys.executable, str(Path(__file__).with_name("cut.py"))]
one_at_a_time = threading.Lock()


class Handler(BaseHTTPRequestHandler):
    timeout = 60
    token = ""

    def do_GET(self):
        if self.path == "/health":
            self.answer(200, b'{"status":"UP"}')
        else:
            self.problem(404, "Not found")

    def do_POST(self):
        given = self.headers.get("Authorization", "").encode()
        if not hmac.compare_digest(given, f"Bearer {self.token}".encode()):
            return self.problem(401, "Not allowed")
        if self.path not in ("/cut-out", "/cut-out?pair=true"):
            return self.problem(404, "Not found")
        try:
            size = int(self.headers.get("Content-Length", ""))
        except ValueError:
            return self.problem(411, "Say how large the picture is")
        if not 0 < size <= LARGEST:
            return self.problem(413, "The picture is empty or too large")
        photo = self.rfile.read(size)
        command = [*CUT, "pair"] if self.path.endswith("?pair=true") else CUT
        with one_at_a_time:
            try:
                done = subprocess.run(command, input=photo, capture_output=True, timeout=SECONDS)
            except subprocess.TimeoutExpired:
                return self.problem(500, "Cutting out took too long")
        if done.returncode == 3:
            return self.problem(422, done.stderr.decode().strip())
        if done.returncode != 0:
            # A negative number is a signal: -9 usually means that the memory ran out.
            print(f"cut.py ended with {done.returncode}\n{done.stderr.decode()}", file=sys.stderr)
            return self.problem(500, "Cutting out failed")
        self.answer(200, done.stdout)

    def problem(self, status, message):
        self.close_connection = True
        self.answer(status, ('{"detail":"%s"}' % message.replace('"', "'")).encode())

    def answer(self, status, body):
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)


class Server(ThreadingHTTPServer):
    # Railway's private network may use IPv6 only. This also accepts IPv4.
    address_family = socket.AF_INET6
    daemon_threads = True

    def server_bind(self):
        self.socket.setsockopt(socket.IPPROTO_IPV6, socket.IPV6_V6ONLY, 0)
        super().server_bind()


def main():
    token = os.environ.get("CUTOUT_TOKEN", "").strip()
    if len(token) < 20 or token == "change-me":
        sys.exit("Set CUTOUT_TOKEN to a random secret of at least 20 characters")
    Handler.token = token
    print("Ready", flush=True)
    Server(("::", int(os.environ.get("PORT", "8000"))), Handler).serve_forever()


if __name__ == "__main__":
    main()
