# Calculateur de Périodes d'Eclipse Satellite

Ce projet est un microservice Spring Boot qui utilise la bibliothèque Orekit pour calculer les périodes d'éclipse d'un satellite à partir de ses données TLE (Two-Line Element set). Il est conçu pour s'intégrer avec le simulateur de batterie satellite existant.

## Fonctionnalités

- Calcul précis des périodes d'éclipse (entrée et sortie d'ombre)
- Utilisation des TLE pour la propagation d'orbite
- Intégration avec les API REST du simulateur de batterie
- Données Orekit versionnées et vérifiées avant le démarrage du service

## Prérequis

- Java 17
- Maven 3.6+
- Jeu de données `orekit-data-master/` fourni dans le dépôt ; accès Internet pour la première installation des dépendances Maven

## Installation et Démarrage

1. Cloner le dépôt
```bash
git clone https://github.com/MdialloC19/satellite-eclipse-calculator.git
cd satellite-eclipse-calculator
```

2. Compiler le projet
```bash
./mvnw verify
```

3. Exécuter l'application
```bash
./mvnw spring-boot:run
```

4. Pour exécuter avec l'exemple
```bash
./mvnw spring-boot:run -Dspring-boot.run.profiles=example
```

## Données Orekit

Depuis la racine du dépôt, le démarrage utilise le jeu versionné dans `orekit-data-master/`. Il contient notamment `tai-utc.dat` pour UTC/TAI, `finals2000A.all` pour l’orientation terrestre et `lnxp1990.430` pour les éphémérides JPL. Le chargeur utilise les formats reconnus par Orekit : il lit les données, puis calcule une transformation terrestre et la position du Soleil à une date de contrôle.

| Propriété Spring | Variable d’environnement | Valeur par défaut |
| --- | --- | --- |
| `orekit.data.path` | `OREKIT_DATA_PATH` | `orekit-data-master` |
| `orekit.data.validation-date` | `OREKIT_DATA_VALIDATION_DATE` | `2000-01-01T12:00:00Z` |

Le chemin relatif est résolu depuis le répertoire courant. Pour lancer le JAR depuis un autre emplacement, fournir un chemin absolu vers les données :

```bash
OREKIT_DATA_PATH=/chemin/absolu/orekit-data-master java -jar target/satellite-eclipse-calculator-0.0.1-SNAPSHOT.jar
```

La date de contrôle doit être couverte par les EOP et les éphémérides du jeu choisi. Elle permet de tester une lecture et un calcul réels au démarrage ; elle ne garantit pas la couverture de toutes les dates des requêtes ni la fraîcheur des données. Pour un jeu limité à une autre période, régler `OREKIT_DATA_VALIDATION_DATE` sur un instant de cette période.

Un dossier absent, incomplet ou des données illisibles font échouer le démarrage avec le chemin et le composant en cause dans les journaux. Les données sont chargées dans un contexte propre au service, réutilisé ensuite pour les calculs. Le démarrage utilise uniquement le répertoire configuré : le téléchargement implicite et la génération de fichiers approximatifs ont été supprimés.

Pour installer un autre jeu, le préparer depuis une source de confiance telle que le [dépôt de données Orekit](https://gitlab.orekit.org/orekit/orekit-data), conserver les fichiers officiels et leurs formats, puis configurer son chemin et sa date de contrôle. Redémarrer le service après remplacement. Le jeu du dépôt sert aux tests reproductibles ; une utilisation opérationnelle demande des données adaptées à la période étudiée.

## Utilisation

### API REST

L'API expose un endpoint principal pour le calcul des périodes d'éclipse:

**POST** `/satellite-eclipse/api/eclipse/calculate`

Exemple de requête:
```json
{
  "tle": {
    "satelliteName": "ISS (ZARYA)",
    "line1": "1 25544U 98067A   22085.41476591  .00007277  00000-0  13908-3 0  9990",
    "line2": "2 25544  51.6449 336.4797 0005408  61.7847  47.9568 15.49454906334473"
  },
  "startDate": "2025-03-25T00:00:00Z",
  "endDate": "2025-03-26T00:00:00Z",
  "stepInSeconds": 60
}
```

Exemple de réponse:
```json
[
  {
    "entryTime": "2025-03-25T01:23:45Z",
    "exitTime": "2025-03-25T02:06:30Z",
    "durationMinutes": 42.75,
    "eclipseType": "umbra"
  },
  {
    "entryTime": "2025-03-25T02:59:15Z",
    "exitTime": "2025-03-25T03:41:20Z",
    "durationMinutes": 42.08,
    "eclipseType": "umbra"
  }
]
```

### Éclipses aux limites de la fenêtre

La réponse conserve uniquement la partie de chaque éclipse située entre `startDate` et `endDate`. Si le satellite est déjà dans l’ombre au début, `entryTime` vaut `startDate`. S’il est encore dans l’ombre à la fin, `exitTime` vaut `endDate`. Ces bornes peuvent donc être des limites de calcul, sans être les instants physiques d’entrée ou de sortie d’ombre. `durationMinutes` mesure cette portion et conserve les fractions de seconde. La détection concerne l’ombre totale (`umbra`).

### Réponses d’erreur

Le champ JSON attendu est `tle`. Son absence, sa valeur `null` ou un corps JSON illisible donnent une réponse `400` avant le calcul. Une erreur interne renvoie `500` avec un message générique et un `requestId` à retrouver dans les journaux du serveur ; ni les traces Java ni le message interne ne sont envoyés au client. Les autres validations d’entrée restent à renforcer.

### Intégration avec le Simulateur de Batterie

Pour intégrer ce service avec le simulateur de batterie satellite existant:

1. Utilisez le client HTTP de Spring pour appeler l'API depuis le simulateur principal
2. Utilisez les périodes d'éclipse pour moduler la charge solaire dans la simulation
3. Synchronisez les périodes d'éclipse avec les cycles charge/décharge de la batterie

Exemple d'intégration:
```java
@Service
public class BatterySimulationService {
    
    private final RestTemplate restTemplate;
    private final String eclipseServiceUrl = "http://localhost:8081/satellite-eclipse/api/eclipse/calculate";
    
    // ...
    
    public SimulationResult simulateBatteryWithEclipses(SimulationParameters params) {
        // Préparer la requête TLE
        EclipseRequest eclipseRequest = new EclipseRequest(
            params.getTleData(),
            params.getStartTime(),
            params.getEndTime(),
            params.getSimulationStepSeconds()
        );
        
        // Appeler le service d'éclipse
        EclipsePeriod[] eclipsePeriods = restTemplate.postForObject(
            eclipseServiceUrl, 
            eclipseRequest, 
            EclipsePeriod[].class);
        
        // Utiliser les périodes d'éclipse pour la simulation de batterie
        // ...
        
        return results;
    }
}
```

## Structure du Projet

- `model` - Classes de modèle (TLE, périodes d'éclipse)
- `service` - Services de calcul et utilitaires Orekit
- `controller` - API REST
- `examples` - Exemples d'utilisation

## Personnalisation

Le service peut être configuré via le fichier `application.properties`:

```properties
# Port du serveur (modifiez au besoin pour éviter les conflits)
server.port=8081

# Chemin des données Orekit
orekit.data.path=orekit-data-master
orekit.data.validation-date=2000-01-01T12:00:00Z
```

## Dépannage

Si le démarrage échoue, vérifier le chemin affiché et le composant indiqué : UTC, EOP ou éphémérides solaires JPL. Installer un jeu officiel complet, vérifier sa couverture à la date de contrôle et redémarrer. Les fichiers vides ou simplifiés ne remplacent pas les données officielles. Voir le [guide des erreurs](docs/erreurs_connues.md).

## Vérification locale

```bash
./mvnw -B -ntp verify
```

Les tests utilisent les données Orekit versionnées dans le dépôt et un TLE figé de mars 2022, évalué près de son époque. Ils vérifient les erreurs HTTP, les éclipses complètes, les fenêtres tronquées et les fenêtres entièrement dans l’ombre ou au soleil. Le chargement est identique avec ou sans profil de test. Des tests dédiés couvrent les répertoires absents, les données manquantes/corrompues, les éphémérides tronquées, les paramètres Spring et l’isolation des contextes.

Ces tests contrôlent la cohérence des intervalles avec Orekit ; ils ne constituent pas une validation indépendante de la précision orbitale. La validation complète des TLE, la fraîcheur des données et les limites de charge restent à renforcer avant une utilisation opérationnelle.
