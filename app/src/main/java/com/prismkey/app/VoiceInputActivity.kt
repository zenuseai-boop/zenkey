package com.prismkey.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts

/**
 * Invisible helper activity: a keyboard service can't show the runtime permission dialog,
 * so this asks for the microphone and tells the keyboard the answer.
 */
class VoiceInputActivity : ComponentActivity() {

    private val launcher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        PrismKeyService.onMicPermission(granted)
        finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            PrismKeyService.onMicPermission(true)
            finish()
        } else {
            launcher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    companion object {
        const val EXTRA_LANG = "lang"
    }
}
