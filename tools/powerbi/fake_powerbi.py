#!/usr/bin/env python3
"""Local stand-in for Azure AD + Power BI REST, to test the embed-token backend without a Microsoft tenant (port 9300)."""
import json
from http.server import BaseHTTPRequestHandler, HTTPServer
class H(BaseHTTPRequestHandler):
    def do_POST(s):
        n = int(s.headers.get('Content-Length', 0)); body = s.rfile.read(n).decode()
        if '/oauth2/v2.0/token' in s.path and 'client_secret=good-secret' in body and 'grant_type=client_credentials' in body:
            out, code = {'access_token': 'aad-fake', 'expires_in': 3599}, 200
        elif '/GenerateToken' in s.path and s.headers.get('Authorization') == 'Bearer aad-fake':
            out, code = {'token': 'H4sIembed-fake', 'tokenId': 'x', 'expiration': '2030-01-01T00:00:00Z'}, 200
        else: out, code = {'error': 'unauthorized'}, 401
        b = json.dumps(out).encode(); s.send_response(code); s.send_header('Content-Type', 'application/json'); s.send_header('Content-Length', str(len(b))); s.end_headers(); s.wfile.write(b)
    def log_message(s, *a): pass
HTTPServer(('127.0.0.1', 9300), H).serve_forever()
