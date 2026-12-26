package io.github.nyaw216.diskpulse.core

enum class Choice { DELETE, KEEP }

/** Kartu mode geser. Pilihannya dibaca dan dicatat lewat `now` dan `set`, karena bisa juga berubah dari halaman lain. */
class Deck(private val files: List<FileRec>, private val now: (FileRec) -> Choice?, private val set: (FileRec, Choice?) -> Unit) {
    var cards: List<FileRec> = files
        private set
    var at = 0
        private set
    private val before = ArrayList<Choice?>()

    val card: FileRec? get() = cards.getOrNull(at)

    /** Banyaknya tiap pilihan sejauh ini. */
    fun sorted(): Map<Choice, Int> = files.mapNotNull(now).groupingBy { it }.eachCount()

    /** Hanya yang belum dipilah. */
    fun resume() = deal(files.filter { now(it) == null })

    fun restart() = deal(files)

    private fun deal(next: List<FileRec>) {
        cards = next
        at = 0
        before.clear()
    }

    fun choose(choice: Choice) {
        val file = card ?: return
        before += now(file)
        set(file, choice)
        at++
    }

    /** Kembali satu kartu. Hasilnya pilihan yang diurungkan, supaya kartunya kembali dari sisi yang sama. */
    fun undo(): Choice? {
        if (at == 0) return null
        at--
        val undone = now(cards[at])
        set(cards[at], before.removeAt(at))
        return undone
    }
}
