package app.flourish.prayer.data

import android.content.Context
import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity
data class Journal(
    @PrimaryKey val id: String,
    val body: String,
    val tags: String,
    val answered: Boolean,
    val updated: Long
)

@Entity
data class VerseMark(
    @PrimaryKey val key: String,
    val reference: String,
    val text: String,
    val bookmark: Boolean = false,
    val highlight: Boolean = false,
    val note: String = ""
)

@Entity(primaryKeys = ["owner", "id"])
data class WallPost(
    val owner: String,
    val id: String,
    val author: String,
    val text: String,
    val created: Long,
    val status: String,
    val mine: Boolean,
    @ColumnInfo(defaultValue = "0") val prayerCount: Int = 0,
    @ColumnInfo(defaultValue = "''") val authorPhoto: String = ""
)

@Entity(primaryKeys = ["owner", "post", "id"])
data class PrayerReceipt(
    val owner: String,
    val post: String,
    val id: String,
    val name: String,
    val place: String,
    @ColumnInfo(defaultValue = "''") val photo: String = ""
)

@Entity(primaryKeys = ["owner", "post", "id"])
data class PrayerPreview(val owner: String, val post: String, val id: String, val name: String, val photo: String)

@Entity(primaryKeys = ["owner", "post"])
data class Prayed(val owner: String, val post: String)

@Entity(primaryKeys = ["owner", "id"])
data class MentorRequest(val owner: String, val id: String, val text: String, val status: String, val created: Long, val booking: String = "")

@Entity
data class Outbox(
    @PrimaryKey val id: String,
    val owner: String,
    val kind: String,
    val target: String,
    val body: String,
    val created: Long,
    val error: String = ""
)

@Entity
data class Member(
    @PrimaryKey val uid: String,
    val alias: String,
    val city: String = "",
    val country: String = "",
    val plusUntil: Long = 0,
    val moderator: Boolean = false,
    @ColumnInfo(defaultValue = "''") val photo: String = ""
)

@Dao
interface Store {
    @Query("SELECT * FROM Journal ORDER BY updated DESC") fun journal(): Flow<List<Journal>>
    @Upsert suspend fun save(entry: Journal)
    @Delete suspend fun delete(entry: Journal)
    @Query("SELECT * FROM VerseMark ORDER BY reference") fun marks(): Flow<List<VerseMark>>
    @Upsert suspend fun save(mark: VerseMark)
    @Delete suspend fun delete(mark: VerseMark)

    @Query("SELECT * FROM Member WHERE uid=:uid") fun member(uid: String): Flow<Member?>
    @Query("SELECT * FROM Member WHERE uid=:uid") suspend fun currentMember(uid: String): Member?
    @Upsert suspend fun save(member: Member)
    @Query("SELECT * FROM WallPost WHERE owner=:uid ORDER BY created DESC") fun wall(uid: String): Flow<List<WallPost>>
    @Query("SELECT id FROM WallPost WHERE owner=:uid AND status='Published' ORDER BY created DESC LIMIT 40") suspend fun publishedIds(uid: String): List<String>
    @Query("DELETE FROM WallPost WHERE owner=:uid AND status NOT IN ('Queued','Not sent')") suspend fun clearWall(uid: String)
    @Upsert suspend fun save(posts: List<WallPost>)
    @Upsert suspend fun save(post: WallPost)
    @Query("UPDATE WallPost SET status=:status WHERE owner=:uid AND id=:id") suspend fun postStatus(uid: String, id: String, status: String)
    @Query("DELETE FROM WallPost WHERE owner=:uid AND id=:id") suspend fun deletePost(uid: String, id: String)
    @Query("SELECT * FROM PrayerReceipt WHERE owner=:uid AND post=:post ORDER BY name") fun receipts(uid: String, post: String): Flow<List<PrayerReceipt>>
    @Query("DELETE FROM PrayerReceipt WHERE owner=:uid AND post=:post") suspend fun clearReceipts(uid: String, post: String)
    @Upsert suspend fun saveReceipts(receipts: List<PrayerReceipt>)
    @Query("SELECT post FROM Prayed WHERE owner=:uid") fun prayed(uid: String): Flow<List<String>>
    @Query("UPDATE WallPost SET prayerCount=prayerCount+:by WHERE owner=:uid AND id=:id AND prayerCount+:by>=0") suspend fun adjustPrayers(uid: String, id: String, by: Int)
    @Query("SELECT * FROM PrayerPreview WHERE owner=:uid ORDER BY name") fun previews(uid: String): Flow<List<PrayerPreview>>
    @Query("DELETE FROM PrayerPreview WHERE owner=:uid") suspend fun clearPreviews(uid: String)
    @Query("UPDATE PrayerPreview SET name=:name, photo=:photo WHERE owner=:uid AND post=:post AND id=:id")
    suspend fun updatePreview(uid: String, post: String, id: String, name: String, photo: String)
    @Query("UPDATE WallPost SET authorPhoto=:photo WHERE owner=:uid AND mine=1") suspend fun setOwnAuthorPhoto(uid: String, photo: String)
    @Upsert suspend fun savePreviews(previews: List<PrayerPreview>)
    @Upsert suspend fun save(prayed: Prayed)
    @Query("DELETE FROM Prayed WHERE owner=:uid AND post=:post") suspend fun unpray(uid: String, post: String)
    @Query("SELECT * FROM MentorRequest WHERE owner=:uid ORDER BY created DESC") fun mentorship(uid: String): Flow<List<MentorRequest>>
    @Query("DELETE FROM MentorRequest WHERE owner=:uid AND status NOT IN ('Queued','Not sent')") suspend fun clearMentorship(uid: String)
    @Upsert suspend fun save(request: MentorRequest)
    @Upsert suspend fun saveMentorship(requests: List<MentorRequest>)
    @Query("UPDATE MentorRequest SET status=:status WHERE owner=:uid AND id=:id") suspend fun mentorStatus(uid: String, id: String, status: String)
    @Query("DELETE FROM MentorRequest WHERE owner=:uid AND id=:id") suspend fun deleteMentorRequest(uid: String, id: String)

    @Insert suspend fun enqueue(action: Outbox)
    @Query("SELECT * FROM Outbox WHERE owner=:uid AND error='' ORDER BY created,rowid") suspend fun waiting(uid: String): List<Outbox>
    @Query("SELECT * FROM Outbox WHERE owner=:uid ORDER BY created,rowid") fun outbox(uid: String): Flow<List<Outbox>>
    @Query("SELECT EXISTS(SELECT 1 FROM Prayed WHERE owner=:uid AND post=:post)") suspend fun hasPrayed(uid: String, post: String): Boolean
    @Query("UPDATE Outbox SET error=:error WHERE id=:id") suspend fun error(id: String, error: String)
    @Query("DELETE FROM Outbox WHERE id=:id") suspend fun finish(id: String)
    @Query("DELETE FROM Member WHERE uid=:uid") suspend fun deleteMember(uid: String)
    @Query("DELETE FROM WallPost WHERE owner=:uid") suspend fun deleteWall(uid: String)
    @Query("DELETE FROM MentorRequest WHERE owner=:uid") suspend fun deleteMentorship(uid: String)
    @Query("DELETE FROM PrayerReceipt WHERE owner=:uid") suspend fun deleteReceipts(uid: String)
    @Query("DELETE FROM Outbox WHERE owner=:uid") suspend fun deleteOutbox(uid: String)
    @Query("DELETE FROM Prayed WHERE owner=:uid") suspend fun deletePrayed(uid: String)
}

@Database(
    entities = [Journal::class, VerseMark::class, WallPost::class, PrayerReceipt::class, PrayerPreview::class,
        Prayed::class, MentorRequest::class, Outbox::class, Member::class],
    version = 2,
    exportSchema = false
)
abstract class FlourishDatabase : RoomDatabase() {
    abstract fun store(): Store

    companion object {
        private val photosAndCounts = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE WallPost ADD COLUMN prayerCount INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE WallPost ADD COLUMN authorPhoto TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE PrayerReceipt ADD COLUMN photo TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE Member ADD COLUMN photo TEXT NOT NULL DEFAULT ''")
                db.execSQL("CREATE TABLE IF NOT EXISTS PrayerPreview (owner TEXT NOT NULL, post TEXT NOT NULL, " +
                    "id TEXT NOT NULL, name TEXT NOT NULL, photo TEXT NOT NULL, PRIMARY KEY(owner, post, id))")
            }
        }

        fun open(context: Context) = Room.databaseBuilder(context, FlourishDatabase::class.java, "flourish.db")
            .addMigrations(photosAndCounts).build()
    }
}
