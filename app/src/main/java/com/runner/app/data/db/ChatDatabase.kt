package com.runner.app.data.db

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Upsert
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

/** Сессия чата — одна строка в боковом меню. */
@Entity(tableName = "sessions")
data class SessionEntity(
    @PrimaryKey val id: String,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long,
    /** Закреплённые висят в отдельной секции сверху, вне хронологии. */
    val isPinned: Boolean = false,
    /**
     * Полный контекст диалога (JSON-массив сообщений OpenAI).
     * Хранится как есть, иначе после перезапуска нельзя восстановить
     * структуру tool_calls и агент теряет связь между шагами.
     */
    val contextJson: String = "",
    /** Название модели нейросети, которая последней использовалась в этой сессии. */
    val lastModel: String? = null,
    /** Сводка после /compact: подмешивается в системный промпт. */
    val compactSummary: String? = null
)

/** Сообщение сессии. role — имя MessageRole, чтобы слой БД не зависел от UI. */
@Entity(
    tableName = "messages",
    foreignKeys = [
        ForeignKey(
            entity = SessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index("sessionId"),
        Index(value = ["sessionId", "createdAt"], name = "index_messages_sessionId_createdAt")
    ]
)
data class MessageEntity(
    @PrimaryKey val id: String,
    val sessionId: String,
    val role: String,
    val content: String,
    val toolName: String? = null,
    val toolArgs: String? = null,
    val toolOutput: String? = null,
    val isError: Boolean = false,
    val isDeclined: Boolean = false,
    val createdAt: Long,
    /** Полное время ответа агента в миллисекундах. */
    val durationMs: Long? = null,
    /** Время работы конкретного инструмента. */
    val toolDurationMs: Long? = null,
    /** Текст размышлений thinking-модели, показывается под катом. */
    val reasoningText: String? = null,
    val reasoningMs: Long? = null,
    val promptTokens: Int? = null,
    val completionTokens: Int? = null,
    val tokensPerSecond: Double? = null,
    /** JSON-список путей к прикреплённым изображениям. */
    val imageUris: String? = null,
    /** JSON-список источников веб-поиска для шторки под карточкой инструмента. */
    val sourcesJson: String? = null,
    /** JSON-список файловых изменений шага: создан/изменён/удалён. */
    val changesJson: String? = null,
    /** JSON-список прикреплённых документов: путь, имя, тип, размер. */
    val attachmentsJson: String? = null,
    /** JSON-список файлов-артефактов Python-песочницы (/workspace/output/). */
    val sandboxArtifactsJson: String? = null
)

/**
 * Своя команда поля ввода: /review, /test и подобные.
 *
 * Имя хранится без слэша и в нижнем регистре. Промпт — шаблон, в который
 * подставляется текст после команды. Уникальный индекс не даёт двум
 * командам называться одинаково.
 */
@Entity(
    tableName = "custom_commands",
    indices = [Index(value = ["name"], unique = true)]
)
data class CustomCommandEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String = "",
    val prompt: String,
    val argsHint: String = "",
    val createdAt: Long,
    val updatedAt: Long
)

/**
 * Долговременный факт памяти о пользователе (например, рабочие пути, привычки, стиль ответов).
 *
 * [profileId] == "" означает глобальный факт для всех профилей инструкций; непустое значение
 * привязывает факт к конкретному профилю ([com.runner.app.data.InstructionProfile.id]).
 */
@Entity(
    tableName = "user_memories",
    indices = [
        Index(value = ["profileId"], name = "index_user_memories_profileId"),
        Index(value = ["enabled"], name = "index_user_memories_enabled"),
        Index(value = ["updatedAt"], name = "index_user_memories_updatedAt")
    ]
)
data class UserMemoryEntity(
    @PrimaryKey val id: String,
    val content: String,
    val category: String = "general",
    val profileId: String = "",
    val enabled: Boolean = true,
    val createdAt: Long,
    val updatedAt: Long
)

/**
 * Совпадение в сообщении. Нужно, чтобы в списке чатов было видно, ПОЧЕМУ сессия
 * попала в выдачу: поиск идёт и по содержимому, а не только по названию.
 */
data class MessageMatch(
    val sessionId: String,
    val content: String,
    val createdAt: Long
)

@Dao
interface ChatDao {

    @Query("""
        SELECT s.* FROM sessions s
        WHERE EXISTS (SELECT 1 FROM messages m WHERE m.sessionId = s.id)
        ORDER BY s.isPinned DESC, s.updatedAt DESC
    """)
    fun observeSessions(): Flow<List<SessionEntity>>

    /**
     * Поиск по названию сессии И по содержимому сообщений.
     *
     * LIKE, а не FTS. Для русского текста встроенный токенизатор FTS почти
     * бесполезен (стемминга нет), а FTS-таблица потребовала бы миграции схемы
     * и триггеров для синхронизации. На личной истории поиск подстрокой
     * предсказуем и не трогает базу.
     *
     * `ESCAPE '\'` обязателен: без него `%` и `_` в запросе работают как
     * шаблон LIKE, и поиск «50%» находил бы лишнее. Экранирует запрос
     * ChatRepository.escapeLike — единственное место, через которое запрос
     * попадает сюда.
     */
    @Query("""
        SELECT s.* FROM sessions s
        WHERE EXISTS (SELECT 1 FROM messages m WHERE m.sessionId = s.id)
          AND (
            s.title LIKE '%' || :query || '%' ESCAPE '\'
            OR EXISTS (
                SELECT 1 FROM messages m2
                WHERE m2.sessionId = s.id AND m2.content LIKE '%' || :query || '%' ESCAPE '\'
            )
          )
        ORDER BY s.isPinned DESC, s.updatedAt DESC
    """)
    fun searchSessionsFullText(query: String): Flow<List<SessionEntity>>

    /** Строки с совпадением — из них собирается сниппет. Новые сверху. */
    @Query("""
        SELECT sessionId, content, createdAt FROM messages
        WHERE content LIKE '%' || :query || '%' ESCAPE '\'
        ORDER BY createdAt DESC
        LIMIT 400
    """)
    suspend fun findMessageMatches(query: String): List<MessageMatch>

    @Query("""
        SELECT s.* FROM sessions s
        WHERE NOT EXISTS (SELECT 1 FROM messages m WHERE m.sessionId = s.id)
        ORDER BY s.updatedAt DESC LIMIT 1
    """)
    suspend fun getRecentEmptySession(): SessionEntity?

    @Query("SELECT * FROM messages WHERE sessionId = :sessionId ORDER BY createdAt ASC")
    suspend fun loadMessages(sessionId: String): List<MessageEntity>

    @Query("SELECT * FROM messages WHERE sessionId = :sessionId AND createdAt > :timestamp")
    suspend fun loadMessagesAfter(sessionId: String, timestamp: Long): List<MessageEntity>

    @Query("SELECT imageUris FROM messages WHERE imageUris IS NOT NULL AND imageUris != ''")
    suspend fun loadAllImageUris(): List<String?>

    @Query("SELECT attachmentsJson FROM messages WHERE attachmentsJson IS NOT NULL AND attachmentsJson != ''")
    suspend fun loadAllAttachmentsJson(): List<String?>

    @Query("SELECT * FROM sessions WHERE id = :id LIMIT 1")
    suspend fun getSession(id: String): SessionEntity?

    @Query("UPDATE sessions SET contextJson = :context WHERE id = :id")
    suspend fun updateContext(id: String, context: String)

    // IGNORE, а не REPLACE: REPLACE удаляет и вставляет строку заново, а это
    // каскадом снесло бы все сообщения сессии.
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSession(session: SessionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: MessageEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessages(messages: List<MessageEntity>)

    @Query("UPDATE sessions SET title = :title, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateSessionTitle(id: String, title: String, updatedAt: Long)

    @Query("UPDATE sessions SET isPinned = :pinned WHERE id = :id")
    suspend fun setSessionPinned(id: String, pinned: Boolean)

    @Query("UPDATE sessions SET lastModel = :model WHERE id = :id")
    suspend fun updateLastModel(id: String, model: String)

    @Query("UPDATE sessions SET compactSummary = :summary WHERE id = :id")
    suspend fun updateCompactSummary(id: String, summary: String?)

    @Query("UPDATE sessions SET updatedAt = :updatedAt WHERE id = :id")
    suspend fun touchSession(id: String, updatedAt: Long)

    @Query("DELETE FROM messages WHERE sessionId = :sessionId")
    suspend fun deleteMessagesOf(sessionId: String)

    /** Хвост после указанного момента. Нужен при повторе: старый ответ убираем. */
    @Query("DELETE FROM messages WHERE sessionId = :sessionId AND createdAt > :timestamp")
    suspend fun deleteMessagesAfter(sessionId: String, timestamp: Long)

    @Query("DELETE FROM sessions WHERE id = :id")
    suspend fun deleteSession(id: String)

    @Transaction
    suspend fun saveMessageAndTouch(message: MessageEntity, updatedAt: Long): Boolean {
        if (getSession(message.sessionId) == null) return false
        insertMessage(message)
        touchSession(message.sessionId, updatedAt)
        return true
    }

    @Transaction
    suspend fun insertSessionWithMessages(session: SessionEntity, messages: List<MessageEntity>) {
        insertSession(session)
        if (messages.isNotEmpty()) {
            insertMessages(messages)
        }
    }

    @Transaction
    suspend fun deleteSessionCascade(id: String) {
        deleteMessagesOf(id)
        deleteSession(id)
    }

    @Transaction
    suspend fun deleteSessionReturningMessages(id: String): List<MessageEntity> {
        val removed = loadMessages(id)
        deleteMessagesOf(id)
        deleteSession(id)
        return removed
    }

    @Transaction
    suspend fun deleteMessagesAfterReturning(sessionId: String, timestamp: Long): List<MessageEntity> {
        val removed = loadMessagesAfter(sessionId, timestamp)
        deleteMessagesAfter(sessionId, timestamp)
        return removed
    }

    // --- Свои команды ---

    @Query("SELECT * FROM custom_commands ORDER BY name COLLATE NOCASE ASC")
    fun observeCustomCommands(): Flow<List<CustomCommandEntity>>

    @Query("SELECT * FROM custom_commands WHERE id = :id LIMIT 1")
    suspend fun getCustomCommand(id: String): CustomCommandEntity?

    @Query("SELECT COUNT(*) FROM custom_commands WHERE name = :name AND id != :excludeId")
    suspend fun countCustomCommands(name: String, excludeId: String): Int

    @Upsert
    suspend fun upsertCustomCommand(command: CustomCommandEntity)

    @Query("DELETE FROM custom_commands WHERE id = :id")
    suspend fun deleteCustomCommand(id: String)

    // --- Память о пользователе ---

    @Query("SELECT * FROM user_memories ORDER BY enabled DESC, updatedAt DESC")
    fun observeUserMemories(): Flow<List<UserMemoryEntity>>

    @Query("SELECT * FROM user_memories ORDER BY updatedAt DESC")
    suspend fun loadAllUserMemories(): List<UserMemoryEntity>

    @Query("""
        SELECT * FROM user_memories
        WHERE enabled = 1 AND (profileId = '' OR profileId = :profileId)
        ORDER BY updatedAt DESC
    """)
    suspend fun loadActiveMemoriesForProfile(profileId: String): List<UserMemoryEntity>

    @Query("SELECT * FROM user_memories WHERE id = :id LIMIT 1")
    suspend fun getUserMemory(id: String): UserMemoryEntity?

    @Upsert
    suspend fun upsertUserMemory(memory: UserMemoryEntity)

    @Query("UPDATE user_memories SET enabled = :enabled, updatedAt = :updatedAt WHERE id = :id")
    suspend fun setUserMemoryEnabled(id: String, enabled: Boolean, updatedAt: Long)

    @Query("DELETE FROM user_memories WHERE id = :id")
    suspend fun deleteUserMemory(id: String)

    @Query("DELETE FROM user_memories")
    suspend fun clearAllUserMemories()
}

@Database(
    entities = [
        SessionEntity::class,
        MessageEntity::class,
        CustomCommandEntity::class,
        UserMemoryEntity::class
    ],
    version = 13,
    exportSchema = false
)
abstract class ChatDatabase : RoomDatabase() {

    abstract fun chatDao(): ChatDao

    companion object {
        @Volatile
        private var instance: ChatDatabase? = null

        /**
         * v1 -> v2: добавлены тайминги, размышления и счётчики токенов.
         * Все колонки nullable, поэтому ALTER TABLE без DEFAULT: существующая
         * история чатов остаётся на месте.
         */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN durationMs INTEGER")
                db.execSQL("ALTER TABLE messages ADD COLUMN toolDurationMs INTEGER")
                db.execSQL("ALTER TABLE messages ADD COLUMN reasoningText TEXT")
                db.execSQL("ALTER TABLE messages ADD COLUMN reasoningMs INTEGER")
                db.execSQL("ALTER TABLE messages ADD COLUMN promptTokens INTEGER")
                db.execSQL("ALTER TABLE messages ADD COLUMN completionTokens INTEGER")
                db.execSQL("ALTER TABLE messages ADD COLUMN tokensPerSecond REAL")
            }
        }

        /**
         * v2 -> v3: закрепление чатов. Колонка NOT NULL с дефолтом:
         * существующие сессии становятся незакреплёнными.
         */
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE sessions ADD COLUMN isPinned INTEGER NOT NULL DEFAULT 0")
            }
        }

        /**
         * v3 -> v4: прикрепление изображений к сообщениям.
         */
        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN imageUris TEXT")
            }
        }

        /**
         * v4 -> v5: последняя использованная модель в сессии.
         */
        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE sessions ADD COLUMN lastModel TEXT")
            }
        }

        /**
         * v5 -> v6: источники веб-поиска рядом с карточкой инструмента.
         */
        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN sourcesJson TEXT")
            }
        }

        /**
         * v6 -> v7: файловые изменения шага для карточек «создан/изменён/удалён».
         */
        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN changesJson TEXT")
            }
        }

        /**
         * v8 -> v9: сводка контекста после /compact.
         */
        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE sessions ADD COLUMN compactSummary TEXT")
            }
        }

        /**
         * v9 -> v10: вложения-документы в пользовательских сообщениях.
         */
        private val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN attachmentsJson TEXT")
            }
        }

        /**
         * v10 -> v11: составной индекс (sessionId, createdAt) для быстрой загрузки
         * и обрезки хвоста сообщений сессии.
         */
        private val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_messages_sessionId_createdAt " +
                            "ON messages (sessionId, createdAt)"
                )
            }
        }

        /**
         * v7 -> v8: свои команды. Таблица новая, история чатов не меняется.
         */
        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS custom_commands (
                        id TEXT NOT NULL,
                        name TEXT NOT NULL,
                        description TEXT NOT NULL,
                        prompt TEXT NOT NULL,
                        argsHint TEXT NOT NULL,
                        createdAt INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL,
                        PRIMARY KEY(id)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS index_custom_commands_name " +
                            "ON custom_commands (name)"
                )
            }
        }

        /**
         * v11 -> v12: память о пользователе (таблица user_memories).
         */
        internal val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS user_memories (
                        id TEXT NOT NULL,
                        content TEXT NOT NULL,
                        category TEXT NOT NULL,
                        profileId TEXT NOT NULL,
                        enabled INTEGER NOT NULL,
                        createdAt INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL,
                        PRIMARY KEY(id)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_user_memories_profileId " +
                            "ON user_memories (profileId)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_user_memories_enabled " +
                            "ON user_memories (enabled)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_user_memories_updatedAt " +
                            "ON user_memories (updatedAt)"
                )
            }
        }

        /**
         * v12 -> v13: артефакты Python-песочницы (/workspace/output/) у сообщений инструментов.
         */
        internal val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN sandboxArtifactsJson TEXT")
            }
        }

        fun get(context: Context): ChatDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    ChatDatabase::class.java,
                    "runner_chat.db"
                )
                    .addMigrations(
                        MIGRATION_1_2,
                        MIGRATION_2_3,
                        MIGRATION_3_4,
                        MIGRATION_4_5,
                        MIGRATION_5_6,
                        MIGRATION_6_7,
                        MIGRATION_7_8,
                        MIGRATION_8_9,
                        MIGRATION_9_10,
                        MIGRATION_10_11,
                        MIGRATION_11_12,
                        MIGRATION_12_13
                    )
                    .fallbackToDestructiveMigrationOnDowngrade()
                    .build()
                    .also { instance = it }
            }
    }
}
