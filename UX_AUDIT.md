# Audit UX de Plan B

> Étude de l'existant du 22/11/2026 (session 19), avant le travail d'UX puis d'UI en vue de la publication.
> Aucune modification de code : ce document sert à choisir les lots à réaliser.

**Méthode** : lecture de tous les écrans Compose (`app/src/main/java/com/example/planb/`) et captures sur l'émulateur
(1080×2400, version debug, trajets de l'asset), en police normale puis à **200 %**. Grille : les principes donnés par
l'utilisatrice (onboarding, navigation, pouce, simplicité, chargement, cohérence, micro-interactions, responsive).

Non capturés à l'écran (lus dans le code seulement) : onboarding (il aurait fallu supprimer la clé), création d'un
trajet et éditeur d'option (appels Navitia), suivi (aucun suivi en cours).

**Gravité** : **P1** = gêne réelle ou risque d'erreur, à faire avant publication ; **P2** = améliore nettement le
confort ; **P3** = finition.

---

## Synthèse

L'app tient sa promesse dans l'usage quotidien : « Partir à HH:MM » est le premier élément lu. Les problèmes sont
ailleurs :

1. **Premier lancement trop long et sans repère** : clé PRIM puis création du trajet, environ 6 écrans avant le
   premier conseil, et on finit sur « Mes trajets » au lieu de l'accueil.
2. **Navigation cachée** (menu burger pour 3 écrans) et **actions loin du pouce** : tout est en haut ou en fin de
   défilement. Sur l'accueil, la moitié basse de l'écran est vide.
3. **Trop de mots techniques** : le coût en appels / quota apparaît sur presque tous les écrans.
4. **Peu de retours** : ni vibration, ni Snackbar, ni squelette de chargement.
5. **Casse en police agrandie** : mots coupés (« Recommandé / e », « M2 + RER / D »), colonnes écrasées par les
   boutons latéraux.

---

## 1. Parcours clés

### Premier lancement → premier conseil (P1)

1. Bienvenue (3 paragraphes) → « Commencer ».
2. Clé PRIM : 4 étapes en texte, départ vers un site externe, création de compte, retour, collage du jeton.
3. Accueil vide « Aucun trajet paramétré » → « Créer l'aller ».
4. Formulaire : départ (saisie, « Chercher », choix), arrivée (idem), heure, filtres, « Générer les propositions ».
5. Cocher des propositions → « Enregistrer N options ».
6. **Arrivée sur « Mes trajets »**, pas sur l'accueil (`MainActivity.kt:336`, `openRoot(Screen.Journeys)`) : il faut
   ouvrir ☰ → « Prochains départs » pour voir enfin « Partir à ». Le Retour se crée à part, depuis « Mes trajets ».

→ Recommandation : onboarding en 3 étapes avec progression (Bienvenue → Clé → Premier trajet), retour sur l'accueil
après le premier trajet, puis proposer « Créer le retour » (pré-rempli à l'inverse).

### Usage quotidien

Bon dans l'ensemble : bascule Aller / Retour, puis carte « Partir à » en tête. Défauts de hiérarchie et de densité
(section 4).

### Suivi d'un trajet

Les actions utiles en situation (« J'ai raté ce train », « J'ai pris le train d'avant ») sont **sous la chronologie**
(`tracking/TrackingScreen.kt:124-143`) : il faut faire défiler, souvent debout dans un train, d'une main.

---

## 2. Onboarding

| # | Constat | Où | Gravité | Recommandation |
|---|---|---|---|---|
| O1 | Pas de progression (2 pages sans indicateur), et la création du 1er trajet n'en fait pas partie | `onboarding/OnboardingScreen.kt` | P1 | 3 étapes visibles « 1 sur 3 » : Bienvenue → Clé → Premier trajet |
| O2 | Texte long, aucun visuel | `OnboardingScreen.kt:41-55` | P2 | Une phrase + une illustration simple (une carte « Partir à 08:12 » d'exemple) qui montre la promesse |
| O3 | Clé : 4 étapes en texte, saisie d'un jeton long | `preferences/ApiKeyForm.kt:46-53` | P1 | Bouton **« Coller »** (presse-papiers), étapes repliables (« Comment l'obtenir ? »), lien PRIM en bouton principal |
| O4 | Jargon : « Vérifier et enregistrer (1 appel) », « Clé API (jeton PRIM) » | `ApiKeyForm.kt:76` | P2 | « Valider ma clé » ; le coût en appels n'a rien à faire ici |
| O5 | Impossible d'explorer sans clé (principe « passer / explorer ») | `MainActivity.kt:78` | P3 | Contrainte forte (aucun appel sans clé). Option : aperçu statique de l'accueil. À décider, pas indispensable |
| O6 | « ← Retour » en texte, en bas de page | `OnboardingScreen.kt:59` | P3 | Retour système / flèche de la barre du haut |

## 3. Navigation et zone du pouce

| # | Constat | Où | Gravité | Recommandation |
|---|---|---|---|---|
| N1 | Menu burger (tiroir caché) pour seulement 3 écrans (capture 03) | `MainActivity.kt:151` | P1 | **Barre de navigation en bas** (`NavigationBar` M3) : Départs · Trajets · Paramètres. Le suivi reste dans l'onglet Départs |
| N2 | ☰ et ← sont des caractères dans des `TextButton` | `MainActivity.kt:186-188` | P1 | Vraies icônes Material, avec description d'accessibilité |
| N3 | Après création d'un trajet, on atterrit dans « Mes trajets » | `MainActivity.kt:336` | P1 | Revenir d'où l'on vient (l'accueil au premier trajet) |
| N4 | Accueil : bouton « Rafraîchir » en haut à gauche alors que tirer vers le bas existe ; moitié basse vide (capture 01) | `home/HomeScreen.kt:143` | P2 | Supprimer le bouton (tirer + heure des données suffit) ou le placer en bas |
| N5 | Actions principales en fin de défilement : « Enregistrer N options », « Enregistrer » (éditeur, widget) | `settings/NewJourneyScreen.kt:111`, `settings/OptionEditorScreen.kt:115`, `widget/WidgetConfigActivity.kt:206` | P1 | **Barre d'action fixe en bas** (`bottomBar` du `Scaffold`), toujours visible |
| N6 | Suivi : actions de situation sous la chronologie | `tracking/TrackingScreen.kt:124-143` | P1 | Barre fixe en bas avec l'action du moment ; chronologie au-dessus |
| N7 | « Arrêter le suivi » (irréversible) à côté de « Voir les autres options », même style, sans confirmation | `TrackingScreen.kt:141` | P1 | Séparer, et confirmer ou proposer « Annuler » |
| N8 | Mes trajets : ✕ juste à côté de « Modifier » ; « Supprimer le trajet » a le même style que « Ajouter une option » (capture 04) | `settings/JourneyListScreen.kt:138-146` | P2 | Actions destructives dans un menu ⋮ de la carte, couleur d'erreur ; ligne entière = Modifier (retirer le bouton doublon) |
| N9 | Cibles petites ou implicites : ▲/▼, « Afficher/Masquer » du champ clé, résultats de lieux et de gares (texte cliquable ~40 dp), erreur qu'on « touche pour fermer » | `HomeScreen.kt:294`, `ApiKeyForm.kt:71`, `NewJourneyScreen.kt:98,152`, `OptionEditorScreen.kt:240` | P2 | 48 dp minimum (`ListItem` pour les résultats), icône œil, ✕ visible sur les erreurs |
| N10 | Détail d'une option : « Suivre ce trajet » tout en bas du détail déplié, hors écran (capture 02) | `HomeScreen.kt:300` | P2 | Bouton en tête du détail, ou carte de l'option qui le porte directement |
| N11 | Réglages du widget : ni retour ni annuler dans la barre du haut | `WidgetConfigActivity.kt:123` | P3 | Flèche retour + « Enregistrer » en bas |

## 4. Simplicité, mots, hiérarchie

| # | Constat | Où | Gravité | Recommandation |
|---|---|---|---|---|
| S1 | Le **coût en appels** est partout : « 6 gares et 4 lignes (info trafic) interrogées… (quota 1 000 chacun) », « 2 gares à interroger » sous chaque option, « (1 appel) » dans les boutons, « ≈ 114 appels/jour » (captures 04, 05) | `settings/JourneyListScreen.kt:120,152`, `settings/OptionSummary.kt:59`, `NewJourneyScreen.kt:67`, `OptionEditorScreen.kt:99,215`, `ApiKeyForm.kt:76`, widgets | P1 | Bruit technique pour un utilisateur. Le regrouper dans Paramètres (« Utilisation de ta clé ») ; n'alerter que près du quota ou sur 429 |
| S2 | La recommandation est affichée deux fois : carte « Partir à » puis carte d'option « Recommandée » (capture 01) | `HomeScreen.kt` | P2 | Carte principale = recommandée ; dessous, « Autres options » |
| S3 | Ligne repliée d'une option : « Partir à 15:06 · arrivée 15:36 · 30 min », tout au même poids | `HomeScreen.kt` `OptionCard` | P2 | Départ en grand, arrivée et durée en secondaire ; lignes en pastilles |
| S4 | « en partie estimé » en orange sur **toutes** les cartes (métro toujours estimé au-delà de 10 min) : le signal ne distingue plus rien (capture 01) | `HomeScreen.kt:391-392` | P2 | Marquer seulement l'heure estimée (icône discrète « ~ »), garder la couleur pour un vrai risque |
| S5 | « Données de 15:06:26 » (secondes) | `HomeScreen.kt:145`, `TrackingScreen.kt:145` | P3 | « À jour il y a 2 min » |
| S6 | Libellés-paragraphes dans l'éditeur : fréquence de secours, marge de correspondance, durée habituelle | `OptionEditorScreen.kt:152-172` | P2 | Libellé court + aide « ? » ; réglages avancés repliés |
| S7 | Création : filtres et « Exclure des lignes précises » visibles d'emblée | `NewJourneyScreen.kt:81,190` | P2 | Repliés sous « Plus de critères » ; l'essentiel = départ, arrivée, heure |
| S8 | Recherche de lieu : bouton « Chercher » obligatoire (choix voulu pour le quota) ; lieu choisi signalé par un « ✓ » discret en texte d'aide | `NewJourneyScreen.kt` `PlaceInput` | P3 | Garder la recherche volontaire, mais rendre le lieu choisi évident (puce ou champ rempli avec une icône) |
| S9 | Info trafic : puces « ℹ️ (3) » / « 🚧 (1) », peu explicites | `home/AlertViews.kt:85` | P2 | « Infos lignes · 3 », « Travaux · 1 » avec icônes cohérentes |
| S10 | Erreurs de gares : liste de textes rouges au-dessus des cartes | `HomeScreen.kt:152`, `TrackingScreen.kt:104` | P2 | Un seul bandeau d'état (« 2 gares sans données · Réessayer ») |
| S11 | Résumé d'un widget sur 4 lignes (« Aller, puis Retour dès 13:00 · rafraîchissement 07:30–08:00, 16:55–18:00 · lun., mar., … ») (capture 05) | `widget/WidgetConfigFormat.kt` | P3 | Résumé court (« Aller/Retour auto · 2 plages, lun.–sam. ») |

## 5. Chargement

| # | Constat | Où | Gravité | Recommandation |
|---|---|---|---|---|
| L1 | « Chargement des trajets… », « Calcul en cours… », « Chargement des lignes / gares… » en texte | Accueil, Mes trajets, création, éditeur | P2 | **Squelettes** (blocs gris de la forme de la carte « Partir à », des cartes d'option, des puces, des résultats). Un `Modifier` maison, sans dépendance |
| L2 | Petit indicateur circulaire 24 dp à côté des boutons | `ApiKeyForm.kt`, `NewJourneyScreen.kt`, `OptionEditorScreen.kt` | P3 | Chargement dans le bouton lui-même (désactivé + indicateur interne) |
| L3 | Rafraîchir moins de 30 s après le précédent : simple recalcul, sans retour visible | `home/HomeViewModel.kt` | P3 | Message bref « Déjà à jour » |

## 6. Cohérence

| # | Constat | Où | Gravité | Recommandation |
|---|---|---|---|---|
| C1 | « Suivre ce trajet » : `Button` dans la recommandation, `OutlinedButton` dans l'option ; « Déjà en route » en `FilledTonalButton` | `HomeScreen.kt` | P2 | Règle unique : 1 action principale par écran (`Button`), secondaires (tonal / `OutlinedButton`), tertiaires (`TextButton`), destructives (couleur d'erreur) |
| C2 | « Annuler » tantôt `OutlinedButton`, tantôt `TextButton`, y compris dans un dialogue | `NewJourneyScreen.kt:258`, `OptionEditorScreen.kt`, `PreferencesScreen.kt` | P3 | Suivre C1 ; dialogues M3 = deux `TextButton` |
| C3 | Deux sélecteurs d'heure : `TimePicker` M3 (création) et `TimePickerDialog` système (widget) | `NewJourneyScreen.kt`, `WidgetConfigActivity.kt` | P3 | Un seul composant partagé |
| C4 | Couleurs en dur : vert `0xFF2E7D32` (4 fichiers), orange `0xFFEF6C00`, peu lisibles en thème sombre | `HomeScreen.kt:391`, `TrackingScreen.kt:178`, `ApiKeyForm.kt:31`, `OptionEditorScreen.kt:41` | P2 | Couleurs sémantiques (à l'heure / estimé / retard) dans le thème, clair et sombre. Prépare l'UI |
| C5 | Icônes = caractères et émojis (☰ ← ▲ ▼ ✕ ✓ ↻ ℹ️ 🚧) | partout | P2 | Un seul jeu d'icônes Material (lié à N2) |
| C6 | Même action, deux entrées : modifier une option = toucher la ligne **ou** « Modifier » | `JourneyListScreen.kt` | P3 | Une seule entrée par action |
| C7 | Textes en dur dans le code (aucun `strings.xml`) | toute l'app | P3 (technique) | À migrer si une autre langue est envisagée ; pas bloquant pour l'UX |

## 7. Retours et micro-interactions

| # | Constat | Où | Gravité | Recommandation |
|---|---|---|---|---|
| F1 | Aucune vibration | — | P2 | `LocalHapticFeedback` (sans dépendance) : début du suivi, clé validée, options enregistrées, rafraîchissement terminé |
| F2 | Aucune Snackbar : enregistrement silencieux (on change juste d'écran) ; suppressions par dialogue | Mes trajets, éditeur, création | P1 | Snackbar « Option enregistrée » ; suppression immédiate avec **« Annuler »** plutôt qu'un dialogue |
| F3 | Démarrer un suivi bascule l'écran sans transition | `MainActivity.kt` `HomeRoute` | P2 | Transition animée + vibration |
| F4 | Cartes cliquables via `Modifier.clickable` | `OptionCard`, `ProposalCard` | P3 | `Card(onClick = …)` M3 : état pressé et accessibilité gérés |

## 8. Responsive et accessibilité

Constaté à **200 %** (captures 06 et 07) :

| # | Constat | Où | Gravité | Recommandation |
|---|---|---|---|---|
| R1 | Accueil : « Recommandé / e » et « M2 + RER / D » coupés en plein mot, écrasés par l'étiquette « en partie estimé » à droite | `HomeScreen.kt` `OptionCard`, `StatusBadge` | P1 | Étiquette de statut sous le titre (pas à côté) ; titres sans colonne concurrente |
| R2 | Mes trajets : gares et résumé tassés dans une colonne étroite (« Saint-Lazare / → Saint-Denis / - Pleyel »), à cause de « Modifier » + ✕ à droite | `JourneyListScreen.kt:124-139` | P1 | Ligne entière cliquable, actions dans un menu ⋮ (lié à N8) |
| R3 | Rangées de boutons qui débordent : « Remplacer / Supprimer la clé », « Ajouter une option / Créer à la main », « Annuler / Valider et vérifier (1 appel) », « Déjà en route ? [Départ de 17:53] Autre départ », boutons du suivi | `PreferencesScreen.kt:61`, `JourneyListScreen.kt:143`, `OptionEditorScreen.kt:215`, `HomeScreen.kt:336`, `TrackingScreen.kt:140` | P1 | Empiler ou `FlowRow` ; re-tester à 200 % et en largeur 360 dp |
| R4 | Récapitulatif en 4 colonnes « Marche / Transport / Correspondance / Attente » | `HomeScreen.kt:410` | P2 | Grille 2×2 ou barre proportionnelle |
| R5 | Colonne d'heure fixe 52 dp dans la chronologie | `HomeScreen.kt:447` | P2 | Largeur selon le contenu |
| R6 | Orientation non verrouillée ; avec targetSdk 37, Android ignore de toute façon le verrouillage sur grand écran | manifeste | P3 | Concevoir pour le portrait, vérifier que le paysage reste utilisable |
| R7 | Statut transmis par la couleur seule ; ☰ lu comme un caractère par TalkBack | Accueil, suivi | P2 | Icône + texte ; descriptions d'accessibilité (lié à N2) |

---

## 9. Ce qui marche déjà (à garder)

- La promesse en tête de l'accueil : « Partir à 15:06 · via M2 + RER D · Arrivée 15:36 ».
- Tirer pour rafraîchir (accueil, suivi) ; bascule Aller / Retour en `SegmentedButton`.
- Détail replié par défaut, état conservé par option ; chronologie lisible (heure, couleur par type d'étape, Plan B).
- Feuilles du bas pour l'info trafic et le choix des trains.
- Confirmations pour la clé et les suppressions ; tutoiement cohérent.
- Carte « Ajoute Plan B à ton écran d'accueil » refermable.

## 10. Lots proposés (ordre recommandé)

1. **Navigation** : barre du bas, vraies icônes, retour après création (N1, N2, N3, C5, R7).
2. **Premier lancement** : onboarding en 3 étapes avec progression, bouton « Coller », premier trajet intégré,
   « Créer le retour » proposé (O1–O4, parcours 1).
3. **Zone du pouce** : barres d'action fixes en bas (création, éditeur, widget, suivi), actions destructives séparées
   (N5–N8, N10).
4. **Moins de mots** : coût en appels regroupé dans Paramètres, recommandation non dupliquée, hiérarchie des cartes,
   statut « estimé » discret, critères et réglages avancés repliés (S1–S11).
5. **Retours** : Snackbars avec « Annuler », vibrations, transitions (F1–F4).
6. **Chargement** : squelettes (L1–L3).
7. **Cohérence et responsive** : règle des boutons, composants partagés, couleurs sémantiques, tests à 200 %
   (C1–C4, R1–R5).

**Dépendances** : seule une bibliothèque d'icônes (`androidx.compose.material:material-icons-core`) serait à
justifier ; haptique, squelettes, Snackbar et `NavigationBar` sont déjà dans Compose / Material 3. Toute nouvelle
bibliothèque se vérifie aussi en release (leçon de la session 18).
