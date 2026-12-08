# Exécuté dans `odoo shell` (variable `env` fournie par Odoo). Idempotent.
import os

company = env.company

# 1) Plan comptable marocain (l10n_ma). Normalement chargé à l'installation grâce au pays ; sinon on le force.
if company.chart_template != "ma":
    env["account.chart.template"].try_loading("ma", company=company, install_demo=False)
    env.cr.commit()

# 1b) Français + fuseau horaire du Maroc. Les traductions ne sont chargées qu'une fois (opération longue).
LANG, TZ = "fr_FR", "Africa/Casablanca"
if not env["res.lang"].search([("code", "=", LANG)]):          # active_test : ne trouve que les langues actives
    env["res.lang"]._activate_lang(LANG)
    env["ir.module.module"].search([("state", "=", "installed")])._update_translations([LANG])
    env.cr.commit()
company.partner_id.write({"lang": LANG, "tz": TZ})             # langue des documents de la société

# 2) Le compte admin d'une base neuve a le mot de passe « admin » : on le remplace.
env.ref("base.user_admin").write({"password": os.environ["ODOO_ADMIN_PASSWORD"], "lang": LANG, "tz": TZ})

# 2b) Pas d'inscription libre (« Don't have an account? ») : un ERP financier n'accepte que des comptes invités.
#     Odoo 17 met « b2c » (inscription libre) par défaut quand auth_signup est installé (dépendance des modules).
env["ir.config_parameter"].sudo().set_param("auth_signup.invitation_scope", "b2b")

# 3) Utilisateur technique du connecteur : droits limités à ce dont il a besoin (moindre privilège).
#    Facturation (factures clients), création de contacts, et Achats/Administrateur : c'est le plus petit groupe
#    qui autorise la création de produits (copies du catalogue PrintFlow) sans ouvrir les réglages comptables
#    (journaux, taxes), contrairement à « Facturation/Administrateur ». Pas d'administration Odoo.
login = os.environ.get("ODOO_CONNECTOR_LOGIN", "printflow-connector")
groups = [
    env.ref("base.group_user").id,
    env.ref("base.group_partner_manager").id,
    env.ref("account.group_account_invoice").id,
    env.ref("purchase.group_purchase_manager").id,
]
Users = env["res.users"].with_context(no_reset_password=True, active_test=False)
user = Users.search([("login", "=", login)], limit=1)
values = {
    "name": "PrintFlow Connector (technique)",
    "login": login,
    "password": os.environ["ODOO_CONNECTOR_PASSWORD"],
    "active": True,
    "lang": LANG,   # les contacts créés par le connecteur héritent de sa langue → factures en français
    "tz": TZ,
    "company_id": company.id,
    "company_ids": [(6, 0, [company.id])],
    "groups_id": [(6, 0, groups)],
}
if user:
    user.write(values)
else:
    user = Users.create(values)
env.cr.commit()
# `odoo shell` est un processus à part : sans ce signal, un serveur Odoo déjà démarré garderait
# en cache les anciens droits (constaté le 2026-12-07 : refus « product.product » jusqu'au redémarrage).
env.registry.clear_cache()
env.registry.signal_changes()

sale_tax = company.account_sale_tax_id
print(f"  plan comptable={company.chart_template} devise={company.currency_id.name} "
      f"TVA vente par défaut='{sale_tax.name}' ({sale_tax.amount}%)")
print(f"  utilisateur technique='{user.login}' (id={user.id}) langue={user.lang} fuseau={user.tz}")
