# Exécuté dans `odoo shell` (variable `env` fournie par Odoo). Idempotent.
# Identité de la société sur les factures et demandes de prix : logo, adresse, mentions légales marocaines
# (ICE, IF, RC, taxe professionnelle, CNSS) et mise en page. Sans elles, une facture imprimée n'est pas conforme.
# Seules les variables RENSEIGNÉES sont écrites : ce que le comptable saisit dans Odoo n'est jamais effacé par une
# variable vide (Paramètres > Sociétés pour l'adresse, Paramètres > Mise en page des documents pour le reste).
import base64, os
from markupsafe import Markup, escape

company = env.company
var = lambda name: os.environ.get(name, "").strip()

# 1) Coordonnées (champs standard d'Odoo). L'ICE va dans company_registry : c'est le champ « ICE » de l10n_ma,
#    qui l'imprime aussi sous l'adresse des clients marocains.
fields = {"street": "ODOO_COMPANY_STREET", "zip": "ODOO_COMPANY_ZIP", "city": "ODOO_COMPANY_CITY",
          "phone": "ODOO_COMPANY_PHONE", "email": "ODOO_COMPANY_EMAIL", "website": "ODOO_COMPANY_WEBSITE",
          "company_registry": "ODOO_COMPANY_ICE"}
values = {f: var(v) for f, v in fields.items() if var(v)}
if values:
    company.write(values)

# 2) Logo (fichier du dépôt, couleur et icône de l'interface PrintFlow) et mise en page « Light » aux couleurs PrintFlow.
logo = "/init/branding/printflow-logo.png"
if os.path.isfile(logo):
    with open(logo, "rb") as f:
        data = base64.b64encode(f.read())
    if company.logo != data:
        company.logo = data
company.write({
    "external_report_layout_id": env.ref("web.external_layout_standard").id,
    "paperformat_id": env.ref("base.paperformat_euro").id,      # A4
    "primary_color": "#d9480f",
    "secondary_color": "#1f2937",
})

# 2b) Les PDF sont rendus par wkhtmltopdf DANS le conteneur, qui recharge styles et logo depuis web.base.url, l'adresse
#     vue par le navigateur (http://localhost:8070, https://erp.exemple.ma…) : injoignable de l'intérieur, d'où des PDF
#     sans mise en page (constaté : ConnectionRefusedError avec ODOO_HOST_PORT=8070). report.url = Odoo lui-même.
env["ir.config_parameter"].sudo().set_param("report.url", "http://localhost:8069")

# 3) En-tête : nom et adresse. Pied de page : toutes les mentions légales sur une ligne, comme sur les factures marocaines.
#    L'IF n'est pas mis dans le champ « N° TVA » : Odoo l'imprimerait sous le libellé « Tax ID ».
#    Régénérés seulement quand l'identité est fournie par les variables (sinon : ce qui est saisi dans Odoo reste).
IDENTITY = list(fields.values()) + ["ODOO_COMPANY_RC", "ODOO_COMPANY_IF", "ODOO_COMPANY_PATENTE", "ODOO_COMPANY_CNSS", "ODOO_COMPANY_CAPITAL"]
legal = [("RC", var("ODOO_COMPANY_RC")), ("IF", var("ODOO_COMPANY_IF")), ("ICE", company.company_registry or ""),
         ("TP", var("ODOO_COMPANY_PATENTE")), ("CNSS", var("ODOO_COMPANY_CNSS"))]
from_env = any(var(v) for v in IDENTITY)
if from_env:
    address = [company.street, " ".join(x for x in (company.zip, company.city) if x), "Maroc"]
    contact = " · ".join(x for x in (company.phone, company.email, company.website) if x)
    lines = [Markup("<b>%s</b>") % company.name] + [escape(x) for x in address if x] + ([escape(contact)] if contact else [])
    company.company_details = Markup("<br/>").join(lines)
    footer = " · ".join([company.name] + [f"{label} {value}" for label, value in legal if value])
    if var("ODOO_COMPANY_CAPITAL"):
        footer += f" · Capital {var('ODOO_COMPANY_CAPITAL')}"
    company.report_footer = Markup("<p style='text-align:center'>%s</p>") % footer

# 4) Les étapes « Données de la société » et « Mise en page » du panneau d'accueil sont faites : on les coche.
Step = env["onboarding.onboarding.step"]
for xml_id in ("account.onboarding_onboarding_step_company_data", "account.onboarding_onboarding_step_base_document_layout"):
    if company.street or xml_id.endswith("document_layout"):
        try:
            Step.action_validate_step(xml_id)
        except Exception as e:  # noqa: BLE001 — confort d'affichage seulement
            print(f"  (étape d'accueil {xml_id} non cochée : {e})")
env.cr.commit()
env.registry.clear_cache()        # un serveur Odoo déjà démarré voit tout de suite le nouveau logo (cf. 02_finalize.py)
env.registry.signal_changes()

if from_env:
    required = {"adresse": company.street, "ICE": company.company_registry, "RC": var("ODOO_COMPANY_RC"),
                "IF": var("ODOO_COMPANY_IF"), "TP": var("ODOO_COMPANY_PATENTE")}
    missing = [k for k, v in required.items() if not v]
    state = f"À COMPLÉTER pour des factures conformes : {', '.join(missing)}" if missing else "mentions légales complètes"
else:
    state = "identité non fournie par .env (ODOO_COMPANY_*) : celle saisie dans Odoo est gardée"
print(f"  documents : logo={'oui' if company.logo else 'non'}, mise en page Light A4 ; {state}")
