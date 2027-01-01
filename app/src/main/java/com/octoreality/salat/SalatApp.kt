package com.octoreality.salat

import android.app.Application
import android.content.Context

class SalatApp : Application() {
    lateinit var store: Store
        private set

    override fun onCreate() {
        super.onCreate()
        store = Store(this) // starts reading the database while the first screen is being set up
    }
}

/** The app's data, ready to read. Main thread only. */
val Context.store: Store
    get() = (applicationContext as SalatApp).store.apply { awaitReady() }
