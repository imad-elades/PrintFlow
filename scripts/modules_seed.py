import json,urllib.request,urllib.parse
KC="http://localhost:9080";GW="http://localhost:8087";T={}
def tok(u):
    if u not in T:
        d=urllib.parse.urlencode({"grant_type":"password","client_id":"printflow-cli","username":u,"password":"Demo-Pass-2026!"}).encode()
        T[u]=json.load(urllib.request.urlopen(urllib.request.Request(KC+"/realms/PRINTFLOW/protocol/openid-connect/token",data=d)))["access_token"]
    return T[u]
def post(u,p,b):
    r=urllib.request.Request(GW+p,method="POST",data=json.dumps(b).encode(),headers={"Content-Type":"application/json","Authorization":"Bearer "+tok(u)})
    try: return json.load(urllib.request.urlopen(r))
    except urllib.error.HTTPError as e: print("ERR",p,e.code,e.read()[:200]); return None
for c,n,m in [("WS-PREP","Poste preparation",None),("WS-DTF-1","Poste impression DTF 1","M-DTF-01"),("WS-DRY","Poste sechage","M-DRY-01"),("WS-QC","Poste controle",None),("WS-PACK","Poste emballage",None)]:
    post("prodmanager","/api/workstations",{"code":c,"name":n,"machineCode":m})
for sku,n,cat,unit,mn,q in [("TSHIRT-WHT-M","T-shirt blanc M","BLANK_GARMENT","pcs",50,800),("INK-CMYK-1L","Encre DTF CMYK 1L","INK","L",5,40),("FILM-DTF-ROLL","Film DTF rouleau","FILM","roll",3,20)]:
    m=post("warehouse","/api/materials",{"sku":sku,"name":n,"category":cat,"unit":unit,"minThreshold":mn})
    if m: post("warehouse","/api/stock-movements",{"materialId":m["id"],"type":"RECEIPT","quantity":q,"reason":"Opening stock"})
for oid,num,q in [("00000000-0000-0000-0000-0000000000d1","T-0001",25),("00000000-0000-0000-0000-0000000000d2","T-0002",6)]:
    r=post("prodmanager","/api/production-orders",{"orderId":oid,"orderNumber":num,"plannedQuantity":q,"notes":"fixture"}); print(r and r.get("id"), r and r.get("status"))
