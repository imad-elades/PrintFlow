import json,urllib.request,urllib.parse,time
exec(open('/tmp/seed.py').read().split("for c,n,m")[0])
def req(u,m,p,b=None):
    r=urllib.request.Request(GW+p,method=m,data=None if b is None else json.dumps(b).encode(),headers={"Content-Type":"application/json","Authorization":"Bearer "+tok(u)})
    try:
        x=urllib.request.urlopen(r).read(); return json.loads(x) if x else None
    except urllib.error.HTTPError as e: print("ERR",m,p,e.code,e.read()[:200])
for u in ["admin","manager","prodmanager","operator1","operator2","warehouse","quality","maintenance","sales"]:
    req(u,"GET","/api/comm/channels")
g=req("prodmanager","POST","/api/comm/channels",{"name":"Atelier DTF","topic":"Coordination production","members":["operator1","operator2","warehouse","manager"]})
req("prodmanager","POST",f"/api/comm/channels/{g['id']}/messages",{"body":"Bonjour, l'OF T-0001 demarre demain matin. Merci de preparer les T-shirts."})
req("operator1","POST",f"/api/comm/channels/{g['id']}/messages",{"body":"Recu, je prepare le poste DTF 1."})
d=req("manager","POST","/api/comm/channels/direct",{"username":"prodmanager"})
req("manager","POST",f"/api/comm/channels/{d['id']}/messages",{"body":"Peux-tu confirmer la date de livraison de T-0002 ?"})
b=req("manager","POST","/api/comm/agile/boards",{"name":"Production Decembre","description":"Sprint atelier"})
s=req("manager","POST",f"/api/comm/agile/boards/{b['id']}/sprints",{"name":"Sprint 1","goal":"Livrer T-0001 et T-0002","startDate":"2026-12-07","endDate":"2026-12-18"})
req("manager","POST",f"/api/comm/agile/sprints/{s['id']}/start")
for t,pr,a,pts in [("Preparer les films DTF","HIGH","operator1",3),("Controle qualite lot T-0001","MEDIUM","quality",2),("Reapprovisionner encre CMYK","HIGH","warehouse",5)]:
    k=req("manager","POST",f"/api/comm/agile/boards/{b['id']}/tasks",{"title":t,"priority":pr,"assignee":a,"points":pts,"sprintId":s["id"],"refType":"ORDER","refId":"T-0001","refLabel":"T-0001"})
    if k and pts==3: req("operator1","POST",f"/api/comm/agile/tasks/{k['id']}/move",{"status":"IN_PROGRESS"})
now=int(time.time()*1000)
req("manager","POST","/api/comm/planning",{"title":"Reunion production hebdo","kind":"MEETING","startAt":now+86400000,"endAt":now+90000000,"location":"Salle atelier","attendees":["prodmanager","operator1","quality"]})
print(req("prodmanager","POST","/api/comm/planning/sync-production"))
# stock low -> notification
ms=req("warehouse","GET","/api/materials")
print([ (m["sku"],m["id"]) for m in (ms if isinstance(ms,list) else ms.get("content",[]))])
