package com.aman4india.bitchat.di

import com.aman4india.bitchat.data.local.SeenRelayEventDao
import com.aman4india.bitchat.data.nostr.IdentityStore
import com.aman4india.bitchat.data.nostr.NostrRelayPool
import com.aman4india.bitchat.domain.repository.InternetRelay
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object RelayModule {
    @Provides
    @Singleton
    fun provideInternetRelay(identity: IdentityStore, seenEvents: SeenRelayEventDao): InternetRelay =
        NostrRelayPool(identity, seenEvents)
}
