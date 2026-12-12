package fr.enorart.planb.preferences

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fr.enorart.planb.prim.KeyCheck
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ApiKeyState(
    val input: String = "",
    /** Clé affichée en clair (sinon masquée par des points). */
    val visible: Boolean = false,
    val checking: Boolean = false,
    /** Résultat du dernier essai ; [isError] le colore en rouge. */
    val message: String? = null,
    val isError: Boolean = false,
    /** La clé vient d'être vérifiée et enregistrée. */
    val saved: Boolean = false,
) {
    val canSubmit: Boolean get() = !checking && normalizeApiKey(input) != null
}

/**
 * Saisie d'une clé PRIM (onboarding et Paramètres) : elle n'est enregistrée qu'après avoir été acceptée par PRIM
 * ([check] : 1 appel), pour qu'une clé mal copiée ne passe pas inaperçue.
 */
class ApiKeyViewModel(
    private val store: ApiKeyStore,
    private val check: suspend (String) -> KeyCheck,
) : ViewModel() {

    private val _state = MutableStateFlow(ApiKeyState())
    val state: StateFlow<ApiKeyState> = _state.asStateFlow()

    fun setInput(text: String) = _state.update { it.copy(input = text, message = null, saved = false) }

    /**
     * « Coller ma clé » : le texte du presse-papiers est saisi puis vérifié aussitôt (un seul appui). Presse-papiers
     * vide : message, aucun appel.
     */
    fun paste(clipboardText: String?) {
        val key = normalizeApiKey(clipboardText.orEmpty())
        if (key == null) {
            _state.update { it.copy(isError = true, message = "Rien à coller : copie d'abord ta clé sur le site PRIM, puis reviens ici.") }
            return
        }
        // Texte qui n'est pas une clé (lien, phrase…) : laissé hors du champ, seul le message s'affiche.
        if (!looksLikeApiKey(key)) {
            _state.update { it.copy(isError = true, message = NOT_A_KEY) }
            return
        }
        setInput(key)
        submit()
    }

    fun toggleVisible() = _state.update { it.copy(visible = !it.visible) }

    /** Vérifie la clé saisie (1 appel) puis l'enregistre si PRIM l'accepte. */
    fun submit() {
        val s = _state.value
        if (!s.canSubmit) return
        val key = normalizeApiKey(s.input) ?: return
        if (!looksLikeApiKey(key)) {
            _state.update {
                it.copy(isError = true, message = NOT_A_KEY)
            }
            return
        }
        _state.update { it.copy(checking = true, message = null) }
        viewModelScope.launch {
            when (val result = check(key)) {
                is KeyCheck.Valid -> {
                    store.save(key)
                    _state.update {
                        // Le champ est vidé : la clé ne reste pas affichée à l'écran.
                        ApiKeyState(
                            saved = true,
                            message = if (result.quotaReached) "Clé enregistrée. Quota du jour déjà atteint : elle fonctionnera demain." else "Clé vérifiée, c'est bon !",
                        )
                    }
                }
                KeyCheck.Rejected -> _state.update {
                    it.copy(checking = false, isError = true, message = "Clé refusée : vérifie que tu as copié le jeton en entier, puis réessaie.")
                }
                is KeyCheck.Unreachable -> _state.update {
                    it.copy(checking = false, isError = true, message = "Impossible de vérifier la clé, elle n'est pas enregistrée. ${result.message}")
                }
            }
        }
    }

    /**
     * Supprime la clé enregistrée (l'onboarding s'affiche aussitôt). Lancé dans la portée du ViewModel : la suppression
     * va jusqu'au bout même si l'écran des Paramètres disparaît entre-temps.
     */
    fun deleteKey() {
        _state.update { ApiKeyState() }
        viewModelScope.launch { store.clear() }
    }

    /** Formulaire refermé (Paramètres) : rien n'est gardé de la saisie. */
    fun reset() = _state.update { ApiKeyState() }
}

private const val NOT_A_KEY = "Ce texte n'est pas une clé : copie le jeton en entier (une suite de lettres et de chiffres), sans rien autour."
