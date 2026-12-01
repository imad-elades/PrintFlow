#!/usr/bin/env python3
"""Minimal SMTP sink (stdlib only): receives mail and stores each message as /tmp/mails/<n>.eml. No auth, no TLS: local dev only."""
import os, socketserver, sys

OUT = sys.argv[1] if len(sys.argv) > 1 else "/tmp/mails"
PORT = int(sys.argv[2]) if len(sys.argv) > 2 else 1025
os.makedirs(OUT, exist_ok=True)

class H(socketserver.StreamRequestHandler):
    def send(self, s): self.wfile.write((s + "\r\n").encode())
    def handle(self):
        self.send("220 sink.local ESMTP dev-sink")
        mail_from = None; rcpts = []
        while True:
            line = self.rfile.readline()
            if not line: return
            line = line.decode("utf-8", "replace").rstrip("\r\n")
            verb = line.split(" ", 1)[0].upper() if line else ""
            if verb in ("EHLO", "HELO"): self.send("250-sink.local"); self.send("250 8BITMIME")
            elif verb == "MAIL": mail_from = line; self.send("250 OK")
            elif verb == "RCPT": rcpts.append(line); self.send("250 OK")
            elif verb == "DATA":
                self.send("354 End data with <CR><LF>.<CR><LF>")
                data = []
                while True:
                    l = self.rfile.readline()
                    if not l or l in (b".\r\n", b".\n"): break
                    data.append(l)
                n = len(os.listdir(OUT)) + 1
                with open(os.path.join(OUT, f"{n:04d}.eml"), "wb") as f: f.writelines(data)
                self.send("250 OK queued")
            elif verb == "RSET": mail_from = None; rcpts = []; self.send("250 OK")
            elif verb == "NOOP": self.send("250 OK")
            elif verb == "QUIT": self.send("221 Bye"); return
            else: self.send("502 Command not implemented")

class S(socketserver.ThreadingTCPServer):
    allow_reuse_address = True
    daemon_threads = True

print(f"SMTP sink on :{PORT}, storing to {OUT}", flush=True)
S(("0.0.0.0", PORT), H).serve_forever()
