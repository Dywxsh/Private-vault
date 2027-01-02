package com.example.privatevault

import android.app.Application
import com.example.privatevault.data.ViewerCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class VaultApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // Only once per process, before either activity can start a reader.
        val stale = ViewerCache.detach(cacheDir)
        if (stale.isNotEmpty()) CoroutineScope(Dispatchers.IO).launch {
            ViewerCache.remove(stale)
        }
    }
}
