# Calculateur d’éclipses de satellite

**Langue :** [Français](README.md) · [English](README.en.md)

**Aide recherchée :** [Tâches de validation scientifique ouvertes](https://github.com/MdialloC19/satellite-eclipse-calculator/issues?q=is%3Aissue+is%3Aopen+label%3A%22help+wanted%22) · [Guide de contribution](CONTRIBUTING.md)

Ce service Java 17 et Spring Boot calcule les périodes pendant lesquelles un satellite entre dans **l’ombre totale de la Terre**, à partir d’un TLE et de la bibliothèque Orekit. Il peut fournir ces périodes à une simulation de batterie satellite. Chaque réponse est limitée à la fenêtre temporelle demandée.

![Soleil, Terre, orbite du satellite, ombre totale et pénombre ; schéma hors échelle](benchmarks/figures/eclipses-schema.svg)

*Le schéma explique la géométrie. L’API renvoie uniquement l’**ombre totale** ; la pénombre est montrée pour situer le phénomène.*

## Démarrage local

Java 17 est nécessaire. Le wrapper Maven est inclus ; sa première exécution peut télécharger Maven et ses dépendances. Depuis la racine du dépôt :

```bash
git clone https://github.com/MdialloC19/satellite-eclipse-calculator.git
cd satellite-eclipse-calculator
./mvnw -B -ntp verify
./mvnw spring-boot:run
```

L’API écoute sur le port `8081` sous `/satellite-eclipse`. Pour exécuter l’exemple fourni plutôt que le serveur : `./mvnw spring-boot:run -Dspring-boot.run.profiles=example`.

Le chemin des données Orekit est relatif au **répertoire courant**. Pour lancer le JAR empaqueté depuis un autre emplacement, fournir un chemin absolu :

```bash
OREKIT_DATA_PATH=/absolute/path/to/orekit-data-master \
  java -jar target/satellite-eclipse-calculator-0.0.1-SNAPSHOT.jar
```

## Calculer les éclipses

`POST /satellite-eclipse/api/eclipse/calculate` reçoit un TLE et une fenêtre UTC. Cet exemple historique de l’ISS reste proche de l’époque de son TLE, en mars 2022 :

```bash
curl --fail-with-body -sS http://localhost:8081/satellite-eclipse/api/eclipse/calculate \
  -H 'Content-Type: application/json' \
  --data-binary @- <<'JSON'
{
  "tle": {
    "satelliteName": "Historical ISS example",
    "line1": "1 25544U 98067A   22085.41476591  .00007277  00000-0  13908-3 0  9991",
    "line2": "2 25544  51.6449 336.4797 0005408  61.7847  47.9568 15.49454906334477"
  },
  "startDate": "2022-03-26T00:00:00Z",
  "endDate": "2022-03-26T04:00:00Z",
  "stepInSeconds": 60
}
JSON
```

Avec le jeu de données versionné, le JAR empaqueté a renvoyé :

```json
[
  {
    "entryTime": "2022-03-26T00:45:23.638Z",
    "exitTime": "2022-03-26T01:20:30.989Z",
    "durationMinutes": 35.12251666666667,
    "eclipseType": "umbra"
  },
  {
    "entryTime": "2022-03-26T02:18:21.142Z",
    "exitTime": "2022-03-26T02:53:27.376Z",
    "durationMinutes": 35.103899999999996,
    "eclipseType": "umbra"
  },
  {
    "entryTime": "2022-03-26T03:51:18.666Z",
    "exitTime": "2022-03-26T04:00:00Z",
    "durationMinutes": 8.688899999999999,
    "eclipseType": "umbra"
  }
]
```

Le dernier intervalle se termine à `endDate` : c’est une **borne tronquée de la fenêtre**, pas forcément l’instant physique de sortie d’ombre. Un intervalle déjà commencé à `startDate` est tronqué de la même façon. `durationMinutes` décrit seulement la portion retournée et conserve les fractions de seconde.

### Règles d’entrée et limites

Le service valide la requête avant la propagation, y compris lorsqu’il est appelé directement depuis Java :

- `tle`, `startDate` et `endDate` sont obligatoires. Les deux lignes TLE doivent avoir 69 caractères, des sommes de contrôle correctes et le même identifiant de satellite. Les paramètres orbitaux de base sont vérifiés : mouvement moyen positif, inclinaison de 0 à 180 degrés et excentricité de 0 inclus à 1 exclu.
- Les dates doivent être des chaînes d’instants ISO 8601, avec `startDate` avant `endDate`. Les timestamps numériques et le libellé explicite `23:59:60` sont refusés, car `java.time.Instant` ne conserve pas ce libellé. Une fenêtre qui traverse une seconde intercalaire reste prise en charge grâce à Orekit.
- `stepInSeconds` doit être un entier JSON strictement positif. Sa valeur par défaut est `60` ; `null`, les nombres décimaux et les chaînes sont refusés. Ce paramètre sert à l’échantillonnage à pas fixe et au budget de calcul. Il **ne règle pas la précision temporelle du détecteur d’éclipse**.
- `satelliteName` est facultatif, limité à 128 caractères et ne peut pas contenir de caractère de contrôle.

| Propriété Spring | Variable d’environnement | Défaut |
| --- | --- | ---: |
| `eclipse.limits.max-duration-days` | `ECLIPSE_MAX_DURATION_DAYS` | 7 |
| `eclipse.limits.max-samples` | `ECLIPSE_MAX_SAMPLES` | 100 000 |
| `eclipse.limits.max-tle-offset-days` | `ECLIPSE_MAX_TLE_OFFSET_DAYS` | 14 |

Ces trois limites doivent être des entiers strictement positifs, sinon le démarrage échoue. La durée est mesurée en secondes SI, secondes intercalaires comprises. Le budget compte `ceil(duration_seconds / stepInSeconds) + 1` points, point initial inclus. Les deux extrémités de la fenêtre doivent être à 14 × 24 heures au plus de l’époque du TLE par défaut. **Cette limite est une règle de l’API, pas une garantie de précision orbitale pendant 14 jours.** Un TLE historique peut servir pour une fenêtre historique proche de son époque.

Un JSON invalide, un TLE invalide, une limite dépassée ou des dates non couvertes entraînent une réponse HTTP `400` avec un champ public `error`. Une erreur interne renvoie `500`, un message générique et un `requestId` pour les journaux du serveur ; les traces Java et chemins internes ne sont pas transmis. Les messages d’erreur publics sont actuellement en français.

## Données Orekit et couverture

Le dépôt contient les données nécessaires au service : `tai-utc.dat` pour les échelles de temps, `finals2000A.all` pour l’orientation terrestre, `itrf-versions.conf` pour les définitions ITRF et l’éphéméride solaire JPL `lnxp1990.430` déjà présente. Le [manifeste des données](orekit-data-manifest.json) indique les sources officielles, la récupération, les tailles et les empreintes SHA-256. Le binaire JPL est identifié comme une donnée historique conservée, pas comme un nouveau téléchargement.

Le fichier IERS récupéré le 2 décembre 2026 contient des mesures UT1 jusqu’au 26 novembre 2026, puis des prévisions. Les corrections de nutation s’arrêtent avant les prévisions de mouvement du pôle et d’UT1. Le service accepte donc les demandes du **1973-01-02T00:00:00Z au 2027-02-15T00:00:00Z inclus**, sous réserve de la disponibilité des éphémérides solaires. La dernière borne est **minuit au début du 15 février**, et non la journée entière.

Orekit 11 peut charger les dernières lignes IERS incomplètes en remplaçant les corrections manquantes par des zéros. Le chargeur les exclut de la couverture et des historiques de repères terrestres, pour qu’elles n’influencent pas l’interpolation près de la borne. Il vérifie aussi la continuité quotidienne et la présence de la configuration ITRF. Chaque requête est contrôlée par rapport à la couverture et à la position du Soleil ; une période hors couverture produit une erreur client sans résultat partiel. Des données absentes, illisibles ou incohérentes font échouer le démarrage, avec le détail dans les journaux du serveur.

| Propriété Spring | Variable d’environnement | Défaut |
| --- | --- | --- |
| `orekit.data.path` | `OREKIT_DATA_PATH` | `orekit-data-master` |
| `orekit.data.validation-date` | `OREKIT_DATA_VALIDATION_DATE` | `2000-01-01T12:00:00Z` |

La date de validation est un contrôle au démarrage et doit être couverte par le jeu choisi. Elle montre que des données représentatives sont lisibles, **pas** que ce jeu est récent. Pour utiliser un autre jeu Orekit fiable, conserver les formats officiels et le chemin `Earth-Orientation-Parameters/IAU-2000/finals2000A.all`, vérifier la provenance et les empreintes, configurer le chemin et une date couverte, relancer les tests puis redémarrer. Aucun téléchargement ni fichier approximatif n’est créé au démarrage.

## Validation scientifique

Une comparaison avec l'implémentation [Vallado via `python-sgp4` 2.27](https://github.com/brandon-rhodes/python-sgp4) couvre **75 états TEME** provenant de 15 TLE historiques, à −12, −6, 0, +6 et +12 h de chaque époque. L'écart maximal Orekit–Vallado est **0,000010578 m** en position et **0,000000001542 m/s** en vitesse. Cela vérifie la cohérence numérique de la propagation SGP4/SDP4 ; **cela ne mesure pas la précision de l'orbite réelle ni des heures d'éclipse**. Les [vecteurs indépendants](benchmarks/results/sgp4-teme-reference.csv), les [écarts](benchmarks/results/sgp4-orekit-comparison.csv) et le [résumé](benchmarks/results/sgp4-orekit-summary.json) sont conservés.

![Écart entre les propagations Orekit et Vallado selon l'âge du TLE](benchmarks/results/sgp4-orekit-offsets.svg)

La suite logicielle couvre les erreurs HTTP, la validation des TLE et des dates, la couverture des données, les éclipses complètes ou tronquées et les échecs au démarrage. Une comparaison **orbitale** porte désormais sur **3 satellites GPS et 5 journées** (22–26 septembre 2003), soit **1 440 positions** face aux orbites finales IGS en SP3. Les écarts TLE–IGS ont une **médiane de 4,16 km**, un **P95 de 9,20 km** et un **maximum de 11,05 km**. Le temps GPS des SP3 est converti en UTC (décalage de 13 s en 2003) ; le repère IGS00 est [aligné sur ITRF2000 pour cette période](https://www.acc.igs.org/igs-frames.html). Ces chiffres sont des **écarts de position, pas des erreurs d’horaires d’éclipse**. La correspondance exacte des repères au centimètre n'a pas été évaluée.

![Médiane quotidienne des écarts orbitaux de trois satellites GPS](benchmarks/results/orbit-cohort.svg)

Le [CSV de cohorte](benchmarks/results/orbit-cohort.csv), son [résumé par satellite et journée](benchmarks/results/orbit-cohort-summary.json) et le [manifeste des sources](benchmarks/orbit-cohort-sources.json) permettent d'examiner les 15 cas. Le premier cas G14 du 22 septembre reste illustré ci-dessous : **3,44 km en médiane**, **7,65 km au P95** et **7,83 km au maximum** sur 96 positions.

![Écart de position TLE–IGS mesuré au fil du temps](benchmarks/results/orbit-igs12371.svg)

La deuxième courbe montre la répartition des 96 écarts. Une proportion de 95 % à 7,65 km signifie qu’environ 95 % des positions comparées présentent un écart inférieur ou égal à cette valeur ; cela ne signifie pas une précision de 95 % sur les horaires d’éclipse.

![Répartition cumulative des écarts de position mesurés](benchmarks/results/orbit-igs12371-cdf.svg)

Le [plan de validation scientifique](docs/plan-validation-scientifique.md) prévoit une comparaison à trajectoire identique avec NASA/JPL SPICE, puis la comparaison des bornes d’éclipse avec des orbites précises. **Les erreurs d’horaires d’entrée et de sortie n’ont pas encore été mesurées indépendamment.** Le [manifeste de référence](benchmarks/reference-manifest.json), le [CSV pilote](benchmarks/results/orbit-igs12371.csv) et son [résumé](benchmarks/results/orbit-igs12371-summary.json) conservent le premier cas.

Pour reproduire les comparaisons depuis la racine du dépôt :

```bash
./mvnw -B -ntp -Dtest=Sgp4ImplementationBenchmarkTest test
python3 benchmarks/summarize_sgp4_comparison.py
./mvnw -B -ntp -Dtest=Sp3OrbitBenchmarkTest test
cp target/benchmark-orbit-igs12371.csv benchmarks/results/orbit-igs12371.csv
python3 benchmarks/plot_orbit_pilot.py
./mvnw -B -ntp -Dtest=Sp3OrbitCohortBenchmarkTest test
python3 benchmarks/summarize_orbit_cohort.py
```

## Intégration et état du projet

Un simulateur de batterie peut appeler l’API pour un satellite et une période, puis utiliser les intervalles d’ombre totale pour déterminer l’apport solaire. Il doit traiter les bornes tronquées comme des limites de fenêtre et gérer les réponses HTTP `400` avant d’utiliser un résultat. L’application emploie actuellement une base H2 en mémoire et active sa console ; sa configuration de déploiement doit être revue avant un usage en production.

Si le démarrage échoue, vérifier dans les journaux les composants UTC, EOP, ITRF ou JPL concernés, ainsi que `OREKIT_DATA_PATH` et `OREKIT_DATA_VALIDATION_DATE`. Voir aussi le [guide des erreurs](docs/erreurs_connues.md).

## Contribuer — aide recherchée

Nous cherchons de l’aide pour [valider l’interpolation SP3 (#5)](https://github.com/MdialloC19/satellite-eclipse-calculator/issues/5) et [construire la référence indépendante SPICE (#6)](https://github.com/MdialloC19/satellite-eclipse-calculator/issues/6). La [comparaison des horaires d’éclipse (#7)](https://github.com/MdialloC19/satellite-eclipse-calculator/issues/7) et le [bilan statistique final (#8)](https://github.com/MdialloC19/satellite-eclipse-calculator/issues/8) dépendent de ces premières étapes. Signalez sur l’issue le périmètre que vous souhaitez prendre. Le [guide de contribution](CONTRIBUTING.md) explique l’installation, les tests, les données et les PR.

Le code et la documentation originaux du projet sont sous [licence Apache-2.0](LICENSE). Les données scientifiques tierces ont leurs propres conditions et attributions, détaillées dans [DATA_SOURCES.md](DATA_SOURCES.md).
