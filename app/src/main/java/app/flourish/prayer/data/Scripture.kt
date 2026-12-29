package app.flourish.prayer.data

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import app.flourish.prayer.domain.Passage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class Book(val code: String, val name: String, val chapters: Int)
enum class BibleVersion(val id: String, val fullName: String, val abbreviation: String, val assetName: String) {
    BSB("bsb", "Berean Standard Bible", "BSB", "bsb-v1.db"),
    WEB("web", "World English Bible", "WEB", "web-v1.db"),
    KJV("kjv", "King James Version", "KJV", "kjv-v1.db");

    val displayName get() = "$fullName ($abbreviation)"

    fun markKey(referenceKey: String) = if (this == WEB) referenceKey else "$id|$referenceKey"

    companion object {
        fun fromId(id: String?) = entries.firstOrNull { it.id == id } ?: BSB
        fun fromMarkKey(key: String) = entries.firstOrNull { it != WEB && key.startsWith("${it.id}|") } ?: WEB
        fun referenceKey(markKey: String): String {
            val version = fromMarkKey(markKey)
            return if (version == WEB) markKey else markKey.removePrefix("${version.id}|")
        }
    }
}

data class Verse(
    val book: String,
    val name: String,
    val chapter: Int,
    val first: Int,
    val last: Int,
    val text: String,
    val version: BibleVersion
) {
    val referenceKey get() = "$book:$chapter:$first"
    val key get() = version.markKey(referenceKey)
    val reference get() = "$name $chapter:$first" + if (last > first) "-$last" else ""
}

class Scripture(private val context: Context) {
    private val databases = mutableMapOf<BibleVersion, SQLiteDatabase>()

    @Synchronized
    private fun database(version: BibleVersion) = databases.getOrPut(version) {
        val name = version.assetName
        val target = context.getDatabasePath(name)
        if (!target.isFile) {
            check(target.parentFile?.mkdirs() == true || target.parentFile?.isDirectory == true)
            val partial = File(target.parentFile, "$name.part")
            context.assets.open(name).use { input -> partial.outputStream().use { input.copyTo(it) } }
            check(partial.renameTo(target)) { "Could not install the offline Bible" }
        }
        SQLiteDatabase.openDatabase(target.path, null, SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS)
    }

    suspend fun books(version: BibleVersion): List<Book> = withContext(Dispatchers.IO) {
        database(version).rawQuery("""
            SELECT b.code,b.name,max(v.chapter) FROM books b JOIN verses v ON v.book=b.id GROUP BY b.id ORDER BY b.id
        """.trimIndent(), null).use { c ->
            buildList { while (c.moveToNext()) add(Book(c.getString(0), c.getString(1), c.getInt(2))) }
        }
    }

    suspend fun read(passage: Passage, version: BibleVersion): List<Verse> = withContext(Dispatchers.IO) {
        query("WHERE b.code=? AND v.chapter=? AND v.last>=? AND v.verse<=? ORDER BY v.verse",
            arrayOf(passage.book, passage.chapter.toString(), passage.first.toString(), passage.last.toString()), version)
    }

    suspend fun search(text: String, version: BibleVersion): List<Verse> = withContext(Dispatchers.IO) {
        val words = Regex("[\\p{L}\\p{N}]+").findAll(text).take(10).map { "\"${it.value}\"" }.toList()
        if (words.isEmpty()) emptyList() else query(
            "WHERE v.id IN (SELECT docid FROM verse_search WHERE verse_search MATCH ? LIMIT 100) ORDER BY v.id",
            arrayOf(words.joinToString(" ")), version
        )
    }

    private fun query(suffix: String, args: Array<String>, version: BibleVersion): List<Verse> =
        database(version).rawQuery("SELECT b.code,b.name,v.chapter,v.verse,v.last,v.text FROM verses v JOIN books b ON v.book=b.id $suffix", args)
            .use { c -> buildList { while (c.moveToNext()) add(c.verse(version)) } }

    private fun Cursor.verse(version: BibleVersion) =
        Verse(getString(0), getString(1), getInt(2), getInt(3), getInt(4), getString(5), version)
}
