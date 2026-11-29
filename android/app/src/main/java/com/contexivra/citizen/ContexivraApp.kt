package com.contexivra.citizen

import android.app.Application
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.appCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory

class ContexivraApp : Application() {
    override fun onCreate() {
        super.onCreate()
        val token = BuildConfig.APP_CHECK_DEBUG_TOKEN
        if (token.isNotEmpty()) {
            // The debug provider keeps its token in this preference file. Writing a token that
            // is already registered in the Firebase console avoids registering each install.
            getSharedPreferences(
                "com.google.firebase.appcheck.debug.store." + FirebaseApp.getInstance().persistenceKey,
                MODE_PRIVATE,
            ).edit().putString("com.google.firebase.appcheck.debug.DEBUG_SECRET", token).apply()
        }
        if (BuildConfig.DEBUG || token.isNotEmpty()) {
            // In debug builds without a token, one is printed in Logcat, to register in the console.
            Firebase.appCheck.installAppCheckProviderFactory(DebugAppCheckProviderFactory.getInstance())
        }
    }
}
