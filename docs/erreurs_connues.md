# Guide de Dépannage : Erreurs Connues et Solutions

Ce document détaille les erreurs couramment rencontrées lors de l'utilisation du Satellite Eclipse Calculator, leurs causes et les solutions recommandées.

## Erreurs relatives aux données Orekit

Les données sont désormais contrôlées avant le démarrage du service. Le diagnostic serveur indique le chemin et le composant en cause. Le téléchargement implicite et les fichiers approximatifs de secours ont été supprimés.

| Diagnostic | Vérification |
| --- | --- |
| Répertoire absent ou illisible | Vérifier `orekit.data.path`/`OREKIT_DATA_PATH`, le répertoire courant et les permissions |
| UTC | Fournir un historique UTC/TAI officiel reconnu par Orekit ; le jeu du dépôt utilise `tai-utc.dat` |
| EOP | Fournir un historique d’orientation terrestre complet, lisible et couvrant la date de contrôle ; le dépôt utilise `finals2000A.all` |
| Éphémérides du Soleil (JPL) | Fournir un binaire compatible couvrant la date de contrôle, comme le DE-430 versionné dans le dépôt |

`orekit.data.validation-date`/`OREKIT_DATA_VALIDATION_DATE` vaut `2000-01-01T12:00:00Z` par défaut. Pour un jeu limité à une autre période, choisir un instant couvert par ses EOP et ses éphémérides. Conserver les fichiers officiels et leur format ; une table simplifiée ne remplace pas ces données.

Après correction du chemin ou des données, redémarrer l’application. Le contrôle au démarrage ne garantit ni la fraîcheur des données ni leur couverture pour toutes les requêtes. Voir la [configuration de référence](../README.md#données-orekit).

## Erreurs liées aux calculs d'éclipses

### 3. Erreur 500 - "TLE orbit date is outside of covered range"

**Problème** : La date d'époque du TLE est trop éloignée de la période demandée pour le calcul.

**Symptômes** :
- Erreur 500 avec message "TLE orbit date is outside of covered range"

**Causes possibles** :
- Le TLE fourni est trop ancien par rapport à la période de calcul demandée
- Les dates de début/fin sont trop éloignées de la date d'époque du TLE

**Solutions** :
1. Utiliser un TLE plus récent ou plus proche de la période demandée
2. Réduire l'écart entre les dates de début/fin et la date d'époque du TLE
3. Pour les tests, utiliser une période de calcul proche de la date du TLE (quelques jours maximum)

### 4. Erreur 400 - "Invalid TLE format"

**Problème** : Le format des données TLE fournies est incorrect.

**Symptômes** :
- Erreur 400 (Bad Request)
- Message d'erreur mentionnant un problème de format TLE

**Causes possibles** :
- Caractères manquants ou supplémentaires dans les lignes TLE
- Checksums incorrects
- Format général non conforme au standard TLE

**Solutions** :
1. Vérifier les lignes TLE avec un validateur en ligne
2. S'assurer que chaque ligne respecte exactement le format TLE standard :
   - Première ligne commence par "1" suivi de l'identifiant satellite
   - Deuxième ligne commence par "2" suivi de l'identifiant satellite
   - Les deux lignes doivent avoir exactement 69 caractères chacune

## Erreurs de configuration de l'application

### 5. Connexion refusée sur le port 8081

**Problème** : Impossible de se connecter à l'API.

**Symptômes** :
- Erreur "Connection refused" lors des appels à l'API
- Messages "Unable to connect to localhost:8081"

**Causes possibles** :
- L'application n'est pas démarrée
- Un autre processus utilise déjà le port 8081
- Problèmes de permissions réseau

**Solutions** :
1. Vérifier que l'application est bien en cours d'exécution
2. Examiner les logs de démarrage pour voir si l'application a démarré correctement
3. Vérifier si le port 8081 est déjà utilisé avec la commande :
   ```bash
   lsof -i :8081
   ```
4. Si nécessaire, changer le port dans `application.properties` :
   ```properties
   server.port=8082
   ```

### 6. Erreur dans le format de la requête API

**Problème** : Discordance entre le format attendu par l'API et le format fourni dans la requête.

**Symptômes** :

- Erreur 400 Bad Request
- Message d'erreur indiquant un problème de désérialisation JSON

**Causes possibles** :

- Structure incorrecte de l'objet JSON envoyé à l'API
- Champs manquants ou noms de champs incorrects
- Format de date invalide

**Solutions** :

1. Vérifier que l'objet JSON respecte strictement le format attendu par l'API

2. Le format correct pour une requête de calcul d'éclipse est :

   ```json
   {
     "tle": {
       "satelliteName": "NOAA 19",
       "line1": "1 33591U 09005A   25084.51023600  .00000082  00000-0  67956-4 0  9990",
       "line2": "2 33591  99.1709 149.6914 0013503 297.9226  62.0429 14.12432383828952"
     },
     "startDate": "2025-03-25T00:00:00Z",
     "endDate": "2025-03-26T00:00:00Z"
   }
   ```

3. S'assurer que les dates sont au format ISO 8601 (YYYY-MM-DDThh:mm:ssZ)

## Meilleures pratiques pour éviter les erreurs

1. **Toujours vérifier les données Orekit** avant de démarrer l'application

2. **Télécharger les fichiers Orekit depuis les sources officielles** plutôt que de les créer manuellement

3. **Utiliser des TLE récents** pour les calculs d'éclipses

4. **Limiter la période de calcul** à quelques jours pour éviter les erreurs de propagation

5. **Tester l'API avec des données connues** avant de l'intégrer dans d'autres systèmes

6. **Augmenter le niveau de log** pour faciliter le diagnostic des problèmes :

   ```bash
   mvn spring-boot:run -Dspring-boot.run.arguments="--logging.level.com.satellite.eclipse=DEBUG --logging.level.org.orekit=DEBUG"
   ```

7. **Consulter régulièrement les mises à jour** des fichiers Orekit pour s'assurer d'utiliser les données les plus récentes

8. **Valider le format des requêtes** avant de les envoyer à l'API

## Historique des problèmes résolus

### Problème 1: Fichiers de données Orekit mal formatés

**Contexte** : L'application rencontrait systématiquement une erreur 500 lors des calculs d'éclipses en raison de fichiers de données Orekit incorrectement formatés.

**Solution appliquée** : 
- Reformatage du fichier UTC-TAI.history avec des dates en format julien
- Mise à jour du fichier eopc04_IAU2000.62-now avec des données réalistes
- Correction de la gestion des chemins de données dans OrekitDataLoader

**Date de résolution** : Mars 2025
