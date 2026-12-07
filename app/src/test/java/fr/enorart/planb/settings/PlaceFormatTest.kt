package fr.enorart.planb.settings

import fr.enorart.planb.core.model.Place
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaceFormatTest {

    private fun place(
        kind: Place.Kind = Place.Kind.STOP_AREA,
        district: String? = null,
        city: String? = null,
        postalCode: String? = null,
        category: String? = null,
    ) = Place("id", "Nom (Ville)", kind, 2.3, 48.8, district = district, city = city, postalCode = postalCode, category = category)

    @Test
    fun `arret parisien - arrondissement raccourci puis commune et code postal`() {
        val stop = place(district = "Paris 1er Arrondissement", city = "Paris", postalCode = "75001")
        assertEquals("1er arrondissement · Paris 75001", stop.subtitle())
    }

    @Test
    fun `hors Paris - commune et code postal seulement`() {
        assertEquals("Saint-Denis 93200", place(city = "Saint-Denis", postalCode = "93200").subtitle())
    }

    @Test
    fun `point d'interet - categorie en tete`() {
        val poi = place(Place.Kind.POI, "Paris 4e Arrondissement", "Paris", "75004", category = "Musée")
        assertEquals("Musée · 4e arrondissement · Paris 75004", poi.subtitle())
    }

    @Test
    fun `categorie ignoree pour un arret ou une adresse`() {
        assertEquals("Paris 75004", place(Place.Kind.ADDRESS, city = "Paris", postalCode = "75004", category = "Musée").subtitle())
    }

    @Test
    fun `champs manquants ignores, rien a dire donne null`() {
        assertEquals("Paris", place(city = "Paris").subtitle())
        assertEquals("75001", place(postalCode = "75001").subtitle())
        assertNull(place().subtitle())
    }

    @Test
    fun `arrondissement - autres formes gardees telles quelles`() {
        assertEquals("16e arrondissement", shortDistrict("Paris 16e Arrondissement"))
        assertEquals("Quartier du Palais Royal", shortDistrict("Quartier du Palais Royal"))
    }
}
