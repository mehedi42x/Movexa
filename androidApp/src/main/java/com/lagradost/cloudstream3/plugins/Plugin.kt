package com.lagradost.cloudstream3.plugins

import android.content.Context
import com.lagradost.cloudstream3.MainAPI

@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.RUNTIME)
annotation class CloudstreamPlugin

abstract class Plugin {
    val registeredApis = mutableListOf<MainAPI>()

    open fun load(context: Context) {
        load()
    }

    open fun load() {}

    fun registerMainAPI(api: MainAPI) {
        registeredApis.add(api)
    }

    fun registerExtractorAPI(extractor: Any) {
        // Extractor registration hook for plugin compatibility
    }
}
