package com.github.deweyreed.souvenir.data

import androidx.room3.Room
import androidx.room3.testing.MigrationTestHelper
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import com.github.deweyreed.souvenir.feature.home.data.ArticleData
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import java.nio.file.Files
import kotlin.io.path.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class AppDatabaseTest {
    @Test
    fun `replaying Undo keeps newer saved metadata after feed eviction`() = runTest {
        val database = AppDatabaseProviders.getRoomDatabase(
            Room.inMemoryDatabaseBuilder<AppDatabase>()
        )
        try {
            val dao = database.getArticleDao()
            val original = ArticleData(
                id = 42L,
                title = "Original",
                url = "https://example.com/article",
                imageUrl = "https://example.com/image.jpg",
                summary = "Original summary",
                publishedAt = "2026-01-01",
                updatedAt = "2026-01-02",
            )
            dao.saveFavorite(original)
            val removed = assertNotNull(dao.removeFavorite(original.id))
            dao.saveFavorite(article = original, saveOrder = removed.saveOrder)
            dao.replacePage(items = listOf(original.copy(title = "Refreshed")), nextPage = null)
            dao.replacePage(items = emptyList(), nextPage = null)

            dao.saveFavorite(article = original, saveOrder = removed.saveOrder)

            assertEquals(
                listOf(removed.copy(title = "Refreshed")),
                dao.getFavoritesFlow().first(),
            )
        } finally {
            database.close()
        }
    }

    @Test
    fun `upgrading v2 preserves cached articles and paging state with empty favorites`() = runTest {
        val directory = Files.createTempDirectory("article-migration-").toFile()
        try {
            val helper = MigrationTestHelper(
                schemaDirectoryPath = Path("schemas"),
                databasePath = directory.resolve(DATABASE_NAME).toPath(),
                driver = BundledSQLiteDriver(),
                databaseClass = AppDatabase::class,
            )
            helper.createDatabase(version = 2).use { connection ->
                connection.execSQL(
                    """
                    INSERT INTO Article
                        (database_id, id, title, url, image_url, summary, published_at, updated_at)
                    VALUES (7, 42, 'Cached article', 'https://example.com/article',
                        'https://example.com/image.jpg', 'Cached summary', '2026-01-01', '2026-01-02')
                    """.trimIndent(),
                )
                connection.execSQL(
                    "INSERT INTO ArticlePagingState (id, next_page) VALUES (0, 'articles?offset=1')",
                )
            }

            helper.runMigrationsAndValidate(version = 3, migrations = emptyList())
                .use { connection ->
                    connection.prepare("SELECT * FROM Article WHERE database_id = 7")
                        .use { statement ->
                            assertTrue(statement.step())
                            assertEquals(42L, statement.getLong(1))
                            assertEquals(
                                listOf(
                                    "Cached article",
                                    "https://example.com/article",
                                    "https://example.com/image.jpg",
                                    "Cached summary",
                                    "2026-01-01",
                                    "2026-01-02",
                                ),
                                (2..7).map(statement::getText),
                            )
                            assertFalse(statement.step())
                        }
                    connection.prepare("SELECT next_page FROM ArticlePagingState WHERE id = 0")
                        .use { statement ->
                            assertTrue(statement.step())
                            assertEquals("articles?offset=1", statement.getText(0))
                        }
                    connection.prepare("SELECT id FROM FavoriteArticle").use { statement ->
                        assertFalse(statement.step())
                    }
                }
        } finally {
            directory.deleteRecursively()
        }
    }
}
