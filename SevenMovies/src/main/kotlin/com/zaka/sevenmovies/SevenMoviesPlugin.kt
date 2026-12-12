package com.zaka.sevenmovies

import com.lagradost.cloudstream3.plugins.BasePlugin
import com.lagradost.cloudstream3.plugins.CloudstreamPlugin

@CloudstreamPlugin
class SevenMoviesPlugin : BasePlugin() {
    override fun load() {
        registerMainAPI(SevenMoviesProvider())
    }
}
