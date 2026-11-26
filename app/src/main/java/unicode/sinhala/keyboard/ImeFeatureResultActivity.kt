package unicode.sinhala.keyboard

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.speech.RecognizerIntent

/** Launches Android's own speech UI or local document picker, then returns results to the IME. */
class ImeFeatureResultActivity : Activity() {
    private var launched = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState?.getBoolean(STATE_LAUNCHED) == true) {
            launched = true
            return
        }
        launchRequest(intent.getStringExtra(EXTRA_MODE).orEmpty())
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean(STATE_LAUNCHED, launched)
        super.onSaveInstanceState(outState)
    }

    private fun launchRequest(mode: String) {
        if (launched) return
        launched = true
        try {
            when (mode) {
                MODE_VOICE -> {
                    val request = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                        putExtra(RecognizerIntent.EXTRA_PROMPT, "Listening…")
                    }
                    startActivityForResult(request, REQUEST_VOICE)
                }
                MODE_GIF -> {
                    val request = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "image/gif"
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
                    }
                    startActivityForResult(request, REQUEST_GIF)
                }
                else -> finishWithError("Unsupported feature request")
            }
        } catch (_: ActivityNotFoundException) {
            finishWithError(if (mode == MODE_VOICE) "No speech recognition service is available" else "No local GIF picker is available")
        } catch (error: Throwable) {
            finishWithError(error.message ?: "The requested feature could not be opened")
        }
    }

    @Deprecated("Platform activity-result callback used for broad Android version support")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK || data == null) {
            sendResult(ACTION_ERROR, "The request was cancelled or no result was returned")
            finish()
            return
        }
        when (requestCode) {
            REQUEST_VOICE -> {
                val phrase = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
                if (phrase.isNullOrBlank()) sendResult(ACTION_ERROR, "No speech was recognized")
                else sendResult(ACTION_VOICE_RESULT, phrase)
            }
            REQUEST_GIF -> {
                val uri: Uri? = data.data
                if (uri == null) sendResult(ACTION_ERROR, "No GIF was selected")
                else {
                    try {
                        val flags = data.flags and (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                        if (flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0) {
                            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                    } catch (_: SecurityException) {
                        // The transient result grant remains valid for this insert.
                    }
                    sendBroadcast(Intent(ACTION_GIF_RESULT).setPackage(packageName).putExtra(EXTRA_URI, uri.toString()))
                }
            }
        }
        finish()
    }

    private fun finishWithError(message: String) {
        sendResult(ACTION_ERROR, message)
        finish()
    }

    private fun sendResult(action: String, value: String) {
        sendBroadcast(Intent(action).setPackage(packageName).putExtra(EXTRA_VALUE, value))
    }

    companion object {
        const val EXTRA_MODE = "feature_mode"
        const val EXTRA_VALUE = "feature_value"
        const val EXTRA_URI = "feature_uri"
        const val MODE_VOICE = "voice"
        const val MODE_GIF = "gif"
        const val ACTION_VOICE_RESULT = "unicode.sinhala.keyboard.VOICE_RESULT"
        const val ACTION_GIF_RESULT = "unicode.sinhala.keyboard.GIF_RESULT"
        const val ACTION_ERROR = "unicode.sinhala.keyboard.FEATURE_ERROR"
        private const val STATE_LAUNCHED = "feature_request_launched"
        private const val REQUEST_VOICE = 3101
        private const val REQUEST_GIF = 3102
    }
}
