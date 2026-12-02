package com.github.deweyreed.souvenir.data

import androidx.room3.Room
import androidx.room3.RoomDatabase
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides

@ContributesTo(AppScope::class)
@BindingContainer
actual object AppDatabaseBuilderProvider {
    @Provides
    fun getDatabaseBuilder(): RoomDatabase.Builder<AppDatabase> {
        val dbFile = applicationContext.getDatabasePath(DATABASE_NAME)
        return Room.databaseBuilder<AppDatabase>(
            context = applicationContext,
            name = dbFile.absolutePath,
        )
    }
}
