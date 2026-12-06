package fr.enorart.planb.preferences

import fr.enorart.planb.prim.KeyCheck
import fr.enorart.planb.prim.PrimError
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ApiKeyViewModelTest {

    private class MemoryStore : ApiKeyStore {
        override val apiKey = MutableStateFlow<String?>(null)
        override suspend fun save(key: String) { apiKey.value = key }
        override suspend fun clear() { apiKey.value = null }
    }

    private val store = MemoryStore()
    private val checked = mutableListOf<String>()
    private var answer: KeyCheck = KeyCheck.Valid(quotaReached = false)
    private var gate: CompletableDeferred<Unit>? = null
    private fun vm() = ApiKeyViewModel(store) { key -> checked += key; gate?.await(); answer }

    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @After fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `cle acceptee - espaces du copier-coller retires, enregistree, champ vide`() {
        val vm = vm()
        vm.setInput("  abc123DEF456ghi789JKL012mno345PQ\n")
        vm.submit()
        assertEquals(listOf("abc123DEF456ghi789JKL012mno345PQ"), checked)
        assertEquals("abc123DEF456ghi789JKL012mno345PQ", store.apiKey.value)
        assertTrue(vm.state.value.saved)
        assertEquals("", vm.state.value.input)
        assertFalse(vm.state.value.isError)
    }

    @Test
    fun `cle refusee ou reseau absent - rien n'est enregistre`() {
        val vm = vm()
        vm.setInput("mauvaise0000000000000000")
        answer = KeyCheck.Rejected
        vm.submit()
        assertNull(store.apiKey.value)
        assertTrue(vm.state.value.isError)
        assertTrue(vm.state.value.message!!.contains("refusée"))
        assertEquals("mauvaise0000000000000000", vm.state.value.input)   // saisie gardée pour la corriger

        answer = KeyCheck.Unreachable(PrimError.TIMEOUT.message)
        vm.submit()
        assertNull(store.apiKey.value)
        assertTrue(vm.state.value.message!!.contains("connexion"))
    }

    @Test
    fun `quota du jour atteint - cle reconnue, enregistree avec un message`() {
        answer = KeyCheck.Valid(quotaReached = true)
        val vm = vm()
        vm.setInput("abcdefghijklmnop")
        vm.submit()
        assertEquals("abcdefghijklmnop", store.apiKey.value)
        assertTrue(vm.state.value.message!!.contains("demain"))
    }

    @Test
    fun `champ vide ou test en cours - aucun appel en plus`() {
        val vm = vm()
        vm.setInput("   ")
        assertFalse(vm.state.value.canSubmit)
        vm.submit()
        assertTrue(checked.isEmpty())

        gate = CompletableDeferred()
        vm.setInput("abcdefghijklmnop")
        vm.submit()
        vm.submit()
        assertEquals(1, checked.size)
        assertTrue(vm.state.value.checking)
        gate!!.complete(Unit)
        assertFalse(vm.state.value.checking)
    }

    @Test
    fun `coller - cle du presse-papiers verifiee aussitot`() {
        val vm = vm()
        vm.paste(" abc123DEF456ghi789JKL012mno345PQ \n")
        assertEquals(listOf("abc123DEF456ghi789JKL012mno345PQ"), checked)
        assertEquals("abc123DEF456ghi789JKL012mno345PQ", store.apiKey.value)
        assertTrue(vm.state.value.saved)
    }

    @Test
    fun `coller - presse-papiers vide, message, aucun appel`() {
        val vm = vm()
        vm.paste(null)
        vm.paste("  ")
        assertTrue(checked.isEmpty())
        assertTrue(vm.state.value.isError)
        assertTrue(vm.state.value.message!!.contains("copie d'abord"))
    }

    @Test
    fun `texte qui n'est pas une cle - lien, phrase, trop court - aucun appel`() {
        val vm = vm()
        vm.paste("https://prim.iledefrance-mobilites.fr/fr")
        vm.paste("Rendez-vous à 8 h demain")
        vm.paste("abc")
        assertTrue(checked.isEmpty())
        assertTrue(vm.state.value.message!!.contains("n'est pas une clé"))
        assertEquals("", vm.state.value.input)   // le texte collé ne reste pas dans le champ
        assertTrue(looksLikeApiKey("a1B2c3D4e5F6g7H8i9J0k1L2m3N4o5P6"))
    }

    @Test
    fun `suppression de la cle`() {
        store.apiKey.value = "abcdefghijklmnop"
        val vm = vm()
        vm.setInput("brouillon")
        vm.deleteKey()
        assertNull(store.apiKey.value)
        assertEquals("", vm.state.value.input)
        assertTrue(checked.isEmpty())   // aucun appel
    }

    @Test
    fun `cle normalisee et masquee`() {
        assertNull(normalizeApiKey(" \n "))
        assertEquals("a1b2c3", normalizeApiKey(" a1b2\tc3 "))
        assertEquals("…c3d4", maskedApiKey("a1b2c3d4"))
    }
}
