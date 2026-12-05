package io.github.senk39.droid39.data

import java.text.Normalizer

/**
 * Ścieżki playlist w grupach: „komputer” – bez przedrostka („Folder/Nazwa.m3u8”), „telefon” – z przedrostkiem
 * „tel:” („tel:Folder/Nazwa.m3u8”); folder „tel:” to korzeń grupy „telefon”. Jak Library.split_group w 39player.
 */
object PlPath {
    fun group(rel: String): String = if (rel.startsWith("tel:")) "tel" else "pc"
    fun prefix(gid: String): String = if (gid == "pc") "" else "$gid:"
    fun rest(rel: String): String = rel.removePrefix(prefix(group(rel)))

    /** Folder nadrzędny z przedrostkiem grupy: „tel:A/B.m3u8” → „tel:A”, „tel:B.m3u8” → „tel:”, „B.m3u8” → „”. */
    fun parent(rel: String): String = prefix(group(rel)) + rest(rel).substringBeforeLast('/', "")

    fun join(folder: String, name: String): String {
        val r = rest(folder)
        return prefix(group(folder)) + if (r.isEmpty()) name else "$r/$name"
    }

    /** Nazwa ostatniego elementu („tel:A/B.m3u8” → „B.m3u8”). */
    fun name(rel: String): String = rest(rel).substringAfterLast('/')

    /** Nazwa playlisty do wyświetlenia (bez rozszerzenia). */
    fun title(rel: String): String = name(rel).let { n -> if (n.endsWith(".m3u8", true) || n.endsWith(".m3u", true)) n.substringBeforeLast('.') else n }

    fun isGroupRoot(folder: String): Boolean = rest(folder).isEmpty()
}

/** Import / eksport plików playlist (.m3u, .m3u8) – dopasowanie wpisów do biblioteki jak pl_io w 39player. */
object PlaylistIO {
    data class RawEntry(val path: String, val title: String)

    enum class How { EXACT, SUFFIX, FUZZY_NAME, FUZZY_NUMBER, FUZZY_ELSEWHERE, MISSING }

    data class Match(val entry: RawEntry, val trackId: Int?, val how: How, val rel: String = "") {
        val fuzzy get() = how == How.FUZZY_NAME || how == How.FUZZY_NUMBER || how == How.FUZZY_ELSEWHERE
    }

    fun parse(text: String): List<RawEntry> {
        val out = ArrayList<RawEntry>()
        var title = ""
        for (raw in text.lineSequence()) {
            val line = raw.trim().trimStart(Char(0xFEFF))
            if (line.isEmpty()) continue
            if (line.startsWith("#")) {
                if (line.startsWith("#EXTINF:", ignoreCase = true)) title = line.substring(8).substringAfter(',', "").trim()
                continue
            }
            var p = line
            if (p.startsWith("file://", true)) p = java.net.URLDecoder.decode(p.substring(7), "UTF-8").let {
                if (Regex("^/[A-Za-z]:").containsMatchIn(it)) it.substring(1) else it.trimStart('/')
            }
            out += RawEntry(p, title)
            title = ""
        }
        return out
    }

    /** Tekst pliku: UTF-8 (z BOM albo bez), a gdy to nie UTF-8 – Windows-1250 (starsze playlisty z PC). */
    fun decode(bytes: ByteArray): String {
        val utf = Charsets.UTF_8.newDecoder()
        return try {
            utf.decode(java.nio.ByteBuffer.wrap(bytes)).toString()
        } catch (e: java.nio.charset.CharacterCodingException) {
            String(bytes, charset("windows-1250"))
        }
    }

    private fun nfc(s: String) = Normalizer.normalize(s, Normalizer.Form.NFC)
    private fun normRel(p: String) = nfc(p.replace('\\', '/')).trim('/').lowercase()

    /** Nazwa pliku do porównań: bez rozszerzenia, znaków spoza ASCII, interpunkcji i wielkości liter. */
    fun skeleton(name: String): String {
        var base = name.substringAfterLast('/')
        if ('.' in base) base = base.substringBeforeLast('.')
        base = Normalizer.normalize(base, Normalizer.Form.NFKD).filter { it.code < 128 }
        return base.lowercase().replace(Regex("[^0-9a-z]+"), "")
    }

    private val trackNoRe = Regex("^\\s*(\\d{1,3})\\s*[-.)_ ]")
    fun trackNo(name: String): String? = trackNoRe.find(name.substringAfterLast('/'))?.groupValues?.get(1)?.toInt()?.toString()
    fun skeletonNoNum(name: String): String = skeleton(trackNoRe.replaceFirst(name.substringAfterLast('/'), ""))

    /** Podobieństwo nazw (0..1) – 2·NWP / suma długości, jak SequenceMatcher.ratio w 39player (przybliżenie). */
    fun similarity(a: String, b: String): Double {
        val x = skeletonNoNum(a)
        val y = skeletonNoNum(b)
        if (x.isEmpty() || y.isEmpty()) return 0.0
        val prev = IntArray(y.length + 1)
        val cur = IntArray(y.length + 1)
        for (i in 1..x.length) {
            for (j in 1..y.length) cur[j] = if (x[i - 1] == y[j - 1]) prev[j - 1] + 1 else maxOf(prev[j], cur[j - 1])
            System.arraycopy(cur, 0, prev, 0, cur.size)
        }
        return 2.0 * prev[y.length] / (x.length + y.length)
    }

    /** Dopasowanie wpisów do utworów biblioteki: [rels] – {id: ścieżka względem folderu muzyki}. */
    class Matcher(rels: Map<Int, String>) {
        private val rels = rels.mapValues { it.value.replace('\\', '/') }
        private val byRel = HashMap<String, Int>().also { m -> this.rels.forEach { (i, r) -> m[normRel(r)] = i } }
        private val byFolder = HashMap<String, MutableList<Int>>()
        private val bySkel = HashMap<String, MutableList<Int>>()
        private val bySkelNoNum = HashMap<String, MutableList<Int>>()
        val prefixes = HashMap<String, Int>()

        init {
            for ((i, r) in this.rels) {
                byFolder.getOrPut(normRel(r).substringBeforeLast('/', "")) { ArrayList() } += i
                bySkel.getOrPut(skeleton(r)) { ArrayList() } += i
                bySkelNoNum.getOrPut(skeletonNoNum(r)) { ArrayList() } += i
            }
        }

        fun match(e: RawEntry): Match {
            val raw = e.path.replace('\\', '/').trim('/')
            val parts = normRel(raw).split('/').filter { it.isNotEmpty() }
            if (parts.isEmpty()) return Match(e, null, How.MISSING)
            for (k in parts.indices) {
                val tid = byRel[parts.drop(k).joinToString("/")] ?: continue
                if (k > 0) prefixes.merge(raw.split('/').take(k).joinToString("/") + "/", 1, Int::plus)
                return Match(e, tid, if (k > 0) How.SUFFIX else How.EXACT, rels[tid]!!)
            }
            val folderParts = parts.dropLast(1)
            val folder = folderParts.indices.asSequence().map { folderParts.drop(it).joinToString("/") }.firstOrNull { it in byFolder }
            val sk = skeleton(parts.last())
            if (folder != null) {
                val same = byFolder[folder]!!.filter { sk.isNotEmpty() && skeleton(rels[it]!!) == sk }
                if (same.size == 1) return Match(e, same[0], How.FUZZY_NAME, rels[same[0]]!!)
                val no = trackNo(parts.last())
                var best: Int? = null
                var bestR = 0.0
                for (i in byFolder[folder]!!) {
                    val r = similarity(parts.last(), rels[i]!!)
                    val need = if (no != null && trackNo(rels[i]!!) == no) 0.55 else 0.8
                    if (r >= need && r > bestR) { best = i; bestR = r }
                }
                if (best != null) {
                    val how = if (no != null && trackNo(rels[best]!!) == no) How.FUZZY_NUMBER else How.FUZZY_NAME
                    return Match(e, best, how, rels[best]!!)
                }
            }
            if (sk.length >= 6) bySkel[sk]?.singleOrNull()?.let { return Match(e, it, How.FUZZY_ELSEWHERE, rels[it]!!) }
            val skn = skeletonNoNum(parts.last())
            if (skn.length >= 8) bySkelNoNum[skn]?.singleOrNull()?.let { return Match(e, it, How.FUZZY_ELSEWHERE, rels[it]!!) }
            return Match(e, null, How.MISSING)
        }

        fun commonPrefix(): String = prefixes.maxByOrNull { it.value }?.key ?: ""
    }

    /** Wynik importu jednej playlisty. */
    data class Imported(
        val source: String, val name: String, val rel: String?, val entries: Int, val ids: List<Int>,
        val matches: List<Match>, val duplicates: Int, val error: String? = null,
    )

    fun matchEntries(entries: List<RawEntry>, matcher: Matcher): Triple<List<Int>, List<Match>, Int> {
        val ids = ArrayList<Int>()
        val seen = HashSet<Int>()
        val matches = entries.map { matcher.match(it) }
        var dups = 0
        for (m in matches) {
            val tid = m.trackId ?: continue
            if (seen.add(tid)) ids += tid else dups++
        }
        return Triple(ids, matches, dups)
    }

    /** Raport importu (zwykły tekst – do okna i do udostępnienia). */
    fun report(results: List<Imported>, prefix: String): String {
        val all = results.flatMap { r -> r.matches.map { r to it } }
        val ok = all.count { it.second.how == How.EXACT || it.second.how == How.SUFFIX }
        val fz = all.filter { it.second.fuzzy }
        val miss = all.filter { it.second.how == How.MISSING }
        val sb = StringBuilder()
        sb.appendLine("Playlisty: ${results.size} (z błędem: ${results.count { it.error != null }})")
        sb.appendLine("Wpisy: ${all.size} · pewne: $ok · przybliżone: ${fz.size} · bez dopasowania: ${miss.size}")
        sb.appendLine("Powtórzone utwory w playlistach (zapisane raz): ${results.sumOf { it.duplicates }}")
        if (prefix.isNotEmpty()) sb.appendLine("Pominięty początek ścieżek: $prefix")
        sb.appendLine()
        for (r in results) {
            sb.appendLine("• ${r.name}: ${r.ids.size} utw." + (if (r.matches.any { it.fuzzy }) ", przybliżone ${r.matches.count { it.fuzzy }}" else "") +
                (if (r.matches.any { it.how == How.MISSING }) ", brak ${r.matches.count { it.how == How.MISSING }}" else "") +
                (r.error?.let { " – błąd: $it" } ?: ""))
        }
        if (fz.isNotEmpty()) {
            sb.appendLine().appendLine("Dopasowane z przybliżeniem (do sprawdzenia):")
            fz.map { it.second }.distinctBy { it.entry.path }.forEach { m ->
                sb.appendLine("  ${m.entry.path}").appendLine("    → ${m.rel}")
            }
        }
        if (miss.isNotEmpty()) {
            sb.appendLine().appendLine("Bez dopasowania (pominięte):")
            miss.map { it.first.name to it.second.entry.path }.groupBy({ it.second }, { it.first }).toSortedMap(String.CASE_INSENSITIVE_ORDER)
                .forEach { (path, lists) -> sb.appendLine("  $path (${lists.distinct().joinToString(", ")})") }
        }
        return sb.toString()
    }

    /** Treść pliku .m3u8: #EXTINF jak w 39player („Tytuł - Wykonawca”), ścieżka = [prefix] + ścieżka względna. */
    fun format(rows: List<TrackRow>, prefix: String): String {
        val sb = StringBuilder("#EXTM3U\r\n")
        for (r in rows) {
            sb.append("#EXTINF:").append(r.duration.toInt()).append(',').append(r.title).append(" - ").append(r.artist).append("\r\n")
            sb.append(if (prefix.isEmpty()) r.rel else prefix.trimEnd('/') + "/" + r.rel).append("\r\n")
        }
        return sb.toString()
    }

    /**
     * Początek ścieżek w eksporcie: folder kopii biblioteki na karcie („/storage/0123-4567/Music” albo folder
     * wybrany w systemie – content://…/tree/0123-4567%3AMusic) → „0123-4567/Music/”, jak w playlistach telefonu.
     */
    fun phonePrefix(mirror: String?): String {
        if (mirror.isNullOrBlank()) return ""
        if (mirror.startsWith("/storage/")) return mirror.removePrefix("/storage/").trimEnd('/') + "/"
        if (mirror.startsWith("content://")) {
            val id = runCatching { android.provider.DocumentsContract.getTreeDocumentId(android.net.Uri.parse(mirror)) }.getOrNull() ?: return ""
            return id.replace(':', '/').trimEnd('/') + "/"
        }
        return ""
    }
}
