package com.aman4india.backrow.di

import com.aman4india.backrow.data.repository.StatusRepositoryImpl
import com.aman4india.backrow.data.repository.UserRepositoryImpl
import com.aman4india.backrow.data.repository.NearbyP2pConnectionManager
import com.aman4india.backrow.data.repository.MessageRepositoryImpl
import com.aman4india.backrow.data.repository.GroupRepositoryImpl
import com.aman4india.backrow.domain.repository.GroupRepository
import com.aman4india.backrow.domain.repository.MessageRepository
import com.aman4india.backrow.domain.repository.P2pConnectionManager
import com.aman4india.backrow.domain.repository.StatusRepository
import com.aman4india.backrow.domain.repository.UserRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    @Binds
    @Singleton
    abstract fun bindUserRepository(
        userRepositoryImpl: UserRepositoryImpl
    ): UserRepository

    @Binds
    @Singleton
    abstract fun bindP2pConnectionManager(
        nearbyP2pConnectionManager: NearbyP2pConnectionManager
    ): P2pConnectionManager

    @Binds
    @Singleton
    abstract fun bindMessageRepository(
        messageRepositoryImpl: MessageRepositoryImpl
    ): MessageRepository

    @Binds
    @Singleton
    abstract fun bindGroupRepository(
        groupRepositoryImpl: GroupRepositoryImpl
    ): GroupRepository

    @Binds
    @Singleton
    abstract fun bindStatusRepository(
        statusRepositoryImpl: StatusRepositoryImpl
    ): StatusRepository
}
