# Plan B

Application Android qui répond à la question : **« quel trajet je prends, et quand dois-je partir ? »**
pour un déplacement récurrent en transports en commun d'Île-de-France (domicile <-> travail)

L'utilisateur définit plusieurs **options** de trajet pour un même déplacement (par exemple domicile vers travail
via H + RER D, ou via H + RER C + métro 14). L'application récupère les **prochains passages en temps réel**
(API PRIM d'Île-de-France Mobilités), enchaîne les segments de chaque option et indique l'heure de départ
conseillée et l'heure d'arrivée réellement atteignable.

Ce n'est pas un afficheur de prochains passages : cette une comparaison parmis des options paramétrées par l'utilisateur afin de de dire « pars à HH:MM ».


---

## Prérequis

| Outil | Informations                         | Remarques                                            |
|---|--------------------------------------|------------------------------------------------------|
| Android Studio | récent, compatible AGP 9.4           | Fournit le JDK (JetBrains Runtime) et le SDK Android |
| JDK | celui d'Android Studio (`jbr`)       | Pas besoin d'installer un JDK séparé                 |
| SDK Android | compileSdk / targetSdk 37, minSdk 26 | Installé via le SDK Manager d'Android Studio         |
| Émulateur | un AVD                               | Ou un téléphone réel en mode développeur             |
| Clé API PRIM | gratuite mais quotas limités         | Compte sur https://prim.iledefrance-mobilites.fr     |

Versions principales (voir `gradle/libs.versions.toml`) :

- Android Gradle Plugin 9.4.1, Kotlin 2.2.10
- Jetpack Compose (BOM 2026.02.01) + Material 3
- Ktor Client 3.2.3 (moteur OkHttp), kotlinx.serialization 1.9.0, kotlinx.coroutines 1.10.2
- JUnit 4

## Installation

1. **Cloner le dépôt** puis l'ouvrir dans Android Studio (`File > Open`, choisir le dossier `PlanB`).

2. **Synchroniser Gradle** : `File > Sync Project with Gradle Files`.

3. **Clé API PRIM** : Pour obtenir une clé API, créer un compte sur https://prim.iledefrance-mobilites.fr/fr puis « Mes jetons d'authentification », puis « Générer un jeton ».

   La clé reste sur le téléphone, chiffrée (Android Keystore), exclue des sauvegardes Google ; elle n'est envoyée
   qu'au serveur PRIM. 

   `local.properties` (ignoré par git) peut contenir `prim.apiKey=...`, utilisé par les scripts d'enregistrement de fixtures.

## Lancer l'application
### Depuis Android Studio
1. Démarrer un émulateur (panneau `Device Manager`, bouton lecture).
2. Dans la barre d'outils de la fenêtre principale, choisir l'appareil et la configuration `app`.
3. Cliquer sur **Run 'app'** (Maj+F10).

### Version release sur un vrai téléphone (comme depuis le Play Store)

Les deux versions s'installent côte à côte, chacune avec ses propres données :

| Version | Identifiant | Nom affiché | Au premier lancement |
|---|---|---|---|
| debug | `fr.enorart.planb.debug` | Plan B debug | trajets de l'asset `default_journeys.json` s'il existe, sinon aucun trajet |
| release | `fr.enorart.planb` | Plan B | aucun trajet (comme un utilisateur du Play Store), R8 activé |

L'asset `app/src/debug/assets/default_journeys.json` n'est pas dans le dépôt.
Pour retrouver ses trajets de test en debug, le créer au format `{"version": 1, "journeys": [...]}`
(`JourneyConfigCodec`, voir « Stockage local »), par exemple en copiant le `files/journeys.json` d'une installation
debug (`adb shell run-as fr.enorart.planb.debug cat files/journeys.json`).

**Une seule fois : la clé de signature.**
1. Android Studio : `Build > Generate Signed App Bundle or APK…` → APK → « Create new… ». Enregistrer le fichier
   `.jks` **hors du dépôt**
2. Ajouter dans `local.properties` (jamais commité) :
   ```properties
   release.storeFile=C\:/Users/<moi>/cles-android/planb-release.jks
   release.storePassword=...
   release.keyAlias=planb
   release.keyPassword=...
   ```
   Sans ces lignes, `assembleRelease` et `bundleRelease` s'arrêtent avec le message « Clé de signature release
   absente ». La debug se construit toujours.
3. **Sauvegarder le `.jks` et ses mots de passe** : une release signée avec une autre clé ne peut pas mettre à jour
   celle déjà installée (ni être publiée en mise à jour sur le Play Store).

**Téléphone** : Paramètres → À propos du téléphone → taper 7 fois sur « Numéro de build » ; puis Options pour les
développeurs → « Débogage USB » ; brancher en USB et accepter l'empreinte de l'ordinateur. `adb devices` doit le lister.

| Je veux… | Commande | Clé PRIM et trajets |
|---|---|---|
| Installer / mettre à jour la release | `.\gradlew :app:installRelease` | conservés |
| Installer / mettre à jour la debug | `.\gradlew :app:installDebug` (ou Run dans Android Studio) | conservés |
| Repartir de zéro sans désinstaller | `adb shell pm clear fr.enorart.planb` | effacés |
| Désinstaller | `.\gradlew :app:uninstallRelease`, `:app:uninstallDebug`, `:app:uninstallAll` | effacés |
| Revenir à une version plus ancienne | `adb install -r -d app\build\outputs\apk\release\app-release.apk` | conservés |

Sans câble : copier `app-release.apk` sur le téléphone et l'ouvrir (autoriser « Installer des applis inconnues »).
Android refuse alors un `versionCode` plus ancien que celui installé : l'augmenter à chaque APK distribué.

Après une désinstallation, la sauvegarde Google peut restaurer les trajets, **jamais la clé PRIM** (exclue de la
sauvegarde, et sa clé de chiffrement Keystore disparaît avec l'app) : onboarding puis anciens trajets, comme pour un
vrai utilisateur. Pour un test « neuf », `pm clear` juste après l'installation.

## Publier sur le Play Store

Le Play Store n'accepte pas d'APK : il faut un **App Bundle** (fichier `.aab`), signé avec la même clé que la
release (`release.*` dans `local.properties`, voir plus haut). Google en tire lui-même un APK adapté à chaque
téléphone.

### Signature d'application Play

Au premier envoi, la Play Console propose la **signature d'application par Google Play** : l'accepter.
- Google garde la clé qui signe les APK installés chez les utilisateurs (clé de distribution).
- Le fichier `.jks` devient la **clé d'importation** : elle sert seulement à prouver que les bundles envoyés
  viennent bien du développeur. Si elle est perdue ou volée, le support Google peut la remplacer : sans la
  signature Play, la perte de la clé empêcherait toute mise à jour.
- Toujours sauvegarder le `.jks` et ses mots de passe, hors du dépôt.

### Construire le bundle

1. Tests verts : `.\gradlew :core:test :prim:test :app:testDebugUnitTest`.
2. Version (`app/build.gradle.kts`, bloc `defaultConfig`) : voir « Numéros de version » ci-dessous.
3. Construire :
   ```powershell
   .\gradlew :app:bundleRelease
   ```
   Fichier produit : `app\build\outputs\bundle\release\app-release.aab` (environ 7 Mo).
   Depuis Android Studio : `Build > Generate Signed App Bundle or APK…` → Android App Bundle → choisir le `.jks`
   → variante `release` (même résultat).
4. Essayer **la même version** sur le téléphone avant l'envoi : `.\gradlew :app:installRelease` (R8 activé, comme
   le bundle)

Le bundle contient le fichier de correspondance R8 (`proguard.map`) : la Play Console l'utilise pour rendre lisibles
les rapports de plantage, rien à envoyer à part.

### Envoyer le bundle (Play Console)

1. Choisir l'application → **Tester et publier** :
   **Test interne**, **Test fermé** (testeurs invités), **Production**.
2. **Créer une version** → importer `app-release.aab`.
3. **Notes de version** : ce qui change, en français, en quelques lignes (visibles par les utilisateurs).
4. **Suivant** → corriger les erreurs ou avertissements signalés → **Enregistrer et publier**.
5. Une version testée sur une piste peut être **promue** vers la suivante (test interne → test fermé → production)
   sans renvoyer de fichier.

La première publication et les versions suivantes passent par un examen de Google : de quelques heures à quelques
jours. Un compte personnel récent doit faire un test fermé (12 testeurs pendant 14 jours) avant la production.

### Numéros de version

| Champ | Rôle | Règle |
|---|---|---|
| `versionCode` | Entier lu par Android et le Play Store | **+1 à chaque bundle envoyé**, sur n'importe quelle piste. Un numéro déjà importé (même refusé ou jamais publié) ne peut plus servir. |
| `versionName` | Texte affiché aux utilisateurs (carte « À propos » de Paramètres, fiche Play) | `1.0.1` : corrections seules ; `1.1` : nouveautés ; `2.0` : gros changement |

Exemple : première publication `versionCode = 1`, `versionName = "1.0"` ; une correction ensuite :
`versionCode = 2`, `versionName = "1.0.1"`.

### Publier une mise à jour

À chaque évolution du code à publier :

1. Faire et tester les modifications (tests unitaires, émulateur, police à 100 % et 200 % pour l'interface).
2. Augmenter `versionCode` (+1) et `versionName`.
3. Vérifier la liste ci-dessous selon ce qui a changé.
4. `.\gradlew :app:bundleRelease`, essayer avec `installRelease`, puis envoyer sur **Test interne** d'abord,
   l'installer depuis le Play Store, puis promouvoir vers la production.
5. Marquer la version dans git (par exemple une étiquette `v1.0.1`), pour retrouver le code exact d'une version
   publiée.

Les utilisateurs gardent leurs données (`files/`, clé PRIM) lors d'une mise à jour. Points à vérifier :

| Si la modification… | Alors |
|---|---|
| change le format de `journeys.json` (champ renommé, retiré, sens changé) | **Migration obligatoire** une fois l'app publiée : augmenter `CURRENT_VERSION` et ajouter une migration dans `JourneyConfigCodec` (une étape par version), avec un fichier de référence dans les tests. Ne jamais renommer un `@SerialName`. Un champ **ajouté** avec une valeur par défaut ne demande rien. Les autres fichiers (`widgets.json`, `tracked_trip.json`…) : rester compatible, ou accepter qu'un fichier illisible soit remis à zéro. |
| ajoute une bibliothèque | Construire et lancer la release (R8) avant l'envoi ; ajouter des règles dans `proguard-rules.pro` si besoin. |
| ajoute une langue (ex. l'anglais) | Ajouter la langue à `localeFilters` dans `app/build.gradle.kts` (sinon ses textes sont retirés sans prévenir), traduire la fiche Play et la politique de confidentialité. |
| ajoute une permission ou un service au premier plan | Déclarations à remplir dans la Play Console (Contenu de l'application), sinon l'envoi est bloqué. |
| appelle une nouvelle API ou stocke de nouvelles données | Mettre à jour la politique de confidentialité (`site/confidentialite/`) et le formulaire « Sécurité des données ». |
| change le nom, l'icône ou les captures | Mettre à jour la fiche Play (Présence sur le Store) : indépendant du bundle. |
| — (chaque année) | Google impose un `targetSdk` récent pour les mises à jour : suivre les messages de la Play Console. |

## Lancer les tests

Les modules `:core` et `:prim` sont en Kotlin/JVM pur : leurs tests tournent **sans émulateur**.

```powershell
.\gradlew :core:test :prim:test     # tests unitaires (rapides)
.\gradlew :app:assembleDebug        # compilation de l'application
```

| Module | Fichier de test  | Couverture  |
|---|---|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| core | LineDeparturesTest | Rester à bord ou changer, Plan B, quai du premier train, marches avant le premier train |
| core | RoutePlannerTest | Correspondance, annulation, sens inverse, absence de données, doublons                                                                                                      |
| prim | StopMonitoringParserTest| Parsing de réponses PRIM                                                                                                                                                    |
| prim | PrimClientTest | En-tête `apikey`, paramètre `MonitoringRef`, erreurs                                                                                                                        |
| prim | AllerFixturesPlanTest | Bout en bout : itinéraires attendus                                                                                                                                         |
| prim | NavitiaJourneyMapperTest | Itinéraire Navitia → option : identifiants, marges, doublons, bout en bout avec le moteur                                                                                   |
| prim | NavitiaClientTest | Paramètres de `journeys` et `places`, quota, erreurs (401, 429, 404, aucune solution)                                                                                       |
| prim | SpriteParserTest, IlicoClientTest | Logos des lignes : sprite réel (46 lignes, couleurs en classes CSS, clip-path ignoré), chemin `getIcon/sprite`, sans bus, `lastUpdate` DDMMYYYY, erreurs |
| core | LineVisualsUpdaterTest, FileLineVisualsRepositoryTest | Cache des logos : premier appel complet, rien avant 7 jours, mise à jour incrémentale, échec retenté, relecture |
| core | AlertFilterTest | Info trafic : section sur le trajet ou non, ascenseurs, travaux à 7 jours, doublons                                                                                         |
| core | AlertKindTest | Type d'une info trafic pour le regroupement : travaux, interruption, perturbation |
| prim | NavitiaDisruptionTest | `line_reports` réels (H, RER C, RER D, M14), parcours `via`, bout en bout                                                                                                   |
| app | AlertFormatTest | Plages d'une perturbation (« jusqu'à 16:30 », nuits répétées)                                                                                                               |
| app | ItineraryFormatTest | Durées en minutes d'horloge (somme = durée affichée), chronologie (correspondance sur une ligne), départ suivant                                                                                           |
| app | StopErrorsTest | Erreurs réseau par gare : message unique, noms des gares                                                                                                                    |
| app | ProblemFormatTest | Texte de chaque problème du moteur (aucun départ, correspondance, données indisponibles…) |
| core | JourneyRolesTest, JourneyEditingTest | Aller / Retour (2 trajets au plus), signature, ajout d'options                                                                                                              |
| core | CachingTripSearchTest | Lignes et gares appelées une fois, recherches jamais en cache, échec non mémorisé                                                                                           |
| app | NewJourneyViewModelTest | Création de l'Aller / du Retour, autre trajet proposé (lieux inversés), ajout d'options, appels Navitia                                                                                                            |
| app | OptionEditorViewModelTest | Option créée à la main (H + H), « Enregistrer » qui vérifie (train impossible refusé, train en attente vérifié), modification sans appel, doublon                                                                                          |
| app | StopSearchTest | Recherche de gare souple : tirets, accents, abréviations (st, bd…), débuts de mots, petites fautes, meilleurs résultats d'abord |
| core | TripTrackerMissedTest | « J'ai raté » sur un métro (temps réel de 10 min) : jamais le train raté, après l'heure de départ, départ estimé, plusieurs fois, correspondance, fin de service |
| core | TripTrackerTest | Suivi : train parti gardé, retard, correspondance ratée, train supprimé, données absentes, rester à bord, gares restantes, train d'avant (mémorisé, pris, correspondances avancées en chaîne) |
| core | FileTrackedTripRepositoryTest | Suivi enregistré : relecture identique, effacement, fichier illisible                                                                                                       |
| app | TripTrackingControllerTest | Gares restantes seulement, cadence, info trafic toutes les 10 min, changement signalé, fin, reprise                                                                         |
| app | TrackingFormatTest | Textes du suivi : retard, phase, en-tête selon la phase, « J'ai raté le H de 18:02 », mis à jour il y a…, chronologie, notification, rattrapage                                                                              |
| core | WidgetScheduleTest, WidgetConfigRepositoryTest | Widgets : bascule Aller / Retour, plages et jours, prochain réveil, coût par jour, réglages relus |
| core | DepartureAdvisorTest | Calcul partagé accueil / widget, dernières données réutilisées |
| app | WidgetLogicTest | Widget : gares dédoublonnées, contenu de chaque taille, sans clé / trajet / données, suivi |
| app | WidgetSizeTest | Widget : taille en cellules (1×2, 1×3, 2×3) depuis les dp, lanceurs, paysage, grande police |
| app | WidgetConfigFormatTest | Réglages d'un widget : résumé, jours, plages, coût |
| core | RecentDeparturesTest | Rattrapage : historique des conseils, même train dédoublonné, fenêtre de 90 min, purge à 2 h, métro estimé                                                                  |

Les réponses réelles de l'API utilisées par les tests sont dans `prim/src/test/resources/fixtures/`.

## Architecture

Trois modules Gradle : l'application dépend de `:prim`, qui dépend de `:core`.
Le cœur métier ne connaît ni Android ni le réseau.

```mermaid
flowchart TB
    subgraph app[":app  (module Android)"]
        direction TB
        MA[MainActivity] --> VM[HomeViewModel]
        MA --> DS[HomeScreen<br/>Jetpack Compose]
        VM --> AC[AppContainer<br/>injection manuelle]
        KS[KeystoreApiKeyStore<br/>clé PRIM chiffrée] --> AC
    end

    subgraph prim[":prim  (Kotlin/JVM pur)"]
        direction TB
        PC[PrimClient<br/>Ktor + OkHttp] --> SMP[StopMonitoringParser]
        SMP --> DTO[SiriDto<br/>kotlinx.serialization]
        NC[NavitiaClient] --> NJM[NavitiaJourneyMapper<br/>itinéraire → RouteOption]
    end

    subgraph core[":core  (Kotlin/JVM pur, sans Android)"]
        direction TB
        PS[[PassagesSource<br/>interface]]
        TS[[TripSearchSource<br/>interface]]
        CTS[CachingTripSearch<br/>lignes et gares en mémoire] --> TS
        SNAP[fetchSnapshot<br/>appels parallèles par arrêt]
        RP[RoutePlanner<br/>moteur, fonction pure]
        MOD[model<br/>Journey, RouteOption, Segment,<br/>Visit, Itinerary, OptionPlan]
        CFG[JourneyRepository<br/>trajets stockés en JSON]
        SNAP --> PS
        RP --> MOD
        CFG --> MOD
    end

    AC --> PC
    AC --> RP
    VM --> SNAP
    VM --> CFG
    PC -. implémente .-> PS
    PC --> API[(API PRIM<br/>stop-monitoring)]
    AC --> NC
    NC -. implémente .-> TS
    NC --> NAV[(API PRIM<br/>Navitia)]
```

## Modèle de données

```mermaid
classDiagram
    class Journey {
        id
        name
        options : List~RouteOption~
    }
    class RouteOption {
        id
        name
        segments : List~Segment~
        stopRefs : Set~String~
    }
    class Segment {
        <<sealed interface>>
    }
    class Walk {
        duration
        label
    }
    class Ride {
        lineRef
        lineLabel
        boardStopRef
        alightStopRef
        typicalRide
        transferMargin
        directionFilter
    }
    class OptionPlan {
        option
        itineraries : List~Itinerary~
        problems : List~String~
        status : PlanStatus
    }
    class Itinerary {
        leaveAt
        arrival
        legs : List~Leg~
        duration
        walkTime
        rideTime
        transferTime
        waitTime
    }
    class Leg {
        <<sealed interface>>
    }
    class RideLeg {
        journeyRef
        readyAt
        departure
        arrival
        arrivalSource
        transfer
        wait
        rideDuration
    }
    class WalkLeg
    Journey "1" --> "*" RouteOption
    RouteOption "1" --> "*" Segment
    Segment <|-- Walk
    Segment <|-- Ride
    OptionPlan "1" --> "*" Itinerary
    Itinerary "1" --> "*" Leg
    Leg <|-- RideLeg
    Leg <|-- WalkLeg
```

- **Configuration** (ce que l'utilisateur définit) : `Journey` (un déplacement : Aller, Retour) contient des
  `RouteOption`, chacune étant une suite de `Segment` : `Walk` (marche, durée fixe) ou `Ride` (un train
  entre deux arrêts d'une ligne).
- **Données temps réel** : `Visit`, un passage d'un véhicule à un arrêt (heures prévues et réelles,
  identifiant du train, annulation).
- **Résultat** : `OptionPlan` contient des `Itinerary` (partir à / arriver à), composés de `Leg`.
  Chaque itinéraire se décompose en temps de marche, de transport, de correspondance et d'attente,
  dont la somme est toujours égale à la durée totale (`walkTime + rideTime + transferTime + waitTime = duration`).

### Stockage local

Les déplacements (Aller, Retour…) et leurs options sont stockés dans un **fichier JSON privé de l'app**
(`files/journeys.json`), via l'interface `JourneyRepository` (`core/.../source/JourneyRepository.kt`).

- Format : `JourneyConfigCodec`, `{"version": 1, "journeys": [...]}`. Les noms de champs sont figés par
  `@SerialName` (`duration_s`, `line_ref`, `board_stop_ref`…), les durées sont en secondes.
- Voir le fichier sur l'émulateur : `adb shell run-as fr.enorart.planb.debug cat files/journeys.json` (`run-as` ne fonctionne que sur la version debug).

## Backend
### Algorithme

Le moteur répond pour chaque option : « si je pars à quelle heure, j'arrive
quand ? ». Il enchaîne les segments en partant des **prochains départs du premier train** :

```mermaid
flowchart LR
    A[Départs du 1er train<br/>sur 90 min] --> B[Partir à =<br/>départ − marches]
    B --> C{Segment suivant}
    C -- marche --> D[+ durée]
    C -- train --> E[+ marge de correspondance<br/>puis 1er train valable]
    D --> C
    E --> C
    C -- fin --> F[Arrivée]
```

**Train valable** : non annulé, part après l'heure où l'on est prêt sur le quai, et dessert la descente dans le bon
sens. 

| Le train à la gare de descente… | Décision |
|---|---|
| y arrive après son départ de la montée | pris, arrivée en temps réel |
| y arrive avant, ou n'en fait que partir | sens inverse : ignoré |
| absent, alors que les données couvrent cette heure | ne s'y arrête pas : ignoré |
| absent, au-delà de l'horizon des données | pris, arrivée **estimée** (départ + durée habituelle), si le sens est prouvé |

Règles complémentaires :
- **Métro** (temps réel limité à ~10 min) : au-delà, départ estimé « au pire une fréquence plus tard », fréquence
  mesurée sur les passages connus.
- **Rester à bord** : si le train précédent dessert aussi la descente suivante (confirmé en temps réel), pas de
  correspondance.
- **Plan B** : sous chaque train, le départ suivant de la même ligne, pour juger le risque.
- **Partir le plus tard possible** : un itinéraire qui part plus tôt sans arriver plus tôt est écarté.

***Suivi du trajet en cours**:  

« Suivre ce trajet » **fige les trains choisis** : on suit ces trains et on ne les remplace que si nécessaire.

```mermaid
stateDiagram-v2
    [*] --> Prevu: Suivre ce trajet
    Prevu --> Prevu: retard (heures mises à jour)
    Prevu --> Remplace: supprimé / correspondance ratée /<br/>« J'ai raté ce train »
    Remplace --> Prevu: train suivant de la même ligne
    Prevu --> APrendreAvant: « J'ai pris le train d'avant »
    APrendreAvant --> Parti
    Prevu --> Parti: heure de départ passée
    Parti --> Arrive: arrivée lue à la gare de descente
    Arrive --> [*]: fin à l'heure d'arrivée
```


- **« J'ai pris le train d'avant »** (correspondances) : les trains partis dans la marge sont mémorisés tant qu'ils sont
  listés ; le train indiqué n'est plus remplacé, et les correspondances suivantes sont recherchées plus tôt, en chaîne.
- **« Déjà en route ? »** (rattrapage) : chaque conseil de l'accueil est gardé 2 h ; un départ
  passé depuis moins de 90 min peut être suivi, son train est retrouvé à la gare de descente.
- La **phase** (pas parti, marche, correspondance, quai, à bord, arrivé) se déduit de l'heure, sans localisation.

### API PRIM

- Endpoint utilisé : `GET https://prim.iledefrance-mobilites.fr/marketplace/stop-monitoring?MonitoringRef=<id>`,
  authentification par en-tête HTTP `apikey`. Réponse au format SIRI Lite (JSON).
- **Gares SNCF** : il faut interroger la **zone d'arrêt** (`STIF:StopArea:SP:<id>:`).
  Les identifiants de quai (`STIF:StopPoint:Q:<id>:`) renvoient 0 passage pour ces gares.
- Les identifiants de zone d'arrêt se trouvent dans le jeu de données ouvert `zones-d-arrets`
- Codes d'erreur gérés : 401/403 (clé refusée), 429 (quota atteint).

Quotas PRIM :   

| API | Quota | Usage dans l'app |
|---|---|---|
| Prochains passages (stop-monitoring) | 1 000 requêtes/jour | 1 appel par arrêt et par rafraîchissement |
| Navitia (calculateur d'itinéraires) | 1 000 requêtes/jour | 1 appel par recherche lors de la configuration des options, et 1 appel par ligne et par rafraîchissement (info trafic) |
| Signalétique (logos des lignes) | 50 requêtes/jour | 1 appel au premier lancement (toutes les lignes sauf les bus), puis 1 par semaine au plus (logos modifiés) |

## Frontend 

### Écrans et navigation

Tant qu'aucune clé PRIM n'est enregistrée, l'application affiche l'**onboarding** à la place des écrans ci-dessous.  
Une **barre de navigation en bas** donne accès à trois onglets : Départs, Trajets, Paramètres (clé API, widgets).  
```mermaid
flowchart LR
    O[Onboarding 1-2<br/>bienvenue, clé PRIM] -- clé vérifiée --> O3[Onboarding 3<br/>premier trajet, puis retour proposé]
    O -- clé vérifiée, trajets déjà présents --> H
    O3 -- enregistré ou passé --> H
    P[Paramètres<br/>clé PRIM, widgets,<br/>utilisation de ta clé] -- Supprimer la clé --> O
    H -- onglet --> P
    H[Prochains départs<br/>bascule Aller / Retour<br/>ou « Aucun trajet paramétré »] -- onglet --> L[Mes trajets<br/>Aller et Retour,<br/>options, menus ⋮]
    H -- Créer l'aller --> N
    L -- Créer l'aller / le retour --> N[Propositions Navitia<br/>départ, arrivée, heure]
    L -- Ajouter une option --> N
    L -- Créer à la main / Modifier --> E
    E[Éditeur d'option<br/>trains, marches, marges,<br/>vérification Navitia]
    N -- Enregistrer --> H
    N -- Enregistrer --> L
    N -- « Créer le retour » proposé --> N
    E -- Enregistrer --> L
    H -- Suivre ce trajet --> T[Trajet en cours<br/>arrivée, étape en cours,<br/>changements, info trafic]
    T -- Voir les autres options --> H
    T -- Arrêter le suivi / arrivée --> H
```

**Trajet en cours** : remplace
l'accueil tant que le suivi dure. Arrivée à jour, chronologie, info
trafic des lignes restantes, boutons pour sélectionner le train d'avant ou indiquer si l'on a raté sa correspondance.

**Rattrapage** : dans le détail déplié d'une option, sous « Suivre ce trajet »,
« Déjà en route ? » démarre le suivi du dernier départ conseillé déjà passé 
**Rien n'est affiché si l'app n'avait rien calculé avant le départ.**

L'application gère **deux déplacements au plus : l'Aller et le Retour**.
« Ajouter une option » réutilise l'écran de propositions : les options dont l'enchaînement (ligne, montée, descente)
est déjà présent sont masquées.

**Éditeur d'option**: un train = une ligne, une gare de montée, une gare de
descente. Un train se choisit dans un tiroir (ligne, montée, descente) ; « Valider » le vérifie par 1 appel Navitia, qui fournit aussi la durée, les libellés et le filtre de direction.
« Enregistrer » revérifie les trains en attente ; un train impossible bloque l'enregistrement, avec un message.

### Widget

Ajout par le sélecteur de widgets du téléphone, ou depuis l'application. 
Plusieurs widgets possibles, par exemple un Aller et un Retour.

- **Réglages facultatifs** (appui long → Modifier, ou Paramètres → Widgets) : Aller, Retour ou Automatique (Retour à partir
  d'une heure réglable) ; rafraîchissement manuel, ou automatique sur 1 à 2 plages horaires, jours
  choisis, toutes les 5 / 10 / 15 min, avec le coût en appels par jour.
- **Appels** : rechargement manuel ou réveil dans une plage. Une gare n'est interrogée qu'une fois pour tous les widgets, et les
  données de moins de 60 s sont réutilisées (accueil, widget, suivi). Aucun widget posé : aucun rafraichissement automatique.
- **Pendant un suivi**, tous les widgets affichent le trajet suivi (arrivée, retard, étape), sans appel.

### Info trafic

À chaque rafraîchissement, l'info trafic de chaque ligne du déplacement est lue puis filtrée, pour ne montrer que ce qui concerne le trajet :

| Groupe | Contenu | Affichage                                                              |
|---|---|------------------------------------------------------------------------|
| Sur le trajet | En cours (ou qui commence dans 2 h), sur une section traversée par un train de l'option, ou à sa gare de montée / descente | Bandeau dans la carte de l'option, et tiroir « Info trafic » (« Sur ton trajet ») |
| Sur tes lignes | En cours, sur une ligne empruntée, sans preuve que le trajet est touché | Tiroir « Info trafic » (« Sur tes lignes ») |
| Travaux à venir | Travaux des 7 prochains jours sur le trajet | Tiroir « Info trafic » (« Sur ton trajet ») |
| Masqué | Ascenseurs et escaliers, sections hors du trajet, perturbations passées | —                                                                      |


### Recherche d'options (Navitia)

Navitia sert à **construire** les options : un appel par recherche lancée par l'utilisateur, jamais pour les
horaires d'un rafraîchissement (seule l'info trafic y est lue, voir « Info trafic »). Les options produites utilisent les identifiants de stop-monitoring, et le moteur calcul en temps réel.

```mermaid
sequenceDiagram
    participant U as Utilisateur (étape 3)
    participant N as NavitiaClient
    participant API as Navitia (PRIM)
    participant M as NavitiaJourneyMapper
    U->>N: searchPlaces(texte saisi)
    N->>API: GET places?q=texte saisi
    API-->>N: lieux (gares, adresses, POI)
    U->>N: findOptions(départ, arrivée, lundi 8 h, lignes exclues)
    N->>API: GET journeys (horaire théorique, sans tracés)
    API-->>N: itinéraires
    N->>M: conversion
    M-->>U: TripProposal (RouteOption + horaires d'exemple)
    Note over U: personnalisation puis enregistrement<br/>via JourneyRepository
```
---
## Author
Enora SICRE - https://github.com/enorart
---
## Licence
Le code de Plan B est sous licence [Apache 2.0](LICENSE) : vous pouvez le lire, le réutiliser et le modifier, en conservant la mention de l'auteur et la licence.

Ne sont **pas** couverts par cette licence :
- **le nom « Plan B » et le logo** (`docs/brand/`, icônes de l'application) : tous droits réservés. Une version modifiée publiée doit porter un autre nom et une autre icône ;
- **la police Figtree** : licence SIL Open Font License 1.1 (`designsystem/FIGTREE-OFL.txt`) ;
- **les logos des lignes et les données de transport** : propriété d'Île-de-France Mobilités, soumis aux conditions de PRIM.

Plan B est une application non officielle, sans lien avec Île-de-France Mobilités.