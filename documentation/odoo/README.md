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
- `/status` et `/invoices` n'ont **pas d'authentification** (vue opérateur locale) : port publié sur `127.0.0.1` uniquement,
  joignable aussi depuis les réseaux Docker internes. Pour les ouvrir plus largement, les passer d'abord derrière le
  gateway (JWT, rôle manager). Aucun nom de client n'y figure : numéros de commande et de facture, montants, statuts.

## Pièges rencontrés (et corrigés)

- Une facture **brouillon** peut déjà porter un numéro (`INV/2026/00001`) : Odoo le *propose* pour la toute première facture
  d'un journal (pour qu'on puisse changer le format). Ce n'est pas un numéro légal : le connecteur ne l'affiche qu'une fois
  la facture validée.
- Relancer `odoo -i <module>` sur un module **déjà installé** recharge ses données ; avec Odoo démarré → verrou sur une tâche planifiée et échec. `init.sh` n'installe donc que les modules **manquants** et ne crée la base que si elle est absente.
- Un `odoo shell` est un processus séparé : un serveur Odoo démarré gardait en cache les anciens droits. `02_finalize.py` envoie le signal d'invalidation de cache d'Odoo (`registry.signal_changes()`).

## Connecteur `backend/odoo-connector` (étape 3)

Service Spring Boot 3.3 / Java 21 (port 8094), même structure que les autres services. **Désactivé par défaut**
(`ODOO_ENABLED=false` → log « nothing will be synchronised ») ; activé sans configuration complète → refuse de démarrer.

| Classe | Rôle |
|---|---|
| `OdooProperties` | Réglages `ODOO_*`, contrôle au démarrage, mot de passe jamais affiché |
| `OdooClient` | API externe officielle d'Odoo en JSON-RPC : `authenticate`, `executeKw` ; uid mémorisé ; toute erreur → `OdooException` |
| `PrintFlowReader` | **Lecture seule** de PrintFlow (uniquement des GET) : commandes `DELIVERED` (toutes les pages), détail d'une commande (lignes), client (nom, ICE) |
| `KeycloakTokenSource` | Jeton Keycloak mis en cache ; mode `bot-user` (compte `odoo-bot`) ou `service-account` (`PRINTFLOW_AUTH_MODE`, cf. CADRAGE §7 Q3) |
| `OdooInvoicer` | **Flux F1** : une commande livrée → client Odoo (réf = code PrintFlow, ICE dans `company_registry`) + facture (origine = n° de commande, TVA 20 %). **Jamais deux factures** pour une commande (même annulée). Brouillon par défaut. Contrôle HT Odoo = total PrintFlow |
| `InvoiceSync` | Parcourt toutes les commandes `DELIVERED` ; demande d'abord à Odoo, **en une requête**, lesquelles sont déjà facturées (leur détail n'est même pas lu) ; une commande en échec n'arrête pas les autres (réessayée au passage suivant). Relit Odoo seulement s'il vient de créer des factures (pour F2) |
| `InvoiceStatusReader` | **Lecture seule** d'Odoo, une requête par 200 commandes : la facture de chaque commande (n° légal, état, paiement, reste dû, échéance). Sert à F1 (sauter) **et** à F2 (afficher). Facture annulée puis refaite à la main : la facture vivante l'emporte |
| `PaymentStatus` | **Flux F2** : traduit `state` + `payment_state` d'Odoo en `DRAFT`, `UNPAID`, `PARTIAL`, `IN_PAYMENT`, `PAID`, `REVERSED`, `CANCELLED` (valeurs brutes d'Odoo conservées à côté) |
| `SyncScheduler` | Toutes les 60 s (`ODOO_SYNC_INTERVAL_MS`), **seulement si** `ODOO_ENABLED=true` : F1+F2 puis F3 (`ODOO_PURCHASE_ENABLED`). Chaque flux est protégé séparément : l'échec de l'un (PrintFlow ou Odoo injoignable) est noté, jamais fatal, et n'arrête pas l'autre |
| `StatusController` | `GET /status` : activé ?, règles (HT/TTC, brouillon), dernier passage (livrées, créées, déjà facturées, échecs + raison), **résumé des paiements** (nombre par statut, reste à encaisser). `GET /invoices` : la facture de chaque commande livrée. **Aucun secret affiché** |
| `HttpTimeouts` | Délais de connexion (5 s) et de réponse (30 s) sur tous les appels sortants : un serveur qui ne répond plus fait échouer le passage au lieu de bloquer la synchro pour toujours |
| `InventoryReader` | **Flux F3**, lecture seule de l'inventaire : alertes de stock et dernière réception (`RECEIPT`) d'une matière, avec le **compte de service** (`ROLE_SERVICE` lit déjà le stock ; `odoo-bot` non) |
| `OdooPurchaser` | **Flux F3** côté Odoo : matière → produit d'achat (réf = SKU, unité convertie), fournisseur = 1ᵉʳ de l'onglet Achats, demande de prix **brouillon** (jamais confirmée ni envoyée par le connecteur), situation du stock en notes |
| `Replenishment` | **Flux F3** : une demande par fournisseur regroupant ses matières ; rien si une demande existe déjà depuis la dernière réception (même annulée) ; sans fournisseur → « à définir » ; quantité = 2 × seuil − disponible (≥ minimum fournisseur) |

```sh
cd backend/odoo-connector && ./mvnw package      # 82 tests (faux Odoo, faux PrintFlow, faux Keycloak, serveur muet)
```

Vérifié aussi contre le vrai Odoo local : authentification, lecture des taxes, **création de taxe refusée** (moindre privilège),
mauvais mot de passe et Odoo injoignable → messages clairs. Et contre le vrai PrintFlow : en `bot-user`, lecture de la commande
livrée, de ses lignes et du client (ICE) ; en `service-account`, refus 403 expliqué (renvoie vers CADRAGE §7 Q3).

Compte technique PrintFlow (mode `bot-user`), à créer une fois, Keycloak démarré :
```sh
python3 infrastructure/odoo/provision_printflow_bot.py     # idempotent
```

**Flux F1 vérifié de bout en bout (2026-12-07)** sur PrintFlow et Odoo locaux : commande livrée PF-2026-36BAE7F7 →
client « Atlas Trail & Outdoor SARL » (ICE 002987654000012, Maroc, français) + facture brouillon
80 × T-shirt coton 180g à 42,75 → **HT 3 420 + TVA 684 = TTC 4 104 MAD**. Relancé : `ALREADY_INVOICED`, aucune 2ᵉ facture.

Choix de facturation : **brouillon par défaut** (le comptable valide et obtient le numéro légal ; `ODOO_AUTO_POST=true` pour
valider automatiquement) ; prix PrintFlow considérés **HT** (`ODOO_PRICES_INCLUDE_TAX`, en attente de la réponse de l'équipe) ;
un ICE invalide (≠ 15 chiffres) n'empêche pas la facture : il est omis et signalé.
Non ajouté à `scripts/build-all.sh` (fichier commun) tant que l'équipe n'a pas validé le cadrage.

### Le faire tourner tout seul

Prérequis : stack PrintFlow démarrée (le connecteur rejoint son réseau `printflow_default`), Odoo démarré, compte `odoo-bot` créé.

```sh
(cd backend/odoo-connector && ./mvnw -q package -DskipTests)
ODOO_ENABLED=true docker compose -f docker-compose.odoo.yml --profile connector up -d --build odoo-connector
curl -s http://localhost:8094/status        # état + dernier passage + résumé des paiements (F2)
curl -s http://localhost:8094/invoices      # facture de chaque commande livrée : n°, statut, reste dû, échéance
docker logs -f printflow-odoo-odoo-connector-1
```

Sans `ODOO_ENABLED=true` (valeur de `.env` : `false`), le conteneur démarre mais ne synchronise rien.
Arrêter : `docker compose -f docker-compose.odoo.yml --profile connector stop odoo-connector`.
`restart: on-failure:5` : une configuration invalide ne tourne pas en boucle de redémarrage ; `mem_limit: 384m`.

**Vérifié en conteneur (2026-12-07)**, passage toutes les 30 s :
- commande PF-2026-5A8C73B7 passée à `DELIVERED` par le compte démo `sales` → facture brouillon créée **seule, 13 s plus tard**
  (client « CasaBlues Events SAS », HT 5 700 + TVA 1 140 = TTC 6 840 MAD) ; passages suivants : 0 créée, 2 déjà facturées ;
  dans Odoo, exactement une facture par commande ;
- Odoo arrêté → `/status` affiche `runError: Odoo unreachable…`, le connecteur ne redémarre pas ; Odoo relancé → reprise
  au passage suivant, sans erreur ni doublon.

**Flux F2 vérifié (2026-12-07)** : le comptable (compte `admin`) valide la facture de PF-2026-36BAE7F7 et enregistre
2 000 MAD → au passage suivant, `/invoices` affiche `INV/2026/00001`, `PARTIAL`, reste 2 104 ; `/status` :
1 `DRAFT` + 1 `PARTIAL`, **reste à encaisser 2 104 MAD** (un brouillon n'est pas encore dû).

**Flux F3 vérifié (2026-12-07)** sur les vraies alertes de la démo (encres blanche 6 L / seuil 10, magenta 4 L / seuil 8) :
1. 1ᵉʳ passage : produits d'achat créés dans Odoo, **2 × « fournisseur à définir »**, rien d'inventé ;
2. `python3 infrastructure/odoo/demo_suppliers.py` (l'acheteur, fournisseurs **fictifs** marqués « démo ») ;
3. passage suivant : **P00001** brouillon pour « Encres DTF Démo SARL » : 14 L + 12 L × 180 = HT 4 680 + TVA 936 = TTC 5 616 MAD,
   date prévue J+3 (délai fournisseur), situation du stock dans les notes ;
4. connecteur redémarré (mémoire vide) : **2 déjà demandées**, aucune 2ᵉ demande. F1/F2 inchangés.

