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
    indices = [Index("sessionId")]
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
    val attachmentsJson: String? = null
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
 * Совпадение в сообщении. Нужно, чтобы в списке чатов было видно, ПОЧЕМУ сессия
 * попала в выдачу: поиск идёт и по содержимому, а не только по названию.
 */
data class MessageMatch(
    val sessionId: String,
    val content: String,
    val createdAt: Long
)

/** Лёгкая проекция путей к файлам сообщения для безопасной очистки при удалении сессии. */
data class MessageMediaPaths(
    val imageUris: String?,
    val attachmentsJson: String?
)

@Dao
interface ChatDao {

    // Не тянем многомегабайтный contextJson в CursorWindow ради списка чатов:
    // иначе единственная длинная сессия роняет старт с SQLiteBlobTooBigException.
    // Признак Live-сессии («"ui_») вычисляем прямо в SQLite.
    @Query("""
        SELECT s.id, s.title, s.createdAt, s.updatedAt, s.isPinned,
               CASE WHEN instr(s.contextJson, '"ui_') > 0 THEN '"ui_' ELSE '' END AS contextJson,
               s.lastModel,
               NULL AS compactSummary
        FROM sessions s
        WHERE (SELECT COUNT(*) FROM messages m WHERE m.sessionId = s.id) > 0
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
        SELECT s.id, s.title, s.createdAt, s.updatedAt, s.isPinned,
               CASE WHEN instr(s.contextJson, '"ui_') > 0 THEN '"ui_' ELSE '' END AS contextJson,
               s.lastModel,
               NULL AS compactSummary
        FROM sessions s
        WHERE (SELECT COUNT(*) FROM messages m WHERE m.sessionId = s.id) > 0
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

    /** Поиск вариантов регистра для не-ASCII (кириллица): SQLite LIKE регистронезависим только для ASCII. */
    @Query("""
        SELECT sessionId, content, createdAt FROM messages
        WHERE content LIKE '%' || :qLower || '%' ESCAPE '\'
           OR content LIKE '%' || :qTitle || '%' ESCAPE '\'
           OR content LIKE '%' || :qUpper || '%' ESCAPE '\'
        ORDER BY createdAt DESC
        LIMIT 400
    """)
    suspend fun findMessageMatchesCaseVariants(
        qLower: String,
        qTitle: String,
        qUpper: String
    ): List<MessageMatch>

    /** Свежие сообщения для регистронезависимого Unicode-поиска на уровне Kotlin. */
    @Query("""
        SELECT sessionId, content, createdAt FROM messages
        ORDER BY createdAt DESC
        LIMIT 4000
    """)
    suspend fun loadRecentMessagesForSearch(): List<MessageMatch>

    /** Все пути к изображениям, на которые ссылаются сохранённые чаты (для безопасной очистки кэша). */
    @Query("SELECT DISTINCT imageUris FROM messages WHERE imageUris IS NOT NULL AND imageUris != ''")
    suspend fun loadAllReferencedImageUris(): List<String>

    @Query("""
        SELECT s.id, s.title, s.createdAt, s.updatedAt, s.isPinned,
               '' AS contextJson,
               s.lastModel,
               NULL AS compactSummary
        FROM sessions s
        WHERE (SELECT COUNT(*) FROM messages m WHERE m.sessionId = s.id) = 0
        ORDER BY s.updatedAt DESC LIMIT 1
    """)
    suspend fun getRecentEmptySession(): SessionEntity?

    @Query("SELECT * FROM messages WHERE sessionId = :sessionId ORDER BY createdAt ASC")
    suspend fun loadMessages(sessionId: String): List<MessageEntity>

    @Query("""
        SELECT imageUris, attachmentsJson FROM messages
        WHERE sessionId = :sessionId
          AND (imageUris IS NOT NULL OR attachmentsJson IS NOT NULL)
    """)
    suspend fun loadMessageMediaPaths(sessionId: String): List<MessageMediaPaths>

    @Query("SELECT * FROM sessions WHERE id = :id LIMIT 1")
    suspend fun getSession(id: String): SessionEntity?

    /** Резервное чтение метаданных без contextJson при SQLiteBlobTooBigException. */
    @Query("""
        SELECT id, title, createdAt, updatedAt, isPinned,
               '' AS contextJson,
               lastModel,
               compactSummary
        FROM sessions WHERE id = :id LIMIT 1
    """)
    suspend fun getSessionMetadata(id: String): SessionEntity?

    @Query("UPDATE sessions SET contextJson = :context WHERE id = :id")
    suspend fun updateContext(id: String, context: String)

    // IGNORE, а не REPLACE: REPLACE удаляет и вставляет строку заново, а это
    // каскадом снесло бы все сообщения сессии.
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSession(session: SessionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: MessageEntity)

    @Transaction
    suspend fun insertMessageAndTouchSession(message: MessageEntity, updatedAt: Long) {
        insertMessage(message)
        touchSession(message.sessionId, updatedAt)
    }

    @Transaction
    suspend fun insertForkedSession(session: SessionEntity, messages: List<MessageEntity>) {
        insertSession(session)
        messages.forEach { insertMessage(it) }
    }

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
    suspend fun deleteSessionCascade(id: String) {
        deleteMessagesOf(id)
        deleteSession(id)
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
}

@Database(
    entities = [SessionEntity::class, MessageEntity::class, CustomCommandEntity::class],
    version = 10,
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
                        MIGRATION_9_10
                    )
                    .fallbackToDestructiveMigrationOnDowngrade()
                    .build()
                    .also { instance = it }
            }
    }
}
