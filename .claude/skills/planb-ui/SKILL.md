---
name: planb-ui
description: Règles d'interface de Plan B. À utiliser pour toute tâche qui crée ou modifie un écran, un composant Compose, un widget, une couleur, une police, une icône ou le logo de l'app.
---

# Interface Plan B

1. Lis `docs/design-system.md` avant d'écrire du code d'interface.
2. Écris l'UI uniquement avec `PlanBTheme.colors`, `PlanBTheme.typography`, `PlanBTheme.shapes`
   et `PlanBTheme.spacing`. Aucune couleur, taille de police, rayon ou espacement en dur dans un écran.
3. Avant de créer un élément visuel, cherche un composant existant dans
   `designsystem/src/main/kotlin/**/component/`. S'il sert dans deux écrans ou plus, crée-le dans
   `:designsystem` avec une `@Preview` en clair et en sombre.
4. Il manque un jeton ? Ajoute-le dans `:designsystem/theme` ET dans `docs/design-system.md`,
   dans le même commit (`design: …`).
5. Couleurs de lignes : toujours celles du référentiel IDFM (`LineStyle`), jamais celles du thème.
6. Orange = plan B et action principale uniquement. Logotype = en-tête d'accueil uniquement ;
   badges et widgets = texte « Plan B ».
7. Widgets : pas de `PlanBTheme` ; utiliser les ressources `@color/planb_*` et la police système.
8. Vérifie ton travail : `./gradlew :designsystem:assembleDebug :app:assembleDebug`, puis décris
   le rendu des `@Preview` touchées en clair et en sombre.
