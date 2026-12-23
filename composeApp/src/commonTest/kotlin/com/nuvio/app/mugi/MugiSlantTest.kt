package com.nuvio.app.mugi

import kotlin.math.abs
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MugiSlantTest {
    private val w = 390f
    private val slant = 86f

    private fun open(count: Int, at: Int) = List(count) { if (it == at) 1f else 0f }

    @AfterTest
    fun reset() { MugiProfilePictures.load = null; MugiProfilePictures.save = null }

    @Test
    fun theStripsAlwaysFillTheScreen() {
        for (n in 1..6) for (i in 0 until n) {
            val c = MugiSlant.closed(n, w, 170f, 150f)
            val widths = MugiSlant.widths(open(n, i), w, slant, c)
            assertTrue(abs(widths.sum() - w) < 0.01f, "$n people, $i open: ${widths.sum()}")
            assertTrue(widths.all { it > 0f })
            if (n > 1) assertEquals(i, widths.indexOf(widths.max()))
        }
    }

    @Test
    fun aTapFindsTheStripUnderIt() {
        val c = MugiSlant.closed(4, w, 170f, 150f)
        val widths = MugiSlant.widths(open(4, 1), w, slant, c)
        val edges = MugiSlant.edges(widths, slant)
        for (i in 0..3) for (down in listOf(0.3f, 0.5f, 0.7f)) {
            val x = (edges[i] + edges[i + 1]) / 2 + slant * (1 - down)
            assertEquals(i, MugiSlant.at(x, down, edges, slant))
        }
        assertEquals(0, MugiSlant.at(0f, 0f, edges, slant))
        assertEquals(3, MugiSlant.at(w, 1f, edges, slant))
    }

    @Test
    fun picturesHaveAStarterAndRememberAChoice() {
        val people = listOf("a", "b", "c", "d", "e").map { MugiLocalProfiles.Profile(it, it, "#6FB24A", "ADULT", false) }
        val saved = mutableMapOf<String, String?>()
        MugiProfilePictures.load = { saved[it] }
        MugiProfilePictures.save = { id, p -> saved[id] = p }
        assertEquals(MugiFace.WOLF, MugiProfilePictures.faceOf(MugiProfilePictures.of("a", people)))
        assertEquals(MugiFace.CAT, MugiProfilePictures.faceOf(MugiProfilePictures.of("b", people)))
        MugiProfilePictures.set("b", MugiProfilePictures.face(MugiFace.CURLS))
        assertEquals(MugiFace.CURLS, MugiProfilePictures.faceOf(MugiProfilePictures.of("b", people)))
        MugiProfilePictures.set("c", MugiProfilePictures.photo("/data/p.jpg"))
        assertEquals("/data/p.jpg", MugiProfilePictures.photoOf(MugiProfilePictures.of("c", people)))
        saved["d"] = "face:something-old"
        assertEquals(MugiFace.OWL, MugiProfilePictures.faceOf(MugiProfilePictures.of("d", people)))
    }
}
