# Design system Plan B

Référence unique pour toute l'interface de Plan B. Le code est dans le module `:designsystem` ;
ce document explique les règles. **Si le code et ce document divergent, corriger les deux.**

## 1. Principes

1. **Une décision par écran.** L'écran répond à « quel trajet, et quand partir ? ». L'heure de départ
   est l'élément le plus grand ; tout le reste lui est subordonné.
2. **Le nom de l'app est la fonction.** « Plan B » désigne l'horaire de secours de chaque segment.
   L'orange est réservé au plan B et à l'action principale : ne pas l'utiliser pour décorer.
3. **Les couleurs de lignes sont sacrées.** Les pictos de lignes gardent les couleurs officielles IDFM,
   dans tous les thèmes. Le thème ne les modifie jamais.
4. **Clair = Signal, sombre = Quai.** Mêmes rôles, valeurs différentes. Un écran s'écrit une fois.
   Le thème suit le choix de Paramètres → « Thème » (Clair, Sombre, Système par défaut ; `ThemeMode`, passé à
   `PlanBTheme(darkTheme = …)`). Les widgets suivent toujours le téléphone (`values-night`).
5. **Lisible en mouvement.** Contraste ≥ 4,5:1 pour le texte, zones tactiles ≥ 44 dp, chiffres à chasse fixe.

## 2. Utilisation

```kotlin
// Une seule fois, à la racine (MainActivity)
setContent { PlanBTheme { AppNavHost() } }

// Dans un écran
Text("Partir à 22:20", style = PlanBTheme.typography.heroTime, color = PlanBTheme.colors.onHero)
Column(Modifier.padding(horizontal = PlanBTheme.spacing.screen)) { … }
```

**Interdit dans le code d'écran :** `Color(0x…)`, `Color.Red`…, des tailles de police en `sp` écrites
à la main, des rayons d'angle ou des espacements inventés, `MaterialTheme.colorScheme.xxx` quand un
rôle Plan B existe. Si un besoin n'est pas couvert, **ajouter un jeton** dans `:designsystem` (et dans
ce document), puis l'utiliser.

## 3. Couleurs — rôles (`PlanBTheme.colors`)

| Rôle | Usage | Clair (Signal) | Sombre (Quai) |
|---|---|---|---|
| `background` | fond d'écran | `#F3F4F9` | `#0E1230` |
| `surface` | cartes d'options, barre de navigation | `#FFFFFF` | `#171C42` |
| `surfaceMuted` | piste du sélecteur Aller / Retour | `#E4E7F3` | `#1A2048` |
| `onSurface` | texte principal | `#151935` | `#EEF0FA` |
| `onSurfaceMuted` | texte secondaire | `#555B7A` | `#A3A9CC` |
| `outline` / `outlineSoft` | bord des chips / bord des cartes | `#DADDEA` / `#E3E5EF` | `#343C78` / `#262D60` |
| `hero` / `onHero` / `onHeroMuted` | carte « meilleur trajet » | `#3B4FD8` / blanc / `#D9DEFF` | `#FF6B35` / `#141833` / `#3A1E10` |
| `action` / `onAction` | bouton principal (« Suivre ce trajet ») | `#FF6B35` / `#151935` | `#141833` / blanc |
| `tonal` / `onTonal` | bouton secondaire (« Rafraîchir »), onglet actif | `#E2E6FB` / `#2A3AB8` | `#252D63` / `#EEF0FA` |
| `link` | liens texte, boutons texte | `#2A3AB8` | `#9FAAFF` (pervenche, jamais orange) |
| `segmentSelected` / `onSegmentSelected` | segment choisi (Aller) | blanc / `#2A3AB8` | `#FF6B35` / `#141833` |
| `planBBadge` / `onPlanBBadge` | badge « Plan B » | `#ECEEFB` / `#1D2770` | `#262E66` / blanc |
| `onTime` / `onTimeContainer` | « à l'heure » | `#14703C` / `#E3F6EA` | `#5BD48C` / `#141833` |
| `late` / `lateContainer` | « 3 min de retard » | `#9A4A00` / `#FFE9D9` | `#FFB870` / `#141833` |
| `warning` | icône info trafic | `#E4521C` | `#FF9A6E` |
| `warningContainer` / `onWarningContainer` | bandeau de perturbation (hors interruption) | `#FFE9D9` / `#6B3300` | `#4A2810` / `#FFDCC2` |
| `danger` / `onDanger` | erreur, suppression, « impossible » | `#BA1A1A` / blanc | `#FFB4AB` / `#690005` |
| `dangerContainer` / `onDangerContainer` | bandeau d'erreur | `#FFDAD6` / `#410002` | `#93000A` / `#FFDAD6` |
| `walk` / `transfer` / `arrival` | chronologie : marche, correspondance, arrivée | `#9AA0BD` / `#2A3AB8` / `#FF6B35` | `#5C648F` / `#9FAAFF` / `#FF6B35` |

### Composants Material 3

`PlanBTheme` fournit aussi un `ColorScheme` Material 3 **entièrement** dérivé de ces rôles (aucune valeur
Material par défaut, aucune couleur dynamique du téléphone), pour les composants standards (boutons, champs,
dialogues, interrupteurs, barre de navigation…) :

| Rôle Material | Rôle Plan B | Remarque |
|---|---|---|
| `primary` / `onPrimary` | `hero` / `onHero` en clair ; pervenche `#9FAAFF` / `#141833` en sombre | jamais orange : l'orange reste réservé au plan B et à l'action principale |
| `primaryContainer`, `secondaryContainer` | `tonal` / `onTonal` | bouton tonal, onglet actif, segment choisi |
| `secondary`, `tertiary` | `transfer` | |
| `tertiaryContainer` | `planBBadge` / `onPlanBBadge` | |
| `error*` | `danger*` | |
| `background`, `surface`, `surfaceContainer*` | `background`, `surface` | cartes, barre de navigation, feuilles et dialogues sur `surface` |
| `surfaceVariant`, `onSurfaceVariant` | `surfaceMuted`, `onSurfaceMuted` | |
| `outline`, `outlineVariant` | `outline`, `outlineSoft` | |
| `inverseSurface` / `inverseOnSurface` | `onSurface` / `background` | Snackbar |

Un écran ne lit pas `MaterialTheme.colorScheme` quand un rôle Plan B existe : cette correspondance ne sert qu'aux
composants Material et aux écrans pas encore migrés.

La barre du haut (`TopAppBar`) prend `background` et non `surface` : elle se fond dans l'écran, sans bandeau séparé.

Les mêmes valeurs existent en ressources XML (`res/values/planb_colors.xml` et `values-night`) pour
les logos et les widgets RemoteViews : `planb_background`, `planb_surface`, `planb_surface_muted`, `planb_on_surface`,
`planb_on_surface_muted`, `planb_outline_soft`, `planb_hero`, `planb_on_hero`, `planb_badge`, `planb_on_badge`,
`planb_link`, `planb_on_time`, `planb_late`, `planb_danger`, `planb_warning` (et `planb_logo_ink` pour les logos).
Une couleur ajoutée ici garde la valeur de son rôle Compose.

## 4. Typographie — Figtree (`PlanBTheme.typography`)

Une seule famille : **Figtree** (police variable embarquée, `res/font/figtree.ttf`, licence SIL OFL 1.1).
`PlanBTheme` passe aussi une `Typography` Material 3 en Figtree (tailles et graisses Material inchangées), pour les
composants Material et les écrans pas encore migrés vers les styles ci-dessous.

| Style | Usage | Taille / graisse |
|---|---|---|
| `heroTime` | « Partir à 22:20 », « Pars dans 8 min » | 36 sp, 800, chiffres fixes |
| `screenTitle` | titres d'écran | 22 sp, 800 |
| `optionTime` | heure d'une option | 24 sp, 800, chiffres fixes |
| `body` / `bodyStrong` | texte courant, boutons | 15 sp, 500 / 700 |
| `detail` | chronologie, mise à jour | 13,5 sp, 400 |
| `overline` | « MEILLEUR TRAJET », « AUTRES OPTIONS » (en capitales) | 13 sp, 700, interlettrage 0,06 em |
| `badge` | badges, pictos de lignes | 12 sp, 800 |
| `chip` | puces d'action (« Info trafic (2) ») | 14 sp, 600, chiffres fixes |
| `caption` | sous-titre compact d'une ligne de liste (« 19e arrondissement · Paris 75019 ») | 12 sp, 400, chiffres fixes |
| `navLabel` | libellé d'un onglet de la barre de navigation (« Départs ») | 13 sp, 700 (actif) / 600 (autres) |

## 5. Formes et espacements

- Rayons (`PlanBTheme.shapes`) : `hero` 22, `card` 18, `segmentTrack` 14, `segment` 10, `pill` 50 %,
  `linePictoSquare` 6, `widget` 26.
- Espacements (`PlanBTheme.spacing`) : 2 (`xxxs`, lignes d'un même bloc) · 4 · 6 · 8 · 10 · 12 (`ml`, entre les
  cartes d'une liste, intérieur d'une carte d'option) · 14 · 16 (marge d'écran) · 18 (intérieur héros) · 24.
- Zone tactile minimale : `spacing.touchTarget` (44 dp).
- Opacités (`PlanBTheme.opacity`), appliquées à la couleur du contenu autour : `past` 0,5 (picto d'une étape passée
  de la chronologie), `separator` 0,7 (« › » entre les pictos de lignes d'une option).

## 6. Composants (`fr.enorart.planb.designsystem.component`)

| Composant | Rôle |
|---|---|
| `PlanBLogotype()` | logotype « Plan B » — **en-tête de l'écran d'accueil uniquement** |
| `PlanBMark()` | le B seul, sans fond (« À propos », états vides) |
| `PlanBBadge()` / `PlanBFallback(text)` | badge texte « Plan B » + horaire de secours d'un segment |
| `LinePill(code, style)` | picto de ligne (rond métro, carré RER/Transilien, barres tram ; le texte du tram prend la couleur du contenu autour) |
| `TimelineRail(link, …)` / `TimelineDefaults` | rail vertical de la chronologie (rond, barre de ligne ou pointillés), colonne d'heure |
| `HeroCard { … }` / `HeroAction(text, onClick)` | carte du meilleur trajet, avec le B en filigrane |
| `PlanBCard(onClick?, tone) { … }` | carte (rayon `card`) : `Default` (surface + bord `outlineSoft`), `Tonal` (option cochée, trajet en cours, suggestion), `Danger` |
| `PlanBButton(text, onClick, busy, icon)` | action principale hors carte héros (« Enregistrer ») : bleu en clair, pervenche en sombre, chargement intégré |
| `PlanBTonalButton` / `PlanBOutlinedButton` | action secondaire (« Rafraîchir », « Ajouter une option ») / neutre (« Annuler », « − » « + », heures) |
| `PlanBTextButton(text, onClick, destructive)` | lien d'action en `link` ; `destructive` = `danger` (« Supprimer », « Retirer ») |
| `PlanBSegmentedControl(labels, selectedIndex, onSelect)` | choix unique (Aller / Retour, Manuel / Auto, fréquence). Piste `surfaceMuted`, rayon `segmentTrack` (14), marge intérieure `spacing.xxs` (4) ; segments de largeur égale, 40 dp de haut (piste : 48 dp), rayon `segment` (10). Choisi : `segmentSelected` / `onSegmentSelected`, `bodyStrong` (700) ; autres : fond de la piste (`surfaceMuted`, jamais `Color.Transparent` qui ferait un fondu gris), `onSurfaceMuted`, `bodyStrong` en 600. Ni bordure, ni coche, ni séparateur ; fondu de couleur de 150 ms, sans glissement. TalkBack : groupe d'onglets. Libellé réduit en grande police |
| `PlanBChip(selected, onClick, leadingIcon) { … }` | puce à cocher (filtres, jours, lignes), choisie sur `tonal` |
| `PlanBTextField(value, onValueChange, label, …)` | champ de saisie d'une ligne (rayon `segment`) |
| `PlanBBottomBar { … }` | barre d'action fixe en bas d'écran (fond `surface`, filet `outlineSoft`) |
| `PlanBNavigationBar(items, selectedIndex, onSelect)` / `PlanBNavigationItem(label, icon)` | barre de navigation du bas (Départs · Trajets · Paramètres) : fond `surface`, filet 1 dp `outlineSoft` en haut, 76 dp de haut (plus en grande police si besoin) au-dessus de la barre de gestes ; onglets de largeur égale. Icônes en trait `ic_nav_departs` / `ic_nav_trajets` / `ic_nav_parametres` (`:designsystem`), 22 dp, teintées par le code. Actif : pastille 56 × 30 dp en `pill` et `tonal` derrière l'icône, icône et libellé `onTonal`, `navLabel` en 700 ; autres : `onSurfaceMuted`, `navLabel` en 600. En grande police, un libellé trop long rétrécit au lieu de passer à la ligne. TalkBack : groupe d'onglets, chaque onglet lu par son libellé |
| `PlanBConfirmDialog(title, text, confirmLabel, …)` | dialogue de confirmation ; `destructive` met la confirmation en `danger` |
| `PlanBSectionLabel(text)` | surtitre de section en capitales (`overline`, `onSurfaceMuted`) |
| `PlanBStepNumber(number)` | pastille ronde d'une étape numérotée (clé PRIM) |
| `PlanBBottomSheet(onDismiss, title, skipPartiallyExpanded, spacing) { … }` | tiroir du bas : fond `surface`, angles du haut au rayon `hero` (22), poignée `outline`, titre `screenTitle` (titre de section pour TalkBack), contenu défilant avec marge `screen` et `spacing.xl` en bas ; écart entre éléments `spacing.ml` par défaut ; `footer` : actions fixées en bas hors défilement (« Annuler » / « Valider »), écart `spacing.ml` ; remonte au-dessus du clavier ; chaque ouverture repart du haut ; les ressources (encre du logo `planb_logo_ink`) suivent le thème de l'app, pas celui du téléphone. Tous les tiroirs de l'app : À propos, Info trafic, Déjà en route ?, Quel train as-tu pris ?, Utilisation de ta clé, choix d'un train de l'éditeur |
| `PlanBSheetChoice(text, onClick)` | un choix dans une liste de tiroir (« Quel train as-tu pris ? ») : `PlanBCard` cliquable, texte `body` à gauche, au moins `touchTarget` de haut |
| `PlanBAlertBanner(text, icon, iconDescription, onClick, tone, moreCount)` | bandeau d'info trafic dans une carte d'option et le héros du suivi : rayon `segment`, marges `spacing.m` / `spacing.xs`, icône 18 dp, texte `bodyStrong` (2 lignes au plus), « +N » en `badge`, chevron ; au moins `touchTarget` de haut, rôle bouton. `tone` : `Danger` (interruption, `dangerContainer`) ou `Warning` (autres, `warningContainer`) |
| `PlanBTimePickerDialog(initial, onConfirm, onDismiss, title, confirmLabel, dismissLabel, initialMode, allowModeSwitch)` | fenêtre de choix d'une heure (24 h) : fond `surface`, rayon `hero`, cadran `surfaceMuted`, aiguille `link`, champs heure / minute `tonal` actifs (`planBTimePickerColors()`), titre facultatif `screenTitle`, lien « Saisir au clavier » / « Choisir sur le cadran ». Seul sélecteur d'heure de l'app (jamais celui du système) |
| `PlanBTimeField(time, onTimeChange, enabled, dialogTitle, contentDescription, initialMode)` | heure dans un `PlanBOutlinedButton` (« 07:30 ») qui ouvre `PlanBTimePickerDialog` : plages et bascule des widgets |
| `PlanBChoiceList(items, label, onSelect, key, emptyText)` ou `PlanBChoiceList(items, onSelect, …) { item -> … }` | liste de choix défilante (gares d'une ligne dans le tiroir « Ajouter un train » : texte ; résultats de recherche de lieu : `PlanBPlaceRow`) : cadre `surface`, bord 1 dp `outlineSoft`, rayon `segment` ; hauteur au plus 264 dp (≈ 5 lignes et demie : la ligne coupée montre la suite) ; lignes d'au moins `touchTarget` de haut, texte `body`, marges `spacing.ml` / `spacing.xs`, rôle bouton ; filets `outlineSoft` en retrait. `PlanBScrollbar` dans une gouttière à droite dès que la liste dépasse. Revient en haut quand `items` change ; vide : `emptyText` en `detail` / `onSurfaceMuted`. Utilisable dans un tiroir (la liste défile d'abord) |
| `PlanBPlaceRow(icon, title, subtitle, lines)` | un lieu dans une liste (résultat de recherche), compact : icône seule, sans fond, en `onSurfaceMuted`, à 1,3 fois la taille du titre (comme les icônes de type de l'info trafic ; elle grandit avec la police) : `PlanBPlaceIcon.Stop` = arrêt, `Pin` = point sur la carte pour une adresse ou un lieu ; titre `bodyStrong` suivi des pictos de lignes (`lines`, écart `spacing.xs`, passent à la ligne en grande police) ; sous-titre `caption` / `onSurfaceMuted` sur une ligne (deux en grande police) : catégorie, arrondissement, commune et code postal. Écart icône / texte `spacing.m`. Lu d'un bloc par TalkBack. Pas de clic ni de marge : à poser dans `PlanBChoiceList` |
| `PlanBScrollbar(state)` | ascenseur d'une `LazyColumn`, sur toute sa hauteur : bande tactile `touchTarget` (44 dp) ; pouce de 4 dp en `onSurfaceMuted`, 8 dp en `link` quand on le tient, hauteur ≥ 32 dp, à 4 dp du bord. Glisser ou toucher la bande parcourt toute la liste. Invisible si la liste ne dépasse pas ; ignoré par TalkBack |
| `PlanBSkeleton(label) { … }`, `PlanBBone(width, height, shape, color)` | squelette de chargement : blocs qui « respirent » ensemble (opacité 1 → 0,45, 800 ms, fixes si les animations du téléphone sont coupées), annoncés une seule fois par TalkBack (« Chargement des trajets »). Bloc : couleur du contenu autour à 12 % (`onSurface` sur une carte, `onHero` sur le héros), rayon 6. Modèles prêts : `PlanBPlaceBones` (3 lieux : icône, nom, sous-titre, dans un cadre comme `PlanBChoiceList`), `PlanBCardBones(hero)` (vraie `HeroCard` ou `PlanBCard`, avec le B en filigrane), `PlanBChipBones` (puces en `pill`), `PlanBListBones` (lignes de texte) |
| `PlanBTrafficInfoChip(count, onClick, loading)` | puce « Info trafic » de l'écran Départs : pilule `surface`, bord `outline` 1,5 dp, 40 dp de haut (zone tactile 48 dp), marge `spacing.l` (14), écart icône-texte `spacing.s` (8), icône (i) 18 dp, texte `chip` en `onSurface`. `count` > 0 : « Info trafic (n) », icône `warning` ; `count` = 0 : « Info trafic », icône `onSurfaceMuted` (état prévu par le composant ; l'écran Départs masque la puce sans perturbation) ; `loading` : indicateur 16 dp à la place de l'icône. TalkBack : « Info trafic, n perturbations », bouton |

Avant de créer un composant dans un écran, vérifier s'il existe ici. Un élément réutilisé dans
deux écrans ou plus **doit** devenir un composant de `:designsystem`, avec une `@Preview` en clair
et en sombre.

## 7. Logo

- **Construction** : grille de Fibonacci. Boucles de rayon 5 et 8, B de 16 × 26 (≈ 1 : φ), trait 5,
  stations Ø 8 (intérieur Ø 5), pointillés Ø 2 tous les 3. Dans l'icône, le B mesure 512/φ.
- **« P dans le B »** : la voie d'arrivée, la boucle haute et les pointillés (le plan A) sont discrets,
  à 40–45 % ; seule la boucle basse (le plan B) est en orange. L'arrivée est jaune.
- **Où l'utiliser** : icône d'app (`ic_launcher`), logotype dans l'en-tête d'accueil. Les badges
  et les widgets utilisent le **texte** « Plan B », jamais le logotype (trop chargé en petit).
- **Ne pas** : recolorer, étirer, ajouter une ombre, placer l'orange sur un fond orange,
  utiliser le logotype sous 24 dp de haut.
- Les fichiers source (SVG) sont dans `docs/brand/`. Les VectorDrawable ne gèrent ni pointillés
  ni masques : les pointillés y sont des cercles, et le monochrome a des stations réellement évidées.

## 8. Widgets

Les widgets (RemoteViews ou Glance) **ne peuvent pas** utiliser `PlanBTheme`. Utiliser :
- les couleurs XML `@color/planb_*` (elles basculent seules en mode sombre via `values-night`), en Glance par
  `ColorProvider(R.color.planb_*)` ; jamais `GlanceTheme` (couleurs Material You du téléphone) ;
- la police système (Figtree n'est pas disponible dans un widget RemoteViews) avec les mêmes
  graisses : gras pour l'heure, normal pour le reste ;
- les tailles de `PlanBWidgetTokens` (`fr.enorart.planb.designsystem.widget`), jamais de `sp` / `dp` écrits dans le
  widget ; dans les mises en page XML (aperçu du sélecteur, compte à rebours), les mêmes valeurs en
  `@dimen/planb_widget_*` (`res/values/planb_widget_dimens.xml`, à modifier avec `PlanBWidgetTokens`) ;
- logo de ligne sans couleur connue : pastille `planb_surface_muted` / `planb_on_surface_muted` (comme dans l'app) ;
- le rayon `widget` (26 dp) et le badge texte « Plan B ».

| Jeton (`PlanBWidgetTokens`) | Valeur | Usage |
|---|---|---|
| `Text.time` / `Text.timeCompact` | 34 / 28 sp, gras | heure de départ (ou d'arrivée pendant le suivi) : 2 rangées ou plus / 1 rangée |
| `Text.title` | 13 sp, 500 | « Aller », « Autres options », retard |
| `Text.body` | 14 sp | « Partir à », « Arrivée 08:41 », compte à rebours, action du suivi |
| `Text.caption` | 12 sp | durée, détail, Plan B, heure des données |
| `radius` | 26 dp | fond (= `shapes.widget`) |
| `paddingHorizontal` / `paddingVertical` | 14 / 10 dp | marges intérieures (`spacing.l` / `spacing.m`) |
| `gapLine` / `gapBlock` / `gapInline` | 2 / 4 / 8 dp | `spacing.xxxs` / `xxs` / `s` |
| `logo` / `logoSmall` | 18 / 15 dp | hauteur des logos de lignes |
| `refreshIcon` | 22 dp | ↻ |

| Couleur | Usage dans le widget |
|---|---|
| `planb_surface` | fond |
| `planb_on_surface` / `planb_on_surface_muted` | texte principal / secondaire, ↻, heure grisée si les données ont plus de 15 min |
| `planb_link` | « Aller », « Autres options » (pervenche en sombre, jamais orange) |
| `planb_on_time` / `planb_late` | retard pendant le suivi |
| `planb_danger` / `planb_warning` | problème du suivi / « Info trafic sur cette option » |

**Dispositions par taille**, en cellules de l'écran d'accueil (hauteur × largeur ; `WidgetSize.kt`, testé). Android ne
donne que des dp : moins de 190 dp de large = 2 colonnes, moins de 160 dp de haut = 1 rangée, moins de 280 dp =
2 rangées. Grande police (> 130 %) : disposition d'une rangée de moins.

| Cellules | Départ conseillé |
|---|---|
| 1×2 | « Aller » ↻ ; heure ; lignes (ou nom de l'option renommée) |
| 2×2 | en plus compte à rebours et arrivée |
| 1×3 | « Aller · lignes · heure des données » ↻ ; « Partir à 08:12 » ; « dans 6:59 · Arrivée 08:41 » |
| 2×3 | en plus durée et correspondances, détail, Plan B, info trafic, 1 autre option |
| 3×3 et plus | jusqu'à 3 autres options |

Pendant un suivi : retard en couleur et lignes en haut ; puis départ (ou arrivée en gros une fois parti) ; sur
2 rangées, l'action, le train à prendre et son Plan B ; sur 3 rangées, « Ensuite ».

## 9. Faire évoluer le design system

1. Modifier le jeton dans `:designsystem` (jamais dans un écran).
2. Mettre à jour ce document (tableaux ci-dessus).
3. Vérifier les `@Preview` clair et sombre des composants touchés.
4. Un commit dédié : `design: …`.
