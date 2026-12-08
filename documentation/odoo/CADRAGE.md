# PrintFlow × Odoo — Fiche de cadrage

> v1.1 — 2026-12-08 — Haytame (responsable intégration Odoo) · Branches `feature/odoo-connector` (v1) et `feature/odoo-connector-v1.1`
>
> **État : v1 livrée sur la branche** (flux F1, F2, F3 ; factures conformes ; non-régression prouvée, cf. P6).
> **v1.1** (2e PR, par-dessus la v1) : supervision (alertes mail, santé, métriques Prometheus), une cadence par flux
> (F1/F2 15 s, F3 5 min), connexion Keycloak optionnelle sur les pages du connecteur ; 116 tests. Les questions du §7 ont reçu
> un **choix par défaut réversible par réglage** ; l'équipe les confirme ou les change pendant la relecture de la PR.
> Mode d'emploi, variables, vérifications : [README.md](README.md).

## 1. Objectif

Brancher un **ERP financier (Odoo 17 Community)** à PrintFlow pour gérer ce que PrintFlow ne gère pas :
**facture légale, comptabilité, achats fournisseurs** — sans dupliquer aucune fonctionnalité existante.

## 2. Principes (garanties pour l'équipe)

| # | Principe | Concrètement |
|---|---|---|
| P1 | **ISA-95** | PrintFlow = MES (niveau 3, atelier). Odoo = ERP financier (niveau 4, argent). |
| P2 | **Zéro modification de l'existant** | Ajouts : `backend/odoo-connector/`, `infrastructure/odoo/`, `documentation/odoo/`. Aucun service de l'équipe ni `init-databases.sh` modifié. Seul fichier commun touché, avec l'accord de l'équipe (08/12) : `docker-compose.yml`, où Odoo a rejoint le fichier unique sous le profil `odoo` (la configuration des services de l'équipe est identique, vérifié avec `docker compose config`). |
| P3 | **Lecture seule sur PrintFlow** | Le connecteur ne fait que des `GET` sur les API existantes (même modèle que `SourceWatcher` de notification-service). |
| P4 | **Désactivé par défaut** | `ODOO_ENABLED=false`. Sans le profil `odoo`, Odoo ne démarre pas. |
| P5 | **Un seul point de contact** | Seul `odoo-connector` parle à Odoo (couche anti-corruption). |
| P6 | **Non-régression prouvée** | `business_rules_test.py`, `payment_test.py`, `e2e_scenario.py` lancés sans puis avec le connecteur actif : **mêmes résultats ligne par ligne** (détail au §10). |

## 3. Qui possède quelle donnée (une seule source de vérité)

| Donnée | Maître | Copie chez l'autre |
|---|---|---|
| Client (code, nom, e-mail, ICE, adresse de facturation) | **PrintFlow** customer-service | Odoo `res.partner` (réf = `customerCode`) ; le délai de paiement, lui, est géré dans Odoo |
| Produit / variante (SKU, prix) | **PrintFlow** catalog-service | v1 : non copié (lignes de facture en texte : libellé, quantité, prix) |
| Matière (SKU, nom, unité, seuil, stock) | **PrintFlow** inventory-service | Odoo `product.product` **achat seulement** (réf = SKU, sans stock) : nom et unité seulement |
| Commande, OF, qualité, IoT, stock atelier | **PrintFlow** | — (Odoo n'en a pas besoin) |
| Facture, avoir, écritures, TVA | **Odoo** | Connecteur : n° + statut de paiement (affichage) |
| Fournisseurs, demandes d'achat | **Odoo** | — |

## 4. Modules Odoo

- ✅ **Autorisés** : Facturation/Comptabilité (`account`), localisation Maroc (`l10n_ma`), Achats (`purchase`), Contacts.
- ⛔ **Interdits** (déjà couverts par PrintFlow) : Fabrication `mrp`, Inventaire `stock`, Ventes `sale`, Qualité, Maintenance, IoT.
- ℹ️ **Discuss** (messagerie Odoo) est présent car `mail` est une dépendance obligatoire de la comptabilité. Ce n'est pas un doublon
  choisi : l'équipe communique dans PrintFlow (`communication-service`) ; dans Odoo on n'utilise que les notes sur les documents
  (fil sous chaque facture), pour la traçabilité comptable.
- Interface et documents en **français**, fuseau **Africa/Casablanca** (réglés par l'init).

## 5. Flux de la v1

| Flux | Déclencheur (lu dans PrintFlow) | Effet dans Odoo | Clé anti-doublon |
|---|---|---|---|
| **F1** | Commande `DELIVERED` (`GET /api/orders?status=DELIVERED`) | Client créé/mis à jour (adresse de facturation, ICE, délai de paiement par défaut), **facture client** (TVA 20 %, MAD ; lignes = libellé, quantité, prix PrintFlow) imprimée avec les mentions légales de la société | `orderNumber` (= `invoice_origin` de la facture) |
| **F2** | Facture payée dans Odoo (lu à chaque passage, même requête que F1) | Statut de paiement visible dans le connecteur : résumé dans `/status` (nombre par statut, reste à encaisser), détail par commande dans `/invoices`. Rien n'est écrit dans PrintFlow | n° de commande (`invoice_origin`) |
| **F3** | Alerte stock (`GET /api/stock-alerts`, compte de service) | Matière copiée en produit d'achat + **demande de prix brouillon, une par fournisseur** (fournisseur = celui d'Odoo ; quantité proposée = 2 × seuil − disponible) | une demande pour ce produit depuis la dernière réception (`RECEIPT`) dans PrintFlow, quel que soit son état |

## 6. Technique

- `odoo-connector` : Spring Boot 3 / Java 21 (comme les autres), port **8094**, synchro périodique (F1/F2 15 s `ODOO_SYNC_INTERVAL_MS`, F3 5 min `ODOO_PURCHASE_INTERVAL_MS`).
- Appels Odoo : API officielle **JSON-RPC** + utilisateur technique (mot de passe en local, **clé API** en production ; jamais d'écriture directe dans la base Odoo).
- **Pas de base propre au connecteur** (décision v1) : Odoo est la mémoire. La correspondance commande → facture est
  dans la facture elle-même (`invoice_origin` = n° de commande), le client par sa référence (`ref` = code client PrintFlow).
  Avantages : une seule source de vérité, rien à resynchroniser si on efface le connecteur. Une base (journal d'audit,
  file des échecs) ne sera ajoutée que si un besoin réel apparaît.
- Fiabilité : idempotence (une commande déjà facturée est sautée, même si sa facture est annulée), une commande en échec
  n'arrête pas les autres et est réessayée au passage suivant, endpoints `/actuator/health` et `/status` (dernier passage, échecs).
- Supervision (v1.1) : après 3 passages en échec de suite, mail d'alerte (SMTP de l'équipe) puis mail « rétabli » ;
  composant `sync` dans `/actuator/health` ; métriques `/actuator/prometheus`. Pages du connecteur : sans connexion sur
  `127.0.0.1` (défaut) ou jeton Keycloak + rôles (`ODOO_CONNECTOR_API_AUTH=jwt`), comme les services de l'équipe.
- `docker-compose.yml`, profil `odoo` : `odoo-db` (postgres 16.4) + `odoo` (17.0, port 8069) + `odoo-connector` ; profil `odoo-init` : `odoo-init` (one-shot).

## 7. Questions pour l'équipe (choix par défaut appliqués en v1, à confirmer)

1. **Prix HT ou TTC ?** PrintFlow ne stocke aucune TVA (`unitPrice`, `totalAmount`). Proposition : prix = **HT**, Odoo ajoute 20 %.
   *Appliqué en v1* : HT. Si l'équipe répond TTC : `ODOO_PRICES_INCLUDE_TAX=true` (aucun code à changer).
2. **Facturer à `DELIVERED` ou à `SHIPPED` ?** Proposition : `DELIVERED`.
   *Appliqué en v1* : `DELIVERED` (une ligne dans `PrintFlowReader.deliveredOrders()` si l'équipe préfère `SHIPPED`).
3. **Droits de lecture du connecteur.** Mesuré le 2026-12-07 avec le compte de service (`ROLE_SERVICE`) :

   | API | Besoin | ROLE_SERVICE |
   |---|---|---|
   | `GET /api/orders?status=DELIVERED` | liste à facturer | ✅ 200 |
   | `GET /api/orders/{id}` | lignes de la facture | ❌ 403 |
   | `GET /api/customers/{id}` | nom, ICE du client | ❌ 403 |
   | `GET /api/addresses?customerId=` | adresse de facturation | ❌ (lu dans le code : `AddressController.list`) |
   | `GET /api/product-variants`, `/api/products` | (plus tard : produits Odoo) | ❌ 403 |
   | `GET /api/stock-alerts` | flux F3 | ✅ 200 |
   | `GET /api/stock-movements?type=RECEIPT` | flux F3 (dernière réception) | ✅ 200 |

   Le connecteur gère **les deux options par simple réglage** (`PRINTFLOW_AUTH_MODE`), sans réécriture :
   - (a) `bot-user` : compte technique dédié `odoo-bot` (rôle `ROLE_SALES`), comme `twin-site` → **aucune ligne de code
     PrintFlow modifiée**. Créé par `infrastructure/odoo/provision_printflow_bot.py`. **Utilisé aujourd'hui** (vérifié).
   - (b) `service-account` : ajouter `ROLE_SERVICE` à la lecture de `OrderController.get`, `CustomerController.get` et
     `AddressController.list` (3 lignes, par les auteurs des services). Plus propre : moindre privilège et pas de mot de passe utilisateur.
   Proposition : (a) maintenant, (b) quand Imad le valide → passer `PRINTFLOW_AUTH_MODE=service-account`.
4. **Fournisseurs** : définis dans Odoo (maître) — d'accord ? *Appliqué en v1* : le fournisseur d'une matière est le premier de
   l'onglet Achats de son produit dans Odoo. Sans fournisseur, rien n'est inventé : `/status` affiche « fournisseur à définir ».
   F3 lit le stock avec le **compte de service** (`ROLE_SERVICE` y a déjà accès) : aucun rôle ajouté à `odoo-bot`.
5. **Quantité proposée** (F3) : 2 × seuil − disponible, arrondi au-dessus, au moins le minimum du fournisseur — d'accord ?
   Réglable sans code : `ODOO_PURCHASE_TARGET_FACTOR`. La demande reste un brouillon : l'acheteur ajuste avant l'envoi.

## 8. Coordination

- Branche Power BI : les indicateurs **production** viennent de PrintFlow, les indicateurs **financiers** (CA facturé, impayés) d'Odoo → pas de double calcul.
- Aucun fichier commun touché : les variables `ODOO_*` sont dans `infrastructure/odoo/odoo.env.example` (à copier dans `.env`), pas dans `.env.example`.
- Tout passe par une **pull request relue par Imad**.

## 9. Idées pour plus tard (hors v1)

- **Module Odoo installable « PrintFlow Connector »** : une interface pour les entreprises qui utilisent déjà Odoo (écran Paramètres + tableau de bord des synchros).
- Écrans « PrintFlow » dans Odoo pour le comptable.
- Facture électronique DGI (Maroc), avoirs, acomptes.
- Synchro par événements (broker MQTT de PrintFlow) au lieu des passages.
- Écriture en retour dans PrintFlow (statut « payée » sur la commande), après accord de l'équipe.

## 10. Non-régression (P6) — 2026-12-08

Tests de l'équipe lancés sur PrintFlow local, d'abord connecteur arrêté, puis **connecteur actif** (passage toutes les 30 s) :

| Script | Sans connecteur | Avec connecteur actif |
|---|---|---|
| `scripts/business_rules_test.py` | 98 / 103 | 98 / 103 — mêmes 5 échecs, ligne par ligne |
| `scripts/e2e_scenario.py` | 21 / 22 | 21 / 22 — même étape |
| `scripts/payment_test.py` | 40 OK, 2 échecs, arrêt à la section YouCan Pay | 40 OK, mêmes 2 échecs, même arrêt |
| `business_rules_test.py` corrigé d'une ligne (copie hors dépôt) | 103 / 103 | 103 / 103 — et la commande de test livrée a été facturée par le connecteur 23 s plus tard |

- Cause des échecs, sans lien avec Odoo : les scripts sont antérieurs à la règle **RG11** (commit `6150eeb`) ; ils déclarent
  10 pièces bonnes à l'opération suivante alors que la précédente n'en a produit que 9. Correction proposée à Imad (1 ligne).
  Paiements : CMI et YouCan Pay attendent des clés sandbox, absentes en local ; sans elles le script s'arrête à la section
  YouCan Pay (ses sections YouCan Pay, PayPal et CMI ne tournent pas, avec ou sans connecteur).
- Précautions : `CLEANUP=0` (le nettoyage de l'équipe supprimerait les données `[DEMO-FULL]`), bases PrintFlow (11) et Odoo
  sauvegardées avant, restaurées après : empreintes identiques.
