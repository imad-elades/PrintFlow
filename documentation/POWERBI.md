# Power BI pour PrintFlow

Le tableau de bord web affiche des rapports Power BI intégrés quand la configuration est présente. Sinon, les indicateurs natifs restent affichés (rien ne casse).

## Ce que le code fait déjà
- `GET /api/bi/embed-config` : dit si Power BI est actif et liste les rapports (rôles ADMIN, MANAGER, SALES, PRODUCTION_MANAGER, QUALITY).
- `GET /api/bi/embed-token?report=<clé>` : demande un jeton Azure AD (principal de service) puis un jeton d'intégration Power BI en lecture seule, valable environ 1 h. Le secret reste côté serveur.
- Page web : composant `powerbi-panel` (bibliothèque `powerbi-client`), onglets par rapport, renouvellement du jeton avant expiration.
- `tools/powerbi/export_feeds.py` : exporte 10 tables CSV (commandes, paiements, ordres de fabrication, stocks, machines, inspections, incidents, événements machine, télémétrie, clients).
- `tools/powerbi/fake_powerbi.py` : faux Azure AD / Power BI pour tester sans compte Microsoft.

## Ce qu'il faut fournir (rien de tout cela n'existe aujourd'hui)
1. Licence Power BI Pro ou Premium Per User (ou capacité Fabric / Embedded) et un **espace de travail**.
2. **Inscription d'application Azure AD** : identifiant du locataire (tenant), identifiant client, **secret client**.
3. Dans le portail d'administration Power BI : activer « Les principaux de service peuvent utiliser les API Power BI » et ajouter l'application (via un groupe de sécurité).
4. Ajouter l'application comme **Membre** (ou Administrateur) de l'espace de travail.
5. Publier les rapports dans cet espace et noter leurs **identifiants de rapport** (l'URL contient `/reports/<guid>`).
6. Variables d'environnement du gateway :
   `PBI_TENANT_ID`, `PBI_CLIENT_ID`, `PBI_CLIENT_SECRET`, `PBI_WORKSPACE_ID`, et `PBI_REPORT_ID=<guid>` ou `PBI_REPORT_IDS=operations=<guid>,quality=<guid>,inventory=<guid>`.
   Pour tester en local : `PBI_AUTHORITY` et `PBI_API_URL` peuvent pointer vers `fake_powerbi.py`.

## Données : deux options
- **Fichiers** : planifier `export_feeds.py` (compte lecture seule avec le rôle MANAGER, variables `EXPORT_USER`, `EXPORT_PASSWORD`, `KEYCLOAK_URL`, `GATEWAY_URL`) vers un dossier OneDrive/SharePoint, puis Power BI > Obtenir des données > Dossier. Actualisation planifiée dans le service Power BI.
- **Base directe** : connecteur PostgreSQL de Power BI (via une passerelle de données locale si la base n'est pas publique) sur les bases `printflow_order`, `printflow_payment`, `printflow_production`, `printflow_inventory`, `printflow_iotquality`.

## Modèle et mesures (à créer dans Power BI Desktop)
Relations : `orders[id]` 1-* `payments[orderId]`, `orders[id]` 1-* `production_orders[orderId]`, `production_orders[id]` 1-* `quality_inspections[productionOrderId]` et `incidents[productionOrderId]`, `customers[id]` 1-* `orders[customerId]`. Table calendrier sur `orders[createdAt]`.

    Chiffre d'affaires = CALCULATE(SUM(orders[totalAmount]), orders[status] <> "CANCELLED")
    Commandes = COUNTROWS(orders)
    Panier moyen = DIVIDE([Chiffre d'affaires], [Commandes])
    Encaissé = CALCULATE(SUM(payments[amount]), payments[status] = "SUCCEEDED")
    Taux d'encaissement = DIVIDE([Encaissé], [Chiffre d'affaires])
    OF en retard = CALCULATE(COUNTROWS(production_orders), production_orders[dueDate] < TODAY(), production_orders[status] <> "COMPLETED")
    Taux de rebut = DIVIDE(SUM(quality_inspections[defectQuantity]), SUM(quality_inspections[inspectedQuantity]))
    Conformité = 1 - [Taux de rebut]
    Articles sous seuil = CALCULATE(COUNTROWS(stocks), stocks[low] = TRUE())
    Machines à l'arrêt = CALCULATE(COUNTROWS(machines), machines[status] IN {"ERROR","STOPPED"})

Pages proposées :
- **Production et commandes** (`operations`) : CA et commandes par mois, commandes par statut, OF en retard, machines à l'arrêt.
- **Qualité** (`quality`) : taux de rebut dans le temps, Pareto des défauts, incidents par gravité.
- **Stocks** (`inventory`) : articles sous seuil, disponible par article.
- **Ventes** (`sales`) : CA par client, panier moyen, encaissement par mode de paiement.

## Limites connues
- Les rapports `.pbix` ne peuvent pas être générés ici (Power BI Desktop est Windows seulement) : le modèle ci-dessus est à construire une fois, puis à publier.
- L'intégration réelle n'a pas été testée contre Microsoft, seulement contre `fake_powerbi.py`.

## Utilisation locale avec Power BI Desktop sans compte Azure (modèle `.pbit`)
Si vous ne disposez pas d'un compte Microsoft Azure / Power BI Pro pour l'intégration web, vous pouvez utiliser **Power BI Desktop** (gratuit sur Windows) en local et partager uniquement un modèle **`.pbit`** sur GitHub (sans aucune donnée ni mot de passe) :

1. **Connexion PostgreSQL (mode Import)** : connectez Power BI Desktop à `localhost:5433` (`POSTGRES_HOST_PORT`) avec le compte `printflow_admin` (`POSTGRES_ADMIN_PASSWORD` du `.env`) sur les bases `printflow_order`, `printflow_payment`, `printflow_production`, `printflow_inventory`, `printflow_iotquality` et `printflow_customer` (désactivez *Encrypt connections* dans les paramètres de source si nécessaire).
2. **Exporter sans données** : dans Power BI Desktop, faites **Fichier → Exporter → Modèle Power BI (`.pbit`)** (ex. `tools/powerbi/PrintFlow-Dashboard.pbit`). Les fichiers `*.pbix` locaux sont ignorés par `.gitignore` afin de ne jamais pousser de données sur GitHub.
3. **Pour les autres membres (clone & exécution)** : après `git clone` et `docker compose up -d`, il suffit d'ouvrir le fichier `.pbit` dans Power BI Desktop, de saisir `printflow_admin` + le mot de passe du `.env` local, puis d'enregistrer localement en `.pbix` (`Ctrl+S`) et d'utiliser **Actualiser**.
