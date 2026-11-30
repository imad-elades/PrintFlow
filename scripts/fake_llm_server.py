import json,sys
from http.server import BaseHTTPRequestHandler,HTTPServer
class H(BaseHTTPRequestHandler):
    def do_POST(s):
        b=json.loads(s.rfile.read(int(s.headers['Content-Length'])))
        sysm=b['messages'][0]['content']; last=b['messages'][-1]['content']
        open('/tmp/fakellm_last.json','w').write(json.dumps({'auth':s.headers.get('Authorization'),'path':s.path,'body':b}))
        ans="FAKE-LLM answer to: "+last+" | context_has_orders_stats="+str('Order statistics' in sysm)+" | context_has_stock="+str('Stock levels' in sysm)
        o=json.dumps({'choices':[{'message':{'role':'assistant','content':ans}}]}).encode()
        s.send_response(200);s.send_header('Content-Type','application/json');s.end_headers();s.wfile.write(o)
    def log_message(*a):pass
HTTPServer(('127.0.0.1',9099),H).serve_forever()
