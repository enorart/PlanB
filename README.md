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

3. **Clé API PRIM** : elle n'est **pas** dans le projet. Au premier lancement, l'application affiche un onboarding qui
   explique comment l'obtenir et la demande :
   - créer un compte sur https://prim.iledefrance-mobilites.fr/fr (« Connexion », puis « S'inscrire ») ;
   - une fois connecté, « Mes jetons d'authentification », puis « Générer un jeton » ;
   - copier le jeton et le coller dans l'application, qui le vérifie (1 appel) avant de l'enregistrer.

   La clé reste sur le téléphone, chiffrée (Android Keystore), exclue des sauvegardes Google ; elle n'est envoyée
   qu'au serveur PRIM. Menu → « Paramètres » pour la remplacer ou la supprimer. Tant qu'aucune clé n'est enregistrée,
   aucune requête n'est envoyée.

   Pour le développeur seulement : `local.properties` (ignoré par git) peut contenir `prim.apiKey=...`, utilisé par
   les scripts d'enregistrement de fixtures.

## Lancer l'application
### Depuis Android Studio
1. Démarrer un émulateur (panneau `Device Manager`, bouton lecture).
2. Dans la barre d'outils de la fenêtre principale, choisir l'appareil et la configuration `app`.
3. Cliquer sur **Run 'app'** (Maj+F10).

### Version release sur un vrai téléphone (comme depuis le Play Store)

Les deux versions s'installent côte à côte, chacune avec ses propres données :

| Version | Identifiant | Nom affiché | Au premier lancement |
|---|---|---|---|
| debug | `fr.enorart.planb.debug` | Plan B debug | trajets de l'asset `default_journeys.json` |
| release | `fr.enorart.planb` | Plan B | aucun trajet (comme un utilisateur du Play Store), R8 activé |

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
   Sans ces lignes, `assembleRelease` produit un APK **non signé** (`app-release-unsigned.apk`), impossible à installer.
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

## Lancer les tests

Les modules `:core` et `:prim` sont en Kotlin/JVM pur : leurs tests tournent **sans émulateur**.

```powershell
.\gradlew :core:test :prim:test     # tests unitaires (rapides)
.\gradlew :app:assembleDebug        # compilation de l'application
```

| Module | Fichier de test  | Ce qui est couvert |
|---|---|---|
| core | RoutePlannerTest | Correspondance, annulation, sens inverse, absence de données, doublons |
| prim | StopMonitoringParserTest| Parsing de réponses PRIM    |
| prim | PrimClientTest | En-tête `apikey`, paramètre `MonitoringRef`, erreurs|
| prim | AllerFixturesPlanTest | Bout en bout : itinéraires attendus |
| prim | NavitiaJourneyMapperTest | Itinéraire Navitia → option : identifiants, marges, doublons, bout en bout avec le moteur |
| prim | NavitiaClientTest | Paramètres de `journeys` et `places`, quota, erreurs (401, 429, 404, aucune solution) |
| core | AlertFilterTest | Info trafic : section sur le trajet ou non, ascenseurs, travaux à 7 jours, doublons |
| prim | NavitiaDisruptionTest | `line_reports` réels (H, RER C, RER D, M14), parcours `via`, bout en bout |
| app | AlertFormatTest | Plages d'une perturbation (« jusqu'à 16:30 », nuits répétées) |
| app | ItineraryFormatTest | Durées en minutes d'horloge (somme = durée affichée), chronologie, départ suivant |
| app | StopErrorsTest | Erreurs réseau par gare : message unique, noms des gares |
| core | JourneyRolesTest, JourneyEditingTest | Aller / Retour (2 trajets au plus), signature, ajout d'options |
| core | CachingTripSearchTest | Lignes et gares appelées une fois, recherches jamais en cache, échec non mémorisé |
| app | NewJourneyViewModelTest | Création de l'Aller / du Retour, ajout d'options, appels Navitia |
| app | OptionEditorViewModelTest | Option créée à la main (H + H), train impossible, modification sans appel, doublon |
| core | TripTrackerTest | Suivi : train parti gardé, retard, correspondance ratée, train supprimé, données absentes, rester à bord, gares restantes |
| core | FileTrackedTripRepositoryTest | Suivi enregistré : relecture identique, effacement, fichier illisible |
| app | TripTrackingControllerTest | Gares restantes seulement, cadence, info trafic toutes les 10 min, changement signalé, fin, reprise |
| app | TrackingFormatTest | Textes du suivi : retard, phase, « J'ai raté ce train », chronologie, notification, rattrapage |
| core | RecentDeparturesTest | Rattrapage : historique des conseils, même train dédoublonné, fenêtre de 90 min, purge à 2 h, métro estimé |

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

- Implémentation : `FileJourneyRepository` (`core/.../config/`). Au premier lancement, le fichier est initialisé
  avec l'asset `default_journeys.json` s'il existe (versions debug uniquement, `app/src/debug/assets/`).
- Format : `JourneyConfigCodec`, `{"version": 1, "journeys": [...]}`. Les noms de champs sont figés par
  `@SerialName` (`duration_s`, `line_ref`, `board_stop_ref`…), les durées sont en secondes.
- **Faire évoluer le format** : ajouter un champ avec une valeur par défaut ne demande rien. Pour tout autre
  changement, incrémenter `CURRENT_VERSION` et ajouter une migration JSON → JSON dans `JourneyConfigCodec`.
  Le fichier de référence `core/src/test/resources/journeys_v1.json` garantit que les données déjà enregistrées
  restent lisibles : ne jamais le modifier.
- Voir le fichier sur l'émulateur : `adb shell run-as fr.enorart.planb.debug cat files/journeys.json` (`run-as` ne fonctionne que sur la version debug).

## Backend
### Algorithme

Pour une option (`RoutePlanner.plan`) :

1. Trouver les départs possibles du **premier train** à partir de `maintenant + marches qui le précèdent`.
2. Pour chacun (jusqu'à `maxItineraries` itinéraires ; l'écran principal n'en demande qu'un, le prochain) :
   - heure de départ du domicile = départ du premier train moins les marches qui le précèdent ;
   - pour chaque segment suivant : marche = ajout de la durée ; train = ajout de la marge de correspondance
     si le segment précédent était un train, puis premier train valable.
   - **Arrondi** : avant d'ajouter la marge, l'heure d'arrivée est arrondie à la minute inférieure
     (H arrivé à 18:02:10 + 5 min = prêt à 18:07:00). Une marge de 5 min signifie donc « 5 minutes d'horloge »,
     cohérent avec l'affichage. Un train partant pile à l'heure où l'on est prêt est pris.
     Désactivable via `RoutePlanner(roundArrivalToMinute = false)`.
3. Un train est **valable** s'il n'est pas annulé, part après l'heure où l'on est prêt sur le quai,
   et **dessert l'arrêt de descente dans le bon sens** :
   - le même train (même `DatedVehicleJourneyRef`) est trouvé à l'arrêt de descente, avec une heure
     d'arrivée **postérieure** au départ : arrivée en temps réel ;
   - il est trouvé mais arrive avant (sens inverse) ou ne fait qu'en partir : ignoré ;
   - il est absent alors que les données de l'arrêt de descente couvrent cette heure : il ne le dessert pas, ignoré ;
   - il est absent car au-delà de l'horizon des données : arrivée **estimée** = départ + `typicalRide`.
   L'horizon de l'arrêt de descente ne tient compte que des **arrivées** (à un terminus, les départs
   listés ne renseignent pas sur les trains qui arrivent).
   - **Repli par fréquence** (`fallbackHeadway`, pour le métro) : le temps réel RATP ne couvre que ~10 min.
     Quand aucun passage connu ne convient, le départ est estimé au pire à
     « dernier passage connu (ou heure d'arrivée sur le quai) + fréquence ». La fréquence est **mesurée** :
     plus grand écart entre les départs connus dans la bonne direction (s'adapte à l'heure et aux
     perturbations). `fallbackHeadway` ne sert que si la mesure est impossible (moins de 2 départs connus).
   - Pour une ligne dont un train en sens inverse peut avoir déjà quitté l'arrêt de descente (métro),
     renseigner `directionFilter` : utile pour les gares terminus de métro.
   - **Rester à bord** : si le train du trajet précédent dessert aussi l'arrêt de descente suivant
     (même `journeyRef`, arrêt confirmé en temps réel), on reste dedans : pas de correspondance. 
   - C'est utile pour les cas d'un train qui ne s'arrete pas à l'arret et qui demande de reprendre un autre train de la meme ligne.
   - **Plan B** (`RideLeg.next`) : pour chaque train (le premier compris), le départ suivant de la même ligne vers la même descente : l'utilisateur juge le risque d'une marge courte, ou de partir de chez lui un peu tard.
   - **Partir le plus tard possible** : pour chaque option, seuls les itinéraires non dominés sont gardés
     (un itinéraire qui part plus tôt et arrive au même moment ou plus tard est écarté). Les départs du
     premier train sont explorés sur `searchWindow` (90 min). Mieux vaut attendre chez soi que sur un quai.
   - Premier trajet en départ estimé (métro au-delà du temps réel) : il faut être sur le quai à `readyAt`
     (« attente au plus une fréquence ») ; une série de départs estimés (un par fréquence, sur `fallbackSpan`)
     permet de partir plus tard si la correspondance suivante le permet.
4. Statut de l'option : `OK` (meilleur itinéraire en temps réel), `DEGRADED` (au moins une arrivée estimée),
   `IMPOSSIBLE` (aucun itinéraire, avec la raison dans `problems`). 

Choix de la meilleure option :   

`OptionSelector` (dans `:core/engine`) compare le prochain itinéraire de chaque option :

- critère (`SelectionCriterion`, réglé dans `AppContainer`) : `SHORTEST_DURATION` (passer le moins de temps
  en trajet : mieux vaut attendre chez soi qu'en correspondance ; **choix actuel**) ou `EARLIEST_ARRIVAL` (arriver le plus tôt) ;
- à 1 minute près, départage par : moins de correspondances, puis temps réel plutôt qu'estimé ;
- `rank` classe les options de la meilleure à la moins bonne, les options impossibles en dernier.

### Suivi du trajet en cours

« Suivre ce trajet » fige l'itinéraire affiché : `TripTracker.start` enregistre, pour chaque train, son `journeyRef`
et ses heures prévues (`TrackedTrip`, fichier `files/tracked_trip.json`). À chaque rafraîchissement,
`TripTracker.track` (fonction pure) recalcule le trajet **sans chercher le prochain départ depuis maintenant** :

- **train déjà parti** : figé. Arrivée = temps réel à la gare de descente, sinon dernière valeur connue (un train
  parti n'est plus listé à sa gare de montée, un train arrivé disparaît de sa gare de descente) ;
- **train pas encore pris** : gardé tant qu'il reste valable (mêmes règles que le moteur). Il est remplacé par le
  premier train suivant (`TripChange`) s'il est supprimé, ne dessert plus la descente, ou si la correspondance est
  ratée (arrivée précédente arrondie + marge > départ) ;
- **pas de preuve, pas de changement** : sans les données de la gare de montée (réseau, premier calcul), les
  dernières valeurs sont gardées ;
- **rester à bord** : pas de marge de correspondance, le train reste le même ;
- **pas encore parti** : l'heure de départ suit le premier train (un train en retard laisse partir plus tard) ; elle
  est figée une fois l'heure passée ;
- « J'ai raté ce train » (`markMissed`) : un autre train est cherché à partir de maintenant ;
- **rattrapage** (« Déjà en route ? ») : un train parti n'étant plus listé à sa gare de montée, un trajet commencé
  sans avoir appuyé ne peut pas être retrouvé dans les données temps réel. Chaque calcul de l'accueil garde donc le
  prochain itinéraire de chaque option (`RecentDepartures.record`, `files/recent_departures.json`, 2 h, aucun appel en
  plus ; même premier train = version la plus récente ; un seul départ estimé par fréquence par option). Un départ
  passé depuis moins de 90 min, dont le trajet n'est pas terminé, peut être suivi (`TripTrackingController.resume`) :
  le calcul habituel retrouve le train parti à sa gare de descente ;
- la phase (`TripPhase` : pas parti, marche, correspondance, sur le quai, à bord, arrivé) se déduit de l'heure, sans
  localisation. Le suivi se termine 10 min après l'arrivée.

Coût : seules les gares encore utiles sont interrogées (gare de descente du train en cours, montée et descente des
suivants), toutes les 60 s dans les 5 min avant un départ ou une arrivée suivie d'une correspondance, toutes les
5 min sinon, aucun appel pendant la marche finale ; info
trafic des lignes restantes au démarrage puis toutes les 10 min.
- Démarrage : les données de l'accueil de moins de 60 s (gares et info trafic) servent au premier calcul, sans appel.
- Rafraîchissement manuel (accueil et suivi) : 30 s minimum entre deux appels ; en dessous, simple recalcul sans appel.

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

## Frontend 

### Écrans et navigation

Tant qu'aucune clé PRIM n'est enregistrée, l'application affiche l'**onboarding** (bienvenue, puis obtenir et coller
sa clé) à la place des écrans ci-dessous. Un menu burger donne accès à trois écrans : Prochains départs, Mes trajets,
Paramètres (clé API : voir sa fin, la remplacer, la supprimer).
```mermaid
flowchart LR
    O[Onboarding<br/>bienvenue, clé PRIM] -- clé vérifiée --> H
    P[Paramètres<br/>clé PRIM] -- Supprimer la clé --> O
    H -- menu --> P
    H[Prochains départs<br/>bascule Aller / Retour<br/>ou « Aucun trajet paramétré »] -- menu --> L[Mes trajets<br/>Aller et Retour,<br/>coût en appels par rafraîchissement]
    H -- Créer l'aller --> N
    L -- Créer l'aller / le retour --> N[Propositions Navitia<br/>départ, arrivée, heure]
    L -- Ajouter une option --> N
    L -- Créer à la main / Modifier --> E
    E[Éditeur d'option<br/>trains, marches, marges,<br/>vérification Navitia]
    N -- Enregistrer --> L
    E -- Enregistrer --> L
    H -- Suivre ce trajet --> T[Trajet en cours<br/>arrivée, étape en cours,<br/>changements, info trafic]
    T -- Voir les autres options --> H
    T -- Arrêter le suivi / arrivée --> H
```

**Trajet en cours** (« Suivre ce trajet », sur la carte « Partir à » et dans le détail de chaque option) : remplace
l'accueil tant que le suivi dure. Arrivée à jour et retard, phrase « où en suis-je », chronologie (étapes passées
grisées, étape en cours surlignée, heure prévue barrée si un train a changé), derniers changements de train, info
trafic des lignes restantes, boutons « J'ai raté ce train », « Arrêter le suivi », « Voir les autres options ».
Un **service au premier plan** (`TripTrackingService`, type `specialUse`) garde les rafraîchissements écran éteint et
affiche une notification permanente silencieuse (« Arrivée 18:45 · à l'heure »), plus une notification sonore à
chaque changement de train. La permission des notifications est demandée au premier suivi (Android 13+) ; refusée,
le suivi fonctionne dans l'application. Un suivi en cours reprend à la réouverture de l'application.

**Rattrapage** : dans le détail déplié d'une option (pas sur la carte « Partir à »), sous « Suivre ce trajet »,
« Déjà en route ? [Départ de HH:MM » démarre le suivi du dernier départ conseillé déjà passé ; « Autre départ » ouvre
la liste des départs récents (90 dernières minutes) s'il y en a plusieurs. 
**Rien n'est affiché si l'app n'avait rien calculé avant le départ.**

L'application gère **deux déplacements au plus : l'Aller et le Retour** (`JourneyRole`, porté par l'id `aller` /
`retour` ; format JSON inchangé). Créer un trajet d'un rôle déjà présent le remplace (`withJourney`).
« Ajouter une option » réutilise l'écran de propositions : les options dont l'enchaînement (ligne, montée, descente)
est déjà présent sont masquées (`RouteOption.signature`), et les lieux saisis complètent un trajet qui n'en avait pas.

**Éditeur d'option** (« Créer à la main », « Modifier ») : un train = une ligne, une gare de montée, une gare de
descente. Chaque train ajouté ou modifié est vérifié par 1 appel Navitia (`checkRide` : `journeys` limité à la ligne,
sans changement, entre les zones `stop_area`), qui fournit aussi la durée, les libellés et le filtre de direction.
La vérification se fait train par train : un calcul sur le trajet entier choisirait ses propres gares de
correspondance (ex. Saint-Leu-la-Forêt au lieu d'Épinay). Un train impossible bloque l'enregistrement ; changer une
marge ou une marche ne coûte aucun appel.

Tous les écrans partagent le même état des trajets (`JourneyStore`) : une marge modifiée dans « Mes trajets »
est enregistrée dans le fichier et recalculée sur l'écran principal, sans appel API si les gares n'ont pas changé.

Coût en appels :
- prochains passages : 1 appel par gare et par rafraîchissement (ex. 9 gares, soit environ 111 rafraîchissements
  par jour) ;
- Navitia : 1 appel par recherche de lieu ou de propositions, et 1 appel pour la liste des lignes à exclure
  (à la demande, une fois par écran). Changer un filtre ne coûte rien. Le quota restant est affiché pendant la création ;
- info trafic : 1 appel Navitia par ligne et par rafraîchissement (ex. 4 lignes, soit environ 250 rafraîchissements
  par jour : le quota des prochains passages reste le plus limitant).

### Info trafic

À chaque rafraîchissement, l'info trafic de chaque ligne du déplacement est lue (`line_reports` Navitia) puis filtrée
par `AlertFilter` (`:core`, fonction pure), pour ne montrer que ce qui concerne le trajet :

| Groupe | Contenu | Affichage                                                              |
|---|---|------------------------------------------------------------------------|
| Sur le trajet | En cours (ou qui commence dans 2 h), sur une section traversée par un train de l'option, ou à sa gare de montée / descente | Bandeau d'une ligne dans la carte de l'option (et de la recommandation) |
| Sur tes lignes | En cours, sur une ligne empruntée, sans preuve que le trajet est touché | Bouton « Info » sous la carte « Partir à »                             |
| Travaux à venir | Travaux des 7 prochains jours sur le trajet | Bouton « Travaux » sous la carte « Partir à »                          |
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
    U->>N: searchPlaces("Taverny")
    N->>API: GET places?q=Taverny
    API-->>N: lieux (gares, adresses, POI)
    U->>N: findOptions(départ, arrivée, lundi 8 h, lignes exclues)
    N->>API: GET journeys (horaire théorique, sans tracés)
    API-->>N: itinéraires
    N->>M: conversion
    M-->>U: TripProposal (RouteOption + horaires d'exemple)
    Note over U: personnalisation puis enregistrement<br/>via JourneyRepository
```

Règles de conversion (`NavitiaJourneyMapper`) :

| Navitia | Moteur de l'application  |
|---|--------------------------------------------------------------------------------------------|
| Code `netex_monomodal_stopplace` du `stop_point` (`monomodalStopPlace:480289`) | Arrêt `STIF:StopArea:SP:480289:` (gares, métro, tram, bus)                                 |
| `line:IDFM:C01737` | `STIF:Line::C01737:`                                                                       |
| Marche initiale / finale | `Walk`, arrondie à la minute supérieure                                                    |
| Section `public_transport` | `Ride`, `typicalRide` = durée de la section                                                |
| Marche de correspondance (`transfer`) | `transferMargin`, arrondie à la minute supérieure, 2 min minimum ; `stay_in` → 0           |
| Métro, tram, bus | `directionFilter` = direction sans la commune ; `fallbackHeadway` 5 / 8 / 15 min           |
| Itinéraire à pied seulement, section absurde (durée ≤ 0), arrêt sans zone d'arrêt | Écarté                                                                                     |
| Filtre « Sans trains / RER / métros / trams » | `forbidden_uris[]=physical_mode:LocalTrain` et `Train` / `RapidTransit` / `Metro` / `Tramway` |
| Ligne exclue (`STIF:Line::C01728:`) | `forbidden_uris[]=line:IDFM:C01728`                                                        |
| Même enchaînement (ligne, montée, descente) plusieurs fois | Un seul exemplaire                                                                         |

---
## Author
Enora SICRE - https://github.com/enorart