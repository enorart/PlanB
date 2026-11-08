package com.example.planb.preferences

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.prim.KeyCheck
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

    fun toggleVisible() = _state.update { it.copy(visible = !it.visible) }

    /** Vérifie la clé saisie (1 appel) puis l'enregistre si PRIM l'accepte. */
    fun submit() {
        val s = _state.value
        if (!s.canSubmit) return
        val key = normalizeApiKey(s.input) ?: return
        _state.update { it.copy(checking = true, message = null) }
        viewModelScope.launch {
            when (val result = check(key)) {
                is KeyCheck.Valid -> {
                    store.save(key)
                    _state.update {
                        // Le champ est vidé : la clé ne reste pas affichée à l'écran.
                        ApiKeyState(
                            saved = true,
                            message = if (result.quotaReached) "Clé enregistrée. Quota du jour déjà atteint : elle fonctionnera demain." else "Clé vérifiée et enregistrée.",
                        )
                    }
                }
                KeyCheck.Rejected -> _state.update {
                    it.copy(checking = false, isError = true, message = "Clé refusée par PRIM : vérifie le copier-coller (le jeton entier, sans rien autour).")
                }
                is KeyCheck.Unreachable -> _state.update {
                    it.copy(checking = false, isError = true, message = "Impossible de vérifier la clé (${result.message}). Vérifie ta connexion et réessaie.")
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
