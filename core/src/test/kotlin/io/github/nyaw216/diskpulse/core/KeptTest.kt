package io.github.nyaw216.diskpulse.core

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class KeptTest {
    @get:Rule val temp = TemporaryFolder()
    private val camera = Folder("/storage/emulated/0/DCIM/Camera", null)
    private val store by lazy { File(temp.root, "kept.bin") }

    private fun photo(name: String, size: Long = 5_000_000, modified: Long = 1_000) = FileRec(camera, name, size, modified)

    @Test fun `yang disimpan diingat setelah aplikasi dibuka lagi`() {
        Kept(store).apply { add(photo("a.jpg")); save() }
        val again = Kept(store)
        assertTrue(photo("a.jpg") in again)
        assertFalse(photo("b.jpg") in again)
    }

    @Test fun `file yang isinya berubah ditanyakan lagi`() {
        val kept = Kept(store).apply { add(photo("a.jpg")) }
        assertFalse(photo("a.jpg", size = 5_000_001) in kept)
        assertFalse(photo("a.jpg", modified = 2_000) in kept)
    }

    @Test fun `urungkan dan ulangi dari awal hanya melupakan file itu`() {
        Kept(store).apply { add(photo("a.jpg")); add(photo("b.jpg")); save() }
        Kept(store).apply { remove(listOf(photo("a.jpg"))); save() }
        val again = Kept(store)
        assertFalse(photo("a.jpg") in again)
        assertTrue(photo("b.jpg") in again)
    }

    @Test fun `keranjang yang disimpan mengganti yang lama seluruhnya`() {
        Kept(store).apply { set(listOf(photo("a.jpg"), photo("b.jpg"))); save() }
        Kept(store).apply { set(listOf(photo("b.jpg"), photo("c.jpg"))); save() }
        val again = Kept(store)
        assertFalse("yang batal dicentang tidak kembali", photo("a.jpg") in again)
        assertTrue(photo("b.jpg") in again)
        assertTrue(photo("c.jpg") in again)
        Kept(store).apply { set(emptyList()); save() }
        assertFalse("keranjang yang sudah dikosongkan tetap kosong", photo("b.jpg") in Kept(store))
    }

    @Test fun `nama file tidak ikut tersimpan`() {
        Kept(store).apply { add(photo("liburan-rahasia.jpg")); save() }
        assertFalse(String(store.readBytes(), Charsets.ISO_8859_1).contains("liburan"))
        assertEquals(8L, store.length())
    }

    @Test fun `catatan yang rusak dianggap kosong atau sebagian, tidak menutup aplikasi`() {
        Kept(store).apply { add(photo("a.jpg")); add(photo("b.jpg")); save() }
        store.writeBytes(store.readBytes().copyOf(13))
        val again = Kept(store)
        assertTrue(photo("a.jpg") in again)
        assertFalse(photo("b.jpg") in again)
    }

    @Test fun `yang paling lama dilupakan setelah batasnya`() {
        val kept = Kept(store, limit = 3)
        for (n in 1..4) kept.add(photo("$n.jpg"))
        assertFalse(photo("1.jpg") in kept)
        assertTrue(photo("2.jpg") in kept)
        assertTrue(photo("4.jpg") in kept)
    }
}
