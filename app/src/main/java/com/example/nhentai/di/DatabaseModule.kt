package com.example.nhentai.di

import android.content.Context
import androidx.room.Room
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Placeholder for the Room database.
 *
 * The actual `@Database` class, entities and DAOs are introduced in the caching
 * stage. Keeping the module in place means Hilt's graph already has a slot for it
 * and no wiring changes will be needed later.
 */
@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabaseName(): String = "nhentai.db"

    @Provides
    @Singleton
    fun provideApplicationContext(@ApplicationContext context: Context): Context = context
}
