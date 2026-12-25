package app.pdfly.core.data

import android.content.Context
import androidx.room.*
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.Flow
import javax.inject.Singleton

@Entity(tableName = "trash")
data class TrashEntry(@PrimaryKey val id: String, val name: String, val folder: String, val isFolder: Boolean, val deletedAt: Long)

@Dao
interface TrashDao {
    @Query("SELECT * FROM trash ORDER BY deletedAt DESC") fun all(): Flow<List<TrashEntry>>
    @Query("SELECT * FROM trash WHERE id = :id") suspend fun get(id: String): TrashEntry?
    @Query("SELECT * FROM trash WHERE deletedAt < :time") suspend fun olderThan(time: Long): List<TrashEntry>
    @Insert suspend fun insert(entry: TrashEntry)
    @Query("DELETE FROM trash WHERE id = :id") suspend fun delete(id: String)
}

@Database(entities = [TrashEntry::class], version = 1, exportSchema = false)
abstract class PdflyDatabase : RoomDatabase() { abstract fun trash(): TrashDao }

@Module
@InstallIn(SingletonComponent::class)
internal object DataModule {
    @Provides @Singleton fun database(@ApplicationContext context: Context) = Room.databaseBuilder(context, PdflyDatabase::class.java, "pdfly.db").build()
    @Provides fun trash(database: PdflyDatabase) = database.trash()
}
