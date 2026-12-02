# Plan de validation scientifique des éclipses

**Version initiale : 2 décembre 2026.** Ce protocole a été défini avant les comparaisons présentées ci-dessous. Les tests logiciels et la CI vérifient le fonctionnement du projet ; les mesures physiques sont rapportées séparément.

## Question et périmètre

Le service calcule les intervalles d'**ombre totale** de la Terre à partir d'un TLE et d'une fenêtre UTC. On évaluera séparément (1) la propagation du TLE, (2) le calcul géométrique des frontières d'ombre pour une trajectoire fixée, et (3) l'erreur de bout en bout face à une orbite précise. La dernière mesure additionne les erreurs du TLE, des éphémérides, des repères, de la géométrie et de la conversion temporelle ; elle ne permet pas, seule, d'attribuer l'erreur à une ligne de code.

Les sorties à comparer sont `entryTime`, `exitTime` et `durationMinutes`. Une frontière égale au début ou à la fin de la fenêtre est une **borne tronquée**, pas l'instant physique d'entrée ou de sortie ; on l'exclut des statistiques d'instants physiques et on la compte séparément. La version actuelle ne calcule pas la pénombre.

## Sources et cas figés

| Rôle | Source | État au 2 décembre |
|---|---|---|
| TLE historique | [Archive CelesTrak GPS BIIR-06](https://celestrak.org/norad/archives/legacy/gps2r-06.zip) | Archive de 68 267 octets récupérée ; SHA-256 `fdb39062c1772be63cd8890c11c6c5db5f9197b56e6b2a2c68dd5770662bc51`. Un TLE valide de l'objet NORAD 26605, époque `2003-09-22T12:36:19.352736Z`, est figé dans `benchmarks/fixtures/`. Les 2 102 paires de l'archive satisfont les sommes de contrôle TLE. |
| Orbite précise | [Produits finaux IGS](https://igs.org/products/) et [accès aux archives](https://connect.igs.org/products-access/) | Cinq fichiers SP3a/IGS00 du 22 au 26 septembre 2003 ont été récupérés sur le [miroir Scripps](https://garner.ucsd.edu/pub/products/1237/). Chaque fichier a une cadence de 900 s et 96 positions pour chacun des PRN 14, 16 et 28. Les URL et empreintes des dix fichiers compressés et décompressés figurent dans le [manifeste de cohorte](../benchmarks/orbit-cohort-sources.json). Les écarts orbitaux sont mesurés ci-dessous ; les horaires d'éclipse ne le sont pas. |
| Recherche indépendante d'éclipses | [NASA/JPL SPICE, Geometry Finder](https://naif.jpl.nasa.gov/pub/naif/toolkit_docs/C/req/gf.html) | `GFOCLT`, observateur = satellite, corps occultant = Terre, corps occulté = Soleil, mode `FULL` pour l'ombre totale. Les noyaux de trajectoire, de corps, de temps et de repères restent à figer. |
| Conversion TLE vers SPICE | [NASA/JPL MKSPK](https://naif.jpl.nasa.gov/pub/naif/toolkit_docs/C/ug/mkspk.html) | Le type SPK 10 accepte des TLE ; conversion à tester sur la même époque et le même identifiant. |

Le [manifeste](../benchmarks/reference-manifest.json) contient la provenance et laisse la précision **des horaires d'éclipse** à `null`. Les données Orekit présentes dans le dépôt sont des **entrées du modèle** et ne sont pas une référence indépendante de résultat. Les catalogues d'éclipses solaires vus depuis le sol ne répondent pas à la question de l'ombre terrestre vue depuis un satellite.

## Protocole préenregistré

### Phase 0 — Intégrité et synchronisation

**État : partiellement validé.** Les TLE, SP3, identités PRN/NORAD, repères IGS00/ITRF2000 et époques GPS/UTC sont contrôlés et documentés. Les noyaux et conversions SPICE restent à figer.

Figer versions d'Orekit, SPICE, scripts et noyaux ; conserver URL, taille, SHA-256, date d'acquisition, époque du TLE et identifiants NORAD/PRN. Vérifier les sommes de contrôle, le même satellite, la couverture EOP et solaire, les unités, les repères TEME/terrestre/inertiel, et UTC contre GPS/ET. Comparer les temps sous forme d'instants, avec secondes intercalaires explicites. Un décalage d'une heure ou d'une seconde entière invalide l'essai. Ne calculer aucune statistique si les correspondances ou les conversions ne sont pas prouvées.

### Phase 1 — Vérification orbitale à TLE identique

**État : validé pour les 15 TLE et les 75 états TEME prévus.** Le [résumé](../benchmarks/results/sgp4-orekit-summary.json) et le [CSV](../benchmarks/results/sgp4-orekit-comparison.csv) conservent les mesures.

Pour chaque TLE retenu, calculer position et vitesse à l'époque puis à `−12, −6, 0, +6, +12` heures avec Orekit et une implémentation distincte, ici `python-sgp4` fondée sur le code Vallado. Comparer directement les états TEME aux mêmes instants et dans les mêmes unités. Rapporter l'écart de norme `||r_Orekit − r_ref||` en mètres et `||v_Orekit − v_ref||` en m/s, à chaque décalage ; tracer l'écart orbital en fonction du temps depuis l'époque du TLE. Toute divergence doit être examinée avant d'interpréter les éclipses. Aucun seuil d'« exactitude réelle » n'est déduit de cet accord entre propagateurs qui utilisent tous deux SGP4/SDP4.

**Résultat de la comparaison des implémentations — 2 décembre 2026.** Les 15 TLE figés (3 satellites × 5 jours) ont été propagés avec [python-sgp4 2.27](https://github.com/brandon-rhodes/python-sgp4), qui exécute le code C++ de Vallado, et avec Orekit 11.3.3. Pour ces orbites GPS de période voisine de 12 h, la bibliothèque Python sélectionne sa branche profonde `SDP4` (`method=d`) en mode amélioré ; les constantes WGS72 sont demandées explicitement. Les deux sorties sont comparées **dans TEME**, aux mêmes minutes depuis l'époque UTC de chaque TLE : `−720`, `−360`, `0`, `+360` et `+720`. Aucune transformation terrestre ou interpolation SP3 n'intervient dans cette comparaison.

| Écart entre implémentations | Position | Vitesse |
|---|---:|---:|
| 75 états comparés | TEME, en m | TEME, en m/s |
| Médiane | 0,000002709 m | 0,000000000395 m/s |
| Maximum | 0,000010578 m | 0,000000001542 m/s |

Les [75 vecteurs de référence](../benchmarks/results/sgp4-teme-reference.csv), les [écarts par cas](../benchmarks/results/sgp4-orekit-comparison.csv), le [résumé statistique](../benchmarks/results/sgp4-orekit-summary.json) et le [manifeste avec empreintes](../benchmarks/sgp4-reference.json) sont versionnés. Le test Maven relit les vecteurs figés sans installer Python et échoue au-delà de **0,1 m** en position ou **0,001 m/s** en vitesse ; ces bornes sont des garde-fous de cohérence numérique, pas des seuils de précision physique.

![Écart numérique Orekit–Vallado selon les heures depuis l'époque du TLE](../benchmarks/results/sgp4-orekit-offsets.svg)

Pour régénérer les vecteurs avec la version épinglée, créer un environnement Python isolé, installer `sgp4==2.27`, puis lancer `python benchmarks/generate_sgp4_reference.py`. Ensuite : `./mvnw -B -ntp -Dtest=Sgp4ImplementationBenchmarkTest test` et `python3 benchmarks/summarize_sgp4_comparison.py`. Le script vérifie la version et les empreintes des données. Cet accord très serré prouve que les deux **implémentations d'une même théorie** donnent presque les mêmes vecteurs pour ces 75 états. Il ne valide pas la trajectoire réelle ni les horaires d'éclipse ; les écarts avec IGS ci-dessous restent de l'ordre du kilomètre.

### Résultat pilote de la phase 1 — 22 septembre 2003

**État : validé pour la comparaison des positions à 96 époques SP3 natives.** Les horaires d'éclipse restent hors de ce résultat.

Une première comparaison des positions est exécutée **sans SPICE ni noyau de temps SPICE**, avec le TLE figé et les 96 positions PRN 14 du SP3 IGS final. Le parseur SP3 d'Orekit lit le temps GPS ; le TLE est lu en UTC avec les données temporelles Orekit déjà versionnées. L'en-tête `IGS00` est interprété dans ITRF2000 pour cette comparaison kilométrique. Les positions TLE sont transformées dans ce repère aux 96 époques SP3 natives.

| Mesure de `||r_TLE − r_IGS||` | Résultat pilote |
|---|---:|
| Nombre d'échantillons | 96, espacés de 900 s |
| Minimum | 2 063,178 m |
| Moyenne | 4 429,225 m |
| Médiane | 3 437,382 m |
| RMSE | 4 823,400 m |
| P95 (rang supérieur) | 7 648,925 m |
| Maximum | 7 832,723 m |
| Échantillon le plus proche de l'époque du TLE | 3 154,034 m, à −0,109 h |

Les [96 écarts CSV](../benchmarks/results/orbit-igs12371.csv), le [résumé avec sommes de contrôle](../benchmarks/results/orbit-igs12371-summary.json) et la figure explicative sont versionnés.

![Comparaison illustrée des deux trajectoires et courbe des écarts mesurés](../benchmarks/results/orbit-igs12371.svg)

La courbe cumulative suivante montre la répartition des 96 écarts de position. Elle ne représente toujours pas des erreurs d’horaires d’éclipse.

![Répartition cumulative des 96 écarts de position TLE–IGS](../benchmarks/results/orbit-igs12371-cdf.svg) Reproduction : `./mvnw -o -B -ntp -Dtest=Sp3OrbitBenchmarkTest test`, puis copier `target/benchmark-orbit-igs12371.csv` dans `benchmarks/results/orbit-igs12371.csv` et exécuter `python3 benchmarks/plot_orbit_pilot.py`. Ce résultat porte sur **un satellite et un jour** ; il mesure un écart orbital et ne donne aucun écart d'heure d'éclipse.

### Étape orbitale étendue — 22 au 26 septembre 2003

**État : validé pour les 1 440 comparaisons de positions de la cohorte figée.** L'interpolation entre époques SP3 reste à valider.

La [chronologie officielle de l'IGS](https://www.acc.igs.org/igs-frames.html) place la semaine GPS 1237 dans l'intervalle IGS00 (semaines 1143–1252), **aligné sur ITRF2000**. Cette source justifie l'approximation IGS00 → ITRF2000 au niveau des écarts kilométriques mesurés ici ; elle ne prouve pas une identité des coordonnées au centimètre ni l'incertitude des orbites SP3. Le [rapport technique IGS 2001–2002](https://files.igs.org/pub/resource/technical_reports/2001-2002_techreport.pdf#page=41) donne des résidus millimétriques pour les stations du repère, sans constituer une borne d'erreur pour chaque position satellitaire.

Le [fichier de métadonnées IGS](https://files.igs.org/pub/station/general/igs_satellite_metadata.snx) fournit les identités datées : G14 = SVN G041 = NORAD 26605, G16 = G056 = 27663, G28 = G044 = 26407 pour septembre 2003. Le fichier reçu a une empreinte conservée dans le manifeste. Pour chaque satellite et chaque journée GPS, le TLE valide le plus proche de **12:00 UTC** est choisi sans regarder l'écart de position ; l'archive TLE, sa somme de contrôle et les 15 paires choisies sont figées. Il existe une lacune de l'archive G16 autour du 23 septembre : le TLE choisi pour cette journée a une époque le 24 septembre à 17:35 UTC, soit 29,6 h après le midi de sélection. Les âges réels signés sont enregistrés pour chaque comparaison.

Le parseur lit les époques SP3 en GPS. En septembre 2003, **GPS − UTC = 13 s** : le premier échantillon de la journée GPS du 22 septembre correspond à `2003-09-21T23:59:47Z`. Le test compare ces instants, contrôle les quinze premières époques SP3, et vérifie qu'un décalage erroné de 13 s déplacerait la position propagée de plus de 30 km. Les 1 440 écarts sont calculés aux époques SP3 natives, sans interpolation.

| Écart `||r_TLE − r_IGS||` | 3 satellites × 5 jours |
|---|---:|
| Échantillons | 1 440 (15 cas × 96) |
| Minimum | 0,133 km |
| Moyenne | 4,741 km |
| Médiane | 4,162 km |
| RMSE | 5,376 km |
| P95 (rang supérieur) | 9,204 km |
| Maximum | 11,050 km |

La figure représente la médiane des **96 positions** par couple satellite/jour ; les points d'une même journée sont corrélés et ne constituent pas 96 expériences indépendantes. Les mesures détaillées, les résultats par satellite et par journée, et l'âge des TLE sont dans le [CSV](../benchmarks/results/orbit-cohort.csv) et le [résumé JSON](../benchmarks/results/orbit-cohort-summary.json).

![Médiane quotidienne des écarts de position pour GPS G14, G16 et G28](../benchmarks/results/orbit-cohort.svg)

Reproduction depuis la racine du dépôt :

```bash
./mvnw -B -ntp -Dtest=Sp3OrbitCohortBenchmarkTest test
python3 benchmarks/summarize_orbit_cohort.py
```

Pour régénérer les TLE choisis, télécharger les trois archives à l'URL et à l'empreinte du [manifeste](../benchmarks/orbit-cohort-sources.json) dans un même dossier, puis lancer `python3 benchmarks/select_orbit_cohort.py --archive-dir <dossier>`. Cette étape valide les sommes de contrôle TLE avant la sélection. **Aucune erreur d'entrée ou de sortie d'éclipse n'est déduite de ces écarts orbitaux.** Les recherches SPICE des phases suivantes restent à faire.

### Phase 2 — Vérification géométrique à trajectoire identique

**État : à faire.** La référence SPICE et les instants d'entrée/sortie indépendants ne sont pas encore calculés.

Le schéma ci-dessous montre l’entrée et la sortie de l’ombre totale. Il explique la géométrie à tester ; il ne représente aucune mesure d’horaire déjà obtenue.

![Schéma Terre–Soleil–satellite montrant ombre totale, pénombre et frontières d’éclipse](../benchmarks/figures/eclipses-schema.svg)

Exporter la trajectoire Orekit en états datés puis construire une éphéméride SPICE à partir de ces **mêmes états**. Comparer `GFOCLT FULL` aux instants d'entrée/sortie du service, avec même ellipsoïde terrestre, même rayon solaire, mêmes positions du Soleil, mêmes conventions de correction de lumière et même fenêtre. Répéter l'interpolation de trajectoire à 60, 30 et 15 secondes et les paramètres de recherche d'événements jusqu'à convergence. Faire une seconde comparaison avec les éphémérides solaires SPICE pour mesurer l'effet de ce choix de source.

**Objectifs numériques préenregistrés, et non résultats obtenus :** variation des frontières < **0,25 s** entre les deux réglages les plus fins ; puis, avec sources et conventions harmonisées, erreur absolue au 95e percentile ≤ **2 s**, maximum ≤ **5 s**, et **0 événement omis**. Un dépassement ouvre une analyse de géométrie, de temps, de repères ou de résolution ; il n'est pas masqué par un changement a posteriori des seuils.

### Phase 3 — Comparaison indépendante à l'orbite IGS

**État : partiellement validé.** Les écarts de position TLE–IGS aux époques natives sont mesurés ; l'interpolation SP3 et la comparaison des événements restent à faire.

Comparer le TLE au SP3 du même satellite d'abord **aux époques natives de 15 minutes**, sans interpolation, et relever l'écart spatial. Interpoler ensuite l'orbite SP3 pour trouver les événements entre échantillons ; mesurer l'erreur d'interpolation par retrait d'un point sur deux et prédiction des points retirés. Répéter avec deux ordres d'interpolation et conserver l'écart entre méthodes comme incertitude numérique. Rechercher les éclipses sur l'orbite SP3 par SPICE, puis comparer aux sorties du service. L'écart contient notamment l'erreur de prévision du TLE : le rapport ne l'appellera pas « erreur du détecteur ».

La cohorte **orbitale** de 3 satellites GPS et 5 journées est désormais figée. Elle ne garantit pas encore **30 événements complets** pour la mesure des horaires. Avant d'examiner ces écarts, compter les événements complets et, si nécessaire, étendre les dates selon une règle écrite et figée. Utiliser le TLE valide le plus proche de midi UTC pour chaque journée ; enregistrer l'âge réel du TLE et garder les deux frontières dans la politique de ±14 jours de l'API. Les jours sans éclipses restent dans le dénominateur de détection. Inclure au moins une fenêtre sans événement, une avec plusieurs événements et des fenêtres tronquées ; distinguer ces tests de comportement des statistiques physiques.

### Phase 4 — Statistiques, courbes et décision

**État : partiellement validé.** Les statistiques orbitales et leurs figures sont publiées ; les statistiques d'événements et la décision sur la précision temporelle restent à faire.

Apparier les événements dans l'ordre chronologique et dans une fenêtre maximale de **30 minutes** ; au-delà, compter séparément faux positifs et événements manqués. Pour chaque frontière non tronquée, définir `Δt = t_service − t_référence` en secondes et publier **effectif N, biais signé, MAE, RMSE, médiane de |Δt|, P95 de |Δt| et maximum de |Δt|**. Pour les durées, publier l'écart absolu en secondes et relatif en %, en excluant les durées de référence nulles. Pour l'orbite, publier les mêmes résumés sur `||Δr||` aux époques SP3 natives et la distribution selon l'âge du TLE. Pour la détection, publier TP/FP/FN, précision et rappel, avec un cas « sans événement » explicite. Calculer des intervalles de confiance bootstrap à 95 % par **journée**, pas par événement corrélé.

Produire les figures avec données tabulaires exportées en CSV : **(1)** chronologie des intervalles service/référence ; **(2)** nuage `t_service` contre `t_référence` avec diagonale ; **(3)** erreur d'entrée et de sortie par événement ; **(4)** courbe de distribution cumulée de `|Δt|` ; **(5)** écart orbital et écart d'éclipse selon l'âge du TLE ; **(6)** erreur d'interpolation SP3 selon le pas. Chaque figure indique unités, source, effectif, fenêtre, version de code et conventions. Conserver les cas extrêmes individuels pour diagnostic.

**Décision à prendre après mesures :** la phase 2 a les seuils de cohérence ci-dessus ; pour la phase 3, publier les écarts d'horaires observés et leur incertitude avant de proposer une tolérance d'usage. Un seuil universel de précision orbitale pour un TLE serait injustifié sans mission, âge des éléments et besoin opérationnel définis. Les RMSE et P95 orbitaux figurent ci-dessus ; aucune valeur de biais, de RMSE ou de P95 **des horaires d'éclipse** n'est encore disponible.

## Planning de travail proposé

| Dates 2026 prévues | Travail | Effort prévu | Livrable vérifiable | État au 2 décembre |
|---|---|---:|---|---|
| 2–3 décembre | Figement du protocole, fixture TLE, accès IGS et correspondance PRN | 2 h | Manifeste, checksums, SP3 vérifié ou blocage documenté | **Validé** : [sources figées](../benchmarks/orbit-cohort-sources.json) et [protocole](#protocole-préenregistré). |
| 4–5 décembre | Comparateur d'orbites et conversions de repères/temps | 3 h | CSV d'écarts position/vitesse, contrôle d'unités | **Validé** : [comparaison TEME](../benchmarks/results/sgp4-orekit-summary.json) et [contrôles GPS/UTC](../benchmarks/results/orbit-cohort-summary.json). |
| 7–8 décembre | Référence SPICE `FULL`, convergence numérique et cas tronqués | 3 h | Instants de référence et diagnostic de phase 2 | **À faire**. |
| 9–10 décembre | Comparaison SP3/TLE et cohorte multi-satellites | 3 h | Résultats bruts et appariement vérifiable | **Validé pour les positions** : [1 440 écarts](../benchmarks/results/orbit-cohort.csv). Appariement des éclipses à faire. |
| 11–12 décembre | Statistiques, six courbes, revue des cas extrêmes | 5 h | Rapport chiffré, figures, limites et décision | **Validé pour l'orbite** : [résumé](../benchmarks/results/orbit-cohort-summary.json) et figures. Statistiques temporelles et décision à faire. |

**Total prévu initialement : 16 heures** sur deux semaines. La comparaison des implémentations SGP4/SDP4 et la comparaison orbitale SP3 sur trois satellites et cinq journées, avec contrôle du temps GPS/UTC et justification du repère IGS00, sont réalisées dès le 2 décembre. Restent l'interpolation SP3, la référence SPICE et les mesures d'horaires d'éclipse. Si une source future manque, publier les phases déjà exécutées avec leur portée et reporter les chiffres correspondants sans les fabriquer.
