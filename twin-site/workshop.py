"""Workshop layer of the twin site: reads the REAL state of the workshop from PrintFlow (orders in production, stock, KPIs)
and plays workshop events (start/finish an operation, consume or receive stock, quality check) THROUGH the PrintFlow API.
Nothing is stored here: every action goes through the same business rules as a person using the app, so the app, its KPIs,
its notifications and the 3D twin always agree with what this site shows. Stdlib only. Receives `api(method, path, body)` from server.py."""

FINAL = ("COMPLETED", "CANCELLED")


def _content(x):
    return (x or {}).get("content", []) if isinstance(x, dict) else (x or [])


def snapshot(api):
    ofs = []
    for o in _content(api("GET", "/api/production-orders?size=60&sort=createdAt,desc")):
        if o["status"] in FINAL:
            continue
        d = api("GET", f"/api/production-orders/{o['id']}")
        ops = d.get("operations", [])
        ofs.append({"id": o["id"], "reference": o["reference"], "orderNumber": o.get("orderNumber"), "status": o["status"], "planned": o["plannedQuantity"],
                    "good": o.get("goodQuantity") or 0, "rejected": o.get("rejectedQuantity") or 0, "dueDate": o.get("dueDate"),
                    "operations": [{"id": p["id"], "seq": p["sequence"], "name": p["name"], "status": p["status"], "done": p.get("completedQuantity") or 0, "planned": p["plannedQuantity"]} for p in ops]})
    stocks = [{"materialId": s["materialId"], "sku": s["sku"], "name": s["name"], "unit": s["unit"], "onHand": s["onHand"], "reserved": s["reserved"], "available": s["available"], "min": s["minThreshold"], "low": s["low"]}
              for s in _content(api("GET", "/api/stocks?size=100"))]
    out = {"ofs": ofs, "stocks": stocks, "kpis": {}}
    try:
        q = api("GET", "/api/quality/kpis"); out["kpis"].update({"conformityRate": q["conformityRate"], "rejectRate": q["rejectRate"], "inspected": q["inspectedTotal"], "defects": q["defectTotal"], "openMaintenance": q["openMaintenance"], "machinesByStatus": q["machinesByStatus"]})
    except Exception as e:
        out["kpis"]["qualityError"] = str(e)[:80]
    try:
        s = api("GET", "/api/production-orders/stats"); out["kpis"].update({"ofByStatus": s["byStatus"], "ofLate": s["late"]})
    except Exception as e:
        out["kpis"]["productionError"] = str(e)[:80]
    try:
        out["kpis"]["unreadNotifications"] = api("GET", "/api/notifications/unread-count")["unread"]
    except Exception:
        pass
    return out


def _of(api, ref_or_id):
    for o in _content(api("GET", "/api/production-orders?size=100")):
        if o["id"] == ref_or_id or o["reference"] == ref_or_id:
            return o
    raise ValueError("OF introuvable")


def play(api, name, p):
    """Returns a short human message. Raises ValueError for bad input (shown to the user)."""
    if name == "advance_of":                      # PLANNED -> RELEASED (stock reserved) -> IN_PROGRESS
        o = _of(api, p.get("of"))
        if o["status"] == "PLANNED":
            api("POST", f"/api/production-orders/{o['id']}/release"); return f"{o['reference']} lancé (stock réservé)"
        if o["status"] == "RELEASED":
            api("POST", f"/api/production-orders/{o['id']}/start"); return f"{o['reference']} démarré"
        raise ValueError(f"{o['reference']} est {o['status']}: rien à avancer")
    if name == "step_operation":                  # start the next READY operation, or complete the RUNNING one
        o = _of(api, p.get("of")); d = api("GET", f"/api/production-orders/{o['id']}")
        if o["status"] != "IN_PROGRESS":
            raise ValueError(f"{o['reference']} doit être IN_PROGRESS")
        ops = sorted(d["operations"], key=lambda x: x["sequence"])
        run = next((x for x in ops if x["status"] == "RUNNING"), None)
        if run:
            rej = max(0, min(int(p.get("rejects", 0)), run["plannedQuantity"]))
            api("POST", f"/api/production-operations/{run['id']}/complete", {"completedQuantity": run["plannedQuantity"], "goodQuantity": run["plannedQuantity"] - rej, "rejectedQuantity": rej})
            return f"{o['reference']} : « {run['name']} » terminée ({run['plannedQuantity'] - rej} bonnes, {rej} rebuts)"
        nxt = next((x for x in ops if x["status"] == "READY"), None)
        if not nxt:
            raise ValueError("aucune opération prête")
        api("POST", f"/api/production-operations/{nxt['id']}/start"); return f"{o['reference']} : « {nxt['name']} » démarrée"
    if name in ("consume_stock", "receive_stock"):
        qty = float(p.get("quantity", 0))
        if qty <= 0:
            raise ValueError("quantité > 0 requise")
        api("POST", "/api/stock-movements", {"materialId": p["materialId"], "type": "ISSUE" if name == "consume_stock" else "RECEIPT", "quantity": qty, "reason": "Simulation atelier"})
        return ("Sortie" if name == "consume_stock" else "Entrée") + f" de stock : {qty:g}"
    if name == "quality_check":
        o = _of(api, p.get("of")); n = int(p.get("inspected", 20)); dfx = int(p.get("defects", 0))
        if n <= 0 or dfx < 0 or dfx > n:
            raise ValueError("quantités invalides")
        res = "PASSED" if dfx == 0 else ("FAILED" if dfx * 10 > n else "PASSED")
        body = {"productionOrderId": o["id"], "inspectedQuantity": n, "defectQuantity": dfx, "result": res, "comments": "Contrôle simulé"}
        if o.get("orderId"): body["orderId"] = o["orderId"]
        if dfx: body["defects"] = [{"defectType": "PRINT_MISALIGNMENT", "quantity": dfx, "description": "Simulation"}]
        api("POST", "/api/quality-inspections", body); return f"Contrôle qualité {o['reference']} : {res} ({dfx}/{n} défauts)"
    raise ValueError("scénario inconnu")
