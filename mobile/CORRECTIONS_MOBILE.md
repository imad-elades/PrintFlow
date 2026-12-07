# PrintFlow mobile - problèmes trouvés et corrigés
Base : GitHub imad-elades/PrintFlow, main @ ac665a1 (avec splash + Home).

## Problèmes
1. **Verrou biométrique bloqué ("Application verrouillée" sans boutons)** - CORRIGÉ
   Cause : clé SecureStore contenant ':' (expo-secure-store n'accepte que [A-Za-z0-9._-]) -> exception, l'effet de démarrage s'arrête, l'overlay reste sans boutons.
   Correctif : clé valide, tout dans try/catch, boutons "Déverrouiller" et "Se déconnecter" toujours affichés, verrou désactivé automatiquement si pas de capteur / rien d'enregistré / erreur.
2. **Splash pouvait bloquer l'app si le callback d'animation ne se déclenche jamais** - CORRIGÉ (App.tsx : sécurité 8 s).
3. Pas de test du composant verrou - AJOUTÉ (__tests__/biometricGate.test.tsx, 7 cas dont le bug d'origine).

## Vérifié (exécuté dans le sandbox)
- tsc --noEmit : OK
- jest : 7 suites, 61 tests OK
- expo export android : bundle OK (avant ajout du timer splash et des tests, qui ne changent que App.tsx)

## NON vérifié
- Comportement sur téléphone réel (verrou, empreinte, upload photo)
- Nouvel APK (build non fait)
- Backend / services (non lancés)

## Connu, non corrigé ici
MQTT anonyme (localhost), seuils non confirmés (DTF 68.75 / séchoir 200 / presse 212.5), horodatage client non vérifié, /api/assistant/chat sans contrôle de rôle.
