#!/usr/bin/env bash
# Initialise la base Odoo de PrintFlow. Idempotent : peut être relancé sans risque, même Odoo démarré.
#  - la base n'est créée que si elle n'existe pas ;
#  - seuls les modules autorisés MANQUANTS sont installés (relancer « -i » sur un module installé recharge ses données) ;
#  - la finalisation (plan comptable, mot de passe admin, utilisateur technique, documents) est rejouable.
# Exécuté par le service one-shot `odoo-init` de docker-compose.yml (profil odoo-init).
set -euo pipefail
# docker-compose.yml n'exige pas ces variables (sinon `docker compose up` échouerait pour toute l'équipe) : on les vérifie ici.
for v in PASSWORD ODOO_ADMIN_PASSWORD ODOO_CONNECTOR_PASSWORD; do
  if [ -z "${!v:-}" ]; then
    name="$v"; [ "$v" = PASSWORD ] && name=ODOO_DB_PASSWORD
    echo "ERREUR : $name est vide. Copier le bloc de infrastructure/odoo/odoo.env.example dans .env." >&2
    exit 1
  fi
done
DB="${ODOO_DB_NAME:-printflow}"
DBARGS=(--db_host="$HOST" --db_user="$USER" --db_password="$PASSWORD")
ALLOWED_MODULES="account,l10n_ma,purchase,contacts"   # CADRAGE §4 : jamais mrp, stock, sale, quality, maintenance

# Petite requête SQL (psycopg2 est fourni par l'image Odoo). Affiche le résultat, une valeur par ligne.
sql() {
  python3 - "$1" "$2" <<'PY'
import os, sys, psycopg2
db, query = sys.argv[1], sys.argv[2]
try:
    conn = psycopg2.connect(host=os.environ["HOST"], user=os.environ["USER"], password=os.environ["PASSWORD"], dbname=db)
except psycopg2.OperationalError:
    sys.exit(0)  # base absente : aucun résultat
with conn, conn.cursor() as cur:
    cur.execute(query)
    for row in cur.fetchall():
        print(row[0])
PY
}

if [ -z "$(sql postgres "SELECT 1 FROM pg_database WHERE datname = '$DB'")" ]; then
  echo "[1/5] Base '$DB' absente : création (module base uniquement)"
  odoo "${DBARGS[@]}" -d "$DB" -i base --without-demo=all --stop-after-init --no-http --log-level=warn
  echo "[2/5] Société : Maroc, MAD (avant la compta, pour charger le plan comptable marocain)"
  odoo shell "${DBARGS[@]}" -d "$DB" --no-http --log-level=warn < /init/01_company.py
else
  echo "[1-2/5] Base '$DB' déjà présente : création et réglage société ignorés"
fi

INSTALLED="$(sql "$DB" "SELECT name FROM ir_module_module WHERE state = 'installed'")"
MISSING=""
for m in ${ALLOWED_MODULES//,/ }; do
  grep -qx "$m" <<<"$INSTALLED" || MISSING="${MISSING:+$MISSING,}$m"
done
if [ -n "$MISSING" ]; then
  echo "[3/5] Installation des modules autorisés manquants : $MISSING"
  odoo "${DBARGS[@]}" -d "$DB" -i "$MISSING" --without-demo=all --stop-after-init --no-http --log-level=warn
else
  echo "[3/5] Modules autorisés déjà installés : $ALLOWED_MODULES"
fi

echo "[4/5] Plan comptable marocain, mot de passe admin, utilisateur technique du connecteur"
odoo shell "${DBARGS[@]}" -d "$DB" --no-http --log-level=warn < /init/02_finalize.py

echo "[5/5] Documents : logo, mise en page, mentions légales (ICE, IF, RC, TP, CNSS)"
odoo shell "${DBARGS[@]}" -d "$DB" --no-http --log-level=warn < /init/03_documents.py

echo "Odoo prêt : base '$DB'."
