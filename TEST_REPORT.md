# PrintFlow v4 : rapport de test et checklist

Date : 30 novembre 2026. Environnement : un sandbox de 2 Go de RAM, Postgres local, **Keycloak remplacé par un stub local** (ops/kc_stub.py), SMTP remplacé par un puits de mails local (ops/mail_sink.py).
**docker-compose n'a jamais été lancé par moi.** Aucun identifiant réel n'a été utilisé. Les paiements sont en mode test.

## Légende
- **FAIT + VÉRIFIÉ** : codé, et vérifié par test automatique et/ou capture d'écran inspectée dans cette session.
- **FAIT, NON VÉRIFIÉ** : codé, mais pas exécuté dans l'environnement réel.
- **À FAIRE** : pas fait.

## Résultats des tests automatiques (relevés dans ce sandbox, session actuelle)
| Service | Tests JUnit | Résultat |
|---|---|---|
| assistant-service | 40 | 0 échec |
| customer-service | 13 (dont 2 nouveaux : accès admin seul, validation) | 0 échec |
| digital-twin-service | 4 | 0 échec |
| order-service | 11 | 0 échec |
| production-service | 8 | 0 échec |
| inventory-service | 6 | 0 échec |
| iot-quality-service | 9 | 0 échec |
| catalog-service | 5 | 0 échec |
| payment-service | aucun test JUnit (la couverture vient de scripts/payment_test.py, 74 contrôles) | LACUNE : à ajouter |
| gateway | aucun test JUnit | LACUNE |

## Checklist par exigence

### Paiement (CMI, livraison, virement, YouCan Pay, PayPal)
- Écran staff /payments (colonnes date, commande, client, méthode, carte, montant, statut, reçu ; filtres ; libellés français) : **FAIT + VÉRIFIÉ** (capture : 26 paiements, client « Demo Textile SARL » résolu, boutons Rembourser sur les lignes payées).
- Le nom du client affiche « — » si customer-service est arrêté (dégradation propre) : constaté.
- Mode test pour les 5 méthodes (statuts payé / à payer / refusé / remboursé visibles dans les données) : **FAIT + VÉRIFIÉ** côté API et liste.
- Actions « Encaisser » (livraison), « Virement reçu » et « Rembourser » cliquées dans le navigateur sur deux commandes jetables : **VÉRIFIÉ** (À payer → Payée → Remboursée, message « Paiement mis à jour », capture inspectée).
- scripts/payment_test.py : **74/74** contrôles OK (YouCan Pay, PayPal, CMI en mode test avec signatures, COD, virement, remboursement, e-mails vers le puits local).
- Passerelles réelles CMI, YouCan Pay, PayPal : **FAIT, NON VÉRIFIÉ** (aucune clé réelle). Il faut YOUCANPAY_PRIVATE_KEY / PUBLIC_KEY, PAYPAL_CLIENT_ID / SECRET, CMI_CLIENT_ID / STORE_KEY dans .env.
- E-mail de reçu par SMTP : **VÉRIFIÉ vers le puits local** ; **NON VÉRIFIÉ** avec un vrai SMTP.

### Gestion des utilisateurs (admin) : item 23
- Écran /users (créer + inviter, changer le rôle, désactiver/réactiver, réinitialiser le mot de passe, renvoyer l'invitation, recherche) : **FAIT + VÉRIFIÉ** contre le stub Keycloak (capture inspectée, appels API via la passerelle, mails reçus dans le puits).
- Garde-fous : un admin ne peut pas se désactiver ni retirer son propre rôle ; non-admin = 403 : **VÉRIFIÉ** (API + tests JUnit).
- Keycloak réel (API Admin, rôles realm-management du compte de service, envoi par le SMTP du royaume) : **FAIT, NON VÉRIFIÉ**.

### Thème Keycloak : item 24
- Thème login (CSS, textes français, clair/sombre), account, e-mails français ; monté dans docker-compose ; royaume : thèmes, locale fr, SMTP via KC_SMTP_* : **FAIT**.
- Rendu : **VÉRIFIÉ uniquement sur une maquette** du formulaire de connexion (clair et sombre). **NON VÉRIFIÉ** dans Keycloak réel (classes DOM réelles, pages inscription / réinitialisation, console de compte, rendu des e-mails). Politique de mot de passe ajoutée au royaume (12 caractères, chiffre, minuscule, majuscule, spécial, différent du nom d'utilisateur, historique 3 ; blocage après 5 échecs) : **FAIT, NON VÉRIFIÉ** dans Keycloak réel (le mot de passe de démo respecte la politique).

### Assistant (chatbot) : item 25
- Aide intégrée sans clé LLM, réponses par rôle, règles RG01 à RG12 en français, chiffres en direct avec le jeton de l'appelant : **FAIT + VÉRIFIÉ** (captures manager et sales, réponses textuelles magasinier ; 40 tests).
- Le rôle n'ouvre que ses données (ex. commercial : « stocks non accessibles ») : **VÉRIFIÉ**.
- Questions libres avec un vrai modèle (OpenAI, Claude, Gemini, local) : **FAIT, NON VÉRIFIÉ** avec une vraie clé (testé avec un faux fournisseur). Clé à fournir via l'écran Assistant IA ; ASSISTANT_SECRET_KEY dans .env.
- Widget testé pour tous les rôles : **NON VÉRIFIÉ** (manager, sales, magasinier seulement).

### Jumeau numérique : items 22 + amélioration
- Microservice digital-twin-service (état, simulation « et si ? »), route passerelle, droits : **FAIT + VÉRIFIÉ** (4 tests, sondes d'accès).
- Vue 3D : zones étiquetées (impression, pressage, séchage, finition, stock), machines reconnaissables, capteurs en direct (température, état), flux de pièces, couleurs et alerte d'état : **FAIT + VÉRIFIÉ** (captures bureau et mobile inspectées).
- Le flux de pièces est un repère visuel lié au nombre de machines en marche, pas un suivi de chaque commande.
- Alerte ERREUR / ARRÊTÉE : **NON VÉRIFIÉ** (aucune machine dans cet état dans les données). Performance sur GPU réel : **NON VÉRIFIÉ** (rendu logiciel seulement). Sur mobile les étiquettes sont petites mais lisibles à peine.

### Accès par rôle et données (items 20, 21)
- Audit par rôle (admin, manager, sales, prodmanager, operator, warehouse, quality, maintenance, customer) : **FAIT + VÉRIFIÉ** (item 20).
- Bloc « À faire » du tableau de bord : **VÉRIFIÉ** pour sales, quality, operator, warehouse, maintenance, prodmanager ; manager (« Vue de direction ») vérifié par capture ; admin n'a volontairement pas de bloc « À faire » (vue d'ensemble complète). « Visuels » côté commercial : **NON VÉRIFIÉ** (je n'ai pas de capture dédiée).
- Données de démo : 29 commandes (27 brouillon, 1 livrée, 1 annulée), 7 produits, 4 machines, 20 pièces inspectées. Peu de données de production et de maintenance : les écrans correspondants affichent des zéros réels, rien n'est inventé.

### Nettoyage : item 26
- Produit « Tee » et machine M-BR de test supprimés : **FAIT + VÉRIFIÉ**.

### Autres exigences du cahier des charges v4
- Authentification Keycloak (JWT RS256, rôles, audience) vérifiée contre le stub : **VÉRIFIÉ** ; contre Keycloak réel : **NON VÉRIFIÉ**.
- Règles métier RG01 à RG12 + machine à états + droits par rôle + validation (scripts/business_rules_test.py) : **103/103 OK**.
- Scénario de bout en bout (scripts/e2e_scenario.py) : **tous les pas OK** (29 contrôles).
- Résilience (production-service arrêté pendant la confirmation d'une commande) : **OK**, la liaison se rétablit seule en ~18 s, un seul ordre de fabrication.
- Rafraîchissement 5 s du jumeau et de l'atelier live : observé ; cache : **NON VÉRIFIÉ** (pas de test dédié).
- **Bug trouvé et corrigé** : supprimer un produit laissait ses variantes orphelines (la commande du client échouait en 404). Correctif : suppression en cascade, vérifié en direct ; l'orpheline restante a été supprimée.
- Refonte UI/UX (palette papier/encre, Fraunces/Inter, badges de statut, états vides, squelettes) : **FAIT** ; captures inspectées pour toutes les pages citées dans ce rapport.
- Test de charge, scan de sécurité, accessibilité complète, tests JUnit pour payment-service et la passerelle : **À FAIRE**.
- Remarque : les scripts de test ont ajouté des commandes et des paiements jetables aux données de démo (36 paiements au total) ; à purger avant une démonstration.
- Livraison finale (zip source + jars) : **À FAIRE**, après l'accord de l'utilisateur. Aucun jar n'est produit d'ici là.

## À fournir par Imad (via .env, jamais dans le chat)
YOUCANPAY_PRIVATE_KEY, YOUCANPAY_PUBLIC_KEY, PAYPAL_CLIENT_ID, PAYPAL_CLIENT_SECRET, CMI_CLIENT_ID, CMI_STORE_KEY, SMTP réel (hôte, port, utilisateur, mot de passe), KC_SMTP_*, accès admin Keycloak (KC_ADMIN, KC_ADMIN_PASSWORD, SERVICE_CLIENT_SECRET), ASSISTANT_SECRET_KEY, clé du modèle IA (écran Assistant IA).

## Premier lancement conseillé
1. `docker compose up` sur une machine avec au moins 8 Go de RAM (jamais exécuté par moi : à vérifier).
2. `python scripts/keycloak_service_client.py` crée le client printflow-services et lui donne les rôles d'administration des utilisateurs.
3. Importer le royaume, vérifier le thème, créer un utilisateur depuis /users, vérifier le mail reçu.


## Addendum (wip16, 2026-11-30 late)
- payment-service JUnit added: PaymentApiTest, 8 tests green (401 without token, role rules customer/operator/staff, 404 on unknown payment, admin-only test-email, webhook signature required, CMI callback refused without store key). Runs on H2 with Flyway off (migration uses TIMESTAMPTZ, so the SQL migrations themselves are only exercised on PostgreSQL by the live scripts).
- gateway: GatewayEdgeTest added (4 tests), on top of the 5 GatewayTest that already existed (my earlier "no gateway tests" was wrong). 9 green. Not covered: real routing to downstream services.
- scripts/purge_test_data.sh added and run. Result: 0 orders, quotes, payments, production orders, inspections, artworks; 7 products (75 variants), 1 customer (C-DEMO), 6 materials with opening stock, 4 machines, 5 workstations, seeded telemetry. All earlier orders in the demo DB were test-script output, so dashboards are now honestly empty. Create a few real orders by hand before a demo.
- Sales "visuels à valider" block verified: with one PENDING artwork version created through the API the sales dashboard showed 1 (screenshot sales-visuels.png), then purged again.
- Still not verified: real provider credentials (CMI, YouCan Pay, PayPal), real SMTP, real Keycloak and theme, real LLM key, cache test, load test, security scan. docker-compose never run by me. Final zip/jars not built (waiting for the user's yes).

## Addendum wip17 (2026-12-01): IoT + jumeau numérique détaillés
Vérifié : JUnit digital-twin 9 (alarmes, TRS, nidation), iot-quality 10 (dont canaux `metrics`), simulateur 5 tests Python ; API /api/twin/state et /api/twin/nesting via la passerelle ; page /twin dans Chrome (admin desktop, mobile 390 px, operator1 desktop) captures inspectées.
Non vérifié : performance sur vrai GPU, animation du four en marche (four au repos dans les données démo), chemin MQTT réel avec metrics, docker compose, rejeu des scripts business_rules / payment / e2e / resilience (non relancés dans cette session), vue 3D mobile petite.

## Addendum wip18 (2026-12-01)
business_rules_test 103/103, payment_test 74/74 (MAIL_DIR set), e2e_scenario 29 checks OK, resilience OK, all on one fresh stack (PG14, KC stub, mail sink, 7 services at a time). Twin page checked in Chrome: desktop 1400x900, phone 390 px, dryer running. JUnit not re-run (no backend change). See STATUS.md for the not-verified list.

## Addendum wip22 (2026-12-01): pages publiques, thème, vidéo, audit
Fait et vérifié (contre le stub Keycloak uniquement) :
- Page d'accueil publique (/) : héros, vidéo de présentation, 4 étapes, catalogue, paiements, atelier connecté. Captures inspectées (clair, sombre, mobile).
- Page de création de compte (/inscription) + POST /api/public/register : rôle CUSTOMER uniquement (champ roles ignoré), politique de mot de passe identique au royaume, honeypot, limite 5 par heure et par IP (renvoie 400, pas 429), réponse identique si l'e-mail existe, fiche client créée, e-mail de vérification envoyé (puits local). customer-service : 17 tests JUnit verts (2 + 11 + 4).
- Thème clair / sombre / système (bouton dans le menu et sur les pages publiques). Pages connectées en sombre : NON VÉRIFIÉES une à une.
- Vidéo de présentation de 52 s (voix off française, sous-titres incrustés + fichier VTT) intégrée à la page d'accueil, lecture vérifiée dans Chrome. Minutage des sous-titres approximatif.
- Régression après les changements : business_rules 103/103, payment 74/74, e2e 16 pas OK. Résilience : NON RELANCÉE.
Non vérifié : Keycloak réel (inscription, e-mail, thème d'inscription), redirection après déconnexion, SMTP réel, passerelles de paiement réelles, LLM réel, MQTT réel, docker compose.
Non fait : modèle de page d'inscription dans Keycloak (l'inscription Keycloak reste désactivée, on utilise /inscription), test de cache, test de charge, scan de sécurité.
