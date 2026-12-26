package io.github.nyaw216.diskpulse.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DeckTest {
    private val camera = Folder("/storage/emulated/0/DCIM/Camera", null)
    private val files = listOf("a", "b", "c", "d", "e").map { FileRec(camera, it, 1, 0) }
    /** Yang dicentang dan yang disimpan, seperti di aplikasi: bisa berubah dari halaman lain. */
    private val choices = HashMap<String, Choice>()

    private fun deck() = Deck(files, { choices[it.name] }) { file, choice -> if (choice == null) choices.remove(file.name) else choices[file.name] = choice }
    private fun Deck.names() = cards.map { it.name }

    @Test fun `pilihan tercatat dan kartunya maju`() {
        val deck = deck()
        deck.choose(Choice.KEEP)
        deck.choose(Choice.DELETE)
        assertEquals(mapOf("a" to Choice.KEEP, "b" to Choice.DELETE), choices)
        assertEquals("c", deck.card?.name)
    }

    @Test fun `melanjutkan memuat yang belum dipilah, termasuk yang pilihannya dibatalkan di tempat lain`() {
        deck().run { choose(Choice.KEEP); choose(Choice.DELETE); choose(Choice.DELETE) }
        choices.remove("b")
        val again = deck()
        assertEquals(2, again.sorted().values.sum())
        again.resume()
        assertEquals(listOf("b", "d", "e"), again.names())
        assertEquals("b", again.card?.name)
    }

    @Test fun `mengulang dari awal memuat semuanya, juga yang pernah disimpan`() {
        deck().run { repeat(5) { choose(Choice.KEEP) } }
        val again = deck()
        again.resume()
        assertNull(again.card)
        again.restart()
        assertEquals(listOf("a", "b", "c", "d", "e"), again.names())
        assertEquals("a", again.card?.name)
        assertEquals("pilihan lama berlaku sampai diganti", 5, again.sorted().values.sum())
    }

    @Test fun `pilihan bisa diganti, dan urungkan mengembalikan pilihan yang lama`() {
        choices["a"] = Choice.KEEP
        val deck = deck().apply { restart() }
        deck.choose(Choice.DELETE)
        assertEquals(Choice.DELETE, choices["a"])
        assertEquals(Choice.DELETE, deck.undo())
        assertEquals(Choice.KEEP, choices["a"])
        assertEquals("a", deck.card?.name)
        deck.choose(Choice.KEEP)
        deck.choose(Choice.DELETE)
        deck.undo()
        assertNull("sebelumnya memang belum dipilah", choices["b"])
    }

    @Test fun `di ujung tidak terjadi apa-apa`() {
        val deck = deck()
        assertNull(deck.undo())
        repeat(6) { deck.choose(Choice.KEEP) }
        assertNull(deck.card)
        assertEquals(5, choices.size)
        assertEquals(Choice.KEEP, deck.undo())
        assertEquals("e", deck.card?.name)
    }
}
