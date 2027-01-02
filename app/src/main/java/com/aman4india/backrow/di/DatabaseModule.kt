package com.aman4india.backrow.di

import android.content.Context
import androidx.room.Room
import com.aman4india.backrow.data.local.BackRowDatabase
import com.aman4india.backrow.data.local.CarriedMessageDao
import com.aman4india.backrow.data.local.GroupDao
import com.aman4india.backrow.data.local.MessageDao
import com.aman4india.backrow.data.local.SeenRelayEventDao
import com.aman4india.backrow.data.local.StatusDao
import com.aman4india.backrow.data.local.UserDao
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
    fun provideDatabase(@ApplicationContext context: Context): BackRowDatabase {
        return Room.databaseBuilder(
            context,
            BackRowDatabase::class.java,
            "backrow.db"
        )
            .addMigrations(*BackRowDatabase.MIGRATIONS)
            .fallbackToDestructiveMigrationFrom(1, 2, 3)
            .build()
    }

    @Provides
    fun provideUserDao(db: BackRowDatabase): UserDao = db.userDao

    @Provides
    fun provideMessageDao(db: BackRowDatabase): MessageDao = db.messageDao

    @Provides
    fun provideGroupDao(db: BackRowDatabase): GroupDao = db.groupDao

    @Provides
    fun provideCarriedMessageDao(db: BackRowDatabase): CarriedMessageDao = db.carriedMessageDao

    @Provides
    fun provideSeenRelayEventDao(db: BackRowDatabase): SeenRelayEventDao = db.seenRelayEventDao

    @Provides
    fun provideStatusDao(db: BackRowDatabase): StatusDao = db.statusDao
}
