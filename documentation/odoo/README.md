# PrintFlow × Odoo — mode d'emploi

Odoo 17 Community = **ERP financier** de PrintFlow (facture légale, comptabilité, achats). Pourquoi et périmètre : [CADRAGE.md](CADRAGE.md).

## Ce qui est livré (étape 2)

| Fichier | Rôle |
|---|---|
| `docker-compose.odoo.yml` | Stack Odoo **autonome** (projet `printflow-odoo`) : `odoo-db` (Postgres dédié), `odoo` (17.0, figé), `odoo-init` (one-shot) |
| `infrastructure/odoo/init.sh` | Initialisation **idempotente** : base, société, modules autorisés manquants, finalisation |
| `infrastructure/odoo/01_company.py` | Société au **Maroc**, devise **MAD** (avant la compta → plan comptable marocain) |
| `infrastructure/odoo/02_finalize.py` | Plan comptable `ma`, mot de passe admin, utilisateur technique du connecteur |
| `infrastructure/odoo/odoo.env.example` | Variables `ODOO_*` à copier dans `.env` |
| `infrastructure/odoo/verify.py` | Contrôle **par l'API**, avec l'utilisateur technique (comme le futur connecteur) |

La stack PrintFlow n'est pas modifiée : aucun service, ni `docker-compose.yml`, ni `.env.example` touché.

## Démarrer

```sh
# 1. une seule fois : copier le bloc ODOO_* dans .env et remplacer les change-me
cat infrastructure/odoo/odoo.env.example >> .env

# 2. base + initialisation (relançable sans risque)
docker compose -f docker-compose.odoo.yml up -d odoo-db
docker compose -f docker-compose.odoo.yml --profile init run --rm odoo-init

# 3. Odoo
docker compose -f docker-compose.odoo.yml up -d odoo          # http://localhost:8069  (admin / ODOO_ADMIN_PASSWORD)

# 4. contrôle
python3 infrastructure/odoo/verify.py                       # doit finir par « TOUT EST OK »
```

Arrêter : `docker compose -f docker-compose.odoo.yml stop` (PrintFlow continue). Tout effacer côté Odoo : `docker compose -f docker-compose.odoo.yml down -v`.

## Ce que `verify.py` garantit

- Authentification de l'utilisateur technique `printflow-connector`.
- Société Maroc, devise MAD, **TVA vente 20 %** par défaut (plan comptable `l10n_ma`).
- Modules autorisés installés (`account`, `l10n_ma`, `purchase`, `contacts`) et **aucun module interdit** (`mrp`, `stock`, `sale`, `sale_management`, `quality`, `maintenance`, `purchase_stock`).
- Inscription libre fermée ; interface **en français** (traductions réellement chargées) et fuseau **Africa/Casablanca**.
- Droits suffisants : création contact + produit + facture brouillon (2 × 10 MAD = 20 HT → 4 TVA → 24 TTC), puis nettoyage.

## Sécurité

- Odoo écoute sur `127.0.0.1` uniquement ; une seule base servie (`--db-filter`), **gestionnaire de bases désactivé** (`--no-database-list`).
- Le mot de passe `admin` par défaut d'une base neuve est remplacé à l'init.
- **Inscription libre fermée** (`auth_signup.invitation_scope = b2b`) : Odoo 17 l'active par défaut, ce qui afficherait
  « Don't have an account? » et laisserait n'importe qui créer un compte. Vérifié par `verify.py`.
- Utilisateur technique au **moindre privilège** : Utilisateur interne, Création de contacts, Facturation, Achats/Administrateur (plus petit groupe qui autorise la création de produits sans ouvrir les réglages comptables). Pas d'administration Odoo.
- En production : remplacer le mot de passe du connecteur par une **clé API Odoo** (même paramètre côté JSON-RPC).

## Pièges rencontrés (et corrigés)

- Relancer `odoo -i <module>` sur un module **déjà installé** recharge ses données ; avec Odoo démarré → verrou sur une tâche planifiée et échec. `init.sh` n'installe donc que les modules **manquants** et ne crée la base que si elle est absente.
- Un `odoo shell` est un processus séparé : un serveur Odoo démarré gardait en cache les anciens droits. `02_finalize.py` envoie le signal d'invalidation de cache d'Odoo (`registry.signal_changes()`).
