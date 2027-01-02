package com.aman4india.backrow.di

import com.aman4india.backrow.data.local.SeenRelayEventDao
import com.aman4india.backrow.data.nostr.IdentityStore
import com.aman4india.backrow.data.nostr.NostrRelayPool
import com.aman4india.backrow.domain.repository.InternetRelay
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
