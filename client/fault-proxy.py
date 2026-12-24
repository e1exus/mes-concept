#!/usr/bin/env python3
"""Local acceptance proxy: delay one real API response after the server saves it."""
import argparse
import http.client
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import threading
import time
from urllib.parse import urlsplit


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--upstream", default="http://127.0.0.1:8080")
    parser.add_argument("--port", type=int, default=8081)
    parser.add_argument("--match", default="/result", help="Suffix of the mutation's path")
    parser.add_argument("--delay", type=int, default=18)
    args = parser.parse_args()
    upstream = urlsplit(args.upstream)
    if upstream.scheme not in ("http", "https") or not upstream.hostname or upstream.path not in ("", "/"):
        parser.error("--upstream must be a server base URL")

    fired = threading.Event()
    lock = threading.Lock()
    hop = {"connection", "transfer-encoding", "keep-alive", "content-length", "server", "date"}

    class Handler(BaseHTTPRequestHandler):
        def forward(self):
            length = int(self.headers.get("Content-Length", "0"))
            if not self.path.startswith("/api/") or not 0 <= length <= 10_000_000:
                self.send_error(400)
                return
            transport = http.client.HTTPSConnection if upstream.scheme == "https" else http.client.HTTPConnection
            session = transport(upstream.hostname, upstream.port, timeout=25)
            try:
                allowed = {key: value for key, value in self.headers.items()
                           if key.lower() in ("authorization", "accept", "content-type")}
                session.request(self.command, self.path, self.rfile.read(length) if length else None, allowed)
                response = session.getresponse()
                payload = response.read()
                with lock:
                    delayed = (not fired.is_set() and self.command in ("POST", "PUT", "DELETE")
                               and urlsplit(self.path).path.endswith(args.match) and 200 <= response.status < 300)
                    if delayed:
                        fired.set()
                if delayed:
                    print("Тестовая задержка применена после сохранения на сервере.", flush=True)
                    time.sleep(args.delay)
                self.send_response(response.status)
                for key, value in response.getheaders():
                    if key.lower() not in hop:
                        self.send_header(key, value)
                self.send_header("Content-Length", str(len(payload)))
                self.end_headers()
                self.wfile.write(payload)
            except (BrokenPipeError, ConnectionResetError):
                return
            except OSError:
                self.send_error(502)
            finally:
                session.close()

        do_GET = do_POST = do_PUT = do_DELETE = forward

    with ThreadingHTTPServer(("127.0.0.1", args.port), Handler) as server:
        print(f"Тестовый прокси: http://127.0.0.1:{args.port}", flush=True)
        server.serve_forever()


if __name__ == "__main__":
    main()
