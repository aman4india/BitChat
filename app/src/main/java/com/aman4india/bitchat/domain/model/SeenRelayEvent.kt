package com.aman4india.bitchat.domain.model

import androidx.room.Entity
import androidx.room.PrimaryKey

/** Relays keep messages for weeks and offer them again on every connection. This says which are done. */
@Entity(tableName = "seen_relay_events")
data class SeenRelayEvent(@PrimaryKey val eventId: String, val seenAt: Long)
