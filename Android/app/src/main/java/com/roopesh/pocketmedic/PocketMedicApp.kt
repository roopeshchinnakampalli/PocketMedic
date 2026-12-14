package com.roopesh.pocketmedic

import android.app.Application
import com.roopesh.pocketmedic.data.ChatStore
import com.roopesh.pocketmedic.model.ModelService
import com.roopesh.pocketmedic.ui.Speaker

/** Holds the app-wide pieces: the on-device model, the saved chats and text-to-speech. */
class PocketMedicApp : Application() {
    lateinit var model: ModelService
        private set
    lateinit var store: ChatStore
        private set

    override fun onCreate() {
        super.onCreate()
        model = ModelService(this)
        store = ChatStore(this)
        Speaker.init(this)
    }
}
