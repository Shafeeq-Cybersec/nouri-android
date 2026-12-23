package app.nouri

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect

// Only use embedded recognition when Android can keep it on device. Other phones retain the
// system speech activity. Its offline support depends on the user's installed language packs.
@Composable
internal fun rememberCoachSpeech(
    listening: (Boolean) -> Unit, partial: (String) -> Unit, level: (Float) -> Unit,
    result: (String) -> Unit, failed: (String) -> Unit,
): () -> Unit {
    val context = LocalContext.current
    val onResult by rememberUpdatedState(result)
    val notifyError by rememberUpdatedState(failed)
    val recognizer = remember { mutableStateOf<SpeechRecognizer?>(null) }
    val request = remember {
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
    }
    fun stop() {
        val previous = recognizer.value
        recognizer.value = null
        previous?.cancel()
        previous?.destroy()
        listening(false)
    }
    LifecycleResumeEffect(context) {
        onPauseOrDispose { if (recognizer.value != null) stop() }
    }
    val system = rememberLauncherForActivityResult(StartActivityForResult()) {
        listening(false)
        val phrase = it.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!phrase.isNullOrBlank()) onResult(phrase)
    }
    fun systemVoice() {
        listening(true)
        runCatching { system.launch(request) }.onFailure {
            listening(false)
            notifyError("Speech unavailable. Type your question.")
        }
    }
    fun listenOnDevice() {
        if (Build.VERSION.SDK_INT < 31) return systemVoice()
        runCatching {
            val local = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            recognizer.value = local
            local.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) = Unit
                override fun onBeginningOfSpeech() = Unit
                override fun onEndOfSpeech() = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEvent(eventType: Int, params: Bundle?) = Unit
                override fun onRmsChanged(rmsdB: Float) {
                    if (recognizer.value === local) level(((rmsdB + 2f) / 12f).coerceIn(0f, 1f))
                }
                private fun phrase(data: Bundle?) =
                    data?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                override fun onPartialResults(partialResults: Bundle?) {
                    if (recognizer.value === local) partial(phrase(partialResults))
                }
                override fun onResults(results: Bundle?) {
                    if (recognizer.value !== local) return
                    stop()
                    phrase(results).takeIf { it.isNotBlank() }?.let(onResult)
                }
                override fun onError(error: Int) {
                    if (recognizer.value !== local) return
                    stop()
                    if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                        notifyError("I didn’t catch that. Try again or type your question.")
                    } else systemVoice()
                }
            })
            listening(true)
            local.startListening(request)
        }.onFailure { stop(); systemVoice() }
    }
    val permission = rememberLauncherForActivityResult(RequestPermission()) { granted ->
        if (granted) listenOnDevice() else notifyError("Microphone access is off. Type your question instead.")
    }
    return {
        if (recognizer.value != null) stop()
        else if (Build.VERSION.SDK_INT < 31 || !SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) systemVoice()
        else if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
            listenOnDevice()
        else permission.launch(Manifest.permission.RECORD_AUDIO)
    }
}
