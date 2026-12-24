package com.unkeys

import android.app.Application
import com.unkeys.data.Analytics
import com.unkeys.data.ClipboardHistoryStore
import com.unkeys.data.HistoryStore
import com.unkeys.data.ModelCatalog
import com.unkeys.data.ModelManager
import com.unkeys.data.SettingsStore
import com.unkeys.stt.SherpaOnnxEngine
import com.unkeys.stt.SttEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class UnkeysApp : Application() {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    lateinit var settingsStore: SettingsStore
        private set
    lateinit var historyStore: HistoryStore
        private set
    lateinit var clipboardStore: ClipboardHistoryStore
        private set
    lateinit var modelManager: ModelManager
        private set
    lateinit var sttEngine: SttEngine
        private set
    lateinit var analytics: Analytics
        private set

    @Volatile
    private var latestAppLanguage: String = ""

    override fun onCreate() {
        super.onCreate()
        ModelCatalog.initialize(this)
        settingsStore = SettingsStore(this)
        historyStore = HistoryStore(this)
        clipboardStore = ClipboardHistoryStore(this)
        modelManager = ModelManager(this, appScope) { latestAppLanguage }
        sttEngine = SherpaOnnxEngine()
        analytics = Analytics(appScope, settingsStore)
        appScope.launch {
            val now = System.currentTimeMillis()
            val twelveHoursMs = 12L * 60L * 60L * 1000L
            if (now - settingsStore.getLastCatalogCheckMs() >= twelveHoursMs) {
                settingsStore.setLastCatalogCheckMs(now)
                if (ModelCatalog.refreshFromRemote(this@UnkeysApp)) {
                    modelManager.refreshDownloaded()
                }
            }
        }
        appScope.launch {
            settingsStore.settingsFlow.collect { s ->
                latestAppLanguage = s.appLanguage
                clipboardStore.enabled = s.clipboardHistoryEnabled
                if (!s.clipboardHistoryEnabled) {
                    clipboardStore.stopListening()
                }
            }
        }
    }
}
