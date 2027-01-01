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
    val updated: Long,
    @ColumnInfo(defaultValue = "0") val created: Long = updated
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
    @ColumnInfo(defaultValue = "''") val authorPhoto: String = "",
    @ColumnInfo(defaultValue = "'prayer'") val kind: String = "prayer",
    @ColumnInfo(defaultValue = "0") val likeCount: Int = 0,
    @ColumnInfo(defaultValue = "0") val commentCount: Int = 0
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

@Entity(primaryKeys = ["owner", "post"])
data class Liked(val owner: String, val post: String)

@Entity(primaryKeys = ["owner", "post", "id"])
data class CommentCache(
    val owner: String,
    val post: String,
    val id: String,
    val name: String,
    val photo: String,
    val text: String,
    val created: Long,
    val reply: String,
    val repliedAt: Long,
    val mine: Boolean
)

@Entity(primaryKeys = ["owner", "id"])
data class MentorRequest(val owner: String, val id: String, val text: String, val status: String, val created: Long, val booking: String = "")

@Entity(primaryKeys = ["owner", "id"])
data class Notice(val owner: String, val id: String, val message: String, val created: Long, val dismissed: Boolean = false)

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
    @ColumnInfo(defaultValue = "''") val photo: String = "",
    @ColumnInfo(defaultValue = "0") val appOwner: Boolean = false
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
    @Query("SELECT * FROM WallPost WHERE owner=:uid AND id=:id") suspend fun currentPost(uid: String, id: String): WallPost?
    @Query("SELECT id FROM WallPost WHERE owner=:uid AND status='Published' AND kind='prayer' ORDER BY created DESC LIMIT 40") suspend fun publishedIds(uid: String): List<String>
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
    @Query("SELECT post FROM Liked WHERE owner=:uid") fun liked(uid: String): Flow<List<String>>
    @Query("SELECT EXISTS(SELECT 1 FROM Liked WHERE owner=:uid AND post=:post)") suspend fun hasLiked(uid: String, post: String): Boolean
    @Query("UPDATE WallPost SET likeCount=likeCount+:by WHERE owner=:uid AND id=:id AND likeCount+:by>=0") suspend fun adjustLikes(uid: String, id: String, by: Int)
    @Query("UPDATE WallPost SET commentCount=commentCount+:by WHERE owner=:uid AND id=:id AND commentCount+:by>=0") suspend fun adjustComments(uid: String, id: String, by: Int)
    @Upsert suspend fun save(liked: Liked)
    @Query("DELETE FROM Liked WHERE owner=:uid AND post=:post") suspend fun unlike(uid: String, post: String)
    @Query("DELETE FROM Liked WHERE owner=:uid") suspend fun deleteLiked(uid: String)
    @Query("SELECT * FROM CommentCache WHERE owner=:uid AND post=:post ORDER BY created DESC") fun comments(uid: String, post: String): Flow<List<CommentCache>>
    @Query("DELETE FROM CommentCache WHERE owner=:uid AND post=:post") suspend fun clearComments(uid: String, post: String)
    @Upsert suspend fun saveComments(comments: List<CommentCache>)
    @Upsert suspend fun saveComment(comment: CommentCache)
    @Query("UPDATE CommentCache SET reply=:reply, repliedAt=:at WHERE owner=:uid AND post=:post AND id=:id")
    suspend fun setReply(uid: String, post: String, id: String, reply: String, at: Long)
    @Query("DELETE FROM CommentCache WHERE owner=:uid AND post NOT IN (SELECT id FROM WallPost WHERE owner=:uid)") suspend fun clearOrphanComments(uid: String)
    @Query("DELETE FROM CommentCache WHERE owner=:uid") suspend fun deleteComments(uid: String)
    @Query("SELECT EXISTS(SELECT 1 FROM Outbox WHERE owner=:uid AND kind=:kind AND target=:target)")
    suspend fun hasQueued(uid: String, kind: String, target: String): Boolean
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
    @Query("DELETE FROM PrayerReceipt WHERE owner=:uid AND post NOT IN (SELECT id FROM WallPost WHERE owner=:uid)") suspend fun clearOrphanReceipts(uid: String)
    @Query("DELETE FROM PrayerPreview WHERE owner=:uid AND post NOT IN (SELECT id FROM WallPost WHERE owner=:uid)") suspend fun clearOrphanPreviews(uid: String)

    @Query("SELECT * FROM Notice WHERE owner=:uid AND dismissed=0 ORDER BY created DESC") fun notices(uid: String): Flow<List<Notice>>
    // Ignoring existing rows keeps a dismissed notice hidden until the server drops it.
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun saveNotices(notices: List<Notice>)
    @Query("DELETE FROM Notice WHERE owner=:uid AND id NOT IN (:keep)") suspend fun pruneNotices(uid: String, keep: List<String>)
    @Query("UPDATE Notice SET dismissed=1 WHERE owner=:uid AND id=:id") suspend fun dismissNotice(uid: String, id: String)
    @Query("DELETE FROM Notice WHERE owner=:uid") suspend fun deleteNotices(uid: String)
}

@Database(
    entities = [Journal::class, VerseMark::class, WallPost::class, PrayerReceipt::class, PrayerPreview::class,
        Prayed::class, Liked::class, CommentCache::class, MentorRequest::class, Notice::class, Outbox::class, Member::class],
    version = 7,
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

        private val moderatorNotices = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS Notice (owner TEXT NOT NULL, id TEXT NOT NULL, message TEXT NOT NULL, " +
                    "created INTEGER NOT NULL, dismissed INTEGER NOT NULL, PRIMARY KEY(owner, id))")
            }
        }

        private val testimonies = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE WallPost ADD COLUMN kind TEXT NOT NULL DEFAULT 'prayer'")
                db.execSQL("ALTER TABLE WallPost ADD COLUMN likeCount INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE WallPost ADD COLUMN commentCount INTEGER NOT NULL DEFAULT 0")
                db.execSQL("CREATE TABLE IF NOT EXISTS Liked (owner TEXT NOT NULL, post TEXT NOT NULL, PRIMARY KEY(owner, post))")
            }
        }

        private val cachedComments = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS CommentCache (owner TEXT NOT NULL, post TEXT NOT NULL, id TEXT NOT NULL, " +
                    "name TEXT NOT NULL, photo TEXT NOT NULL, text TEXT NOT NULL, created INTEGER NOT NULL, reply TEXT NOT NULL, " +
                    "repliedAt INTEGER NOT NULL, mine INTEGER NOT NULL, PRIMARY KEY(owner, post, id))")
            }
        }

        private val ownerFlag = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE Member ADD COLUMN appOwner INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val journalCreated = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE Journal ADD COLUMN created INTEGER NOT NULL DEFAULT 0")
                db.execSQL("UPDATE Journal SET created = updated")
            }
        }

        fun open(context: Context) = Room.databaseBuilder(context, FlourishDatabase::class.java, "flourish.db")
            .addMigrations(photosAndCounts, moderatorNotices, testimonies, cachedComments, ownerFlag, journalCreated).build()
    }
}
