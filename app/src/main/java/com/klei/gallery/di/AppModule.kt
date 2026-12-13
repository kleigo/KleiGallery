package com.klei.gallery.di

import android.content.Context
import androidx.room.Room
import com.klei.gallery.data.local.AlbumDao
import com.klei.gallery.data.local.FavoriteDao
import com.klei.gallery.data.local.KleiDatabase
import com.klei.gallery.data.local.LabelDao
import com.klei.gallery.data.repository.MediaRepositoryImpl
import com.klei.gallery.domain.MediaRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): KleiDatabase =
        Room.databaseBuilder(context, KleiDatabase::class.java, "klei_gallery.db")
            .fallbackToDestructiveMigration()
            .build()

    @Provides fun provideAlbumDao(db: KleiDatabase): AlbumDao = db.albumDao()
    @Provides fun provideFavoriteDao(db: KleiDatabase): FavoriteDao = db.favoriteDao()
    @Provides fun provideLabelDao(db: KleiDatabase): LabelDao = db.labelDao()
}

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {
    @Binds
    @Singleton
    abstract fun bindMediaRepository(impl: MediaRepositoryImpl): MediaRepository
}
