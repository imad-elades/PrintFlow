#!/usr/bin/env python3
"""PrintFlow - 12-month demo history seed (direct SQL, idempotent).

WHY: the API seed (seed_demo_exhaustive.py) creates everything "now", so Power BI / dashboards show a single day.
This script writes a year of realistic history straight into the service databases (the API cannot backdate).

- Deterministic: same --seed + same --anchor date => same rows (ids are uuid5, every INSERT is ON CONFLICT DO NOTHING).
  Safe to re-run: a second run inserts nothing new. Only the "current state" columns it owns are re-set
  (materials.on_hand, machines.status/last_seen_at), always to the same values.
- Tagged: customers CH-xxx, orders PF-H-YYYYMM-nnn, production orders OF-H-YYYYMM-nnn, notes "[DEMO-HIST]".
- No real personal data: fictional names, example.ma / .test e-mails, +212 5xx 00 xxxx phone numbers, fake ICE.
- Works alone (it creates the catalog/customers/materials/machines it needs, by code) and also on top of
  seed_demo_exhaustive.py (it reuses rows that already have the same code/sku/reference).

Usage:
  python scripts/seed_history.py                      # apply to PostgreSQL (env below)
  python scripts/seed_history.py --dry-run --out /tmp/hist   # only write the .sql files, no database needed
Env: PF_PG_HOST (localhost) PF_PG_PORT (5433 = docker compose host port) PF_PG_USER (printflow_admin)
     PGPASSWORD or POSTGRES_ADMIN_PASSWORD, PF_DB_PREFIX (printflow_)
"""
import argparse, datetime as dt, math, os, random, shutil, subprocess, sys, tempfile, uuid
from pathlib import Path

NS = uuid.UUID("5d1c7f0e-3b6a-4f6e-9c52-0a7e1b2c3d4e")
TAG = "[DEMO-HIST]"


def uid(*parts):
    return str(uuid.uuid5(NS, ":".join(str(p) for p in parts)))


def q(v):
    if v is None:
        return "NULL"
    if isinstance(v, bool):
        return "true" if v else "false"
    if isinstance(v, (int, float)):
        return repr(round(v, 4)) if isinstance(v, float) else str(v)
    if isinstance(v, dt.datetime):
        return "'" + v.strftime("%Y-%m-%d %H:%M:%S+00") + "'"
    if isinstance(v, dt.date):
        return "'" + v.isoformat() + "'"
    return "'" + str(v).replace("'", "''") + "'"


class Sink:
    """Collects multi-row INSERT ... ON CONFLICT DO NOTHING statements per table."""
    def __init__(self):
        self.rows = {}
        self.order = []

    def add(self, table, cols, vals):
        k = (table, tuple(cols))
        if k not in self.rows:
            self.rows[k] = []
            self.order.append(k)
        self.rows[k].append("(" + ",".join(q(v) for v in vals) + ")")

    def sql(self):
        out = []
        for k in self.order:
            table, cols = k
            rows = self.rows[k]
            for i in range(0, len(rows), 400):
                out.append(f"INSERT INTO {table} ({','.join(cols)}) VALUES\n" + ",\n".join(rows[i:i + 400]) + "\nON CONFLICT DO NOTHING;")
        return "\n".join(out) + "\n"

    def count(self):
        return {k[0]: len(v) for k, v in self.rows.items()}


def wchoice(rng, pairs):
    tot = sum(w for _, w in pairs)
    r = rng.uniform(0, tot)
    for v, w in pairs:
        r -= w
        if r <= 0:
            return v
    return pairs[-1][0]


# ------------------------------------------------------------------ reference data
PRODUCTS = [  # ref, name, category, base price, sizes, colors
    ("TS-180", "T-shirt coton 180g", "TSHIRT", 45, ("S", "M", "L", "XL"), ("Blanc", "Noir", "Bleu", "Rouge", "Gris")),
    ("HD-320", "Hoodie 320g", "HOODIE", 120, ("S", "M", "L", "XL"), ("Blanc", "Noir", "Marine", "Gris")),
    ("PL-220", "Polo piquet 220g", "POLO", 70, ("S", "M", "L", "XL"), ("Blanc", "Noir", "Marine", "Rouge")),
    ("WW-240", "Veste de travail 240g", "WORKWEAR", 150, ("M", "L", "XL"), ("Marine", "Noir", "Orange")),
    ("CP-100", "Casquette coton", "CAP", 30, ("Unique",), ("Noir", "Blanc", "Marine", "Rouge", "Beige")),
    ("TB-140", "Tote bag coton 140g", "TOTE", 25, ("Unique",), ("Beige", "Noir", "Blanc")),
    ("FB-150", "Tissu coton imprimé au mètre", "FABRIC", 60, ("1m", "5m", "10m"), ("Blanc", "Beige")),
]
PRODUCT_WEIGHT = {"TSHIRT": 34, "HOODIE": 20, "POLO": 12, "WORKWEAR": 8, "CAP": 12, "TOTE": 9, "FABRIC": 5}

CUSTOMERS = [  # code, type, name, city, weight
    ("CH-001", "BUSINESS", "Maghreb Merch SARL", "Casablanca", 10), ("CH-002", "BUSINESS", "Atlas Sports Club", "Marrakech", 9),
    ("CH-003", "BUSINESS", "Riad Hospitality Group", "Marrakech", 8), ("CH-004", "BUSINESS", "Océan Logistique SA", "Agadir", 8),
    ("CH-005", "BUSINESS", "Rif Construction", "Tanger", 7), ("CH-006", "BUSINESS", "Café Kasbah Chaîne", "Rabat", 7),
    ("CH-007", "BUSINESS", "Université Libre de Fès (BDE)", "Fès", 6), ("CH-008", "BUSINESS", "Sahara Trek Aventures", "Ouarzazate", 6),
    ("CH-009", "BUSINESS", "Pharma Plus Maroc", "Casablanca", 5), ("CH-010", "BUSINESS", "Médina Tech Startup", "Rabat", 5),
    ("CH-011", "BUSINESS", "Zellige & Co Boutique", "Fès", 4), ("CH-012", "BUSINESS", "Port Tanger Services", "Tanger", 4),
    ("CH-013", "BUSINESS", "Argan d'Or Coopérative", "Essaouira", 4), ("CH-014", "BUSINESS", "Fitness Corniche", "Casablanca", 4),
    ("CH-015", "BUSINESS", "Lycée Al Khawarizmi (association)", "Meknès", 3), ("CH-016", "BUSINESS", "Clinique Les Orangers", "Marrakech", 3),
    ("CH-017", "BUSINESS", "Auto Service Hassan II", "Casablanca", 3), ("CH-018", "BUSINESS", "Festival Jazz Nord", "Tétouan", 3),
    ("CH-019", "BUSINESS", "Bâtir Sud Matériaux", "Agadir", 2), ("CH-020", "BUSINESS", "Maroc Bio Distribution", "Kénitra", 2),
    ("CH-021", "BUSINESS", "Studio Nomade Design", "Rabat", 2), ("CH-022", "BUSINESS", "Taxi Blanc Coopérative", "Casablanca", 2),
    ("CH-023", "BUSINESS", "Hôtel Les Dunes", "Merzouga", 2), ("CH-024", "BUSINESS", "Imprimerie Express Oujda", "Oujda", 2),
    ("CH-025", "INDIVIDUAL", "Amine Lahlou", "Casablanca", 1), ("CH-026", "INDIVIDUAL", "Meryem Idrissi", "Rabat", 1),
    ("CH-027", "INDIVIDUAL", "Hamza Ouazzani", "Fès", 1), ("CH-028", "INDIVIDUAL", "Khadija Amrani", "Marrakech", 1),
    ("CH-029", "INDIVIDUAL", "Reda Zniber", "Tanger", 1), ("CH-030", "INDIVIDUAL", "Lina Benjelloun", "Agadir", 1),
]
STREETS = ["Av. Hassan II", "Bd Mohammed V", "Rue des Orangers", "Av. des FAR", "Rue Ibn Battouta", "Bd Zerktouni", "Rue de la Liberté"]

MATERIALS = [  # sku, barcode, name, category, unit, min, final level, weekly consumption, receipt size
    ("TSHIRT-WHT-M", "3760100000018", "T-shirt blanc M", "BLANK_GARMENT", "pcs", 50, 340, 70, 400),
    ("TSHIRT-BLK-L", "3760100000025", "T-shirt noir L", "BLANK_GARMENT", "pcs", 50, 210, 55, 300),
    ("INK-CMYK-1L", "3760100000032", "Encre DTF CMYK 1L", "INK", "L", 5, 18, 3, 24),
    ("INK-WHITE-1L", "3760100000049", "Encre DTF Blanche 1L", "INK", "L", 10, 3, 3, 20),
    ("FILM-DTF-ROLL", "3760100000056", "Film DTF rouleau 60cm", "FILM", "roll", 3, 1, 0.8, 8),
    ("POWDER-1KG", "3760100000063", "Poudre adhésive TPU 1kg", "POWDER", "kg", 5, 14, 2.5, 20),
    ("BAG-PACK", "3760100000070", "Sachet emballage zip", "PACKAGING", "pcs", 100, 620, 150, 1000),
    ("HOODIE-BLK-M", "3760100000087", "Hoodie noir 320g M", "BLANK_GARMENT", "pcs", 30, 96, 22, 120),
    ("CAP-NVY-U", "3760100000094", "Casquette marine coton", "BLANK_GARMENT", "pcs", 40, 22, 28, 160),
    ("TOTE-BEI-U", "3760100000100", "Tote bag écru 140g", "BLANK_GARMENT", "pcs", 50, 35, 30, 200),
    ("INK-MAGENTA-1L", "3760100000117", "Encre DTF Magenta 1L", "INK", "L", 8, 2, 1.5, 12),
    ("INK-BLACK-1L", "3760100000124", "Encre DTF Noire 1L", "INK", "L", 8, 4, 2, 14),
    ("INK-CYAN-1L", "3760100000131", "Encre DTF Cyan 1L", "INK", "L", 8, 15, 1.5, 12),
    ("INK-YELLOW-1L", "3760100000148", "Encre DTF Jaune 1L", "INK", "L", 8, 11, 1.5, 12),
    ("POLO-NVY-L", "3760100000155", "Polo marine L", "BLANK_GARMENT", "pcs", 30, 88, 14, 80),
    ("WW-ORG-L", "3760100000162", "Veste de travail orange L", "BLANK_GARMENT", "pcs", 20, 41, 8, 50),
    ("FABRIC-BEI-ROLL", "3760100000179", "Tissu coton beige rouleau 50m", "BLANK_GARMENT", "roll", 4, 9, 1, 6),
    ("CLEAN-FLUID-1L", "3760100000186", "Liquide nettoyage têtes 1L", "INK", "L", 4, 7, 0.6, 6),
]
MACHINES = [  # code, name, type, status, minutes since last seen, base temp
    ("M-DTF-01", "Imprimante DTF Pro 1", "DTF", "RUNNING", 1, 35), ("M-DTF-02", "Imprimante DTF Pro 2", "DTF", "RUNNING", 2, 36),
    ("M-DTF-03", "Imprimante DTF Pro 3", "DTF", "ERROR", 190, 38), ("M-DRY-01", "Four tunnel séchage poudre", "DRYER", "RUNNING", 1, 165),
    ("M-DRY-02", "Four tunnel séchage 2", "DRYER", "IDLE", 6, 60), ("M-PRESS-01", "Presse à chaud pneumatique", "PRESS", "MAINTENANCE", 400, 25),
    ("M-PRESS-02", "Presse à chaud 2", "PRESS", "STOPPED", 1200, 22), ("M-CUT-01", "Plotter découpe vinyle & film", "OTHER", "IDLE", 9, 24),
]
WORKSTATIONS = [("WS-PREP", "Poste préparation & détourage", None), ("WS-DTF-1", "Poste impression DTF 1", "M-DTF-01"),
                ("WS-DTF-2", "Poste impression DTF 2", "M-DTF-02"), ("WS-DRY", "Poste séchage tunnel", "M-DRY-01"),
                ("WS-PRESS", "Poste pressage textile", "M-PRESS-01"), ("WS-QC", "Poste contrôle qualité", None),
                ("WS-PACK", "Poste emballage & expédition", None)]
DEFECTS = [("Décalage d'impression", 30), ("Couleur non conforme", 22), ("Poudre mal fixée", 16), ("Tache d'encre", 14),
           ("Défaut textile", 10), ("Mauvais pressage", 8)]
INCIDENTS = [("Bourrage film en sortie d'imprimante", "LOW"), ("Têtes d'impression bouchées, nettoyage nécessaire", "MEDIUM"),
             ("Température du four instable pendant le séchage", "MEDIUM"), ("Retard livraison de textiles vierges", "LOW"),
             ("Arrêt machine, alarme surchauffe", "HIGH"), ("Lot de textiles abîmé à la réception", "MEDIUM"),
             ("Fichier client basse résolution, reprise du visuel", "LOW"), ("Coupure électrique atelier", "HIGH"),
             ("Poudre humide, adhérence insuffisante", "MEDIUM"), ("Erreur de taille sur un lot, reprise nécessaire", "HIGH")]
EVENT_MSG = {"STATUS_CHANGE": ("INFO", "Changement d'état"), "ALARM": ("WARNING", "Alarme : écart de température"),
             "OVERHEAT": ("CRITICAL", "Surchauffe détectée, arrêt de sécurité"), "OFFLINE": ("WARNING", "Machine hors ligne"),
             "BACK_ONLINE": ("INFO", "Machine de nouveau en ligne")}
MAINT = [("Nettoyage des têtes d'impression", "MEDIUM"), ("Remplacement du filtre à encre", "LOW"), ("Calibrage de la température", "MEDIUM"),
         ("Remplacement résistance chauffante", "HIGH"), ("Graissage et contrôle pneumatique", "LOW"), ("Remplacement courroie convoyeur", "HIGH"),
         ("Mise à jour firmware", "LOW"), ("Contrôle sécurité annuel", "MEDIUM")]


def day_time(rng, d):
    return dt.datetime(d.year, d.month, d.day, rng.randint(7, 17), rng.randint(0, 59), rng.randint(0, 59))


def build(anchor, seed, ids):
    """ids: dict of already-existing ids read from the DBs (customers, products, variants, materials, machines, workstations)."""
    rng = random.Random(seed)
    S = {k: Sink() for k in ("customer", "catalog", "order", "payment", "production", "inventory", "iot")}
    now = dt.datetime(anchor.year, anchor.month, anchor.day, 12, 0, 0)

    # ---- customers (ensured by code; ids read back by the caller) -------------------------------------
    for code, typ, name, city, w in CUSTOMERS:
        n = int(code[3:])
        dom = "".join(c for c in name.lower().split()[0] if c.isalnum()) + ".example.ma"
        created = now - dt.timedelta(days=rng.randint(200, 420))
        cid = ids["customers"].get(code) or uid("customer", code)
        S["customer"].add("customers", ["id", "customer_code", "type", "display_name", "email", "phone", "ice", "active", "created_at", "updated_at"],
                          [cid, code, typ, name, f"contact@{dom}" if typ == "BUSINESS" else f"{name.split()[0].lower()}.{n}@example.ma",
                           f"+212 5{rng.randint(22, 39)} 00 {rng.randint(1000, 9999)}", f"9{n:04d}00000{n:04d}" if typ == "BUSINESS" else None, True, created, created])
        S["customer"].add("addresses", ["id", "customer_id", "label", "street", "city", "postal_code", "country", "billing", "created_at", "updated_at"],
                          [uid("addr", code), cid, "Siège" if typ == "BUSINESS" else "Domicile", f"{rng.randint(2, 98)} {rng.choice(STREETS)}", city,
                           f"{rng.randint(10, 90)}000", "Maroc", True, created, created])
        if typ == "BUSINESS":
            S["customer"].add("contacts", ["id", "customer_id", "full_name", "email", "phone", "position", "created_at", "updated_at"],
                              [uid("contact", code), cid, rng.choice(["Salah", "Imane", "Rachid", "Soukaina", "Mehdi", "Houda", "Yassine", "Ghita"]) + " " +
                               rng.choice(["Alami", "Bennis", "Tahiri", "Chaoui", "Lazrak", "Sebti", "Filali", "Mansouri"]),
                               f"achats@{dom}", f"+212 6{rng.randint(10, 79)} 00 {rng.randint(1000, 9999)}", rng.choice(["Responsable achats", "Gérant", "Chargé de communication"]), created, created])
    cust_ids = [(c[0], ids["customers"].get(c[0]) or uid("customer", c[0]), c[4]) for c in CUSTOMERS]
    for code, cid in ids["customers"].items():  # API-seed customers join the pool with a small weight
        if code not in [c[0] for c in CUSTOMERS]:
            cust_ids.append((code, cid, 3))

    # ---- catalog ---------------------------------------------------------------------------------------
    variants = []  # (product_id, variant_id, category, base, extra)
    for ref, name, cat, price, sizes, colors in PRODUCTS:
        pid = ids["products"].get(ref) or uid("product", ref)
        S["catalog"].add("products", ["id", "reference", "name", "category", "description", "base_price", "active", "created_at", "updated_at"],
                         [pid, ref, name, cat, f"{name} - impression DTF haute tenue", price, True, now - dt.timedelta(days=430), now - dt.timedelta(days=430)])
        for size in sizes:
            for color in colors:
                sku = f"{ref}-{size}-{color[:3].upper()}"
                extra = 3 if size == "XL" else 0
                vid = ids["variants"].get(sku) or uid("variant", sku)
                S["catalog"].add("product_variants", ["id", "product_id", "sku", "size", "color", "extra_price", "active", "created_at", "updated_at"],
                                 [vid, pid, sku, size, color, extra, True, now - dt.timedelta(days=430), now - dt.timedelta(days=430)])
                variants.append((pid, vid, cat, price, extra))
    by_cat = {}
    for v in variants:
        by_cat.setdefault(v[2], []).append(v)
    # artworks (SVG files shipped in assets/artworks, one per business customer of the first 12)
    for i, (code, typ, name, city, w) in enumerate(CUSTOMERS[:12]):
        cid = ids["customers"].get(code) or uid("customer", code)
        aid = uid("artwork", code)
        created = now - dt.timedelta(days=rng.randint(30, 300))
        S["catalog"].add("artworks", ["id", "customer_id", "name", "notes", "created_at", "updated_at"], [aid, cid, f"{name} - logo", TAG + " visuel client", created, created])
        for vn in (1, 2) if i % 3 == 0 else (1,):
            st = "APPROVED" if vn == 1 or i % 2 else "PENDING"
            S["catalog"].add("artwork_versions", ["id", "artwork_id", "version_number", "file_url", "status", "review_comment", "created_at", "updated_at"],
                             [uid("artver", code, vn), aid, vn, f"/assets/artworks/hist-{code.lower()}.svg", st, "Validé BAT" if st == "APPROVED" else None, created, created])

    # ---- orders over 12 months ---------------------------------------------------------------------------
    start = (anchor.replace(day=1) - dt.timedelta(days=330)).replace(day=1)
    months = []
    d = start
    while d <= anchor:
        months.append(d)
        d = (d.replace(day=28) + dt.timedelta(days=5)).replace(day=1)
    season = {1: .85, 2: .9, 3: 1.1, 4: 1.15, 5: 1.2, 6: 1.0, 7: .8, 8: .7, 9: 1.1, 10: 1.2, 11: 1.35, 12: 1.15}
    orders = []
    ords = []
    seqm = {}
    for mi, m0 in enumerate(months):
        target = int((20 + mi * 2.4) * season[m0.month])
        nxt = (m0.replace(day=28) + dt.timedelta(days=5)).replace(day=1)
        last = min(anchor, nxt - dt.timedelta(days=1))
        days = [m0 + dt.timedelta(days=i) for i in range((last - m0).days + 1)]
        days = [x for x in days if x.weekday() < 6] or days
        if m0 == months[-1]:
            target = max(8, int(target * (last - m0).days / 30) + 6)
        for _ in range(target):
            od = rng.choice(days)
            orders.append(od)
    orders.sort()
    for od in list(orders):
        ym = od.strftime("%Y%m")
        seqm[ym] = seqm.get(ym, 0) + 1
        n = seqm[ym]
        onum = f"PF-H-{ym}-{n:03d}"
        oid = uid("order", onum)
        code, cid = wchoice(rng, [((c, i), w) for c, i, w in cust_ids])
        created = day_time(rng, od)
        age = (anchor - od).days
        if age > 35:
            st = wchoice(rng, [("DELIVERED", 92), ("CANCELLED", 8)])
        elif age > 14:
            st = wchoice(rng, [("DELIVERED", 55), ("SHIPPED", 15), ("READY", 10), ("IN_PRODUCTION", 10), ("QUALITY_CHECK", 5), ("CANCELLED", 5)])
        elif age > 3:
            st = wchoice(rng, [("IN_PRODUCTION", 30), ("QUALITY_CHECK", 15), ("READY", 15), ("SHIPPED", 15), ("CONFIRMED", 15), ("DELIVERED", 5), ("CANCELLED", 5)])
        else:
            st = wchoice(rng, [("DRAFT", 15), ("CONFIRMED", 45), ("IN_PRODUCTION", 30), ("CANCELLED", 5), ("QUALITY_CHECK", 5)])
        # lines
        lines = []
        for _l in range(wchoice(rng, [(1, 55), (2, 30), (3, 15)])):
            cat = wchoice(rng, list(PRODUCT_WEIGHT.items()))
            pid, vid, _c, base, extra = rng.choice(by_cat[cat])
            qty = rng.choice([10, 12, 20, 24, 25, 30, 50, 60, 80, 100, 150, 200, 300]) if cat != "FABRIC" else rng.choice([5, 10, 20, 40])
            disc = 0.10 if qty >= 100 else 0.05 if qty >= 50 else 0
            unit = round((base + extra) * (1 - disc), 2)
            lines.append((pid, vid, cat, qty, unit))
        total = round(sum(l[3] * l[4] for l in lines), 2)
        required = od + dt.timedelta(days=rng.randint(7, 21))
        # quote (65 %)
        qid = None
        if rng.random() < 0.65:
            qid = uid("quote-of", onum)
            qc = created - dt.timedelta(days=rng.randint(2, 6), hours=rng.randint(0, 5))
            S["order"].add("quotes", ["id", "customer_id", "status", "valid_until", "total_amount", "currency", "notes", "created_at", "updated_at"],
                           [qid, cid, "ACCEPTED", (qc + dt.timedelta(days=30)).date(), total, "MAD", TAG, qc, created])
            for li, (pid, vid, cat, qty, unit) in enumerate(lines):
                S["order"].add("quote_lines", ["id", "quote_id", "product_id", "product_variant_id", "description", "quantity", "unit_price", "created_at", "updated_at"],
                               [uid("qline", onum, li), qid, pid, vid, cat, qty, unit, qc, qc])
        # history chain
        chain = {"DRAFT": ["DRAFT"], "CONFIRMED": ["DRAFT", "CONFIRMED"], "IN_PRODUCTION": ["DRAFT", "CONFIRMED", "IN_PRODUCTION"],
                 "QUALITY_CHECK": ["DRAFT", "CONFIRMED", "IN_PRODUCTION", "QUALITY_CHECK"], "READY": ["DRAFT", "CONFIRMED", "IN_PRODUCTION", "QUALITY_CHECK", "READY"],
                 "SHIPPED": ["DRAFT", "CONFIRMED", "IN_PRODUCTION", "QUALITY_CHECK", "READY", "SHIPPED"],
                 "DELIVERED": ["DRAFT", "CONFIRMED", "IN_PRODUCTION", "QUALITY_CHECK", "READY", "SHIPPED", "DELIVERED"],
                 "CANCELLED": ["DRAFT", "CONFIRMED", "CANCELLED"]}[st]
        t = created
        last_change = created
        for hi, s in enumerate(chain):
            if hi:
                t = min(now, t + dt.timedelta(hours=rng.randint(6, 60)))
            last_change = t
            S["order"].add("order_status_history", ["id", "order_id", "from_status", "to_status", "changed_by", "changed_at", "comment", "created_at", "updated_at"],
                           [uid("hist", onum, hi), oid, chain[hi - 1] if hi else None, s, rng.choice(["sales", "manager"]) if s in ("DRAFT", "CONFIRMED", "CANCELLED") else "prodmanager", t, TAG, t, t])
        S["order"].add("sales_orders", ["id", "order_number", "customer_id", "quote_id", "status", "total_amount", "required_date", "notes", "created_at", "updated_at", "version"],
                       [oid, onum, cid, qid, st, total, required, TAG, created, last_change, len(chain) - 1])
        for li, (pid, vid, cat, qty, unit) in enumerate(lines):
            S["order"].add("order_items", ["id", "order_id", "product_id", "product_variant_id", "description", "quantity", "unit_price", "created_at", "updated_at"],
                           [uid("oitem", onum, li), oid, pid, vid, cat, qty, unit, created, created])
        ords.append(dict(onum=onum, oid=oid, cid=cid, st=st, total=total, created=created, required=required, lines=lines, age=age, last=last_change, chain=chain))

    # extra standalone quotes (pipeline)
    for i in range(90):
        age = int(abs(rng.gauss(0, 90)))
        age = min(age, 330)
        qd = anchor - dt.timedelta(days=age)
        st = wchoice(rng, [("DRAFT", 12 if age < 20 else 2), ("SENT", 30 if age < 45 else 8), ("REJECTED", 14), ("EXPIRED", 5 if age < 30 else 28), ("ACCEPTED", 6)])
        code, cid = wchoice(rng, [((c, i2), w) for c, i2, w in cust_ids])
        qc = day_time(rng, qd)
        pid, vid, cat, base, extra = rng.choice(variants)
        qty = rng.choice([20, 30, 50, 100, 150])
        unit = round((base + extra) * (0.9 if qty >= 100 else 0.95 if qty >= 50 else 1), 2)
        qid = uid("quote", i)
        S["order"].add("quotes", ["id", "customer_id", "status", "valid_until", "total_amount", "currency", "notes", "created_at", "updated_at"],
                       [qid, cid, st, (qc + dt.timedelta(days=30)).date(), round(qty * unit, 2), "MAD", TAG, qc, qc + dt.timedelta(days=1)])
        S["order"].add("quote_lines", ["id", "quote_id", "product_id", "product_variant_id", "description", "quantity", "unit_price", "created_at", "updated_at"],
                       [uid("qline-x", i), qid, pid, vid, cat, qty, unit, qc, qc])

    # ---- payments ---------------------------------------------------------------------------------------------
    METHODS = [("TEST_CARD", 22), ("BANK_TRANSFER", 24), ("COD", 18), ("CMI", 18), ("YOUCANPAY", 10), ("PAYPAL", 8)]
    PROV = {"COD": "cod", "BANK_TRANSFER": "transfer", "YOUCANPAY": "youcanpay", "PAYPAL": "paypal", "CMI": "cmi", "TEST_CARD": "simulated"}
    pcols = ["id", "order_id", "order_number", "customer_id", "amount", "currency", "status", "provider", "provider_ref", "card_brand", "card_last4",
             "receipt_email", "created_by", "failure_reason", "created_at", "updated_at", "version", "method"]
    for o in ords:
        if o["st"] == "DRAFT":
            continue
        meth = wchoice(rng, METHODS)
        paid_at = o["created"] + dt.timedelta(hours=rng.randint(1, 72))
        if o["st"] == "CANCELLED":
            status = wchoice(rng, [("REFUNDED", 40), ("FAILED", 30), ("REQUIRES_PAYMENT", 30)])
        elif o["st"] == "CONFIRMED":
            status = wchoice(rng, [("SUCCEEDED", 55), ("REQUIRES_PAYMENT", 45)])
        elif o["st"] in ("DELIVERED",) and meth == "COD":
            status = "SUCCEEDED"
        else:
            status = wchoice(rng, [("SUCCEEDED", 90), ("REQUIRES_PAYMENT", 10)])
        card = meth in ("TEST_CARD", "CMI", "YOUCANPAY")
        if rng.random() < 0.05 and card and status == "SUCCEEDED":  # a failed attempt before the successful one
            S["payment"].add("payments", pcols, [uid("pay-f", o["onum"]), o["oid"], o["onum"], o["cid"], o["total"], "MAD", "FAILED", PROV[meth], None,
                                                 "VISA", f"{rng.randint(1000, 9999)}", None, "customer", "Carte refusée par la banque", o["created"] + dt.timedelta(minutes=30),
                                                 o["created"] + dt.timedelta(minutes=30), 0, meth])
        S["payment"].add("payments", pcols, [uid("pay", o["onum"]), o["oid"], o["onum"], o["cid"], o["total"], "MAD", status, PROV[meth],
                                             f"{PROV[meth]}_{uid('ref', o['onum'])[:12]}", rng.choice(["VISA", "MASTERCARD"]) if card else None,
                                             f"{rng.randint(1000, 9999)}" if card else None, None, "customer",
                                             "Paiement annulé" if status == "FAILED" else None, paid_at, paid_at, 1, meth])

    # ---- production -------------------------------------------------------------------------------------------
    ws_ids = {c: ids["workstations"].get(c) or uid("ws", c) for c, _, _ in WORKSTATIONS}
    for c, n, m in WORKSTATIONS:
        S["production"].add("workstations", ["id", "code", "name", "machine_code", "active", "created_at", "updated_at"],
                            [ws_ids[c], c, n, m, True, now - dt.timedelta(days=400), now - dt.timedelta(days=400)])
    ops_def = [("Préparation fichier & détourage", ["WS-PREP"]), ("Impression DTF", ["WS-DTF-1", "WS-DTF-2"]), ("Séchage & pressage", ["WS-DRY", "WS-PRESS"]),
               ("Contrôle qualité & emballage", ["WS-QC", "WS-PACK"])]
    S2 = S["iot"]
    n_late = 0
    for o in ords:
        if o["st"] in ("DRAFT",) or (o["st"] == "CANCELLED" and rng.random() < 0.5):
            continue
        ym = o["created"].strftime("%Y%m")
        ref = "OF-H-" + o["onum"][5:]
        poid = uid("of", ref)
        planned = sum(l[3] for l in lines_of(o))
        mi = (o["created"].date() - start).days / 330.0
        rej_rate = max(0.008, 0.075 - 0.05 * mi + rng.uniform(-0.012, 0.015))
        st_map = {"CONFIRMED": wchoice(rng, [("PLANNED", 60), ("RELEASED", 40)]), "IN_PRODUCTION": wchoice(rng, [("IN_PROGRESS", 85), ("PAUSED", 15)]),
                  "CANCELLED": "CANCELLED"}
        pst = st_map.get(o["st"], "COMPLETED")
        due = o["required"] - dt.timedelta(days=rng.randint(1, 3))
        if pst in ("IN_PROGRESS", "PAUSED", "RELEASED", "PLANNED") and o["age"] > 6 and rng.random() < 0.6:
            due = anchor - dt.timedelta(days=rng.randint(1, 10))
        if pst in ("IN_PROGRESS", "PAUSED", "RELEASED", "PLANNED") and due < anchor:
            n_late += 1
        started = o["created"] + dt.timedelta(days=rng.randint(1, 3), hours=rng.randint(0, 5)) if pst not in ("PLANNED", "CANCELLED") else None
        done_at = None
        produced = good = rej = 0
        if pst == "COMPLETED":
            done_at = min(now, started + dt.timedelta(days=rng.randint(2, 7)))
            rej = int(round(planned * rej_rate))
            produced = planned
            good = planned - rej
        elif pst in ("IN_PROGRESS", "PAUSED"):
            produced = int(planned * rng.uniform(.3, .85))
            rej = int(round(produced * rej_rate))
            good = produced - rej
        S["production"].add("production_orders", ["id", "reference", "order_id", "order_number", "status", "planned_quantity", "produced_quantity", "good_quantity",
                                                  "rejected_quantity", "due_date", "started_at", "completed_at", "notes", "created_at", "updated_at", "version"],
                            [poid, ref, o["oid"], o["onum"], pst, planned, produced, good, rej, due, started, done_at, TAG, o["created"] + dt.timedelta(hours=8),
                             done_at or started or o["created"] + dt.timedelta(hours=8), 1])
        for oi, (opname, wss) in enumerate(ops_def):
            if pst == "COMPLETED":
                ost = "COMPLETED"
            elif pst in ("IN_PROGRESS", "PAUSED"):
                ost = ["COMPLETED", "RUNNING", "READY", "PENDING"][oi] if oi < 3 else "PENDING"
                if pst == "PAUSED" and ost == "RUNNING":
                    ost = "BLOCKED"
            elif pst == "RELEASED":
                ost = "READY" if oi == 0 else "PENDING"
            else:
                ost = "PENDING"
            if pst == "CANCELLED":
                continue
            comp = planned if ost == "COMPLETED" else produced if ost == "RUNNING" else 0
            S["production"].add("production_operations", ["id", "production_order_id", "sequence", "name", "status", "workstation_id", "assigned_to", "planned_quantity",
                                                          "completed_quantity", "good_quantity", "rejected_quantity", "started_at", "completed_at", "created_at", "updated_at", "version"],
                                [uid("op", ref, oi), poid, oi + 1, opname, ost, ws_ids[rng.choice(wss)], rng.choice(["operator1", "operator2"]), planned, comp,
                                 comp - (rej if ost in ("COMPLETED", "RUNNING") and oi >= 1 else 0), rej if ost in ("COMPLETED", "RUNNING") and oi >= 1 else 0,
                                 started if ost in ("COMPLETED", "RUNNING", "BLOCKED") else None, done_at if ost == "COMPLETED" else None,
                                 o["created"] + dt.timedelta(hours=8), done_at or started or o["created"], 1])
        # quality inspection
        if pst in ("COMPLETED", "IN_PROGRESS") and (pst == "COMPLETED" or rng.random() < 0.5):
            iq = max(1, produced)
            rate = rej / iq
            res = "PASSED" if rate < 0.04 else "REWORK_REQUIRED" if rate < 0.07 else "FAILED"
            at = done_at or (started + dt.timedelta(days=1))
            iid = uid("insp", ref)
            S2.add("quality_inspections", ["id", "production_order_id", "order_id", "inspector", "inspected_quantity", "defect_quantity", "result", "comments",
                                           "inspected_at", "created_at", "updated_at"], [iid, poid, o["oid"], "quality", iq, rej, res, TAG, at, at, at])
            left = rej
            for di, (dname, w) in enumerate(DEFECTS):
                if left <= 0:
                    break
                qd = left if di == len(DEFECTS) - 1 else min(left, int(round(rej * w / 100 + rng.uniform(-0.6, 0.6))))
                if qd > 0:
                    S2.add("defects", ["id", "inspection_id", "defect_type", "quantity", "description", "created_at", "updated_at"],
                           [uid("defect", ref, di), iid, dname, qd, TAG, at, at])
                    left -= qd
        # incidents
        if pst != "CANCELLED" and rng.random() < 0.13:
            desc, sev = rng.choice(INCIDENTS)
            at = (started or o["created"]) + dt.timedelta(hours=rng.randint(2, 40))
            S["production"].add("incidents", ["id", "production_order_id", "reported_by", "severity", "description", "created_at", "updated_at"],
                                [uid("inc", ref), poid, rng.choice(["operator1", "operator2", "quality"]), sev, desc, min(at, now), min(at, now)])

    # ---- inventory -------------------------------------------------------------------------------------------
    for sku, bc, name, cat, unit, mn, final, wk, rcpt in MATERIALS:
        mid = ids["materials"].get(sku) or uid("material", sku)
        S["inventory"].add("materials", ["id", "sku", "name", "category", "unit", "min_threshold", "on_hand", "reserved", "active", "created_at", "updated_at", "barcode"],
                           [mid, sku, name, cat, unit, mn, final, 0, True, now - dt.timedelta(days=380), now, bc])
        moves = []
        lvl = 0.0
        low = final < mn
        for w in range(48):
            day = start + dt.timedelta(days=w * 7 + rng.randint(0, 4))
            if day > anchor:
                break
            fac = season[day.month] * rng.uniform(.75, 1.25)
            c = round(wk * fac, 0 if unit == "pcs" else 1)
            moves.append((day, "CONSUMPTION", -c, "Consommation production", f"semaine {w + 1}"))
            lvl -= c
            if rng.random() < 0.06:
                moves.append((day, "ADJUSTMENT", -round(wk * .1, 1), "Écart d'inventaire", "inventaire"))
                lvl -= round(wk * .1, 1)
            if lvl < mn * 1.6 + wk and not (low and (anchor - day).days < 50):
                moves.append((day + dt.timedelta(days=1), "RECEIPT", rcpt, "Réception fournisseur", f"BL-{uid('bl', sku, w)[:6].upper()}"))
                lvl += rcpt
            if rng.random() < 0.05:
                moves.append((day, "ISSUE", -round(wk * .15, 1), "Sortie atelier échantillons", "échantillon"))
                lvl -= round(wk * .15, 1)
        opening = round(final - lvl, 1)  # so that opening + sum(moves) == final
        S["inventory"].add("stock_movements", ["id", "material_id", "type", "quantity", "reason", "reference", "created_by", "created_at", "updated_at"],
                           [uid("mv-open", sku), mid, "RECEIPT", max(opening, 0), "Stock initial " + TAG, "INIT", "warehouse", dt.datetime(start.year, start.month, start.day, 8), dt.datetime(start.year, start.month, start.day, 8)])
        for mi_, (day, typ, qty, reason, ref) in enumerate(moves):
            ts = day_time(rng, min(day, anchor)) if isinstance(day, dt.date) and not isinstance(day, dt.datetime) else day
            S["inventory"].add("stock_movements", ["id", "material_id", "type", "quantity", "reason", "reference", "created_by", "created_at", "updated_at"],
                               [uid("mv", sku, mi_), mid, typ, abs(qty) if typ != "ADJUSTMENT" else qty, reason, ref, "warehouse", ts, ts])

    # ---- machines, telemetry, events, maintenance --------------------------------------------------------------
    for code, name, typ, status, mins, base in MACHINES:
        mid = ids["machines"].get(code) or uid("machine", code)
        S2.add("machines", ["id", "code", "name", "type", "status", "last_seen_at", "created_at", "updated_at"],
               [mid, code, name, typ, status, now - dt.timedelta(minutes=mins), now - dt.timedelta(days=400), now])
        counter = 0
        t = dt.datetime(start.year, start.month, start.day)
        while t <= now:
            recent = (now - t).days < 21
            step = 1 if recent else 12
            h = t.hour
            work = t.weekday() < 6 and 7 <= h <= 18
            stat = "RUNNING" if work and rng.random() < 0.82 else "IDLE"
            if (now - t).days < 3 and status in ("ERROR", "STOPPED", "MAINTENANCE"):
                stat = status
            if stat == "RUNNING":
                counter += rng.randint(20, 160)
            temp = base * (1 if stat == "RUNNING" else .45) + rng.uniform(-3, 3)
            if stat == "ERROR":
                temp = base * 1.5
            S2.add("telemetry", ["id", "machine_id", "recorded_at", "status", "temperature", "counter", "speed", "cycle_time_seconds", "created_at", "updated_at"],
                   [uid("tel", code, t.isoformat()), mid, t, stat, round(temp, 1), counter, round(rng.uniform(40, 95), 1) if stat == "RUNNING" else 0.0,
                    round(rng.uniform(28, 55), 1) if stat == "RUNNING" else None, t, t])
            t += dt.timedelta(hours=step)
        for e in range(rng.randint(18, 34)):
            at = now - dt.timedelta(days=rng.uniform(0, 330), hours=rng.uniform(0, 12))
            typ = wchoice(rng, [("STATUS_CHANGE", 45), ("ALARM", 25), ("OFFLINE", 12), ("BACK_ONLINE", 12), ("OVERHEAT", 6 if typ != "OTHER" else 1)])
            sev, msg = EVENT_MSG[typ]
            S2.add("machine_events", ["id", "machine_id", "occurred_at", "type", "severity", "message", "created_at", "updated_at"],
                   [uid("evt", code, e), mid, at, typ, sev, f"{msg} ({code})", at, at])
        for k in range(rng.randint(3, 6)):
            title, prio = rng.choice(MAINT)
            at = now - dt.timedelta(days=rng.uniform(5, 330))
            st = "DONE" if (now - at).days > 20 else wchoice(rng, [("DONE", 40), ("IN_PROGRESS", 30), ("OPEN", 30)])
            S2.add("maintenance_orders", ["id", "machine_id", "title", "description", "status", "priority", "requested_by", "closed_at", "created_at", "updated_at"],
                   [uid("mnt", code, k), mid, title, f"{TAG} {title} sur {name}", st, prio, "maintenance", at + dt.timedelta(days=rng.randint(1, 4)) if st == "DONE" else None, at, at])
        if status in ("ERROR", "MAINTENANCE", "STOPPED"):
            S2.add("maintenance_orders", ["id", "machine_id", "title", "description", "status", "priority", "requested_by", "closed_at", "created_at", "updated_at"],
                   [uid("mnt-now", code), mid, "Intervention en cours" if status != "STOPPED" else "Diagnostic arrêt machine", f"{TAG} état actuel {status}",
                    "IN_PROGRESS" if status == "MAINTENANCE" else "OPEN", "HIGH", "maintenance", None, now - dt.timedelta(hours=14), now - dt.timedelta(hours=14)])
    return S, ords, n_late


def lines_of(o):
    return o["lines"]


# ------------------------------------------------------------------ database plumbing
def psql_env():
    pw = os.environ.get("PGPASSWORD") or os.environ.get("POSTGRES_ADMIN_PASSWORD")
    if not pw:
        sys.exit("Set PGPASSWORD or POSTGRES_ADMIN_PASSWORD")
    e = dict(os.environ, PGPASSWORD=pw)
    base = ["psql", "-h", os.environ.get("PF_PG_HOST", "localhost"), "-p", os.environ.get("PF_PG_PORT", "5433"), "-U", os.environ.get("PF_PG_USER", "printflow_admin"),
            "-v", "ON_ERROR_STOP=1", "-X"]
    return base, e


DBS = {"customer": "customer", "catalog": "catalog", "order": "order", "payment": "payment", "production": "production", "inventory": "inventory", "iot": "iotquality"}


def run_sql(db, sql=None, file=None, query=None):
    base, env = psql_env()
    pre = os.environ.get("PF_DB_PREFIX", "printflow_")
    dbname = pre + DBS.get(db, db)
    sql_input = None
    if shutil.which("psql"):
        cmd = base + ["-d", dbname]
        if query:
            cmd += ["-At", "-F", "|", "-c", query]
        elif file:
            cmd += ["-1", "-f", file]
    else:
        container = os.environ.get("PF_PG_CONTAINER", "printflow-postgres-1")
        user = os.environ.get("PF_PG_USER", "printflow_admin")
        cmd = ["docker", "exec", "-i", "-e", f"PGPASSWORD={env['PGPASSWORD']}", container,
               "psql", "-U", user, "-v", "ON_ERROR_STOP=1", "-X", "-d", dbname]
        if query:
            cmd += ["-At", "-F", "|", "-c", query]
        elif file:
            cmd += ["-1"]
            sql_input = Path(file).read_text(encoding="utf-8")
    r = subprocess.run(cmd, env=env, input=sql_input, capture_output=True, text=True, encoding="utf-8")
    if r.returncode:
        raise RuntimeError(f"{db}: {r.stderr.strip()[:400]}")
    return r.stdout


def read_ids():
    def rd(db, q_):
        try:
            return [l.split("|") for l in run_sql(db, query=q_).splitlines() if l]
        except RuntimeError as e:
            print("  warning:", e)
            return []
    return {"customers": {r[1]: r[0] for r in rd("customer", "select id,customer_code from customers")},
            "products": {r[1]: r[0] for r in rd("catalog", "select id,reference from products")},
            "variants": {r[1]: r[0] for r in rd("catalog", "select id,sku from product_variants")},
            "materials": {r[1]: r[0] for r in rd("inventory", "select id,sku from materials")},
            "machines": {r[1]: r[0] for r in rd("iot", "select id,code from machines")},
            "workstations": {r[1]: r[0] for r in rd("production", "select id,code from workstations")}}


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--anchor", help="YYYY-MM-DD = 'today' for the history (default: today)")
    ap.add_argument("--seed", type=int, default=2026)
    ap.add_argument("--dry-run", action="store_true")
    ap.add_argument("--out", default=os.path.join(tempfile.gettempdir(), "printflow-history"))
    a = ap.parse_args()
    anchor = dt.date.fromisoformat(a.anchor) if a.anchor else dt.date.today()
    ids = {k: {} for k in ("customers", "products", "variants", "materials", "machines", "workstations")}
    if not a.dry_run:
        # pass 1 (ensure reference rows by code) -> read back real ids -> pass 2 (history)
        S0, _, _ = build(anchor, a.seed, ids)
        out = Path(a.out); out.mkdir(parents=True, exist_ok=True)
        print("1/3 reference rows (customers, catalog, materials, machines, workstations)...")
        for k, tables in (("customer", ("customers", "addresses", "contacts")), ("catalog", ("products", "product_variants")), ("inventory", ("materials",)),
                          ("iot", ("machines",)), ("production", ("workstations",))):
            s = Sink()
            for key in S0[k].order:
                if key[0] in tables:
                    s.rows[key] = S0[k].rows[key]; s.order.append(key)
            f = out / f"ref_{k}.sql"; f.write_text(s.sql(), encoding="utf-8"); run_sql(k, file=str(f))
        ids = read_ids()
    print("2/3 generating history...")
    S, ords, n_late = build(anchor, a.seed, ids)
    out = Path(a.out); out.mkdir(parents=True, exist_ok=True)
    for k, s in S.items():
        (out / f"hist_{k}.sql").write_text(s.sql(), encoding="utf-8")
    # current-state columns this script owns (always the same values)
    mats = ["BEGIN;"] + [f"UPDATE materials SET on_hand={m[6]}, updated_at=now() WHERE sku={q(m[0])};" for m in MATERIALS] + ["COMMIT;"]
    mach = ["BEGIN;"] + [f"UPDATE machines SET status={q(m[3])}, last_seen_at=now() - interval '{m[4]} minutes', updated_at=now() WHERE code={q(m[0])};" for m in MACHINES] + ["COMMIT;"]
    # nothing may be dated in the future: clamp tagged rows (also repairs rows written by an earlier run)
    clamp_iot = ["UPDATE quality_inspections SET inspected_at=LEAST(inspected_at, now()), created_at=LEAST(created_at, now()), updated_at=LEAST(updated_at, now()) WHERE comments LIKE '%[DEMO-HIST]%';",
                 "UPDATE defects SET created_at=LEAST(created_at, now()), updated_at=LEAST(updated_at, now()) WHERE description LIKE '%[DEMO-HIST]%';"]
    mach = mach[:-1] + clamp_iot + ["COMMIT;"]
    (out / "hist_iot_state.sql").write_text("\n".join(mach) + "\n", encoding="utf-8")
    (out / "hist_order_state.sql").write_text("BEGIN;\nUPDATE sales_orders SET created_at=LEAST(created_at, now()), updated_at=LEAST(updated_at, now()) WHERE notes LIKE '%[DEMO-HIST]%';\nUPDATE order_status_history SET changed_at=LEAST(changed_at, now()), created_at=LEAST(created_at, now()), updated_at=LEAST(updated_at, now()) WHERE comment LIKE '%[DEMO-HIST]%';\nUPDATE quotes SET created_at=LEAST(created_at, now()), updated_at=LEAST(updated_at, now()) WHERE notes LIKE '%[DEMO-HIST]%';\nCOMMIT;\n", encoding="utf-8")
    (out / "hist_payment_state.sql").write_text("BEGIN;\nUPDATE payments SET created_at=LEAST(created_at, now()), updated_at=LEAST(updated_at, now()) WHERE order_number LIKE 'PF-H-%';\nCOMMIT;\n", encoding="utf-8")
    (out / "hist_production_state.sql").write_text("BEGIN;\nUPDATE production_orders SET started_at=LEAST(started_at, now()), completed_at=LEAST(completed_at, now()), updated_at=LEAST(updated_at, now()) WHERE notes LIKE '%[DEMO-HIST]%';\nUPDATE production_operations SET started_at=LEAST(started_at, now()), completed_at=LEAST(completed_at, now()), updated_at=LEAST(updated_at, now()) WHERE production_order_id IN (SELECT id FROM production_orders WHERE notes LIKE '%[DEMO-HIST]%');\nUPDATE incidents SET created_at=LEAST(created_at, now()), updated_at=LEAST(updated_at, now()) WHERE production_order_id IN (SELECT id FROM production_orders WHERE notes LIKE '%[DEMO-HIST]%');\nCOMMIT;\n", encoding="utf-8")
    (out / "hist_inventory_state.sql").write_text("\n".join(mats) + "\n", encoding="utf-8")
    cnt = {t: n for s in S.values() for t, n in s.count().items()}
    print("  rows generated:", ", ".join(f"{t}={n}" for t, n in sorted(cnt.items())))
    st = {}
    for o in ords:
        st[o["st"]] = st.get(o["st"], 0) + 1
    print("  orders by status:", st, "| late open OFs:", n_late)
    if a.dry_run:
        print("dry-run: SQL files written to", out)
        return
    print("3/3 applying (each file in one transaction, ON CONFLICT DO NOTHING)...")
    for k in S:
        try:
            run_sql(k, file=str(out / f"hist_{k}.sql"))
            print("  ok", k)
        except RuntimeError as e:
            print("  SKIPPED", k, "-", e, "(start that service once so Flyway creates its tables, then re-run)")
    run_sql("inventory", file=str(out / "hist_inventory_state.sql"))
    run_sql("iot", file=str(out / "hist_iot_state.sql"))
    run_sql("production", file=str(out / "hist_production_state.sql"))
    run_sql("order", file=str(out / "hist_order_state.sql"))
    run_sql("payment", file=str(out / "hist_payment_state.sql"))
    print("done. Re-running is safe (no duplicates).")


if __name__ == "__main__":
    main()
