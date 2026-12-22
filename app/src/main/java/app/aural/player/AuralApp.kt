package app.aural.player

import android.app.Application
import app.aural.player.data.AppStore
import app.aural.player.data.AsmrApi
import app.aural.player.importexport.LocalImporter
import app.aural.player.source.JasmrSource

class AuralApp : Application() {
    lateinit var store: AppStore
        private set
    lateinit var api: AsmrApi
        private set
    lateinit var importer: LocalImporter
        private set
    val jasmr = JasmrSource()

    override fun onCreate() {
        super.onCreate()
        store = AppStore(this)
        api = AsmrApi { store.token }
        importer = LocalImporter(this, store)
    }
}
