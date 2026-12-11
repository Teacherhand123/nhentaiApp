package com.example.nhentai.ui.component

import android.annotation.SuppressLint
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

/**
 * Renders a Cloudflare Turnstile widget and reports the token it produces.
 *
 * # Why a WebView
 *
 * Turnstile has no native Android SDK; the widget is a JavaScript applet. It is
 * rendered here rather than in a Custom Tab so the token comes back to the app
 * directly, without a redirect round trip.
 *
 * # The origin requirement
 *
 * A Turnstile site key is bound to a domain. The widget checks the host of the
 * document it runs in, so a bare WebView -- whose origin would be `null` for
 * `loadData` -- is refused. Loading the page with `loadDataWithBaseURL` set to
 * `https://nhentai.net/` gives it exactly the origin the key expects, which is
 * what makes this work at all. The page itself is local; nothing is fetched from
 * that host and no data is sent to it.
 *
 * # Behaviour
 *
 * In practice the challenge resolves on its own in a few seconds with no user
 * interaction; the visible checkbox is only shown when Cloudflare wants one.
 * Tokens are single-use and expire after a couple of minutes, so the widget is
 * kept off screen until a sign-in is actually being attempted, and torn down
 * once the attempt finishes.
 */
@Composable
fun TurnstileCaptcha(
    siteKey: String,
    onToken: (String) -> Unit,
    onError: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    // The bridge below is registered once, but the callbacks it invokes change on
    // every recomposition; reading them through these holders keeps the WebView
    // from being rebuilt just because a lambda identity changed.
    val currentOnToken by rememberUpdatedState(onToken)
    val currentOnError by rememberUpdatedState(onError)

    val bridge = remember {
        TurnstileBridge(
            onToken = { currentOnToken(it) },
            onError = { currentOnError(it) },
        )
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    DisposableEffect(Unit) {
        onDispose { bridge.detach() }
    }

    DisposableEffect(lifecycleOwner, webViewRef) {
        val currentWebView = webViewRef ?: return@DisposableEffect onDispose {}
        if (!lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            currentWebView.onPause()
            currentWebView.pauseTimers()
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    currentWebView.onPause()
                    currentWebView.pauseTimers()
                }
                Lifecycle.Event.ON_RESUME -> {
                    currentWebView.onResume()
                    currentWebView.resumeTimers()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    AndroidView(
        modifier = modifier.height(CAPTCHA_HEIGHT),
        factory = { context ->
            WebView(context).apply {
                webViewRef = this
                @SuppressLint("SetJavaScriptEnabled")
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    // Cloudflare inspects the UA; a stock one that does not
                    // identify itself as an embedded browser is less likely to be
                    // challenged as a bot.
                    userAgentString = userAgentString.replace("; wv", "")
                }

                addJavascriptInterface(bridge, BRIDGE_NAME)

                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(
                        view: WebView,
                        request: WebResourceRequest,
                    ): Boolean {
                        // Everything this page needs is inline or on Cloudflare.
                        // Anything else is navigation we did not ask for, so it is
                        // blocked rather than followed -- the bridge grants the
                        // loaded page a Kotlin entry point, so the origin has to
                        // stay in known territory.
                        val host = request.url.host ?: return true
                        return ALLOWED_HOSTS.none { allowed -> host.matchesHost(allowed) }
                    }
                }

                loadDataWithBaseURL(
                    TURNSTILE_ORIGIN,
                    turnstileHtml(siteKey),
                    "text/html",
                    "UTF-8",
                    null,
                )
                if (!lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                    onPause()
                    pauseTimers()
                }
            }
        },
        onRelease = { webView ->
            // WebView leaks its native side unless explicitly destroyed, and it
            // must be detached from the hierarchy first. Restore timers before
            // destroying so a background teardown cannot leave global JS timers
            // suspended across the process.
            (webView.parent as? ViewGroup)?.removeView(webView)
            webView.removeJavascriptInterface(BRIDGE_NAME)
            webView.resumeTimers()
            webView.destroy()
        },
    )
}

/**
 * Bridge between the widget's JavaScript and Kotlin.
 *
 * Methods must be public and annotated for JavaScript to see them. They run on a
 * WebView-owned thread, so they only forward to callbacks that hop back onto the
 * right dispatcher in the caller.
 */
private class TurnstileBridge(
    private val onToken: (String) -> Unit,
    private val onError: (String) -> Unit,
) {
    @Volatile
    private var disposed = false

    @JavascriptInterface
    fun postToken(token: String) {
        if (!disposed) onToken(token)
    }

    @JavascriptInterface
    fun postError(code: String) {
        if (!disposed) onError(code)
    }

    fun detach() {
        disposed = true
    }
}

/**
 * The page the WebView loads.
 *
 * `api.js` is loaded with `render=explicit` so the widget is created at a moment
 * we choose rather than on script load -- that makes it possible to wait for the
 * script to be ready without racing it.
 */
private fun turnstileHtml(siteKey: String): String = """
<!DOCTYPE html>
<html>
<head>
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <style>
    html, body { margin: 0; padding: 8px; background: transparent; }
  </style>
  <script src="https://challenges.cloudflare.com/turnstile/v0/api.js?render=explicit"
          async defer></script>
</head>
<body>
  <div id="widget"></div>
  <script>
    window.onload = function () {
      var attempts = 0;
      var timer = setInterval(function () {
        attempts++;
        if (typeof turnstile !== 'undefined') {
          clearInterval(timer);
          try {
            turnstile.render('#widget', {
              sitekey: '$siteKey',
              callback: function (token) { AndroidTurnstile.postToken(token); },
              'error-callback': function (code) { AndroidTurnstile.postError(String(code)); },
              'expired-callback': function () { AndroidTurnstile.postError('expired'); }
            });
          } catch (e) {
            AndroidTurnstile.postError('render');
          }
        } else if (attempts > 100) {
          clearInterval(timer);
          AndroidTurnstile.postError('load');
        }
      }, 100);
    };
  </script>
</body>
</html>
""".trimIndent()

private const val BRIDGE_NAME = "AndroidTurnstile"

/**
 * The origins this widget is allowed to navigate to.
 *
 * Checked as a *label boundary* match rather than a suffix: `endsWith("nhentai.net")`
 * also accepts `evil-nhentai.net`, which is exactly the host an attacker would
 * register. [matchesHost] accepts the domain itself and any subdomain of it, and
 * nothing else.
 */
private val ALLOWED_HOSTS = listOf(
    "nhentai.net",
    "cloudflare.com",
    "cloudflarechallenge.com",
)

/**
 * True when this host is [domain] or a subdomain of it.
 *
 * The leading dot is what makes the check safe: `evil-nhentai.net` ends with
 * `nhentai.net` as a string but does not end with `.nhentai.net`, so it fails.
 */
private fun String.matchesHost(domain: String): Boolean =
    equals(domain, ignoreCase = true) || endsWith(".$domain", ignoreCase = true)

/** The origin the site key is registered against. */
private const val TURNSTILE_ORIGIN = "https://nhentai.net/"

/** Enough for the widget plus its iframe; the challenge itself is fixed-height. */
private val CAPTCHA_HEIGHT = 80.dp
