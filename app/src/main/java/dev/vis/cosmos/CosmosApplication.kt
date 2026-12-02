package dev.vis.cosmos

import android.app.Application
import dev.vis.cosmos.di.AppContainer

class CosmosApplication : Application() {
    /** The app's object graph. Created once; everything in it is lazy. */
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.warmUp()
    }
}
