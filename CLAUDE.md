# Plan B — contexte projet

> Fichier de contexte pour Claude Code.
> Les points marqués **[À VÉRIFIER]** sont des hypothèses à confirmer sur des données réelles
> avant de construire dessus.

## 1. Vision

App Android personnelle (publication Play Store envisageable plus tard) qui répond à la question
**« quel trajet je prends, et quand dois-je partir ? »** pour un déplacement récurrent A → B
en transports en commun d'Île-de-France.

L'utilisateur définit plusieurs **options** de trajet pour un même déplacement (ex. domicile → travail
via RER D, ou via RER C + métro 14…). L'app combine les **prochains passages en temps réel**
(API PRIM d'Île-de-France Mobilités) pour calculer, pour chaque option, l'heure d'arrivée
réellement atteignable, et recommande la meilleure avec l'heure de départ associée.

Ce n'est PAS un afficheur de prochains passages (l'app IDFM le fait déjà).
La valeur est dans la **comparaison d'options personnelles** et le conseil **« pars à HH:MM »**.

## 2. Périmètre de la v1 (actuelle)

Inclus :
- Modèle de données générique : déplacement → options → segments.
- Trajets stockés localement (fichier JSON versionné), exprimés dans le modèle générique
  (aucune logique spécifique à un trajet dans le moteur).
- Client API PRIM « Prochains passages — requête unitaire » (stop-monitoring).
- Moteur de calcul d'itinéraires (enchaînement des segments, choix de la meilleure option).
- Écran principal « Prochains départs » : choix du déplacement, bouton « Rafraîchir », options avec heure
  de départ conseillée, arrivée, détail par segment ; « Aucun trajet paramétré » s'il n'y en a pas.
- Onglet « Trajets » (barre de navigation du bas : Départs, Trajets, Paramètres) : **deux déplacements au plus, Aller et Retour** (`JourneyRole`, id `aller` /
  `retour`, créés via `withJourney` ; pas de migration des données de dev), création (départ → arrivée →
  filtres « sans trains / RER / métros / trams » et lignes exclues → propositions Navitia, aucune cochée d'office
  → choix des options), « Ajouter une option » (options déjà présentes masquées, par
  `RouteOption.signature`), coût en appels par rafraîchissement (affiché seulement dans Paramètres → « Utilisation de ta clé »), réglage des marches / marges / fréquence.
  Navigation sans bibliothèque (`AppNavigator`).
- **Suivi du trajet en cours** (demande de l'utilisatrice du 15/11/2026) : « Suivre ce trajet » fige l'itinéraire
  choisi (trains par `journeyRef`) et l'écran « Trajet en cours » le tient à jour jusqu'à l'arrivée (retards,
  correspondances, train supprimé → train suivant de la même option ; « J'ai raté ce train » ; « J'ai pris le train
  d'avant » pour une correspondance plus rapide que la marge, trains suivants avancés en chaîne). Moteur pur
  `TripTracker` (`:core`), état partagé
  `TripTrackingController` (`:app`), enregistré dans `files/tracked_trip.json`. Seul **service au premier plan**
  autorisé : `TripTrackingService` (type `specialUse`, notification « Trajet en cours »), le temps d'un suivi.
  **Rattrapage** (« Déjà en route ? », dans le détail de chaque option, jamais sur la carte « Partir à ») : chaque
  conseil de l'accueil est gardé 2 h (`RecentDepartures`, `files/recent_departures.json`, aucun appel en plus) ; un
  départ passé depuis moins de 90 min peut être suivi. Sans historique, pas de bouton.
- **Widget d'écran d'accueil (v2, demande du 21/11/2026)** : Jetpack Glance (`androidx.glance:glance-appwidget`,
  dépendance justifiée : 3 tailles, liste d'options, couleurs Material You), paquet `app/.../widget/`. Plusieurs
  widgets possibles, chacun avec ses réglages facultatifs (`WidgetConfig`, `files/widgets.json`, exclu des
  sauvegardes) : Aller / Retour / Automatique (bascule réglable, 13:00 par défaut), rafraîchissement manuel ou
  automatique (1 à 2 plages, jours activables un par un, toutes les 5 / 10 / 15 min, coût affiché en appels par jour,
  sans référence au quota). Réveils : `AlarmManager` **inexact** (`setAndAllowWhileIdle`, jamais
  `SCHEDULE_EXACT_ALARM`), reprogrammés au démarrage (`RECEIVE_BOOT_COMPLETED`). Pendant un suivi, les widgets
  affichent le trajet suivi, sans appel. Calcul partagé avec l'accueil (`DepartureAdvisor`) et dernières données
  partagées (`LatestData`, moins de 60 s réutilisées par l'accueil, le widget et le suivi).

Exclus de la v1 (ne pas implémenter sans demande explicite) :
- WorkManager (sauf celui utilisé en interne par Glance), AlarmManager hors réveils des widgets, autre service au
  premier plan que celui du suivi.
- Room (le stockage reste un fichier JSON versionné, `FileJourneyRepository`).
- Bus (exclus des propositions Navitia pour l'instant).
- Éditeur de segments (fait, session 10) : option créée à la main ou modifiée (`OptionEditorViewModel`), chaque train
  vérifié par 1 appel Navitia (`checkRide` : une ligne, `max_nb_transfers=0`, zones `stop_area`), enregistrement
  bloqué si un train est impossible. Prochaines pistes dans `PROGRESS.md`.
- Geofencing, serveur intermédiaire.
- Navitia sert à configurer les options (`NavitiaClient`, `TripSearchSource`) et à l'**info trafic** : à chaque
  « Rafraîchir », 1 appel `lines/{id}/line_reports` par ligne du déplacement (`DisruptionsSource`, choix de
  l'utilisatrice du 14/11/2026, sans cache). Filtrage pur dans `AlertFilter` : ascenseurs toujours masqués, actuelles
  sur le trajet (bandeau dans l'option), « sur tes lignes » (pertinence non prouvée, replié), travaux à 7 jours sur le
  trajet (replié). Le parcours d'un train est connu par `Ride.via` (zones Navitia ordonnées, `journeys` avec `depth=2`).
  Lignes et gares par ligne gardées en mémoire pour la session (`CachingTripSearch`).

## 3. Stack technique

- **Langage** : Kotlin. **Build** : Gradle Kotlin DSL + version catalog (`gradle/libs.versions.toml`).
- **UI** : Jetpack Compose + Material 3 (écran principal « Prochains départs » et écrans de configuration).
- **Asynchrone** : Kotlin Coroutines / Flow.
- **Réseau** : Ktor Client (moteur OkHttp) + `kotlinx.serialization` (JSON).
- **Dates** : `java.time` (`Instant`, `Duration`, `ZonedDateTime`, zone `Europe/Paris`).
  Le temps courant est toujours injecté via `java.time.Clock` (jamais `Instant.now()` en dur dans le moteur).
- **Injection de dépendances** : manuelle (un objet `AppContainer`). Pas de Hilt en v1.
- **Tests** : JUnit 5 (ou JUnit 4 si plus simple côté Android), `kotlinx-coroutines-test`.
- **minSdk 26**, targetSdk / compileSdk : dernière version stable.

## 4. Architecture et modules

```
:core   (module Kotlin/JVM pur — AUCUNE dépendance Android)
         model/      Journey, RouteOption, Segment, Visit, résultats de calcul
         engine/     RoutePlanner (moteur d'enchaînement), sélection de la meilleure option,
                     TripTracker (suivi d'un trajet commencé), AlertFilter
         source/     interfaces PassagesSource, DisruptionsSource, TrackedTripRepository
         config/     JourneyConfigCodec (JSON versionné), FileJourneyRepository (stockage local)
:prim   (module Kotlin/JVM pur)
         PrimClient (Ktor), DTO SIRI Lite, mapping DTO → model de :core
         implémente PassagesSource
         NavitiaClient + NavitiaJourneyMapper (itinéraire → RouteOption), implémente TripSearchSource
:app    (module Android)
         AppContainer, écrans Compose (home/ : Prochains départs, settings/ : Mes trajets,
         preferences/ : Paramètres et clé API chiffrée, onboarding/ : premier lancement,
         tracking/ : Trajet en cours, service au premier plan et notifications), ViewModels
```

Règles :
- Le moteur (`:core`) est une **fonction pure** : entrée = config + instantané des passages + `now`,
  sortie = résultats. Aucun appel réseau dans le moteur.
- `:core` et `:prim` doivent compiler et se tester sans émulateur (`./gradlew :core:test :prim:test`).
- Interroger les API **par arrêt, pas par option** : collecter l'ensemble des arrêts nécessaires
  au déplacement actif, dédoublonner, un appel par arrêt (en parallèle), puis lancer le moteur.
- « Rafraîchir » ne concerne **que le déplacement affiché**. En changeant de déplacement, l'instantané est réutilisé
  s'il a moins de 60 s et couvre toutes ses gares (`PassagesSnapshot.canServe`) ; sinon ce déplacement est
  rafraîchi. Aucun rafraîchissement en arrière-plan, **sauf pendant un suivi et dans les plages automatiques des
  widgets posés** (aucun widget posé = aucun réveil ; gares dédoublonnées entre widgets) : pour le suivi, seules les
  gares et lignes encore
  utiles au trajet suivi (`TripTracker.remainingStopRefs` / `remainingLineRefs`), toutes les 60 s dans les 5 min qui
  précèdent un départ ou une correspondance, 5 min sinon ; info trafic toutes les 10 min. Démarrage du suivi : données
  de l'accueil de moins de 60 s réutilisées. Rafraîchissement manuel (accueil, suivi, ↻ du widget) : 10 s minimum entre deux
  appels (anti-rebond, simple recalcul en dessous ; seulement après des données reçues avec succès : après un échec,
  nouvel appel immédiat).

## 5. Modèle de données (esquisse)

```kotlin
data class Journey(            // un déplacement : "Aller", "Retour"
    val id: String,
    val name: String,
    val options: List<RouteOption>,
)

data class RouteOption(
    val id: String,
    val name: String,          // ex. "H + RER D"
    val segments: List<Segment>,
)

sealed interface Segment {
    data class Walk(val duration: Duration, val label: String) : Segment

    data class Ride(
        val lineRef: String,           // identifiant ligne PRIM
        val lineLabel: String,         // "H", "RER D", "M14"
        val boardStopRef: String,      // MonitoringRef de l'arrêt de montée
        val alightStopRef: String,     // MonitoringRef de l'arrêt de descente
        val boardLabel: String,
        val alightLabel: String,
        val typicalRide: Duration,     // durée théorique, utilisée en repli si l'arrivée n'est pas trouvée
        val transferMargin: Duration,  // marge avant CE segment si on arrive d'un autre Ride (correspondance)
        val directionFilter: String? = null, // filtre optionnel sur la destination / direction
    ) : Segment
}

data class Visit(                     // un passage à un arrêt, issu de l'API
    val stopRef: String,
    val lineRef: String,
    val journeyRef: String?,          // DatedVehicleJourneyRef
    val destinationName: String?,
    val aimedDeparture: Instant?,
    val expectedDeparture: Instant?,
    val aimedArrival: Instant?,
    val expectedArrival: Instant?,
    val cancelled: Boolean,
)
```

Résultat du calcul (par option) : statut (OK / dégradé / impossible), heure de départ du domicile
(ou du point A), heure d'arrivée estimée, détail par segment (train pris, attente, si l'arrivée vient
du temps réel ou du repli `typicalRide`), et les raisons d'échec éventuelles.

## 6. Algorithme du moteur

Pour une option et un instant de départ `t0` :

1. `t = t0`.
2. Pour chaque segment, dans l'ordre :
    - **Walk** : `t += duration`.
    - **Ride** :
        - si le segment précédent est un Ride, `t += transferMargin` ;
        - prendre le premier `Visit` à `boardStopRef` sur `lineRef` avec départ (expected, sinon aimed)
          `>= t`, non annulé, et qui **dessert `alightStopRef`** ;
        - heure d'arrivée = passage du **même véhicule** à `alightStopRef` (rapprochement par `journeyRef`) ;
          à défaut, `départ + typicalRide` (résultat marqué « estimé ») ;
        - `t = heure d'arrivée`.
3. Heure d'arrivée finale = `t`.

« Quand partir » : le départ conseillé est le dernier instant `t0` qui permet d'attraper le même premier
train, c.-à-d. `départ du 1er Ride − somme des Walk qui le précèdent`.
Pour proposer plusieurs choix, calculer pour chaque option les **K premiers départs possibles**
du premier Ride (K = 3 par défaut) et produire une liste (partir à / arriver à).

Sélection : parmi les candidats dont l'heure de départ conseillée est `>= now`, la meilleure option est
celle d'arrivée la plus tôt. En cas d'égalité (± 1 min), préférer le moins de correspondances.

Cas à gérer explicitement : train annulé, aucun passage disponible (données absentes ou fin de service),
train qui ne dessert pas l'arrêt de descente (missions Transilien), horizon temps réel dépassé.

## 7. API PRIM — notes

- Authentification : en-tête HTTP `apikey: <clé>`. Activer `Accept-Encoding: gzip`.
- Requête unitaire (stop-monitoring) :
  `GET https://prim.iledefrance-mobilites.fr/marketplace/stop-monitoring?MonitoringRef=<id>`
  (paramètre optionnel `LineRef`). Format SIRI Lite en JSON. **Quota mesuré : 1 000 requêtes/jour** (en-têtes `x-ratelimit-limit-day` / `x-ratelimit-remaining-day`, 07/11/2026).
  Chaque rafraîchissement coûte 1 appel par arrêt : ~110 rafraîchissements/jour pour 9 gares. Économiser les appels.
  Code 429 = quota atteint.
- **Gares SNCF (Transilien H, RER C, RER D)** : depuis le 13/03/2025, les prochains passages SNCF
  ne sont disponibles que par **zone d'arrêt (ZdA)**, trouvable dans le référentiel des arrêts IDFM.
  Format : `STIF:StopArea:SP:<id>:` (**vérifié** 07/11/2026 ; les StopPoint `Q:` des quais SNCF renvoient 0 passage).
  Identifiants trouvés via le jeu de données `zones-d-arrets` (type `railStation`) de data.iledefrance-mobilites.fr.
  Métro et autres : format `STIF:StopPoint:Q:<id>:` **[À VÉRIFIER]**.
- Identifiants de lignes : format `STIF:Line::C0xxxx:` (vérifié : H = `C01737`, RER D = `C01728`).
- Structure de réponse (indicative **[À VÉRIFIER]**) :
  `Siri.ServiceDelivery.StopMonitoringDelivery[].MonitoredStopVisit[].MonitoredVehicleJourney`
  avec `LineRef`, `DestinationName`, `FramedVehicleJourneyRef.DatedVehicleJourneyRef`, `MonitoredCall`
  (`ExpectedDepartureTime`, `AimedDepartureTime`, `ExpectedArrivalTime`, `DepartureStatus`…).
  Beaucoup de champs texte sont enveloppés dans `{"value": "..."}` ou des tableaux.
  Parser de façon **tolérante** (`ignoreUnknownKeys = true`, champs nullables).
- Les horodatages sont en ISO-8601 (souvent UTC) : toujours convertir en `Instant`.
- **Hypothèse critique — VÉRIFIÉE le 07/11/2026** (une ligne H et une ligne RER D, chacune entre deux de ses gares) :
  le `DatedVehicleJourneyRef` d'un même train est identique dans les réponses de deux gares différentes.
  Le sens se déduit du rapprochement (arrivée à la descente postérieure au départ de la montée).
  **Exception constatée le 05/12/2026 : M13** (Saint-Lazare → Porte de Saint-Ouen) : numéros différents d'une gare à
  l'autre pour le même train (« 170.A » / « 177.A »). Règle du moteur (`LineDepartures.refsComparable`) : si aucun
  numéro de la ligne n'est commun aux deux gares, le train est accepté via le filtre de direction et son arrivée lue à la
  descente par l'heure (±2 min autour de départ + durée habituelle), sinon estimée. Filtre de direction comparé sans
  casse, accents, espaces ni ponctuation (« Saint-Denis - Université » = « Saint-Denis-Université »).
  L'API renvoie parfois des doublons exacts d'un même passage (dédoublonnés au parsing). Si ce n'est pas le cas, rapprocher par
  numéro de train / nom de mission, ou envisager l'API « requête ligne » (estimated-timetable par `LineRef`)
  qui donne tous les arrêts d'une circulation en une réponse.
- Ne PAS utiliser la « requête globale » (quota très faible, réponse énorme).
- **Navitia (calculateur d'itinéraires)** : `https://prim.iledefrance-mobilites.fr/marketplace/v2/navitia/`, même
  en-tête `apikey`, **quota séparé de 1 000 requêtes/jour**. Utile pour la configuration des options (étapes 2-3),
  pas pour le rafraîchissement temps réel. Correspondance des identifiants Navitia → SIRI (vérifiée) :
  le code `netex_monomodal_stopplace` (`monomodalStopPlace:N`) de chaque `stop_point` → `STIF:StopArea:SP:N:`,
  pour tous les modes (gares, quais de métro, tram, bus) ; `line:IDFM:C0xxxx` → `STIF:Line::C0xxxx:`.
  Attention : `stop_area:IDFM:N` de Navitia est une zone de correspondance (zdcid), pas une zone d'arrêt.
  Implémenté dans `:prim` (`NavitiaClient`, `NavitiaJourneyMapper`) ; fixtures dans `fixtures/navitia/`.

- **Signalétique (logos des lignes)** : `GET https://prim.iledefrance-mobilites.fr/marketplace/ilico/getIcon/sprite`
  (**vérifié** 05/12/2026 ; les chemins de la documentation `/icons/sprite` et `/getSprite` renvoient 404), même en-tête
  `apikey`, **quota de getIcon : 50 appels/jour**. `getAll=true&transportMode=metro,tram,train,rer,cable` (sans bus) :
  46 lignes, 57 Ko. `lastUpdate` au format **`DDMMYYYY`** (la doc dit ISO 8601 : 400) = seulement les logos modifiés.
  SVG : un `<symbol id="line:IDFM:C0xxxx">` par ligne (indice seul). Implémenté dans `:prim` (`IlicoClient`,
  `SpriteParser`) ; cache `files/line_visuals.json` (`LineVisualsUpdater` : tout au premier appel, puis 1 appel
  incrémental par semaine au plus ; couleurs et familles par Navitia `lines`, 1 appel par mois), exclu des sauvegardes.
  Fixtures dans `fixtures/ilico/`.

## 8. Clé API

- **Chaque utilisateur saisit sa propre clé** (compte gratuit PRIM → « Mes jetons d'authentification » → « Générer un
  jeton ») : onboarding au premier lancement (affiché tant qu'aucune clé n'est enregistrée), puis onglet « Paramètres »
  (remplacer, supprimer). La clé est testée avant d'être enregistrée (`PrimClient.checkKey`, 1 appel stop-monitoring).
- Stockage : `KeystoreApiKeyStore`, chiffrée AES-GCM avec une clé de l'Android Keystore, dans
  `shared_prefs/prim_key.xml`, **exclu des sauvegardes** Google et des transferts (`res/xml/data_extraction_rules.xml`,
  `backup_rules.xml`). Jamais dans l'APK (plus de `BuildConfig`), ni dans les logs ou messages d'erreur.
- Aucune requête sans clé : `primGet` lève `PrimException(PrimError.MISSING_KEY)` avant toute connexion (`ApiKeyProvider`, relu à
  chaque appel).
- `local.properties` (`prim.apiKey=...`) ne sert plus qu'aux scripts du développeur (fixtures, saisie de la clé sur
  l'émulateur via `adb shell input text`, depuis une variable shell jamais affichée). Il ne doit **jamais** être commité.
- Ne jamais écrire la clé dans le code, les tests, les fixtures ou les logs.
- Clé de **signature** release (`.jks`) : hors du dépôt, chemin et mots de passe dans `local.properties`
  (`release.storeFile`, `release.storePassword`, `release.keyAlias`, `release.keyPassword`). Jamais commitée.

## 9. Trajets de l'utilisateur

**Aucun trajet n'est écrit en dur dans le code.** Les déplacements sont lus depuis le stockage local
(`files/journeys.json`, format `JourneyConfigCodec`). Au premier lancement :
- version **debug** : initialisation avec l'asset `app/src/debug/assets/default_journeys.json` (trajets du développeur),
  **ignoré par git** (données personnelles, jamais publié ; retiré de tout l'historique le 14/12/2026) ; absent, la debug démarre vide comme la release
  (`DefaultJourneys.load` renvoie une liste vide) ;
- version **release** : aucun trajet ; l'utilisateur les crée via l'onglet « Trajets ».
Pour modifier les trajets de debug : éditer `default_journeys.json` (puis effacer les données de l'app pour
réinitialiser), ou directement `files/journeys.json` sur l'appareil. Trajets du développeur (dans l'asset) :

```
Aller :
  A. marche → H (gare de départ → gare X) → RER D (→ gare Y) → marche
  B. marche → H → RER C → métro 14 → marche
  C. marche → H → changement de train H → marche
Retour : options équivalentes en sens inverse, avec leurs PROPRES temps de marche et
         marges de correspondance (pas forcément symétriques). La ligne H y est le dernier segment.
```

## 10. Tests

- Avant d'écrire le parsing, enregistrer de **vraies réponses** de l'API comme fixtures JSON
  (`:prim/src/test/resources/fixtures/`), clé retirée.
- `:prim` : tests de parsing sur ces fixtures.
- Le dépôt est **public** : enregistrer les fixtures Navitia (`journeys`, `places`) depuis des **lieux publics** (gares,
  places, monuments), jamais depuis le domicile, le travail ou une adresse précise de l'utilisatrice ; relire une
  fixture (libellés `address`, coordonnées, tracés `geojson`) avant de la proposer au commit.
- `:core` : tests du moteur avec un `FakePassagesSource` / des listes de `Visit` construites à la main
  et un `Clock` fixe. Couvrir : cas nominal, correspondance ratée de peu (marge), train annulé,
  train ne desservant pas l'arrêt de descente, absence de données, repli `typicalRide`, égalité entre options.

## 11. Commandes

```
./gradlew :core:test :prim:test     # tests rapides, sans émulateur
./gradlew :app:assembleDebug        # build de l'app
./gradlew :app:installDebug         # installation sur le téléphone connecté (fr.enorart.planb.debug)
./gradlew :app:installRelease       # version release signée (fr.enorart.planb), voir README
```

## 12. Conventions

- Code et identifiants en anglais ; textes affichés et commentaires métier en français.
- Petits commits, un sujet par commit.
- **Git : user fait lui-même les commits et les branches.** Claude Code ne lance jamais `git commit`,
  `git switch -c`, `git checkout -b`, `git branch`, `git push`, ni aucune commande qui modifie l'historique ou les
  branches, même si un plan validé prévoit « un commit par étape ». Il laisse les modifications dans la copie de
  travail et peut proposer des messages de commit.
- Ne pas ajouter de dépendance sans justification.
- **Dépôt public** (`github.com/enorart/PlanB`, historique réécrit le 14/12/2026 pour retirer les données
  personnelles, puis rendu public) : jamais d'adresse précise, de coordonnées d'adresse, de trajet personnel ni d'e-mail personnel dans le
  code, les tests, les fixtures, la documentation ou les messages de commit ; le nom de la ville peut apparaître.
  Commits signés avec l'adresse GitHub masquée (`…@users.noreply.github.com`).
- **Site** (`site/`, ex. `site/confidentialite/` = politique de confidentialité) publié sur GitHub Pages
  (`https://enorart.github.io/PlanB/`) par `.github/workflows/pages.yml`, à chaque push sur `main` qui touche `site/`
  ou l'icône (copiée depuis `docs/brand/` à la publication). Mêmes couleurs que le design system, police du système
  (aucune ressource tierce : pas de Google Fonts).
- Toute ambiguïté sur les données PRIM : inspecter une vraie réponse plutôt que deviner.

## 13. Feuille de route

- v0 : premier appel stop-monitoring sur une gare, réponse affichée. *(validation de l'accès)*
- **v1 : modèle + moteur + trajets paramétrables (Navitia) + écrans.** Fait, en usage réel.
  (reste : fixture de semaine, usage réel ; prochaines étapes détaillées dans `PROGRESS.md`, « Feuille de route » :
  tests et bugs, petites améliorations, widget et rafraîchissement automatique, peaufinage, publication Play Store)
- **v2 : widget (Glance, 3 tailles, `Chronometer` en décompte), plages horaires (AlarmManager inexact), données
  partagées entre accueil, widget et suivi.** ← en cours (voir `PROGRESS.md`).
- v3 : usage réel quelques semaines avec journalisation (recommandation vs arrivée réelle), ajustement des marges.
- v4 : configuration par l'utilisateur (Room, assistant basé sur le calculateur PRIM), serveur intermédiaire
  avec cache, publication Play Store.

## Design system

- Toute l'interface suit `docs/design-system.md`. Le code du thème et des composants est dans
  le module `:designsystem` (`PlanBTheme`, `PlanBTheme.colors/typography/shapes/spacing`).
- Pour toute tâche d'interface, utilise le skill `planb-ui` (`.claude/skills/planb-ui/`).
- Interdit dans `:app` : couleurs, tailles de police, rayons ou espacements écrits en dur.
  Un besoin non couvert = un nouveau jeton dans `:designsystem` + mise à jour de la doc.
- Les logos sont des VectorDrawable générés : `designsystem/src/main/res/drawable/planb_*.xml`
  et `app/src/main/res/drawable/ic_launcher_*.xml`. Ne pas les retoucher à la main ;
  les sources sont dans `docs/brand/`.