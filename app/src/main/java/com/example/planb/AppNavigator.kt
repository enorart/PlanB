package com.example.planb

import androidx.lifecycle.ViewModel
import com.example.planb.settings.JourneyRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

private var nextToken = 0L

/** Écrans de l'application. */
sealed interface Screen {
    /** Prochains départs (écran principal). */
    data object Home : Screen
    /** Mes trajets : liste des déplacements et de leurs options. */
    data object Journeys : Screen
    /** Paramètres : clé API PRIM. */
    data object Preferences : Screen
    /** Création de l'Aller ou du Retour, ou ajout d'options, à partir de propositions Navitia. */
    data class NewJourney(
        val request: JourneyRequest,
        /** Jeton unique par ouverture : chaque visite a son propre formulaire (ViewModel). */
        val token: Long = nextToken++,
    ) : Screen
    /** Éditeur d'une option : segments, réglages, vérification ([optionId] null = nouvelle option, créée à la main). */
    data class EditOption(
        val journeyId: String,
        val optionId: String?,
        /** Jeton unique par ouverture : chaque visite a son propre brouillon (ViewModel). */
        val token: Long = nextToken++,
    ) : Screen

    /** Écran de premier niveau : un onglet de la barre du bas. */
    val isRoot: Boolean get() = this == Home || this == Journeys || this == Preferences
}

/**
 * Navigation minimale : une pile d'écrans, conservée lors de la rotation (ViewModel).
 * Quatre écrans ne justifient pas une bibliothèque de navigation.
 */
class AppNavigator : ViewModel() {
    private val _stack = MutableStateFlow<List<Screen>>(listOf(Screen.Home))
    val stack: StateFlow<List<Screen>> = _stack.asStateFlow()

    val current: Screen get() = _stack.value.last()

    fun navigate(screen: Screen) = _stack.update { it + screen }

    /** Remplace l'écran affiché (ex. création du Retour juste après celle de l'Aller : retour arrière vers l'origine). */
    fun replace(screen: Screen) = _stack.update { it.dropLast(1) + screen }

    /** Onglet de la barre du bas : repart de l'écran principal. */
    fun openRoot(screen: Screen) = _stack.update { if (screen == Screen.Home) listOf(Screen.Home) else listOf(Screen.Home, screen) }

    /** Retour arrière ; false s'il n'y a plus rien à dépiler (l'application se ferme). */
    fun back(): Boolean {
        if (_stack.value.size <= 1) return false
        _stack.update { it.dropLast(1) }
        return true
    }
}
