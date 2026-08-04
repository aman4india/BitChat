package com.aman4india.bitchat

import android.app.Application
import com.google.firebase.FirebaseApp
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class BitChatApplication : Application() {
	override fun onCreate() {
		super.onCreate()
		runCatching {
			if (FirebaseApp.getApps(this).isEmpty()) {
				FirebaseApp.initializeApp(this)
			}
		}
	}
}
