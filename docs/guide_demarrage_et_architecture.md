# Guide de Démarrage et Architecture

Ce document explique l'architecture complète du Satellite Eclipse Calculator, comment démarrer l'application et comment gérer correctement les données Orekit.

## Table des matières

1. [Architecture du système](#architecture-du-système)
2. [Comment démarrer l'application](#comment-démarrer-lapplication)
3. [Gestion des données Orekit](#gestion-des-données-orekit)
4. [Points d'API](#points-dapi)
5. [Flux d'exécution](#flux-dexécution)

## Architecture du système

### Vue d'ensemble

Le **Satellite Eclipse Calculator** est une application Spring Boot qui fournit une API REST pour calculer les périodes d'éclipses des satellites en orbite terrestre. L'application utilise la bibliothèque Orekit pour effectuer les calculs orbitaux et de détection d'éclipses.

### Structure du projet

```text
satellite-eclipse-calculator/
├── src/                           # Code source
│   ├── main/java/com/satellite/eclipse/
│   │   ├── controller/            # Contrôleurs REST
│   │   │   └── EclipseCalculatorController.java
│   │   ├── dto/                   # Objets de transfert de données
│   │   │   ├── EclipseRequest.java
│   │   │   ├── EclipseResponse.java
│   │   │   └── TleData.java
│   │   ├── exception/             # Gestion des exceptions
│   │   │   └── GlobalExceptionHandler.java
│   │   ├── model/                 # Modèles de données
│   │   │   └── EclipsePeriod.java
│   │   ├── service/               # Services métier
│   │   │   ├── EclipseCalculatorService.java
│   │   │   └── OrekitDataLoader.java
│   │   └── SatelliteEclipseCalculatorApplication.java
│   └── main/resources/
│       └── application.properties # Configuration
├── orekit-data-master/            # Jeu de données versionné
│   ├── tai-utc.dat                # Historique UTC/TAI
│   ├── Earth-Orientation-Parameters/
│   └── DE-430-ephemerides/
├── docs/                          # Documentation
└── pom.xml                        # Configuration Maven
```

### Composants clés et leurs rôles

#### 1. Controllers (Contrôleurs)

Le contrôleur `EclipseCalculatorController` expose l'API REST et gère les requêtes entrantes :

- Validation des données d'entrée
- Transmission des demandes au service
- Formatage des réponses

#### 2. Services (Services)

- `EclipseCalculatorService` : Implémente la logique de calcul des éclipses
  - Conversion des TLE en orbites Orekit
  - Configuration des détecteurs d'éclipses
  - Propagation des orbites et détection des éclipses
  
- `OrekitDataLoader` : Gère le chargement des données Orekit au démarrage
  - Vérification de l'existence des fichiers de données
  - Configuration du `DataProvidersManager` d'Orekit

#### 3. Chargement des données

`OrekitDataLoader` lit les propriétés Spring, valide UTC, EOP et les éphémérides du Soleil, puis expose un contexte privé au service de calcul. Le téléchargement implicite et la création de fichiers approximatifs ont été supprimés.

#### 4. DTOs (Objets de transfert de données)

- `EclipseRequest` : Encapsule les données de requête (TLE, dates)
- `EclipseResponse` : Structure la réponse (périodes d'éclipses)
- `TleData` : Représente les données TLE du satellite

#### 5. Modèle (Model)

- `EclipsePeriod` : Représente une période d'éclipse avec ses dates d'entrée/sortie et sa durée

## Comment démarrer l'application

### Prérequis

- JDK 17 ou supérieur
- Maven 3.6 ou supérieur
- Au moins 512 Mo de RAM disponible
- Port 8081 disponible (ou configurer un autre port)

### Méthodes de démarrage

#### Option 1 : Démarrage avec Maven

```bash
# Démarrage standard
cd satellite-eclipse-calculator
mvn spring-boot:run

# Démarrage avec logs détaillés (recommandé pour le débogage)
mvn spring-boot:run -Dspring-boot.run.arguments="--logging.level.com.satellite.eclipse=DEBUG --logging.level.org.orekit=DEBUG"
```

#### Option 2 : Démarrage avec le JAR

```bash
# Compiler et créer le JAR
cd satellite-eclipse-calculator
mvn clean package

# Lancer l'application
java -jar target/satellite-eclipse-calculator-0.0.1-SNAPSHOT.jar

# Avec logs détaillés
java -jar target/satellite-eclipse-calculator-0.0.1-SNAPSHOT.jar --logging.level.com.satellite.eclipse=DEBUG --logging.level.org.orekit=DEBUG
```

### Vérification du démarrage

Pour confirmer que l'application a démarré correctement :

1. Vérifiez les logs de démarrage pour les messages :

   ```text
   Données Orekit chargées avec succès
   Tomcat started on port 8081
   Started SatelliteEclipseCalculatorApplication in X.XXX seconds
   ```

2. Testez l'API avec une requête simple :
   ```bash
   curl -X POST http://localhost:8081/satellite-eclipse/api/eclipse/calculate \
     -H "Content-Type: application/json" \
     -d '{
       "tle": {
         "satelliteName": "ISS (ZARYA)",
         "line1": "1 25544U 98067A   22085.41476591  .00007277  00000-0  13908-3 0  9990",
         "line2": "2 25544  51.6449 336.4797 0005408  61.7847  47.9568 15.49454906334473"
       },
       "startDate": "2025-03-25T00:00:00Z",
       "endDate": "2025-03-26T00:00:00Z"
     }'
   ```

## Gestion des données Orekit

La configuration de référence est décrite dans le [README](../README.md#données-orekit). Le chemin par défaut est `orekit-data-master/`, résolu depuis le répertoire courant. Utiliser `OREKIT_DATA_PATH` ou `orekit.data.path` pour le modifier, et `OREKIT_DATA_VALIDATION_DATE` ou `orekit.data.validation-date` pour choisir la date de contrôle.

### Flux de chargement

1. Spring injecte la configuration dans `OrekitDataLoader`.
2. Le chargeur vérifie que le répertoire configuré existe et est lisible.
3. Un contexte Orekit privé lit UTC/TAI et l’historique EOP.
4. La date de contrôle est vérifiée dans la couverture EOP ; une transformation terrestre et une position du Soleil sont calculées à cet instant.
5. Le contexte est exposé au service uniquement après réussite des contrôles. Un échec arrête le démarrage avec un diagnostic serveur.

### Données nécessaires

Le jeu versionné fournit `tai-utc.dat`, les fichiers `finals2000A.all` et une éphéméride binaire DE-430. Les autres formats officiellement reconnus par Orekit peuvent être utilisés avec un jeu cohérent. Conserver les fichiers officiels sans les simplifier.

Le contrôle d’initialisation porte sur la date configurée ; vérifier séparément que les données couvrent les périodes de calcul souhaitées. Les mises à jour sont préparées hors de l’application, puis chargées après redémarrage.

## Points d'API

L'application expose les points d'API suivants :

### Calcul d'éclipses

```http
POST /satellite-eclipse/api/eclipse/calculate
```

#### Paramètres de requête

Format JSON :

```json
{
  "tle": {
    "satelliteName": "NOM_DU_SATELLITE",
    "line1": "LIGNE_1_TLE",
    "line2": "LIGNE_2_TLE"
  },
  "startDate": "DATE_DEBUT_ISO8601",
  "endDate": "DATE_FIN_ISO8601"
}
```

**Exemple testé et fonctionnel** avec le satellite NOAA 19 :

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

**Points importants** :
- Assurez-vous que le champ parent pour les données TLE est `"tle"` (pas `"tleData"` comme dans certains exemples)
- Les dates doivent être au format ISO 8601 avec le 'Z' indiquant UTC

#### Réponse

Format JSON :

```json
{
  "satellite": "NOM_DU_SATELLITE",
  "eclipses": [
    {
      "entryTime": "DATE_ENTREE_ISO8601",
      "exitTime": "DATE_SORTIE_ISO8601",
      "durationMinutes": DUREE_EN_MINUTES
    },
    ...
  ],
  "totalEclipseDurationMinutes": DUREE_TOTALE_EN_MINUTES
}
```

## Flux d'exécution

### Séquence de calcul des éclipses

1. **Réception de la requête** : Le contrôleur reçoit les données TLE et la période de calcul
2. **Validation des données** : Vérification du format TLE et des dates
3. **Conversion TLE** : Les données TLE sont converties en éléments orbitaux Orekit
4. **Configuration du propagateur** : Initialisation du propagateur numérique avec les forces perturatrices
5. **Configuration du détecteur d'éclipses** : Mise en place du détecteur d'éclipses d'Orekit
6. **Propagation** : Simulation de l'orbite sur la période demandée
7. **Collecte des événements** : Détection et enregistrement des entrées/sorties d'éclipses
8. **Formatage de la réponse** : Calcul des durées et formatage des résultats
9. **Retour au client** : Envoi de la réponse JSON

### Diagramme de séquence simplifié

```text
Client           Controller                  Service                   Orekit
  |                 |                           |                         |
  |--- Requête ---->|                           |                         |
  |                 |---- Transmet données ---->|                         |
  |                 |                           |--- Initialise modèle -->|
  |                 |                           |                         |
  |                 |                           |--- Config détecteur --->|
  |                 |                           |                         |
  |                 |                           |--- Propage orbite ----->|
  |                 |                           |<---- Événements --------|
  |                 |                           |                         |
  |                 |<--- Retourne résultats ---|                         |
  |<-- Réponse -----|                           |                         |
  |                 |                           |                         |
```

## Conclusion

Ce guide vous a présenté l'architecture du Satellite Eclipse Calculator, comment démarrer l'application et comment gérer les données Orekit essentielles pour les calculs. Pour plus d'informations sur les erreurs courantes et leur résolution, consultez le document `erreurs_connues.md`.
