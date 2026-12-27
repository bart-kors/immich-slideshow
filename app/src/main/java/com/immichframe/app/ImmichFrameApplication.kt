package com.immichframe.app

import android.app.Application
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import java.io.File
import kotlin.concurrent.thread

class ImmichFrameApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        startKoin {
            androidContext(this@ImmichFrameApplication)
            modules(appModule)
        }
        // Left behind by Coil 2. Coil 3 uses its own folder, coil3_disk_cache.
        thread(name = "old-image-cache") { File(cacheDir, "image_cache").deleteRecursively() }
    }
}
