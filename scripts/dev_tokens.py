import urllib.request, urllib.parse, json, base64
KC="http://localhost:9080"
users=["admin","manager","sales","prodmanager","operator1","operator2","warehouse","quality","maintenance","customer"]
tok={}
for u in users:
    d=urllib.parse.urlencode({"grant_type":"password","client_id":"printflow-cli","username":u,"password":"Demo-Pass-2026!"}).encode()
    try: tok[u]=json.load(urllib.request.urlopen(urllib.request.Request(KC+"/realms/PRINTFLOW/protocol/openid-connect/token",data=d)))["access_token"]
    except Exception as e: print(u,"FAIL",e)
d=urllib.parse.urlencode({"grant_type":"client_credentials","client_id":"printflow-services","client_secret":"svc-secret-local-1234567890"}).encode()
r=json.load(urllib.request.urlopen(urllib.request.Request(KC+"/realms/PRINTFLOW/protocol/openid-connect/token",data=d)))
pl=json.loads(base64.urlsafe_b64decode(r["access_token"].split(".")[1]+"=="))
print("service token roles:",pl.get("realm_access"),"aud:",pl.get("aud"),"user:",pl.get("preferred_username"))
for u in ("operator1","sales"):
    pl=json.loads(base64.urlsafe_b64decode(tok[u].split(".")[1]+"=="));print(u,pl.get("realm_access",{}).get("roles"),pl.get("aud"),pl.get("exp")-pl.get("iat"))
tok["_service"]=r["access_token"]
json.dump(tok,open("/tmp/tokens.json","w")); print("tokens",len(tok))
open("/tmp/jwks.json","w").write(urllib.request.urlopen(KC+"/realms/PRINTFLOW/protocol/openid-connect/certs").read().decode())
