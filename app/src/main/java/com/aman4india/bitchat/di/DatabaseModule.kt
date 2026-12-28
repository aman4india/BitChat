package com.aman4india.bitchat.di

import android.content.Context
import androidx.room.Room
import com.aman4india.bitchat.data.local.BitChatDatabase
import com.aman4india.bitchat.data.local.CarriedMessageDao
import com.aman4india.bitchat.data.local.GroupDao
import com.aman4india.bitchat.data.local.MessageDao
import com.aman4india.bitchat.data.local.SeenRelayEventDao
import com.aman4india.bitchat.data.local.StatusDao
import com.aman4india.bitchat.data.local.UserDao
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
    fun provideDatabase(@ApplicationContext context: Context): BitChatDatabase {
        return Room.databaseBuilder(
            context,
            BitChatDatabase::class.java,
            "bitchat.db"
        )
            .addMigrations(*BitChatDatabase.MIGRATIONS)
            .fallbackToDestructiveMigrationFrom(1, 2, 3)
            .build()
    }

    @Provides
    fun provideUserDao(db: BitChatDatabase): UserDao = db.userDao

    @Provides
    fun provideMessageDao(db: BitChatDatabase): MessageDao = db.messageDao

    @Provides
    fun provideGroupDao(db: BitChatDatabase): GroupDao = db.groupDao

    @Provides
    fun provideCarriedMessageDao(db: BitChatDatabase): CarriedMessageDao = db.carriedMessageDao

    @Provides
    fun provideSeenRelayEventDao(db: BitChatDatabase): SeenRelayEventDao = db.seenRelayEventDao

    @Provides
    fun provideStatusDao(db: BitChatDatabase): StatusDao = db.statusDao
}
