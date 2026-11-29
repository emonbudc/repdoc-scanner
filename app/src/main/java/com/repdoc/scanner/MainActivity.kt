package com.repdoc.scanner

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.fragment.app.FragmentActivity
import com.repdoc.scanner.ui.RepdocApp
import com.repdoc.scanner.ui.theme.RepdocTheme
import com.repdoc.scanner.ui.widget.RepdocWidgetProvider

class MainActivity : FragmentActivity() {

    /** Widget / shortcut deep link: (target, docId). Nonce bumps on every new intent. */
    private var deepLink by mutableStateOf<Pair<String?, String?>>(null to null)
    private var deepLinkNonce by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        deepLink = parseDeepLink(intent)
        enableEdgeToEdge()
        setContent {
            RepdocTheme {
                RepdocApp(
                    startTarget = deepLink.first,
                    startDocId = deepLink.second,
                    startNonce = deepLinkNonce
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        deepLink = parseDeepLink(intent)
        deepLinkNonce++
    }

    private fun parseDeepLink(intent: Intent?): Pair<String?, String?> {
        if (intent == null) return null to null
        val target = intent.getStringExtra(RepdocWidgetProvider.EXTRA_TARGET)
        val docId = intent.getStringExtra(RepdocWidgetProvider.EXTRA_DOC_ID)
        return target to docId
    }
}
