# Architecture et fonctionnement détaillé

Documentation technique de GymFlemme : choix techniques, organisation du code, modèle de données et règles métier
de chaque module. Pour compiler l'app, voir [DEVELOPPEMENT.md](DEVELOPPEMENT.md) ; l'historique des versions est
dans [CHANGELOG.md](CHANGELOG.md).

- Package `fr.olivier.forme` (inchangé depuis la première version : le changer ferait une autre app pour Android, sans
  ses données), noms internes `Forme…` dans le code.
- Interface en français, code (identifiants, commentaires) en anglais.
- **Hors ligne d'abord** : tout fonctionne sans réseau ; seule la recherche d'un produit **jamais scanné** interroge
  Open Food Facts. Aucune API IA, aucun service payant, aucune clé d'API dans le code.

## Stack technique

- Kotlin, Jetpack Compose, Material 3 (thème clair / sombre / système, **sombre par défaut**)
- MVVM : `ui` / `domain` / `data`, repositories, ViewModels exposant des `StateFlow`
- Room (SQLite) avec `exportSchema = true`, schémas versionnés dans `app/schemas/`, migrations explicites
- Hilt, Navigation Compose (routes typées), Coroutines / Flow, DataStore (Preferences)
- `minSdk = 28` (prérequis Health Connect), `targetSdk` = dernière version stable supportée par l'AGP utilisé
- Gradle Kotlin DSL + version catalog (`gradle/libs.versions.toml`)

### Dépendances et justification

| Dépendance | Pourquoi |
|---|---|
| AGP 9.4, Kotlin 2.4 (Kotlin intégré à AGP), plugin Compose Compiler, Gradle 9.8 | Socle (`compileSdk`/`targetSdk` 37) |
| KSP | Génération de code Room et Hilt (remplace kapt, déprécié) |
| Compose BOM, Material 3, `activity-compose`, `material-icons-core` | UI (`icons-extended` n'est plus maintenu : seules les icônes de base sont utilisées) |
| `lifecycle-runtime-compose`, `lifecycle-viewmodel-compose` | `collectAsStateWithLifecycle`, ViewModels |
| `navigation-compose` | Navigation (routes typées via kotlinx.serialization) |
| Hilt + `hilt-lifecycle-viewmodel-compose` | Injection de dépendances, `hiltViewModel()` |
| Room (runtime, ktx, compiler, `room-testing`) | Persistance ; `room-testing` pour valider les migrations |
| `datastore-preferences` | Réglages |
| `kotlinx-serialization-json` | Export / import JSON, routes typées ; maintenu par JetBrains, sans réflexion |
| `kotlinx-coroutines` | Asynchronisme |
| `sh.calvin.reorderable` | Glisser-déposer dans une `LazyColumn` (absent de Compose) ; petite lib Apache 2, maintenue. **Seule dépendance tierce.** |
| `androidx.work:work-runtime` | Sauvegarde automatique quotidienne, rattrapage Health Connect après séance, rappels d'hydratation (V2.29) |
| `androidx.health.connect:connect-client` | Lecture de la FC et des calories écrites par Mi Fitness (V2.1), écriture facultative de l'hydratation (V2.29) |
| `androidx.glance:glance-appwidget` | Widget d'écran d'accueil écrit en Compose (V2.6) ; bibliothèque officielle Google, remplace les `RemoteViews` écrites à la main |
| Tests : JUnit 4, `kotlinx-coroutines-test`, Turbine, `androidx.test`, Robolectric, `compose-ui-test-junit4`, `glance-appwidget-testing` | Tests unitaires et instrumentés ; Robolectric exécute aussi les tests Room sur le JVM (sans téléphone) |

Volontairement **sans** bibliothèque de graphiques (courbes dessinées en Compose Canvas) ni chargeur d'images (`BitmapFactory` sous-échantillonné suffit pour les photos de machines).

---

## Arborescence

Un seul module Gradle `:app`, organisé **par fonctionnalité** (le multi-module n'apporte rien ici ; la séparation `ui`/`domain`/`data` est faite par packages).

```
GymFlemme/
├── gradle/libs.versions.toml
├── settings.gradle.kts · build.gradle.kts · gradle.properties
├── keystore.properties.example        # le vrai keystore.properties est exclu du dépôt
├── README.md                         # présentation et installation
├── docs/                             # CHANGELOG, ARCHITECTURE, DEVELOPPEMENT, captures
├── tools/                            # conversion Ciqual, recompression, notes de release
└── app/
    ├── build.gradle.kts
    ├── schemas/…/FormeDatabase/1.json  # schéma Room versionné
    └── src/
        ├── main/java/fr/olivier/forme/
        │   ├── FormeApp.kt · MainActivity.kt
        │   ├── core/
        │   │   ├── db/          # FormeDatabase, Converters, Migrations, seed
        │   │   ├── settings/    # SettingsRepository (DataStore)
        │   │   ├── backup/      # DTO JSON versionné, BackupRepository (SAF)
        │   │   ├── time/        # Clock injectable (tests)
        │   │   └── di/          # modules Hilt
        │   ├── ui/              # theme, navigation, composants partagés (stepper, puces RIR, graphiques Canvas)
        │   └── feature/
        │       ├── sport/       # data · domain · timer · ui (accueil, séance, historique, catalogue, modèles)
        │       ├── bodyweight/  # data · domain · ui
        │       └── settings/    # réglages + sauvegarde
        ├── test/                # tests unitaires JVM + tests de fumée Compose (Robolectric)
        ├── sharedTest/          # tests Room (DAO, migration, aller-retour JSON) : exécutés par test ET androidTest
        └── androidTest/
```

V1.1 a ajouté `feature/nutrition/` (data · domain · reminder · ui) et la migration Room 1 → 2 ; V1.2 a ajouté la sauvegarde automatique dans `core/backup/` (`AutoBackupManager`, worker WorkManager) ; V2.1 a ajouté `feature/heart/` (data · domain · service · ui) et la migration 3 → 4 ; V2.6 a ajouté `core/launch/` (raccourcis) et `feature/widget/`.
V2.29 a ajouté `feature/hydration/` (data · domain · health · reminder · ui) et la migration 14 → 15.
V2.8 a ajouté `feature/library/` et `third_party/open-exercise-illustrations/` : `LICENSE`, `README.md` et `SOURCE.md`
(URL, commit figé `2786aef`, date) **hors APK** comme preuve de licence ; `assets/exercise_library/` (`exercises.json`
+ 796 images WebP, réencodées en qualité 80 depuis 2.12.2, mêmes dimensions) ajouté aux assets par `app/build.gradle.kts`. APK release : 14,1 Mo → 37,5 Mo.
Le script `tools/ciqual/convert.py` régénère `app/src/main/assets/ciqual.tsv` depuis le fichier Excel publié par l'ANSES.

---

## Modèle de données (Room, version 15)

Unités : charges en **kg** (`Double`, pas de 0,5), durées en secondes, distances en mètres. `Instant` ↔ epoch millis, `LocalDate` ↔ epochDay. Les enums sont stockées en texte.

| Table | Colonnes principales | Remarques |
|---|---|---|
| `exercise` | id, name, muscleGroup, type, perSide, loadIncrementKg (2,5), **defaultTargetSets, defaultRepsMin, defaultRepsMax, defaultDurationSec**, settingsNote, loadNote, photoUri, archived, nextNote (v3), libraryId (v6) | Cible par défaut utilisée à l'ajout de l'exercice dans un modèle ou une séance libre. Archivé = masqué des choix, historique conservé. |
| `workout_template` | id, name, code, orderInRotation (nullable = hors rotation), archived | |
| `template_exercise` | id, templateId, exerciseId, position, targetSets, targetRepsMin, targetRepsMax, targetDurationSec, optional, restSec (nullable → réglage par défaut), supersetGroup (v3) | Le modèle fait foi sur la cible du catalogue. |
| `session` | id, templateId (nullable, SET NULL), templateNameSnapshot, startedAt, endedAt (null = en cours), feeling 1–5, notes, isSeed | La séance en cours est persistée en base → reprise après kill du process. |
| `session_exercise` | id, sessionId, exerciseId, position, status (PENDING/DONE/SKIPPED), copie des cibles (sets, reps min/max, durée, repos, optionnel), supersetGroup, replacedExerciseId (v3) | Copie figée au démarrage : modifier ou archiver un modèle n'altère **jamais** une séance passée. Porte aussi réordonnancement / saut / ajout en cours de séance. |
| `set_entry` | id, sessionId, exerciseId, setIndex, loadKg, reps, durationSec, rir (0–5), isWarmup, completedAt | |
| `cardio_entry` | id, sessionId, exerciseId, durationSec, distanceM, pacePer500mSec, caloriesDisplayed | Allure calculée depuis durée/distance, modifiable. |
| `body_weight_entry` | id, date (unique), weightKg | Une pesée par jour (une nouvelle saisie remplace). |

Les exercices ne sont jamais supprimés (clés étrangères `RESTRICT`), seulement archivés.

Tables Nutrition (V1.1, migration explicite 1 → 2) :

| Table | Colonnes principales | Remarques |
|---|---|---|
| `profile` | id = 1, proteinTargetGPerKg (1,8), whey (prot./kcal/glucides/lipides pour 100 g, dose 30 g), FC (année de naissance, sexe, FC max), calories (taille, objectif, objectif repos personnalisé), prénom (v12, accueil), niveau d'activité et cible de protéines en grammes (v13, null = modéré / g par kg) | Ligne absente = valeurs par défaut. Dose et rappel de la créatine dans `supplement` depuis la v10. |
| `ciqual_food` + `ciqual_fts` | code, nom, groupe, kcal, protéines, glucides, lipides pour 100 g ; index plein texte | Référentiel ANSES en lecture seule, chargé depuis l'APK ; recherche insensible aux accents. **Non exporté.** |
| `food` | id, source (CIQUAL / OFF / CUSTOM), sourceCode (code Ciqual ou code-barres), nom, marque, valeurs /100 g, portion, favori, dernière utilisation | « Mes aliments » : perso, cache Open Food Facts, aliments Ciqual déjà utilisés (récents / favoris). |
| `meal_entry` | id, date, mealType, foodId?, nom, quantité (g), protéines, kcal, glucides, lipides, isWhey, heure | **Copie des valeurs** : modifier ou supprimer un aliment ne change jamais l'historique. |
| `supplement` (v10) | id, name, code (`creatine`, `omega3`…, null = complément perso ; unique), amount, unit (`G`, `MG`, `UG`, `IU`, `CAPSULE`, `TABLET`, `ML`), active, sortOrder, reminderEnabled, reminderMinutes | Compléments proposés d'office (créatine active, les autres inactifs) et perso. Migration 9 → 10 : la créatine du profil devient la première ligne. |
| `supplement_intake` (v10) | id, supplementId (→ supplement, suppression en cascade), date, amount, takenAt ; unique (supplementId, date) | Une prise par complément et par jour. Migration 9 → 10 : reprend `creatine_entry` (supprimée). |
| `dish` (v11) | foodId (clé, → food de source `DISH`, suppression en cascade), cookedWeightG (null = poids des ingrédients), servings, useCount (v14 : ajouts à un repas) | Plat perso ; ses valeurs pour 100 g et sa portion sont écrites dans son `food`. |
| `dish_ingredient` (v11) | id, dishId (→ dish, suppression en cascade), position, name, grams, valeurs pour 100 g (kcal, protéines, glucides, lipides) | Copie des valeurs de l'aliment au moment de l'ajout : un aliment supprimé ou modifié ensuite ne change pas le plat. |
| `badge` (v7, palier v8) | id (nom du badge, ex. `REPEAT_OFFENDER`), tier (1 à 4 = Bronze à Platine, 0 = sans palier), earnedAt (jour), seen ; clé (id, tier) | Badges et paliers obtenus ; recalculés depuis l'historique, jamais retirés. Migration 7 → 8 : Pilier de la salle → Récidiviste Argent, Créatine fidèle → Argent, Récidiviste / Plus fort que le canapé / Touche-à-tout → Bronze. Exportés depuis la sauvegarde v7 (palier depuis la v8). |
| `monthly_challenge` (v9) | month (`2026-10`, clé), challenge (nom du défi), completedAt (jour, null tant que non réussi), seen | Défi de chaque mois, tiré une fois. Exporté depuis la sauvegarde v9. |
| `library_exercise` | id (ex. `leg-press`), nom (français depuis V2.30), `englishName`, alias, `hidden`, variante (`imageOf`, `difference`), matériel, type de machine, muscles principaux / secondaires / `alsoTargets`, mouvement, catégorie, niveau, impact, unilatéral, échauffement, lieux, vue, images (`frames`, dossier, largeur, hauteur) | Bibliothèque **Open Exercise Illustrations** (CC0) en lecture seule : 415 exercices + 44 variantes, rechargée depuis l'APK quand sa version change (`ExerciseLibraryLoader.DATASET_VERSION`). Une variante montre les images de l'exercice d'origine mais garde son matériel, ses muscles et sa différence. Noms et différences en français depuis `assets/exercise_library_fr.tsv` (V2.30) ; une variante sans différence qui a le même nom français que son original est masquée des listes (`hidden`), son nom anglais devient un alias de l'original. **Non exportée.** |
| `library_custom_name` | libraryId (clé), name | V2.30 : nom choisi par l'utilisateur pour une entrée de la bibliothèque (« Personnaliser le nom »), appliqué par `LibraryRepository` à la liste, la recherche, la fiche et aux exercices ajoutés ensuite. Gardé quand la bibliothèque est rechargée ; **exporté** (sauvegarde v17). |

Migration explicite **15 → 16** (V2.30, testée) : `library_exercise` recréée (colonnes `englishName` et `hidden`) puis remplie en français au démarrage par `ExerciseLibraryLoader` (les exercices gardent leur `libraryId`), table `library_custom_name`. Au premier chargement français, une seule fois, les exercices du catalogue reliés à la bibliothèque et nommés **exactement** comme son nom anglais prennent le nom français, sauf si un autre exercice le porte déjà (`LibraryFrenchNames`) ; même chose à la restauration d'une sauvegarde antérieure à v17.

Tables Hydratation (V2.29, migration explicite **14 → 15**, testée ; boissons et contenants proposés d'office écrits par
la migration, à la création de la base et à la restauration d'une sauvegarde d'avant la v16) :

| Table | Colonnes principales | Remarques |
|---|---|---|
| `drink` | id, code (`water`, `coffee`… ; null = boisson perso, unique), name, icon (nom Material Symbols), hydrationCoefficient (0 à 1), linkedFoodId (→ food, mis à null si supprimé), isCaloric, archived, sortOrder | Jamais supprimée, seulement archivée (reste dans l'historique). `water` sert aux actions de la notification. |
| `container` | id, name, volumeMl, defaultDrinkId (→ drink), isDefault (un seul), archived, sortOrder | Verre 250, Tasse 200 (café), Bouteille 500, Gourde 750 (par défaut). |
| `water_intake` | id, timestamp, date (jour local à la saisie), drinkId, volumeMl, coefficientApplied (**copié** à la saisie, jamais recalculé), linkedMealEntryId (→ meal_entry, suppression en cascade), source (`HOME_TILE`, `WATER_SCREEN`, `NOTIFICATION`, `HEALTH_CONNECT_IMPORT` réservé) | Hydratation comptée = volume × coefficient. |
| `water_day` | date (clé), baseGoalMl, customGoalMl, bonusMl, sessionDay | Objectif **figé** de chaque jour : celui du jour suit les réglages, la pesée et les séances ; un jour passé ne change plus (badges stables). |

Migration explicite **2 → 3** (V1.1.1) : 4 colonnes nullables ajoutées (`exercise.nextNote`, `template_exercise.supersetGroup`,
`session_exercise.supersetGroup`, `session_exercise.replacedExerciseId`), aucune donnée modifiée.

Migration explicite **3 → 4** (V2.1) : `profile.birthYear`, `profile.sex`, `profile.hrMaxOverride` (nullables) et la table
`session_heart` (une ligne par séance, supprimée avec elle) : courbe de FC ré-échantillonnée toutes les 5 s et stockée en
texte compact (`"72,75,0,80"`, 0 = pas de mesure, ~3 Ko/h), résumé **figé** au moment du calcul (moyenne, min, max, FC max
utilisée, secondes par zone), calories et leur source (montre ou estimation), source de la courbe (direct / Health Connect / mixte).

Migration explicite **5 → 6** (V2.8) : table `library_exercise` (remplie au démarrage, pas par la migration) et colonne
`exercise.libraryId` (nullable), renseignée pour les 23 exercices connus **par nom exact** (`ExerciseLibraryLinks`) ;
un exercice au nom différent reste sans illustration, à relier à la main. Les nouvelles installations reçoivent les liens
dès les données initiales.

Migration explicite **4 → 5** (V2.2) : `profile.heightCm`, `profile.nutritionGoal`, `profile.kcalTargetOverride` (nullables).

---

## Règles métier

- **Pré-remplissage** : chaque série reprend les valeurs (charge, reps, durée) de la dernière séance contenant l'exercice, quel que soit le modèle.
- **Progression** (suggestion « ↑ suggéré », jamais appliquée sans validation) — règle **par type d'exercice** :
  - `WEIGHTED` : si la dernière série de la dernière séance contenant l'exercice a un RIR ≥ 3 → charge + `loadIncrementKg`. Sans RIR saisi : si toutes les séries ont atteint `targetRepsMax` → même suggestion. (S'applique aussi aux machines d'abdos chargées.)
  - `BODYWEIGHT` : progression sur les reps (+1 rep par série) selon les mêmes conditions.
  - `TIMED` : +5 s par série selon les mêmes conditions.
  - Les séries d'échauffement et la séance d'amorce sont ignorées.
- **Records** par exercice : meilleure charge à reps ≥ `targetRepsMin` de la séance (1 rep minimum en séance libre) et meilleur volume (Σ charge × reps sur une séance). Échauffements exclus. Signalés en fin de séance.
- **Volume** : en kg pour `WEIGHTED` ; reps totales pour `BODYWEIGHT` ; temps total pour `TIMED` (jamais mélangés aux kg).
- **Rotation** : seuls les modèles non archivés avec `orderInRotation` participent. La séance proposée est celle qui suit la dernière séance terminée dont le modèle est **encore** dans la rotation (bouclage en fin de liste). « Bas du corps » ne décale pas la rotation. Le calcul est réactif : toute modification de la rotation met à jour la proposition.
- **Timer de repos** : démarré à la validation d'une série ; notification avec compte à rebours visible écran verrouillé + alarme exacte (son/vibration) en fin de repos, robuste au kill du process. Repos par défaut : 90 s.
- **Bilan texte** de fin de séance (date, modèle, exercices, séries, volume, comparaison avec la séance précédente du même modèle, records) copiable dans le presse-papiers — format réutilisé en V2 (partage Claude, export Markdown).
- **Unités** : kg uniquement.

### Améliorations séance (V1.1.1)

- **Onglet Historique → Semaine** : séries de travail (hors échauffement, hors cardio, hors séance d'amorce) par **groupe musculaire principal**
  de la semaine (lundi → dimanche), comparées à une zone repère **10 à 20 séries** (modifiable dans Config → Profil → Objectifs d'entraînement, enregistré avec le profil ; dans Réglages avant 2.12.1).
  Séances de la semaine / objectif (**3 par défaut**, modifiable), série de semaines consécutives où l'objectif est tenu,
  calendrier des 12 dernières semaines. L'accueil affiche « Cette semaine : x/3 séances ».
- **Volume par muscle** (V2.12) : sélecteur **Groupes | Muscles** au-dessus des barres (choix retenu). La vue Muscles
  répartit les séries sur les muscles de la bibliothèque d'exercices, en **séries fractionnaires** : une série compte
  **1** pour chaque muscle principal de l'exercice et **½** pour chaque muscle sollicité en appui (secondaires et
  adducteurs) ; un muscle à la fois principal et secondaire compte une fois, comme principal. Barre en deux tons : part
  directe pleine, part en appui plus claire. Zone repère (par défaut **10 à 20**, réglable à part de celle des groupes
  dans Profil → Objectifs d'entraînement, avec « Revenir à 10–20 ») pour les 11 grands muscles (pectoraux, grand dorsal, haut du dos,
  épaules, biceps, triceps, quadriceps, ischios, fessiers, mollets, abdominaux) ; les petits muscles (avant-bras,
  trapèzes, lombaires, obliques, adducteurs, tibial, cou) n'apparaissent que travaillés, sans zone. Les séries
  d'exercices sans illustration sont signalées à part (elles restent comptées dans la vue Groupes). Calcul fait à la
  volée depuis le lien exercice → bibliothèque : pas de migration, l'historique est couvert. L'export IA du jour ajoute
  la ligne « Séries par muscle ».
- **Muscles en retard** (V2.13) : dans la fenêtre « Nouvelle séance », sous la séance proposée par la rotation, une
  carte « Pour rattraper » apparaît quand un autre modèle rattrape nettement mieux les **grands muscles encore sous le
  minimum** de leur repère cette semaine. Chaque modèle actif est évalué sur ses séries prévues (même comptage que la
  vue Muscles : 1 en principal, ½ en appui, plafonné au manque de chaque muscle ; lignes optionnelles, cardio et
  exercices sans illustration ignorés). Conditions : au moins une séance terminée dans la semaine (avant, tout est
  « en retard »), au moins une série reliée à la bibliothèque, et un gain d'au moins **3 séries** de plus que le modèle
  de la rotation (à égalité, l'ordre des modèles décide). La carte liste les muscles en retard (5 plus gros manques,
  « +n autres ») et ce que le modèle apporterait, avec un bouton pour le démarrer. La rotation n'est pas modifiée : un
  modèle de la rotation démarré ainsi la fait repartir de lui, comme un choix manuel ; un modèle hors rotation (Bas du
  corps) ne la décale pas. L'export IA du jour ajoute la ligne « Muscles en retard ».
- **Remplacer une machine occupée** (menu ⋮ d'un exercice en séance) : pour **cette séance uniquement**, le modèle n'est pas modifié.
  Choix proposés : même groupe musculaire d'abord, puis tous les exercices. Cibles du créneau conservées si le type d'exercice est identique,
  sinon cibles par défaut du remplaçant. Si des séries sont déjà faites, l'original reste « fait » et le remplaçant est inséré juste après.
  Bilan : « Pull down (remplace Pull down prise neutre) ».
- **Supersets** de **2 exercices** adjacents, liés dans l'éditeur de modèle ou en séance (« Lier au suivant »). Pas de repos entre A et B ;
  le repos démarre après la série de B (ou dès que le partenaire est terminé). Déplacer ou retirer un exercice délie automatiquement la paire.
  Bilan : « (superset avec X) ».
- **Note pour la prochaine fois** (icône crayon d'un exercice) : choix rapides (« Monter la charge », « Trop dur, rester », « Douleur / gêne »,
  « Changer le réglage ») ou texte libre. Affichée en bandeau orange à la séance suivante jusqu'à « Vu ✓ », et dans l'historique de l'exercice.

### Analyse IA (V2.4)

- Boutons **« Analyse IA du jour »** (accueil) et **« Analyse IA de cette journée »** (bilan de séance) : GymFlemme écrit
  `gymflemme-analyse-AAAA-MM-JJ.md` puis le partage (Android `ACTION_SEND`) à l'app IA choisie ; l'utilisateur n'a plus qu'à envoyer.
  GymFlemme n'appelle aucune IA et n'envoie rien elle-même.
- Contenu du fichier : **consignes** (prompt, modifiable), **profil** (âge, sexe, taille, poids et tendance 4 semaines, objectif,
  cibles protéines / calories, FC max), **séance(s) du jour** (séries avec RIR, dernière fois, 1RM estimé, stagnation, volume,
  records, FC et zones, calories, notes), **nutrition du jour** (totaux / objectifs, repas détaillés, whey, compléments actifs pris ou non),
  **semaine** (séances / objectif, séries par muscle, bilan nutrition, FC).
- **Historique pour graphiques** (2.4.1), en tableaux Markdown : pour chaque exercice de la séance, les 8 dernières séances
  (meilleure série, 1RM estimé) ; le poids sur 30 jours avec sa moyenne 7 jours ; les 7 derniers jours saisis de nutrition
  (protéines, calories, objectif calories du jour) ; les séries par groupe musculaire des 4 dernières semaines. Les consignes par
  défaut demandent un **artifact** (tableau de bord HTML) construit avec ces tableaux. Une consigne personnalisée reste
  inchangée : « Rétablir par défaut » récupère la nouvelle section « Visuel ».
- **Config → Analyse IA** : app IA par défaut (apps IA connues en tête, ou « Demander à chaque fois »), méthode d'envoi,
  consignes d'analyse modifiables (« Rétablir par défaut »), test avec la journée en cours.
- Méthode d'envoi testée avec Claude (lot 0) : **fichier seul** (par défaut ; la phrase d'accompagnement est ignorée quand un
  fichier est joint, les consignes sont donc dans le fichier) ou **texte** (pour les apps qui refusent les fichiers).
  Le contenu est aussi copié dans le presse-papiers. Le fichier est partagé depuis le cache via un `FileProvider` (lecture seule accordée à l'app cible).
- Le travail se fait dans la portée de l'application : quitter l'écran pendant la préparation (≈ 1 s) ne l'annule pas.

### Coaching (V2.3)

- **1RM estimé** (Epley : charge × (1 + reps / 30), charge seule pour 1 rep), uniquement sur les séries de **12 reps ou moins**
  et les exercices `WEIGHTED`. Affiché dans les records de l'exercice et en seconde courbe (orange) du graphique.
- **Plateau** : une séance « progresse » quand son meilleur 1RM estimé bat toutes les séances précédentes (séance d'exemple comprise) ;
  après **3 séances d'affilée sans progrès**, une carte « Stagnation depuis N séances » apparaît en séance (exercice déplié) et dans
  l'historique de l'exercice, avec trois pistes : changer de plage de reps 2 à 3 semaines, repartir à −10 % de la dernière charge
  (arrondi à l'incrément de la machine), passer à une variante avec « Remplacer ». La suggestion de progression reste affichée à côté.
- **Décharge** (simple conseil, carte sur l'accueil) : après **6 semaines complètes d'affilée** avec au moins une série de travail,
  ou quand **3 exercices ou plus** (pratiqués ces 3 dernières semaines) sont en plateau. Une semaine sans séance, ou une semaine
  avec moins de 60 % des séries de la moyenne des 4 précédentes (décharge faite), remet le compteur à zéro. « Compris » masque
  la carte jusqu'à la semaine suivante.

### Fréquence cardiaque (V2.1)

- **FC en direct (source principale)** : la montre diffuse sa FC en Bluetooth LE (profil standard *Heart Rate*,
  service 0x180D). Config → Montre cardio : choisir la montre parmi les appareils qui diffusent une FC. En séance, GymFlemme la
  **recherche** (filtre 0x180D, reconnue par adresse ou par nom : l'adresse de diffusion est aléatoire et peut changer) et
  s'y connecte dès que la diffusion est active, puis se reconnecte après chaque coupure. Un **service au premier plan**
  (type *connected device*) garde la liaison écran éteint ; chaque mesure est écrite au fil de l'eau dans un fichier par
  séance (rien n'est perdu si l'app est tuée). Notification « Séance en cours » avec la FC, *Live Update* Android 16 ; retirée explicitement à l'arrêt (2.9.1 : elle pouvait être republiée juste après l'abandon de la séance et rester affichée).
  Mise à jour au plus toutes les 5 s, et **jamais écran éteint** (2.19.3 : sur certains téléphones, chaque mise à jour
  rallumait l'écran comme une nouvelle notification) ; la dernière valeur s'affiche dès que l'écran se rallume.
- **En séance** : bandeau FC + zone sous le titre ; barre de repos : « récupéré » sous 60 % de la FC max (indication seule).
- **Complément Health Connect** (après séance) : la FC écrite par Mi Fitness comble les trous de la courbe en direct (le
  direct est prioritaire), et ses calories actives remplacent l'estimation. **Une seule source** est retenue (l'app qui a
  écrit la FC, sinon Mi Fitness) : Health Connect contient aussi Fitbit, le podomètre du téléphone…, qu'il ne faut pas
  additionner. Rattrapage en tâche de fond (5 min après la séance puis toutes les 30, 60, 90… min, 7 essais) et à l'ouverture
  du bilan ; une séance de plus de 24 h n'est plus modifiée. Mi Fitness n'écrit une FC détaillée que pendant une diffusion
  ou un entraînement lancé sur la montre.
- **FC max** : Tanaka (208 − 0,7 × âge) à partir de l'année de naissance (Config → Profil), ou valeur personnalisée.
  Si une séance la dépasse (moyenne sur 5 s, les pics parasites sont ignorés), le bilan propose de l'ajuster.
- **Zones** : Z1 50-60 %, Z2 60-70 %, Z3 70-80 %, Z4 80-90 %, Z5 90-100 % de la FC max. « Intensité de travail » = zone 3 et +.
- **Calories estimées** (sans données de la montre) : formule de Keytel (FC, poids, âge, sexe), sommée par tranche de 5 s.
- **Calories de la montre** (calories actives écrites par Mi Fitness dans Health Connect) : retenues seulement si elles valent
  **au moins 50 % de l'estimation** par la FC. Hors entraînement lancé sur la montre, Mi Fitness n'écrit que quelques calories
  éparses (2 kcal pour une séance d'une heure observés) : l'estimation est alors gardée et la synchro réessaie jusqu'à 24 h.
  Les séances déjà enregistrées avec un chiffre trop faible sont corrigées à l'ouverture de leur bilan (2.3.1).
- **Bilan** : courbe avec bandes de zones et repères des séries validées, temps par zone, **pic de FC par série** (maximum
  dans la minute qui précède la validation). **Semaine** : séances mesurées, FC moyenne, temps en zone 3 et +, kcal.
  **Nutrition** : dépense des séances du jour et apport net.

### Bibliothèque d'exercices (V2.8 – V2.11)

- **Fiche exercice** : illustration animée (fondu enchaîné entre les images dans l'ordre de la bibliothèque, 0,9 s
  de maintien, 0,35 s de fondu ; image de maintien fixe ; **toucher = pause**), dans une carte sombre de 340 dp de
  haut au plus, puis la mention « Illustration générée par IA, à titre indicatif… », le nom de la bibliothèque (V2.30 : en français, avec « Nom anglais : … » dessous, « Nom d'origine : … » s'il est personnalisé, et le bouton **Personnaliser le nom** ; pour un exercice du catalogue dont le nom diffère, **Renommer mon exercice « … »**), le
  groupe, le matériel (traduit), les muscles principaux / secondaires / « sollicite aussi », niveau, type de mouvement,
  catégorie, impact, lieux, vue, « un côté à la fois » et « échauffement » quand c'est le cas, la différence d'une
  variante (traduite depuis V2.30) ; enfin **mes repères** (réglages, note de charge) et **ma photo** de la
  machine. Aucune consigne d'exécution n'est inventée.
- Accès : icône **(i)** sur chaque exercice de la séance en cours et dans l'historique d'un exercice ; vignette du
  catalogue (qui affiche aussi « sans illustration ») ; « Voir la fiche » dans « Modifier l'exercice ».
- **Modifier l'exercice → Illustration** : voir la fiche, **changer** (liste des 459 entrées avec vignette, recherche
  par mots du nom (français, personnalisé ou anglais) ou d'un alias, sans accents, casse ni apostrophes, (i) pour prévisualiser) ou **retirer**.
- **Config → Bibliothèque d'exercices** (V2.10 ; l'écran Config défile depuis 2.10.1, ses entrées ne tenant plus sur un téléphone) : les 459 entrées avec vignette, recherche par nom ou alias, filtres
  **muscle principal**, **matériel** (dont « Poids du corps ») et **lieu** (salle, machines, maison, poids du corps),
  combinables, « Effacer » pour les retirer. Toucher une entrée ouvre sa fiche. Les entrées déjà reliées à un exercice
  du catalogue (archivés compris) sont marquées « Déjà dans mon catalogue » (avec son nom s'il diffère) ; les autres
  ont un **+** qui crée l'exercice : nom affiché par la bibliothèque (français ou personnalisé depuis V2.30, anglais avant), groupe déduit du 1er muscle principal, type
  déduit (machine cardio → Cardio 1 × 20 min ; image de maintien → Durée 3 × 30 s, par côté si unilatéral ; sans
  matériel → Poids du corps ; sinon Charge + reps, 3 × 10–12), relié à son illustration. Le message de confirmation
  propose **Modifier** pour ajuster aussitôt.
- **Réglages → À propos** (« Sources et licences » de V2.11 à V2.22) : version de l'app, puis pour chaque donnée embarquée ou interrogée, son auteur, son usage, sa
  licence et deux liens (site, texte de la licence) : Open Exercise Illustrations (CC0 1.0, commit `2786aef`, avec la
  mise en garde « générées par IA »), table Ciqual 2025 (Licence Ouverte / Etalab 2.0), Open Food Facts (ODbL 1.0) ;
  puis les logiciels (Android Jetpack, Kotlin, Material Symbols, Reorderable : Apache 2.0 ; ML Kit : conditions Google ;
  Space Grotesk : OFL 1.1).
  Un test vérifie que le commit affiché est celui de `SOURCE.md` et de `ExerciseLibraryLoader.DATASET_VERSION`.
- **Mode développeur** (V2.23) : 7 appuis de suite sur la version dans À propos (une pause de plus de 3 s recommence le
  compte ; « Encore N appuis » à partir de 3) → « Mode développeur activé ». Il affiche le **journal Bluetooth** dans
  Réglages → Montre cardio (et l'ajoute au rapport copié) ; un interrupteur dans À propos le désactive. Préférence
  DataStore `developer_mode`, propre au téléphone : pas dans la sauvegarde JSON.
- Écran « Réglages » de l'ancienne entrée « Réglages et sauvegarde » renommé **Préférences et sauvegarde** (V2.23).
- **Réglages → Apparence** (V2.24) : mode Clair / Sombre / Suivre le système (le choix Thème a quitté Préférences et
  sauvegarde). Par défaut « Suivre le système » ; au premier lancement de 2.24, une app **mise à jour** sans thème
  choisi garde le sombre d'avant (préférence `theme_default_checked`, une seule fois). **Couleur d'accent** parmi 6
  (`AccentColor`, couples accent / texte dans `ui/theme/Accents.kt`) : vert `#8BD48F` (défaut), bleu `#8DBDF0`, orange
  `#F4B678`, citron vert `#B7E36A`, lavande `#C3A6F2`, corail `#F29C8F`. Elle colore la tuile séance, l'onglet actif,
  la barre « objectif atteint » et, en sombre, le carré et la barre de niveau et les cases cochées (en clair ceux-ci
  restent sombres : un accent pâle sur une tuile blanche ne suffit pas pour une case). Les autres écrans gardent la
  palette Material bleu / orange ; le widget garde ses couleurs. **Couleurs dynamiques** (Android 12+, désactivées par
  défaut) : l'accent est le `primaryContainer` / `onPrimaryContainer` du schéma Material You clair, les pastilles
  sont grisées. Changement immédiat (`BentoColors.withAccent`, recalculé par `FormeTheme`). `ThemeContrastTest` : chaque
  couple accent / texte, texte / fond et texte / tuile, en clair et en sombre, ≥ 4,5:1. Sauvegarde v13 : bloc
  `appearance` (absent des fichiers plus anciens : les réglages du téléphone restent).
- **Textes** : depuis V2.23, les nouveaux textes vont dans `res/values/strings.xml` (les plus anciens restent dans le
  code).
- **Poids de l'APK** (release, mesuré sur les releases GitHub) :

  | Version | APK | Écart |
  |---|---|---|
  | 2.7.2 (avant la bibliothèque) | 14,08 Mo | |
  | 2.8.0 (bibliothèque embarquée) | 37,52 Mo | + 23,44 Mo |
  | 2.11.0 | 37,58 Mo | |
  | 2.12.2 (images réencodées) | 25,45 Mo | − 12,17 Mo |

  Les images d'origine sont quasi sans perte (23,2 Mo). Depuis 2.12.2, `tools/library/recompress.py` les réencode en
  WebP avec perte **qualité 80, mêmes dimensions** : 11,1 Mo, sans différence visible aux tailles affichées (fiche :
  340 dp de haut au plus, ~1 020 px sur un écran xxhdpi ; vignettes de 56 dp). Réduire aussi les dimensions (75 % :
  7,4 Mo) adoucissait l'image sur la fiche : écarté. Un test vérifie que chaque image se décode à la taille annoncée.
- Images décodées à la taille affichée (sous-échantillonnage) et gardées en cache : les listes n'affichent que des
  vignettes fixes, l'animation n'existe que sur la fiche. Libellés français dans `LibraryLabels` (textes de l'app
  écrits en Kotlin, comme le reste de l'interface) ; un test vérifie que chaque valeur de la bibliothèque a son libellé.

### Touches d'humour (V2.15)

- Catalogue dans `res/values/humor.xml` : pour chaque entrée, un tableau de variantes `humor_*`, une version neutre
  `neutral_*` et, quand une phrase s'accorde (fier/fière, champion/championne, prêt/prête), une version féminine
  `*_f` alignée phrase par phrase, choisie si le profil indique « Femme » (sinon la version d'origine). Le ton du
  catalogue n'est pas réécrit ; les textes hors catalogue restent dans le code, en dur.
- Tirage (`QuipRepository`) : jamais deux fois de suite la même variante pour une entrée (dernier index gardé dans
  DataStore) ; la phrase tirée reste la même tant que l'écran est affiché (rotation, retour arrière), un nouvel
  évènement (série validée, repos) tire à nouveau.
- **Mode sérieux** (Réglages → Ton, désactivé par défaut) : toutes les entrées affichent leur version neutre.
- Emplacements : salutation de l'Accueil selon l'heure (5–11 h, 11–14 h, 14–18 h, 18–23 h, nuit) ; ligne sous
  « Nouvelle séance » (le bouton reste « Démarrer ») ; sous le chrono de repos, une ligne discrète à chaque série
  validée (« exercice terminé » pour la dernière) ; fin du repos à l'écran et dans la notification ; suggestion de
  charge `+kg` (pas de charge de l'exercice) ; récap de fin de séance et carte des records ; titre du conseil
  protéines (ce qui manque, « Presque ! » seulement s'il manque 30 g ou moins, ou objectif atteint), le détail repas / whey suit ; notification et série de jours de
  créatine (dose du profil) ; listes vides ; chargement de la bibliothèque (phrases de l'ancien écran de démarrage).
- **Retour après une pause** (V2.16) : plus de 7 jours sans séance → la salutation devient un « bon retour » (jamais
  le nombre de jours manqués), jusqu'à la séance suivante. Plus de 14 jours → la première séance de retour propose
  un bandeau « On reprend un cran en dessous… » : **Appliquer** met les charges proposées des exercices chargés à
  80 %, arrondies au pas de chaque machine (« Non merci » le ferme ; il disparaît aussi à la première série).
- **Objectif non tenu** (V2.16) : si la semaine passée compte moins de séances que l'objectif, une ligne sous la
  salutation nomme la prochaine séance de la rotation, jusqu'à la première séance de la semaine (pas pour un
  premier entraînement ; le « bon retour » passe avant).
- **Badges, points et niveaux** (V2.18, remplace les badges V2.17) — effort et régularité uniquement, jamais le
  poids ; rien ne se perd (un badge ou un palier obtenu reste acquis). Seuils, points et niveaux dans une
  configuration centrale : `feature/badges/domain/BadgeConfig.kt`.
  - **Paliers** Bronze 10 · Argent 25 · Or 50 · Platine 100 points : Récidiviste (séances 10/50/150/300), Plus fort
    que le canapé (semaines d'affilée 4/12/26/52, la semaine en cours ne casse jamais la série), Déménageur (tonnage
    10/50/200/500 t, séries `WEIGHTED` hors échauffement), Galérien (rameur 10/50/200/500 km : `distanceM` des
    entrées cardio liées à `rowing-machine`, ou nommées « Rameur » sans lien), Collectionneur de records
    (5/25/75/150, un par exercice et par séance, record égalé exclu), Créatine fidèle (jours d'affilée 7/30/90/365),
    Shaker d'or (jours d'objectif protéines 7/30/100/250, cible calculée avec la dernière pesée du jour ou d'avant,
    à défaut la première), Touche-à-tout (exercices différents 10/20/35/50).
  - **Ponctuels** (10 points) : Pas mort, Bien parti, Régulier, Record en vue, Lève-tôt malgré lui (avant 8 h),
    Oiseau de nuit (dès 21 h), Triple A (chaque modèle de la rotation active dans la même semaine), Pas de jaloux
    (Pectoraux, Épaules, Dos, Bras, Abdos et Jambes dans la même semaine).
  - **Secrets** (15 points, « ??? » jusqu'à l'obtention) : Lundi, même pas peur ; Dimanche sportif ; Le marathon
    (> 75 min) ; Le retour du roi (après 30 jours entiers sans séance) ; Anniversaire (1 an après la 1re séance,
    avec une séance dans les 30 jours d'avant, sinon à la séance suivante) ; Nouvel An.
  - **Niveau global** (7 niveaux, 0 à 1 400 points : Flemmard débutant → Légende de la fonte) : carte sur l'accueil,
    qui ouvre l'**écran Badges** (onglets Paliers et Ponctuels, progression « 37 / 50 séances »).
  - Séance comptée : terminée, avec au moins une série ou une entrée cardio ; la séance d'amorce ne compte jamais.
  - Recalcul idempotent (fin de séance, créatine, repas, ouverture de l'accueil) ; date = jour où la condition a été
    remplie. **Une seule annonce** (feuille du bas, jamais pendant la séance en cours) liste tous les badges obtenus
    ensemble et le passage de niveau ; au premier lancement de la 2.18, l'historique est récapitulé une fois dans
    « Tes badges déjà gagnés ». Badges d'une sauvegarde restaurée : enregistrés sans annonce.
  - Accord au sexe du profil (Pas morte, Déménageuse, Flemmarde repentie, Le retour de la reine…) ; en mode sérieux,
    « Badge {nom} : palier {palier} obtenu » / « Badge obtenu : {nom} », titres de niveau remplacés par « Niveau {n} ».
  - **Défis mensuels** (V2.19, 20 points) : Douze coups (12 séances), Rameur du mois (30 km), Chasseur de records
    (3), Zéro semaine blanche (une séance chaque semaine dont le lundi est dans le mois), Curieux (3 exercices jamais
    faits), Protéines au rendez-vous (20 jours), Triple séance (chaque modèle de la rotation 3 fois). Un défi par mois,
    tiré une fois et conservé : hash fixe de l'année et du mois (même tirage après réinstallation ou restauration),
    jamais celui du mois précédent, parmi les défis éligibles (Rameur seulement avec un rameur au catalogue, protéines
    seulement avec des repas le mois précédent, Triple séance avec au moins 3 modèles dans la rotation). Carte sur
    l'accueil sous le niveau (annonce, progression « 5 / 12 séances »), onglet **Défis** de l'écran Badges (défi en
    cours, puis défis réussis « Défi d'octobre 2026 »). Réussi : annoncé dans la feuille unique ; raté : rien, aucun
    message. Pas de défi pour les mois d'avant la 2.19. Notification le 1er du mois vers 9 h (réglage « Annonce du
    défi du mois », activé par défaut) : la seule notification liée aux badges.
  - **Calcul** (2.19.4) : badges, défis et progression sont recalculés depuis tout l'historique, hors du fil de
    l'interface (`Dispatchers.Default`), une seule fois pour l'accueil et l'écran Badges (`BadgeBoardSource`) ; une
    rafale de changements (séries d'une séance, restauration) ne donne qu'un calcul, 300 ms après le dernier. Records
    détectés en un passage par exercice (meilleure charge et meilleur volume cumulés). Mesuré sur 3 ans
    (624 séances, 20 000 séries) : ~95 ms, dont ~60 ms de requête SQL ; un calcul incrémental n'est pas nécessaire.
- Restent neutres : poids, repas, mentions santé, À propos, erreurs, confirmations, autorisations.
- Test garde-fou : chaque tableau a des variantes, sa version neutre et une entrée `Quip` ; les versions féminines
  ont autant de phrases ; toutes se formatent avec leurs paramètres.

### Accueil « bento » (V2.22)

- **Grille de tuiles** (aplats, coins 26 dp, police **Space Grotesk** embarquée, licence OFL) : en-tête « Salut {prénom} »
  (Config → Profil) et salutation du catalogue d'humour (message de retour après une pause, ligne « objectif raté » en
  dessous), bouton **Analyse IA du jour** (le bouton Réglages de V2.22 est devenu un onglet en V2.23). Puis :
  - **Prochaine séance** (accent, pleine largeur) : séance proposée par la rotation, pastille « Sem. 2 / 3 », « 5 exercices
    · ~40 min » (médiane des 5 dernières séances de ce modèle, arrondie à 5 min ; séances de plus de 4 h ignorées). Le
    bouton (« C'est parti », « On y va », « Allez hop » ; « Démarrer » en mode sérieux) lance la séance proposée ; le
    reste de la tuile ouvre le choix d'une autre séance. Séance en cours : « Reprendre ».
  - **Conseil de décharge** (pleine largeur), seulement quand il s'applique.
  - **Calories** et **Protéines** : chiffre du jour, cible, barre. Sans repas : « — » et « Ajouter un repas » ; sans
    objectif calories : « définis ton objectif » ; sans pesée : « ajoute une pesée ».
  - **Défi du mois** (segments jusqu'à 15, barre au-delà) et **Créatine / Compléments** (série de la créatine, une case par
    complément actif, 3 au plus) ; l'une prend toute la largeur si l'autre manque.
  - **Niveau** : numéro, titre, barre vers le niveau suivant ; ouvre l'écran Badges.
- **Barre de navigation flottante** sur les 5 onglets (V2.23) : Accueil, Séances (ex-Historique), Nutrition, Badges,
  **Réglages** (ex-Config, sans flèche retour). Icônes **Material Symbols** Outlined, graisse 400 (`home`,
  `fitness_center`, `restaurant`, `military_tech`, `settings` ; `auto_awesome` pour l'analyse IA), Apache 2.0, converties
  telles quelles (`third_party/material-symbols`). Zones tactiles 48 dp, une description par onglet. Le poids (Nutrition → Poids) et les dernières séances (Séances) ne sont
  plus sur l'accueil.
- **Thèmes** : maquette claire validée ; sombre avec la même structure (tuile calories inversée en clair). Contrastes
  texte ≥ 4,5:1. Barres animées 300 ms, sans animation si « Supprimer les animations » est activé. TalkBack lit chaque
  tuile d'un bloc (« Calories, 2 012 sur 2 137 kilocalories »).
- Code : `feature/sport/ui/home/bento/` (une fonction par tuile, `@Preview` clair / sombre, avec et sans données), jetons
  dans `ui/theme/Bento.kt`.

### Raccourcis et widget (V2.6)

- **Raccourcis** (appui long sur l'icône) : **Démarrer la séance** lance directement la séance proposée par la rotation
  (ou rouvre la séance en cours), **Ajouter un repas** ouvre la recherche et **Scanner** le scanner, sur le repas de
  l'heure (petit-déjeuner avant 11 h, déjeuner avant 15 h, collation avant 18 h 30, dîner ensuite). Raccourcis
  dynamiques publiés au démarrage : un raccourci statique écrit le nom du package en dur et casserait la variante debug.
  « Retour » ramène à l'accueil.
- **Widget 4 × 2** (redimensionnable) : prochaine séance (ou séance en cours ; son nom seul, sans le code qui le répète, 2.7.2), séances de la semaine / objectif,
  bouton **Démarrer** (même action que le raccourci) ; anneaux **kcal** et **protéines** du jour (mêmes calculs et
  couleurs que le journal), qui ouvrent le journal nutrition. Thème sombre fixe, lisible sur tous les fonds d'écran.
  Colonne de texte de 135 dp ; les anneaux se partagent tout le reste, image ajustée à leur place (2.9.0). Leur taille
  n'est plus calculée d'après celle que déclare le lanceur : certains déclarent la taille minimale du widget, ce qui
  les laissait petits en 2.7.x. Le bouton garde sa taille.
  Coins libres (2.7.2) : petit **G** bleu en haut à droite ; en bas à droite l'heure du dernier dessin
  (« Màj 10:35 », avec la date si ce n'est pas aujourd'hui) et **↻**, qui redessine le widget depuis la base.
  Toucher le reste de la carte (fond, logo, et depuis 2.12.1 le texte de la séance à gauche) ouvre l'app sur l'**Accueil** (2.9.1) : seul le bouton démarre une séance.
- **Données suivies en direct** (2.9.1) : la session Glance survit à son premier dessin, et une mise à jour ne fait que
  la recomposer. Les données sont donc observées dans la composition elle-même : lues une seule fois, une séance
  abandonnée restait affichée « Reprendre », même après ↻.
- **Mise à jour** sans réveil périodique : redessiné quand ses données changent pendant que l'app tourne (repas, séance,
  pesée, profil ; regroupé sur 1 s) et juste après minuit (WorkManager) pour la nouvelle journée.

### Nutrition (V1.1)

- **Écran Profil** : le formulaire n'apparaît qu'une fois le profil enregistré relu, et « Enregistrer » reste grisé
  jusque-là (2.9.2). Avant, une saisie faite pendant cette lecture (lente au premier lancement, base occupée par Ciqual
  et la bibliothèque) était effacée, et « Enregistrer » pouvait écrire un profil vide.
- **Objectif protéines** = facteur du profil (1,8 g/kg par défaut, modifiable de 0,8 à 3,0) × **dernier poids saisi**.
- **Anneaux du jour** (V2.5) : deux grands anneaux kcal et protéines (consommé / objectif, reste ; kcal en orange au-delà de +10 %,
  protéines en vert une fois l'objectif atteint), deux petits pour glucides et lipides face à leur cible, puis la répartition
  énergétique (4 / 4 / 9 kcal par g). L'accueil garde la jauge protéines.
- **Repas** : petit-déjeuner, déjeuner, collation, dîner, plus des **collations supplémentaires** horodatées.
- **Whey** : 1 dose par jour (2 si le conseil protéines le demande, V2.2) (valeurs de l'étiquette saisies dans le profil). Moment conseillé : **juste après la séance** les jours d'entraînement, au petit-déjeuner ou en collation les jours de repos.
- **Compléments** (V2.20, créatine seule avant) : Config → Compléments liste la créatine (active, 5 g/jour) et, inactifs
  au départ, oméga-3 (1 g), vitamine D (1 000 UI), magnésium (300 mg), zinc (15 mg), multivitamines (1 comprimé),
  vitamine C (500 mg) ; bouton « Complément » pour en ajouter un (nom, quantité, unité ; supprimable avec ses prises).
  Pour chacun : actif ou non, **quantité par jour** et unité (g, mg, µg, UI, gélule, comprimé, ml), **rappel** quotidien
  à l'heure choisie (20:00 par défaut, actif pour la créatine). Une **seule case par jour** et par complément actif dans
  le journal Nutrition et sur la carte « Nutrition du jour » de l'accueil. Rappel **non envoyé si la prise est déjà
  notée**, bouton « C'est pris » dans la notification, reprogrammé après redémarrage du téléphone. La série de jours,
  le badge « Créatine fidèle » et le bilan de la semaine restent propres à la créatine ; la whey reste à part.
- **Ajouter → Mes plats** (V2.26) : l'écran d'ajout d'un repas a trois onglets, **Mes plats** (ouvert d'abord) ·
  **Aliments** · **Scanner** (ouvre le scanner). Mes plats : recherche limitée aux plats (sans accents ni casse), plats
  **épinglés** en tête (épinglé = favori ; appui long ou punaise), puis **Les plus utilisés** (défaut) · **Récents** ·
  **A → Z** (choix retenu, préférence `dish_sort`). Chaque ligne : kcal et protéines d'une portion ; un appui ajoute une
  portion du plat aussitôt, message avec **Annuler** (l'entrée et son compte retirés) ; le crayon ouvre la quantité
  (Modifier, Supprimer). « Créer un plat » en bas, état vide : « Aucun plat enregistré… ». Aliments : favoris, récents
  et recherche sans les plats, sauf un plat dont le nom correspond, montré à part en tête (« Mes plats »). `dish.useCount`
  compte les ajouts ; la migration 13 → 14 le calcule, avec `lastUsedAt`, depuis les repas déjà saisis. Icônes Material
  Symbols `push_pin`, `edit`.
- **Plats personnalisés** (V2.21) : un plat (« Poulet du dimanche ») est un aliment de type **Plat**, composé
  d'ingrédients choisis parmi les aliments connus (Ciqual, produits scannés, aliments perso) avec leurs grammes. Ses
  valeurs pour 100 g sont calculées sur le **poids total cuit** s'il est saisi (pâtes, riz…), sinon sur le poids des
  ingrédients ; la quantité proposée à l'ajout est **une portion** (poids ÷ nombre de portions). Créé ou modifié depuis
  Config → Mes aliments (bouton « Plat ») ou Nutrition → Ajouter (« Créer un plat », « Modifier » sur un plat) ; le bouton
  **« Enregistrer comme plat »** sous un repas du journal en reprend les aliments (la whey reste à part). Dans le journal,
  un plat tient sur une ligne ; les repas déjà saisis gardent leurs valeurs si le plat change. Les ingrédients gardent
  une copie de leurs valeurs (un aliment supprimé ensuite ne casse pas le plat).
- **Code-barres** : scan caméra (CameraX + ML Kit embarqué, hors ligne) puis Open Food Facts ; chaque produit trouvé est mis en cache et reste disponible hors ligne. Produit inconnu, sans protéines, ou réseau absent : création depuis l'étiquette ou recherche Ciqual.
- **Ciqual** : table ANSES 2025 (3 484 aliments) embarquée. Quand un aliment Ciqual est utilisé, il rejoint « Mes aliments » (récents, favoris).

### Objectif calories et conseil protéines (V2.2)

- **V2.25 — niveau d'activité et cibles personnalisées** : le facteur 1,4 devient le niveau « Modéré » d'une **activité au
  quotidien hors séances** : Sédentaire 1,2, Léger 1,3, Modéré 1,4 (défaut, et valeur des profils d'avant), Actif 1,5,
  Très actif 1,6. Pas les facteurs classiques (1,55 à 1,9, sport compris) : la dépense des séances s'ajoute déjà à part.
  Calories et protéines s'affichent « Calculée : … · Utilisée : … » avec un interrupteur **Cible personnalisée** ; une
  cible personnalisée ne change jamais seule (changer d'objectif ne l'efface plus) ; sous le métabolisme de base, un
  avertissement neutre (sans bloquer). Protéines : 1,8 g/kg × dernier poids, ou une valeur en grammes. **Moins de 16 ans**
  (année de naissance) : ni cible de calories ni conseil whey, message vers un adulte ou un professionnel de santé.
  Bornes de saisie : taille 100–250 cm, poids 30–300 kg, 13 à 100 ans.

- **Objectif** (Profil → Objectif calories) : prise de masse (+10 %), maintien, sèche (−20 %) ; aucun objectif choisi = pas de suivi des calories.
- **Jour de repos** = métabolisme de base Mifflin-St Jeor (poids, taille, âge, sexe) × 1,4 (vie quotidienne hors séances) × ajustement de l'objectif,
  arrondi à 10 kcal. Valeur modifiable (± 50 kcal) ; depuis V2.25, × le niveau d'activité et cible personnalisée par interrupteur (voir plus haut).
- **Jour d'entraînement** : objectif repos **+ calories des séances du jour**, métabolisme de base retiré (2.3.2) : l'estimation par
  la FC (Keytel) est une dépense brute, comparable aux « kcal totales » de Mi Fitness, alors que l'objectif repos contient déjà
  le métabolisme de base ; il est donc soustrait sur la durée mesurée (Mifflin-St Jeor, ou 24 kcal/kg/jour sans la taille).
  Les calories actives de la montre, déjà nettes, sont ajoutées telles quelles. Le bilan de séance garde le chiffre brut.
- **Cibles glucides et lipides** (V2.5), méthode de la nutrition du sport (ACSM / ISSN : lipides 20–35 % des kcal) :
  lipides = **30 % de l'objectif kcal** (prise de masse, maintien) ou **25 %** (sèche, pour garder des glucides à l'entraînement),
  jamais sous **0,6 g/kg** ; glucides = ce qui reste après protéines et lipides. Les kcal des séances vont donc aux glucides.
  Exemple : 2 300 kcal, 160 g de protéines → lipides 77 g, glucides 243 g. Sans objectif kcal ou sans pesée : grammes seuls.
- **Conseil protéines** (aujourd'hui seulement) : manque = objectif − consommé ; repas à venir = repas principaux pas encore saisis et dont l'heure
  n'est pas passée (petit-déj. 11 h, déjeuner 15 h, collation 18 h 30, dîner 22 h 30), estimés par leur moyenne des 14 derniers jours
  (repas présent au moins 3 jours, whey et collations supplémentaires exclues). Doses de whey = (manque − repas à venir − 5 g de tolérance) ÷ protéines
  par dose, arrondi au supérieur, **2 doses par jour au maximum** ; au-delà, le reste est à trouver dans l'alimentation.
- **Bilan de la semaine** (Historique → Semaine) : jours saisis, protéines moyennes et jours à l'objectif (poids actuel), kcal moyennes et jours
  dans l'objectif (± 10 %, séances comprises), jours avec whey et créatine.

Source des données de composition : *Anses. 2025. Table de composition nutritionnelle des aliments Ciqual* —
[ciqual.anses.fr](https://ciqual.anses.fr/), Licence Ouverte / Etalab 2.0. Produits scannés : [Open Food Facts](https://world.openfoodfacts.org/) (ODbL).

---

### Hydratation (V2.29)

- **Objectif** : dernière pesée × 35 ml, arrondi aux 100 ml (2 L sans pesée, avec « Renseigne ton poids… »), ou objectif
  personnalisé (500 – 6 000 ml) ; l'écran affiche les deux. **Bonus séance** (+500 ml par défaut, 0 – 1 500 par 250)
  dès qu'une séance est **démarrée** dans la journée, une seule fois ; une séance abandonnée sans aucune série ni cardio
  le retire, sauf autre séance ce jour-là (`SessionListener`). Valeurs indicatives, dites dans les réglages, la carte
  de première utilisation et l'écran Eau.
- **Tuile Eau** (demi-largeur, accent) : les tuiles demi-largeur vont par paires dans l'ordre Eau, Compléments, Défi
  (une seule restante prend la largeur). « + » (48 dp) = contenant par défaut avec sa boisson ; appui long = feuille de
  choix ; le reste ouvre l'écran Eau. Ligne secondaire du catalogue d'humour (rien bu, moins / plus de la moitié,
  atteint) ; TalkBack : « Eau, 1,8 litre sur 3,4 ».
- **Écran Eau** (et entrée « Eau » en tête du journal Nutrition) : anneau, boissons puis contenants (sans boisson
  choisie, un contenant ajoute la sienne), « Autre quantité » 10 – 2 000 ml ; historique du jour (appui : boisson,
  volume, heure ; corbeille) ; 7 derniers jours en barres avec l'objectif de chaque jour en pointillé (`BarChart`,
  Compose Canvas). Après chaque ajout : « +250 ml · Annuler » 5 s, puis une fois par jour le message « objectif
  atteint ».
- **Boissons caloriques** : au premier ajout sans produit, choix du produit (Ciqual, mes aliments, scan) ou « Ne pas
  compter les calories » (la boisson devient non calorique). Ensuite chaque prise crée une entrée du journal (1 ml =
  1 g, repas de l'heure) ; lien dans les deux sens (suppression, quantité, heure ; une autre boisson remplace l'entrée).
- **Rappels** : chaîne de tâches WorkManager (aucune alarme exacte), canal « Rappels d'hydratation ». Pas de rappel
  avant la réponse à la carte de première utilisation, sans permission, hors plage (08:00 – 21:00, toutes les 90 min),
  dans les 30 min après une boisson, pendant une séance, objectif atteint (`ReminderRules`). Actions « +250 / +500 ml »
  (quantités réglables) par un `BroadcastReceiver`, sans ouvrir l'app.
- **Badges** : Chameau repenti (jours d'objectif 7 / 30 / 100 / 250), Source intarissable (jours d'affilée 3 / 7 /
  21 / 60), Oasis (secret : 3 L un jour sans séance, jugé le lendemain), défi Hydraté (20 jours, tiré si de l'eau a été
  notée 5 jours le mois d'avant) ; chaque jour comparé à son objectif figé.
- **Health Connect** (facultatif, désactivé par défaut) : `WRITE_HYDRATION`, un `HydrationRecord` par prise (volume
  compté, identifiant client `water-{id}`), modifié ou supprimé en miroir ; aucune lecture.
- **Réglages › Hydratation** : objectif, bonus, contenants et boissons (ajout, modification, ordre, archivage, contenant
  par défaut, icône, coefficient 0 – 100 % par 10, produit lié), rappels, Health Connect.
- **Première utilisation** : carte sur l'accueil et l'écran Eau, jusqu'à une réponse (« C'est parti » : rappels comme
  coché, permission de notification demandée ; « Plus tard » : sans rappel). Pas d'étape dans l'assistant de profil.
- **Bilan de la semaine** : eau moyenne des jours notés et jours à l'objectif. Pas d'écran Statistiques à ce jour :
  `HydrationRepository.observeDaysWithGoal` lui fournira les données.

### Pause active (V2.31)

- **Réglages › Pause active** (`feature/movebreak/`) : rappel pour se lever et marcher quelques minutes. **Désactivé
  par défaut** ; plage horaire (8 h – 18 h), fréquence (30, 45, **60**, 90 ou 120 min) et jours (**lundi au vendredi**,
  au moins un jour) réglables. Activer demande l'autorisation des notifications (Android 13+). Réglages en DataStore
  (`MoveBreakSettingsRepository`), sauvegardés (v18).
- **Rappel** : chaîne de tâches WorkManager comme l'hydratation (`MoveBreakReminder`, aucune alarme exacte), canal
  « Pause active » à part. Pas de rappel un jour non coché, hors plage, pendant une séance, ni moins de **10 min**
  après un rappel d'hydratation (l'heure du dernier est notée par `HydrationReminder`) : il attend le créneau suivant
  (`MoveBreakRules`, testé). Le suivant tombe une fréquence plus tard, sinon au début de la plage du prochain jour coché.
- **Notification** : titre fixe « Pause active », texte tiré de `humor_move_break_reminder` (neutre en mode sérieux,
  sans accord de genre) ; actions **C'est fait** (ferme) et **Dans 15 min** (le rappel suivant 15 min plus tard, puis
  la chaîne reprend). Rien n'est compté (pas de table, pas de badge).

## Mise à jour depuis GitHub (V2.28)

Deux variantes (`productFlavors`, dimension `distribution`), même identifiant `fr.olivier.forme` :
- **`github`** : `src/github/` (code `fr.olivier.forme.update`, manifeste avec `REQUEST_INSTALL_PACKAGES`,
  `ACCESS_NETWORK_STATE` et le récepteur de l'installeur, textes `update_strings.xml`) ;
- **`play`** : `src/play/` ne fournit qu'une implémentation vide ; la tâche `check<Variante>NoInstallPermission` fait
  échouer le build si le manifeste fusionné de `play` contient `REQUEST_INSTALL_PACKAGES`.

Le code commun ne connaît que l'interface `core/update/UpdateFeature` (fournie par Hilt, transmise par
`LocalUpdateFeature`) : carte de l'accueil, section d'À propos, route de l'écran de mise à jour.
**Comportement (`github`)** : vérification au lancement au plus une fois par 24 h (`update_last_check`) ou par
« Rechercher une mise à jour » : `GET api.github.com/repos/ollivv-hash/gymflemme-releases/releases/latest`, sans
authentification, puis lecture de l'asset `update.json` (lien https, SHA-256 de 64 chiffres hexadécimaux). Plus récent
que la version installée (`versionCode`, jamais de retour en arrière) et compatible (`minSdk`) → carte sur l'accueil
(« Plus tard » la cache jusqu'à la version suivante, `update_dismissed_version`) et écran (version, notes). Téléchargement
dans `cache/updates` avec progression, seulement sur un réseau non facturé à l'usage si « Télécharger uniquement en
Wi-Fi » (défaut, `update_wifi_only`), sinon « Télécharger quand même » ; SHA-256 vérifié, fichier supprimé s'il ne
correspond pas. Installation par une session `PackageInstaller` (confirmation d'Android) ; la première fois, écran
d'explication puis paramètres « Installer des applis inconnues ». Erreurs (pas de réseau, limite de l'API, fichier
illisible ou modifié, installation refusée) : message neutre, jamais bloquant ; nouvel essai au lancement suivant.
Publication : [publication.md](publication.md). Les tests JVM ne contactent pas GitHub (propriété
`gymflemme.skipUpdateCheck`).

## Partage de modèles de séance (V2.27)

Réglages → Modèles de séance : **Partager** sur chaque modèle (prénom facultatif ; fichier `.gymflemme` par la feuille
de partage, ou QR code), **Importer un modèle** (sélecteur de fichiers) et **Scanner un modèle** (QR code, caméra ML
Kit) ; un `.gymflemme` s'ouvre aussi depuis une autre app (filtres d'intention de `MainActivity`). Prévisualisation
avant tout écrit (exercices reconnus par `libraryId` puis nom sans accents, ou à créer ; « Changer » ; nom en conflit
→ « nom (auteur) ») ; import = copie indépendante, hors rotation, « Ajouter à ma rotation » proposé. Format, QR code
(deflate + base64, préfixe `GYMFLEMME1:`, niveau M, version 25 au plus) et règles : [format-partage.md](format-partage.md).
Code : `feature/sharing/` ; QR dessiné par ZXing core (Apache 2.0). Pas de changement de base ni de sauvegarde.

## Assistant du premier lancement (V2.25)

Sur une **nouvelle installation** seulement (`Onboarding.shouldShow` : ni pesée, ni profil rempli, et pas déjà vu ; un
utilisateur existant ne le voit jamais et complète les nouveaux champs dans Réglages → Profil). 4 écrans et un
récapitulatif, barre de progression, **Passer** (efface les réponses de l'écran) et **Retour** sur chacun ; retour système
sur le premier écran = fermé sans réponse, pas reproposé. Toi (prénom) · Ton corps (année de naissance, sexe, taille,
poids → première pesée) · Ton objectif (objectif, activité avec une phrase d'explication) · Tes compléments (protéines
par dose de whey, dose de 30 g ; créatine, **3 g par défaut** pour une nouvelle installation, 5 g avant et conservés) ·
Récapitulatif (cibles calculées, remplaçables). Textes neutres. Préférence `onboarding_done` ; les tests JVM le sautent
(propriété `gymflemme.skipOnboarding`, sauf `OnboardingSmokeTest`).

## Données initiales (seed au premier lancement)

Une **séance d'amorce** (`isSeed = true`, modèle B, terminée la veille de l'installation) contient une série par exercice dont la charge est connue. Elle sert à :
- pré-remplir les charges actuelles comme « dernière fois » ;
- positionner la rotation (dernière séance = **B** → séance proposée : **C**) ;
- servir de référence de base pour les records (pas de faux records à la première séance).

Elle est masquée de l'historique et des graphiques et ne déclenche aucune suggestion de progression.

| Exercice | Type | Groupe | Charge actuelle | Cible par défaut |
|---|---|---|---|---|
| Rameur | CARDIO | CARDIO | — | 5 min |
| Shoulder press | WEIGHTED | EPAULES | 20 kg | 3×10 |
| Chest press | WEIGHTED | PECTORAUX | 15 kg | 3×10 |
| Pec machine | WEIGHTED | PECTORAUX | 10 kg | 3×10 |
| Pull down | WEIGHTED | DOS | 25 kg | 3×12 |
| Pull down prise neutre | WEIGHTED | DOS | 22,5 kg | 3×12 |
| Rowing machine | WEIGHTED | DOS | 20 kg | 3×10 |
| Élévations latérales | WEIGHTED | EPAULES | 6 kg (incrément 1 kg) | 2×15 |
| Abdominal crunch machine | WEIGHTED | ABDOS | 15 kg | 3×15 |
| Chaise romaine | BODYWEIGHT | ABDOS | poids de corps | 3×15 |
| Planche latérale | TIMED (par côté) | ABDOS | — | 3×25 s/côté |
| Curl biceps | WEIGHTED | BRAS | — | 2×12 |
| Leg curl | WEIGHTED | JAMBES | 15 kg | 3×12 |
| Abducteurs machine | WEIGHTED | JAMBES | 20 kg | 3×12 |
| Hack squat | WEIGHTED | JAMBES | 10 kg (`loadNote` : chariot vide + X kg) | 3×12 |
| Mollets debout | WEIGHTED | JAMBES | — | 3×15 |

Modèles (Rameur : 5 min par défaut dans tous les modèles, modifiable) :

| Code | Nom | Rotation | Exercices |
|---|---|---|---|
| A | Poussée + tronc | 1 | Rameur, Shoulder press 3×10, Chest press 3×10, Élévations latérales 2×15, Abdominal crunch machine 3×15, Chaise romaine 3×12 |
| B | Tirage + tronc | 2 | Rameur, Pull down 3×12, Rowing machine 3×12, Chaise romaine 3×12, Planche latérale 3×25 s/côté, Curl biceps 2×12 *(optionnel)* |
| C | Mixte + tronc dominant | 3 | Rameur, Chest press 3×10, Pull down prise neutre 3×12, Abdominal crunch machine 3×15, Chaise romaine 3×12 |
| BAS | Bas du corps | hors rotation | Rameur, Hack squat 3×12, Leg curl 3×12, Abducteurs 3×12, Mollets 3×15 *(optionnel)* |

---

## Sauvegarde (export / import JSON)

### Sauvegarde automatique (V1.2)

- **Réglages → Sauvegarde automatique → Choisir l'emplacement…** : le sélecteur Android (Storage Access Framework) s'ouvre ;
  choisir **Google Drive**, le dossier voulu, et valider `gymflemme-sauvegarde.json` (un fichier déjà choisi, `forme-sauvegarde.json` ou `gymbro-sauvegarde.json`, reste utilisé tel quel). L'app garde un droit d'écriture
  **persistant sur ce seul fichier** : aucun compte Google dans l'app, aucun projet Google Cloud, aucune clé.
- Le fichier est **réécrit en place** après chaque **séance terminée**, **une fois par jour** (WorkManager) et via
  « Sauvegarder maintenant ». L'app Drive se charge de l'envoi (différé si hors ligne) et conserve les **versions
  précédentes** (⋮ → Gérer les versions).
- Les **3 dernières sauvegardes** sont aussi gardées dans le stockage privé de l'app (`files/auto-backups/`).
- **Vérification** (V2.6) : après écriture, le fichier cible et la copie locale sont **relus**, comparés octet par octet
  à ce qui a été écrit, puis décodés comme pour une restauration (sans toucher à la base). « Relue et vérifiée »
  s'affiche dans les réglages ; un fichier tronqué, différent ou illisible compte comme un échec.
- Dernière sauvegarde réussie et erreur éventuelle affichées dans les réglages ; un échec de la sauvegarde en
  arrière-plan (écriture ou vérification) envoie aussi une **notification**, effacée à la sauvegarde réussie suivante.
  Si le fichier est supprimé, déplacé ou si le droit est perdu : message clair, il suffit de rechoisir l'emplacement.
- **Restaurer** : « Importer une sauvegarde… » puis choisir le fichier dans Drive (même import que ci-dessous).

### Export / import manuel

- Export / import d'un fichier JSON complet via le **Storage Access Framework** (choix libre de l'emplacement).
- Format versionné : `{ "schemaVersion": 16, "exportedAt": "…", "sport": { …, "heart" }, "bodyWeight": [ … ], "nutrition": { "profile", "foods", "meals", "supplements", "supplementIntakes", "dishes", "dishIngredients" }, "badges": [ … ], "challenges": [ … ], "appearance", "hydration": { "drinks", "containers", "intakes", "days", "settings" } }`.
  La FC des séances (courbe + résumé) est incluse depuis la v4, l'objectif calories depuis la v5, le lien vers la bibliothèque d'exercices (`libraryId`) depuis la v6, les badges depuis la v7, leur palier depuis la v8, les défis mensuels depuis la v9, les compléments depuis la v10, les plats perso depuis la v11, le prénom depuis la v12, l'apparence (thème, accent, couleurs dynamiques) depuis la v13, le niveau d'activité et la cible de protéines en grammes depuis la v14, le nombre d'utilisations des plats depuis la v15, l'hydratation (boissons, contenants, prises, objectifs des jours, réglages sauf Health Connect et première utilisation) depuis la v16, les noms personnalisés de la bibliothèque depuis la v17, les réglages Pause active depuis la v18. Les fichiers **v1** à **v17** restent importables (avant la v18, réglages Pause active gardés ; avant la v17, aucun nom personnalisé, et les exercices encore nommés comme la bibliothèque anglaise prennent le nom français ; v1 à v12 sans apparence : celle du téléphone est gardée ; avant la v16, sans hydratation : boissons et contenants proposés d'office, aucune prise, réglages gardés) (champs absents = valeurs par défaut ; badges absents = recalculés depuis l'historique, sans annonce ; badges v7 convertis en paliers comme la migration 7 → 8 ; créatine des fichiers v1 à v9 (profil + `creatine`) convertie en complément comme la migration 9 → 10). Les tables Ciqual et bibliothèque d'exercices ne sont pas exportées (elles sont dans l'APK) ; seuls les noms personnalisés le sont.
- **L'import remplace toutes les données** (transaction unique, après confirmation). Une sauvegarde de sécurité est exportée automatiquement juste avant.
- Les **photos** des machines (copiées dans le stockage interne de l'app) ne sont **pas** incluses dans le JSON.

---


---

## Notes d'implémentation

- **Séance en cours persistante** : chaque série validée est écrite immédiatement en base ; une séance sans
  `endedAt` est reprise automatiquement au lancement. Seules les valeurs en cours de saisie (pas encore validées) sont perdues si Android tue l'app.
- **Timer de repos** : notification avec compte à rebours (visible écran verrouillé) + alarme exacte
  (`USE_EXACT_ALARM`) qui sonne et vibre en fin de repos, même app fermée. La permission de notification est demandée au premier lancement d'une séance (Android 13+).
- **Pré-remplissage** : la série suivante reprend la série que tu viens de faire (si tu as changé la charge, elle est conservée),
  sinon la même série de la dernière fois. Toucher une valeur permet de la saisir au clavier.
- **Records** : un record doit battre strictement la meilleure valeur précédente ; une première fois n'est pas un record.
- **Variante de build debug** : `fr.olivier.forme.debug`, installable à côté de la release sans conflit de données.
- **Permissions demandées** : notifications (timer de repos, rappels des compléments et de l'hydratation), caméra (uniquement à l'ouverture du scanner),
  Internet (uniquement pour Open Food Facts), alarmes exactes (fin de repos), démarrage (reprogrammer les rappels des compléments),
  Health Connect en écriture pour l'hydratation (V2.29, seulement si activé).
- **APK release** limité à l'architecture `arm64-v8a` (tous les téléphones 64 bits récents) pour économiser ~15 Mo
  de code natif ML Kit ; le build debug garde toutes les architectures (émulateurs).
