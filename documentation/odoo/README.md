# PrintFlow × Odoo — mode d'emploi

Odoo 17 Community est l'**ERP financier** de PrintFlow : facture légale, comptabilité, achats fournisseurs.
PrintFlow reste le MES (atelier, commandes, stock). Le pourquoi, le périmètre et les décisions : [CADRAGE.md](CADRAGE.md).

## En bref

| Flux | Ce qui se passe | Côté humain |
|---|---|---|
| **F1** facture | Commande `DELIVERED` dans PrintFlow → **facture brouillon** dans Odoo (client copié avec adresse et ICE, TVA 20 %, MAD, délai de paiement) | Le comptable valide (numéro légal) |
| **F2** paiement | Odoo dit où en est chaque facture (brouillon, impayée, partielle, payée…) → vue `/status` et `/invoices` | Le comptable enregistre les paiements dans Odoo |
| **F3** achat | Matière sous son seuil d'alerte → **demande de prix brouillon** chez son fournisseur Odoo | L'acheteur vérifie et envoie |

Garanties pour l'équipe : **aucun fichier existant modifié** (la branche ne fait qu'ajouter), **lecture seule** sur PrintFlow
(uniquement des `GET`), **désactivé par défaut** (`ODOO_ENABLED=false`), un seul composant parle à Odoo.

## Architecture

```
                       PrintFlow (MES, inchangé)                         Odoo 17 (ERP financier)
  order-service :8083 ── GET commandes DELIVERED, lignes ─┐
  customer-service :8081 ── GET client (nom, ICE) ────────┤   odoo-connector :8094     JSON-RPC    odoo :8069 ── odoo-db
  inventory-service :8085 ── GET alertes, réceptions ─────┼──► (Spring Boot, Java 21) ───────────► account, l10n_ma,
  Keycloak :9080 ── jeton odoo-bot / compte de service ───┘    pas de base propre                   purchase, contacts
                                                               GET /status, /invoices (127.0.0.1)
```

- Deux projets Docker Compose séparés : `docker-compose.yml` (PrintFlow, projet `printflow`) n'est pas touché ;
  `docker-compose.odoo.yml` (projet `printflow-odoo`) a sa propre base Postgres et ses volumes.
- Le connecteur rejoint le réseau `printflow_default` (externe, jamais créé ni modifié) pour joindre les services par leur nom.
- **Pas de base propre au connecteur** : Odoo est la mémoire. Commande → facture par `invoice_origin` (= n° de commande),
  client par `ref` (= code client PrintFlow), matière par la référence produit (= SKU). Effacer le connecteur ne perd rien.

## Démarrer de zéro

Prérequis : la stack PrintFlow tourne (voir le README principal), JDK 21 pour construire le connecteur.

```sh
# 1. Une seule fois : ajouter le bloc ODOO_* à .env, remplacer les change-me
#    et renseigner l'identité légale de la société (ODOO_COMPANY_* : adresse, ICE, IF, RC, TP, CNSS)
cat infrastructure/odoo/odoo.env.example >> .env

# 2. Base Odoo + initialisation (relançable sans risque ; ~2 min sur une base neuve)
docker compose -f docker-compose.odoo.yml up -d odoo-db
docker compose -f docker-compose.odoo.yml --profile init run --rm odoo-init

# 3. Odoo, puis contrôle par l'API
docker compose -f docker-compose.odoo.yml up -d odoo        # http://localhost:8069  (admin / ODOO_ADMIN_PASSWORD)
python3 infrastructure/odoo/verify.py                     # doit finir par « TOUT EST OK »

# 4. Compte technique PrintFlow du connecteur (Keycloak démarré ; idempotent)
python3 infrastructure/odoo/provision_printflow_bot.py

# 5. Construire et lancer le connecteur (ODOO_ENABLED=true ici, .env garde false)
(cd backend/odoo-connector && ./mvnw -q package -DskipTests)
ODOO_ENABLED=true docker compose -f docker-compose.odoo.yml --profile connector up -d --build odoo-connector

# 6. Regarder
curl -s http://localhost:8094/status
curl -s http://localhost:8094/invoices
docker logs -f printflow-odoo-odoo-connector-1

# 7. Démo F3 seulement : des fournisseurs FICTIFS pour les matières en alerte (en vrai, l'acheteur les saisit dans Odoo)
python3 infrastructure/odoo/demo_suppliers.py
```

Sans `ODOO_ENABLED=true`, le conteneur démarre, l'écrit dans son journal et ne synchronise rien.
Activé avec une configuration incomplète, il **refuse de démarrer** en nommant la variable manquante
(`restart: on-failure:5` : pas de boucle de redémarrage infinie ; `mem_limit: 384m`).

## Variables

Toutes dans `.env` (bloc copié depuis `infrastructure/odoo/odoo.env.example`), sauf mention contraire.

| Variable | Défaut | Rôle |
|---|---|---|
| `ODOO_ENABLED` | `false` | Interrupteur général du connecteur |
| `ODOO_PRICES_INCLUDE_TAX` | `false` | Prix PrintFlow HT (Odoo ajoute 20 %) ; `true` = TTC (CADRAGE §7 Q1) |
| `ODOO_AUTO_POST` | `false` | `false` = factures brouillon, le comptable valide ; `true` = le connecteur valide |
| `ODOO_SYNC_INTERVAL_MS` | `60000` | Délai entre deux passages (fin d'un passage → début du suivant) |
| `ODOO_PAYMENT_TERM_DAYS` | `30` | Délai de paiement donné à un client qui n'en a pas dans Odoo (0 = comptant ; Odoo fournit 0, 15, 21, 30, 45) |
| `ODOO_PURCHASE_ENABLED` | `true` | Flux F3 ; `false` le coupe seul |
| `ODOO_PURCHASE_TARGET_FACTOR` | `2` | Quantité proposée = facteur × seuil − disponible (≥ 1) |
| `ODOO_DB_NAME`, `ODOO_HOST_PORT`, `ODOO_COMPANY_NAME` | `printflow`, `8069`, `PrintFlow Atelier` | Base, port local, nom de la société |
| `ODOO_COMPANY_STREET`, `_ZIP`, `_CITY`, `_PHONE`, `_EMAIL`, `_WEBSITE` | vide | Adresse et contact imprimés en tête des documents |
| `ODOO_COMPANY_ICE`, `_IF`, `_RC`, `_PATENTE`, `_CNSS`, `_CAPITAL` | vide | Mentions légales du pied de page ; vide = rien n'est écrasé dans Odoo |
| `ODOO_DB_PASSWORD`, `ODOO_ADMIN_PASSWORD` | à choisir | Postgres d'Odoo, compte `admin` d'Odoo |
| `ODOO_CONNECTOR_LOGIN`, `ODOO_CONNECTOR_PASSWORD` | `printflow-connector`, à choisir | Utilisateur technique Odoo du connecteur |
| `PRINTFLOW_AUTH_MODE` | `bot-user` | Lecture de PrintFlow : `bot-user` ou `service-account` (CADRAGE §7 Q3) |
| `ODOO_BOT_USER`, `ODOO_BOT_PASSWORD` | `odoo-bot`, à choisir | Compte technique PrintFlow (mode `bot-user`) |
| `SERVICE_CLIENT_SECRET` | déjà dans `.env` | Compte de service PrintFlow : F3 lit le stock avec lui (obligatoire si F3 actif) |
| `ODOO_SYNC_INITIAL_DELAY_MS` · `HTTP_CONNECT_TIMEOUT` · `HTTP_READ_TIMEOUT` | `15000` · `5s` · `30s` | Avancé, hors `.env` : 1ᵉʳ passage, délais réseau |

## Les trois flux, règle par règle

**F1 — commande livrée → facture**
- Toutes les commandes `DELIVERED` sont lues (toutes les pages). Une seule requête Odoo dit lesquelles ont déjà une facture :
  celles-là sont sautées sans lire leur détail.
- **Jamais deux factures pour une commande**, même si le comptable a annulé la première (son choix est respecté).
- Client : copie de la fiche PrintFlow (nom, e-mail, téléphone, ICE, **adresse de facturation**, français), retrouvée par
  son code et mise à jour si PrintFlow l'a changée. Un ICE qui n'a pas 15 chiffres, ou un client sans adresse, n'empêche pas
  la facture : avertissement. Pays : « Maroc » directement, les autres par code ISO ou par nom.
- Délai de paiement : un client qui n'en a pas reçoit `ODOO_PAYMENT_TERM_DAYS` (30 jours) et Odoo l'applique à ses factures ;
  un délai fixé par le comptable pour un client n'est jamais remplacé.
- Lignes : libellé, quantité, prix unitaire de PrintFlow ; TVA vente 20 % de la société. Contrôle : le HT d'Odoo doit égaler
  le total PrintFlow, sinon avertissement.

**F2 — où en est chaque facture**
- `DRAFT` (brouillon, pas encore due), `UNPAID`, `PARTIAL`, `IN_PAYMENT`, `PAID`, `REVERSED` (avoir), `CANCELLED`.
  Les valeurs brutes d'Odoo (`state`, `payment_state`) sont données à côté.
- Reste à encaisser = reste dû des factures `UNPAID` et `PARTIAL`. Le numéro n'est affiché qu'une fois la facture validée.
- Facture annulée puis refaite à la main : la facture vivante l'emporte. Rien n'est écrit dans PrintFlow.

**F3 — alerte stock → demande de prix**
- Lecture des alertes de stock avec le **compte de service** (`ROLE_SERVICE` lit déjà le stock ; aucun rôle ajouté).
- La matière devient un produit **d'achat seulement** dans Odoo (référence = SKU, unité convertie, sans stock Odoo).
- Fournisseur = le premier de l'onglet Achats du produit dans Odoo. **Aucun fournisseur → rien n'est inventé** :
  `/status` affiche « fournisseur à définir » (et le journal le dit une seule fois).
- **Une demande par fournisseur**, regroupant ses matières ; quantité = 2 × seuil − disponible, arrondie au-dessus,
  au moins le minimum du fournisseur ; prix du fournisseur ; situation du stock dans les notes.
- Déjà demandé = une ligne d'achat existe pour ce produit **depuis la dernière réception** de la matière dans PrintFlow,
  quel que soit son état (une demande annulée par l'acheteur est respectée jusqu'à la prochaine réception).
- Les demandes restent **brouillon** : le connecteur ne confirme ni n'envoie jamais rien au fournisseur.

Chaque flux est protégé séparément : PrintFlow ou Odoo injoignable → le passage est noté en erreur, rien ne plante,
l'autre flux continue, tout est réessayé au passage suivant. Délais réseau : 5 s (connexion), 30 s (réponse).

## Des factures conformes

L'init (étape 5, `03_documents.py`) règle ce qu'Odoo imprime sur les factures et les demandes de prix :

| Zone | Contenu | Source |
|---|---|---|
| En-tête | Logo PrintFlow, nom, adresse, téléphone, e-mail de la société | `ODOO_COMPANY_*`, `branding/printflow-logo.png` |
| Client | Nom, adresse de facturation, **ICE** | PrintFlow (customer-service), copié par F1 |
| Corps | Origine (n° de commande), lignes, TVA 20 %, total, **montant en lettres**, délai de paiement | Connecteur + `l10n_ma` |
| Pied de page | Nom · **RC · IF · ICE · TP · CNSS** · capital | `ODOO_COMPANY_*` |

Exemples réels (identité **fictive** de démonstration, identifiants en 9) : PDF de l'installation neuve du 08/12 dans le
dossier de livraison. Les vraies valeurs se recopient depuis les papiers de la société (attestation ICE, RC, etc.).
`verify.py` signale (sans échouer) les mentions encore manquantes.

## Vue opérateur

`GET http://localhost:8094/status` (extrait, état réel de la démo) :

```json
{
  "enabled": true, "printflowAuthMode": "bot-user", "pricesIncludeTax": false, "autoPost": false, "paymentTermDays": 30, "intervalSeconds": 30,
  "lastRun":  { "delivered": 2, "created": 0, "alreadyInvoiced": 2, "failed": 0, "runError": null },
  "payments": { "invoices": 2, "byStatus": { "DRAFT": 1, "PARTIAL": 1, "...": 0 }, "outstandingAmount": 2104.0 },
  "purchasing": { "enabled": true, "targetFactor": 2,
                  "lastRun": { "alerts": 2, "rfqCreated": 0, "alreadyRequested": 2, "noSupplier": 0, "failed": 0 } }
}
```

`GET http://localhost:8094/invoices` : pour chaque commande livrée, `invoiceNumber` (null tant que brouillon), `status`,
`amountTotal`, `amountResidual`, `dueDate`, plus `odooState` / `odooPaymentState`. Aucun secret, aucun nom de client.

## Code du connecteur (`backend/odoo-connector`)

Spring Boot 3.3 / Java 21, même structure que les autres services.

| Classe | Rôle |
|---|---|
| `OdooProperties`, `OdooStartupReport` | Réglages `ODOO_*` contrôlés au démarrage (fail-fast), mot de passe jamais affiché, résumé dans le journal |
| `OdooClient` | API externe officielle d'Odoo (JSON-RPC) : `authenticate`, `executeKw`. Toute erreur → `OdooException` ; après une erreur, se reconnecte au passage suivant (mot de passe changé, base recréée) |
| `HttpTimeouts` | Délais de connexion et de réponse sur tous les appels sortants : un serveur muet ne bloque jamais la synchro |
| `KeycloakTokenSource` | Jeton Keycloak en cache ; `bot-user` (mot de passe) ou `service-account` (client credentials) |
| `PrintFlowHttp` | **Le seul chemin vers PrintFlow : des `GET`**. Un 401/403 renvoie vers CADRAGE §7 Q3 |
| `PrintFlowReader` | Commandes `DELIVERED`, détail d'une commande, fiche client et son adresse de facturation |
| `InventoryReader` | Alertes de stock, dernière réception d'une matière (compte de service) |
| `OdooInvoicer`, `InvoiceSync` | F1 : client (adresse, ICE, délai de paiement) + facture, une commande en échec n'arrête pas les autres |
| `InvoiceStatusReader`, `PaymentStatus`, `PaymentSnapshot` | F2 : une requête par 200 commandes, partagée avec F1 ; traduction des états Odoo ; résumé |
| `OdooPurchaser`, `Replenishment` | F3 : produit d'achat, fournisseur, demande brouillon par fournisseur, quantité |
| `SyncScheduler`, `StatusController` | Passages périodiques (délai fixe, jamais deux en même temps) ; `/status`, `/invoices` |

## Tests et vérifications

```sh
cd backend/odoo-connector && ./mvnw test      # 89 tests, sans réseau : faux Odoo, faux PrintFlow, faux Keycloak, serveur muet
```

**Contre les vrais systèmes locaux** (PrintFlow + Keycloak + Odoo 17) :

| Date | Vérification | Résultat |
|---|---|---|
| 07/12 | F1 à la main | PF-2026-36BAE7F7 → client « Atlas Trail & Outdoor SARL » (ICE, Maroc) + facture 80 × 42,75 = **HT 3 420 + TVA 684 = 4 104 MAD** ; relancé : aucune 2ᵉ facture |
| 07/12 | F1 automatique | PF-2026-5A8C73B7 passée à `DELIVERED` (compte `sales`) → facture brouillon **seule, 13 s plus tard** (6 840 MAD TTC) |
| 07/12 | Panne Odoo | Odoo arrêté → `runError: Odoo unreachable…`, pas de redémarrage ; relancé → reprise sans doublon |
| 07/12 | F2 | Le comptable valide une facture et encaisse 2 000 MAD → `INV/2026/00001`, `PARTIAL`, **reste à encaisser 2 104 MAD** |
| 07/12 | F3 | Encres blanche (6 L / seuil 10) et magenta (4 L / seuil 8) : sans fournisseur → « à définir » ; fournisseurs de démo → **P00001** brouillon 14 L + 12 L × 180 = HT 4 680 + TVA 936 ; connecteur redémarré : aucune 2ᵉ demande |
| 08/12 | Installation neuve | Clone propre, projet Docker séparé : init 1 min 25, `verify.py` tout vert, init relancée sans effet ; connecteur : F1 2 factures (4 104 et 6 840), F2 2 `DRAFT`, F3 2 « à définir » puis P00001 |
| 08/12 | Non-root | Conteneur lancé en utilisateur `connector` (uid 999), mêmes résultats |
| 08/12 | Factures conformes | 2ᵉ installation neuve (init 1 min 50, `verify.py` tout vert) : clients avec adresse de facturation, ICE et délai 30 jours (échéance 07/01/2027) ; PDF facture et demande de prix avec logo, en-tête et mentions légales |

**Non-régression (CADRAGE P6), 08/12, connecteur actif (passage toutes les 30 s) pendant les tests de l'équipe :**

| Script de l'équipe | Sans connecteur | Avec le connecteur actif |
|---|---|---|
| `scripts/business_rules_test.py` | 98 / 103 | **98 / 103, mêmes échecs ligne par ligne** |
| `scripts/e2e_scenario.py` | 21 / 22 | **21 / 22, même étape** |
| `scripts/payment_test.py` | 40 OK, 2 échecs, arrêt à la section YouCan Pay | **40 OK, mêmes 2 échecs, même arrêt** |
| `business_rules_test.py` corrigé (copie hors dépôt, 1 ligne) | 103 / 103 | **103 / 103**, et la commande de test livrée a été **facturée par le connecteur 23 s après** |

- Les échecs ne viennent pas d'Odoo : les scripts sont antérieurs à la règle RG11 d'Imad (commit `6150eeb` : on ne peut pas
  déclarer plus de pièces que l'opération précédente n'en a produit) ; CMI et YouCan Pay demandent des clés sandbox absentes en local
  (sans elles, `payment_test.py` s'arrête à la section YouCan Pay : les sections YouCan Pay, PayPal et CMI ne tournent pas).
- Lancés avec `CLEANUP=0` (`scripts/test_cleanup.py` supprimerait les données `[DEMO-FULL]`) ; bases PrintFlow et Odoo
  sauvegardées avant et restaurées après : empreintes identiques.

## Sécurité

- Odoo écoute sur `127.0.0.1` ; une seule base servie (`--db-filter`), **gestionnaire de bases désactivé** (`--no-database-list`).
- Mot de passe `admin` par défaut remplacé à l'init ; **inscription libre fermée** (Odoo 17 l'ouvre par défaut) ; vérifié par `verify.py`.
- Utilisateur technique Odoo au **moindre privilège** : Facturation, Contacts, Achats/Administrateur (plus petit groupe qui
  autorise la création de produits sans ouvrir les réglages comptables). Pas d'administration : la création d'une taxe lui est refusée (vérifié).
- Côté PrintFlow : `odoo-bot` a `ROLE_SALES` seulement ; F3 utilise le compte de service existant. Le connecteur ne fait que des `GET`.
- Le conteneur du connecteur ne tourne pas en root. Aucun secret dans le dépôt, les journaux, `/status` ou `/invoices`.
- `/status` et `/invoices` n'ont **pas d'authentification** : port publié sur `127.0.0.1` uniquement (joignable aussi depuis
  les réseaux Docker internes). Pour les ouvrir plus largement, les passer d'abord derrière le gateway (JWT).
- En production : remplacer le mot de passe du connecteur par une **clé API Odoo** (même paramètre côté JSON-RPC).

## Limites connues de la v1

- **Lignes de facture en texte** (libellé, quantité, prix) : les articles vendus ne sont pas copiés en produits Odoo,
  donc pas d'analyse des ventes par produit dans Odoo (à ajouter si l'équipe en a besoin : CADRAGE §7 Q3, lecture du catalogue).
- Les clients copiés **avant** une modification de leur fiche dans PrintFlow sont mis à jour à leur facture suivante
  (pas de relecture des clients à chaque passage).
- **HT par hypothèse** (CADRAGE §7 Q1) et **facturation à `DELIVERED`** (Q2) : un réglage ou une ligne à changer selon la réponse de l'équipe.
- **Synchro par passages** (60 s par défaut), pas par événements : une facture apparaît environ une minute après la livraison au plus.
- F3 : après une réception **partielle**, si la matière est encore en alerte, une nouvelle demande brouillon est proposée ;
  l'acheteur l'annule si la première suffit (annulation respectée jusqu'à la réception suivante).
- F3 : seule la 1ʳᵉ ligne fournisseur compte ; dates de validité et prix par palier de quantité ne sont pas évalués.
  Unités reconnues : pièces, rouleaux (→ Unités), L, kg, g, m ; une autre unité est comptée en Unités avec un avertissement.
- Rien n'est écrit dans PrintFlow : le statut « payée » reste dans Odoo et dans `/invoices` (écriture en retour : CADRAGE §9).
- Une société, une devise (MAD), une base Odoo.

## Pièges rencontrés (et corrigés)

- Une facture **brouillon** peut déjà porter un numéro (`INV/2026/00001`) : Odoo le *propose* pour la toute première facture
  d'un journal. Ce n'est pas un numéro légal : le connecteur ne l'affiche qu'une fois la facture validée.
- Relancer `odoo -i <module>` sur un module **déjà installé** recharge ses données ; Odoo démarré → verrou et échec.
  `init.sh` n'installe donc que les modules **manquants** et ne crée la base que si elle est absente.
- Un `odoo shell` est un processus séparé : le serveur gardait en cache les anciens droits. `02_finalize.py` envoie le signal
  d'invalidation de cache d'Odoo (`registry.signal_changes()`).
- `description_purchase` d'un produit est **imprimé sur la demande envoyée au fournisseur** : la note interne du connecteur
  va dans `description`.
- Par l'API, une ligne d'achat ne reçoit ni libellé, ni prix, ni unité, ni taxes automatiquement : le connecteur les donne tous.
- Les noms d'unités sont traduits : le connecteur les cherche en anglais (`context: {lang: en_US}`).
- **PDF sans mise en page** quand Odoo est publié sur un autre port que 8069 (ou derrière un nom de domaine) : wkhtmltopdf
  tourne *dans* le conteneur et recharge styles et logo depuis l'adresse vue par le navigateur, injoignable de l'intérieur.
  L'init fixe `report.url` = Odoo lui-même.
- L'IF n'est pas mis dans le champ « N° TVA » d'Odoo, qui l'imprimerait sous « Tax ID » : il est dans le pied de page.
- Pendant l'init, deux lignes `<string>:38: (ERROR/3) Unexpected indentation` s'affichent : c'est Odoo qui lit la description
  d'un module (format RST). Sans effet : l'init finit par « Odoo prêt » et `verify.py` est tout vert.

## Arrêter, effacer

```sh
docker compose -f docker-compose.odoo.yml --profile connector stop    # connecteur + Odoo ; PrintFlow continue
docker compose -f docker-compose.odoo.yml --profile connector down    # supprime les conteneurs, garde les données
docker compose -f docker-compose.odoo.yml --profile connector down -v # EFFACE la base Odoo (factures, achats) : irréversible
```

Fichiers ajoutés par l'intégration : `docker-compose.odoo.yml`, `infrastructure/odoo/` (init, documents et logo, vérification,
compte `odoo-bot`, fournisseurs de démo, exemple de `.env`), `backend/odoo-connector/`, `documentation/odoo/`.
`scripts/build-all.sh` (fichier commun) n'inclut pas encore le connecteur : à ajouter quand l'équipe aura validé le cadrage.
