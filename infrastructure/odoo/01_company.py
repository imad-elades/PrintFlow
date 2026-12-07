# Exécuté dans `odoo shell` (variable `env` fournie par Odoo). Idempotent.
# Règle la société AVANT l'installation de la comptabilité : Odoo choisit le plan comptable d'après le pays.
import os

company = env.company
morocco = env.ref("base.ma")
mad = env.ref("base.MAD")
if not mad.active:
    mad.active = True

company.write({
    "name": os.environ.get("ODOO_COMPANY_NAME", "PrintFlow Atelier"),
    "country_id": morocco.id,
    "currency_id": mad.id,
})
env.cr.commit()
print(f"  société='{company.name}' pays={company.country_id.code} devise={company.currency_id.name}")
