package com.example.nhentai.debug

import android.annotation.SuppressLint
import android.os.Bundle
import android.util.Log
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.nhentai.BuildConfig
import com.example.nhentai.data.remote.pow.PowSolver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.resume

/**
 * End-to-end login experiment.
 *
 * Answers the last open question: does `POST /api/v2/auth/login` accept a token
 * produced by the real PoW + Turnstile pair? Everything before this point was
 * verified in isolation -- PoW against the live challenge, Turnstile rendering in
 * our own WebView -- but the two never ran together against the actual endpoint.
 *
 * Debug-only. The credentials typed here are held in memory for the duration of
 * the request and are never written to disk or to the log.
 */
class TurnstileProbeActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                LoginProbeScreen()
            }
        }
    }
}

private val logLines = mutableListOf<String>()

private fun record(line: String) {
    Log.d(TAG, line)
    synchronized(logLines) {
        logLines += line
        if (logLines.size > 60) logLines.removeAt(0)
    }
}

@Composable
private fun LoginProbeScreen() {
    // Prefilled from local.properties via BuildConfig. Typing them through adb
    // was unreliable on this device -- `input text` mangles non-ASCII and even
    // truncated long strings -- so the probe reads them directly instead.
    var username by remember { mutableStateOf(BuildConfig.PROBE_USERNAME) }
    var password by remember { mutableStateOf(BuildConfig.PROBE_PASSWORD) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("idle") }

    // Holds the Turnstile widget. Created lazily once the flow starts so the
    // challenge runs close to the request -- tokens expire in a couple of minutes.
    var showCaptcha by remember { mutableStateOf(false) }
    var captchaToken by remember { mutableStateOf<String?>(null) }
    // Fetched from /captcha when the flow starts; empty until then, and the
    // widget is not rendered without it.
    var siteKey by remember { mutableStateOf("") }

    val scope = rememberCoroutineScope()
    val solver = remember { PowSolver() }

    fun log(msg: String) {
        record(msg)
        status = msg
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Login probe (debug only)", style = MaterialTheme.typography.titleMedium)

        OutlinedTextField(
            value = username,
            onValueChange = { username = it },
            label = { Text("username / email") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Email,
                imeAction = ImeAction.Next,
            ),
            modifier = Modifier.fillMaxWidth(),
        )

        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text("password") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                imeAction = ImeAction.Done,
            ),
            modifier = Modifier.fillMaxWidth(),
        )

        Button(
            enabled = !busy && username.isNotBlank() && password.isNotBlank(),
            onClick = {
                busy = true
                captchaToken = null
                showCaptcha = false
                scope.launch {
                    try {
                        // The site key comes from the server, so the widget
                        // cannot be shown until it has been fetched.
                        siteKey = fetchCaptchaSiteKey()
                        log("captcha site_key acquired (${siteKey.length} chars)")
                        showCaptcha = true

                        log("waiting for turnstile token...")
                        val token = withTimeoutOrNull(CAPTCHA_TIMEOUT_MS) {
                            suspendCancellableCoroutine { cont ->
                                captchaWaiter = { value -> if (cont.isActive) cont.resume(value) }
                            }
                        }

                        if (token == null) {
                            log("FAILED: turnstile timeout")
                            return@launch
                        }
                        log("turnstile token acquired (${token.length} chars)")

                        val challenge = fetchPowChallenge("login")
                        log("pow challenge difficulty=${challenge.second}")

                        // The solver logs its own timing.
                        val solved = solver.solve(challenge.first, challenge.second)
                        log("pow solved nonce=${solved.nonce} in ${solved.elapsedMillis}ms")

                        val result = postLogin(
                            username = username.trim(),
                            password = password,
                            powChallenge = challenge.first,
                            powNonce = solved.nonce,
                            captchaResponse = token,
                        )
                        log(result)
                    } catch (e: Exception) {
                        log("EXCEPTION: ${e.javaClass.simpleName}: ${e.message}")
                    } finally {
                        busy = false
                    }
                }
            },
        ) {
            Text("Run login flow")
        }

        if (busy) CircularProgressIndicator(modifier = Modifier.padding(4.dp))

        Text(status, style = MaterialTheme.typography.bodyMedium)

        if (showCaptcha) {
            Text("captcha:", style = MaterialTheme.typography.labelSmall)
            AndroidView(
                modifier = Modifier.fillMaxWidth(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        @SuppressLint("SetJavaScriptEnabled")
                        settings.apply {
                            javaScriptEnabled = true
                            domStorageEnabled = true
                            userAgentString = userAgentString.replace("; wv", "")
                        }

                        addJavascriptInterface(
                            object {
                                @JavascriptInterface
                                fun onToken(value: String) {
                                    record("captcha: token=${value.length} chars")
                                    captchaToken = value
                                    captchaWaiter?.invoke(value)
                                    captchaWaiter = null
                                }

                                @JavascriptInterface
                                fun onError(code: String, message: String) {
                                    record("captcha error: $code $message")
                                }
                            },
                            "AndroidBridge",
                        )

                        webChromeClient = object : WebChromeClient() {
                            override fun onConsoleMessage(msg: ConsoleMessage): Boolean = true
                        }

                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(
                                view: WebView,
                                request: WebResourceRequest,
                            ): Boolean {
                                val host = request.url.host ?: return true
                                return !(host.endsWith("nhentai.net") ||
                                    host.endsWith("cloudflare.com") ||
                                    host.endsWith("cloudflarechallenge.com"))
                            }
                        }

                        // The document origin has to be nhentai.net for the
                        // site key's domain binding to pass.
                        // The site key is fetched from GET /api/v2/captcha at
                        // run time, never baked in: it belongs to the server and
                        // can rotate, and hard-coding another site's key in the
                        // repository is not something to commit.
                        loadDataWithBaseURL(
                            "https://nhentai.net/",
                            turnstileHtml(siteKey),
                            "text/html",
                            "UTF-8",
                            null,
                        )
                    }
                },
                onRelease = { webView ->
                    (webView.parent as? android.view.ViewGroup)?.removeView(webView)
                    webView.destroy()
                },
            )
        }

        Text("log:", style = MaterialTheme.typography.labelSmall)
        synchronized(logLines) {
            logLines.forEach {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.Gray,
                )
            }
        }
    }
}

/** Set by the coroutine that is waiting for the widget; cleared once fired. */
private var captchaWaiter: ((String) -> Unit)? = null

/**
 * `GET /captcha` -- which provider is in use and the key to render it with.
 *
 * Fetching this rather than baking in a key means the probe keeps working if the
 * server rotates it, and avoids committing another site's identifier.
 */
private suspend fun fetchCaptchaSiteKey(): String = withContext(Dispatchers.IO) {
    val conn = URL("$BASE_URL/api/v2/captcha").openConnection() as HttpURLConnection
    try {
        conn.setRequestProperty("User-Agent", USER_AGENT)
        conn.setRequestProperty("Accept", "application/json")
        conn.connectTimeout = 15_000
        conn.readTimeout = 15_000
        val body = conn.inputStream.bufferedReader().use { it.readText() }
        JSONObject(body).getString("site_key")
    } finally {
        conn.disconnect()
    }
}

/**
 * `GET /pow?action=` -- public, no auth, no rate limiting worth worrying about.
 *
 * Plain HttpURLConnection rather than the app's Retrofit stack: this is a debug
 * probe and must not depend on (or be affected by) the production interceptors,
 * whose rate limiting would make a manual experiment confusing.
 */
private suspend fun fetchPowChallenge(action: String): Pair<String, Int> =
    withContext(Dispatchers.IO) {
        val conn = URL("$BASE_URL/api/v2/pow?action=$action").openConnection() as HttpURLConnection
        try {
            conn.setRequestProperty("User-Agent", USER_AGENT)
            conn.setRequestProperty("Accept", "application/json")
            conn.connectTimeout = 15_000
            conn.readTimeout = 15_000
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(body)
            json.getString("challenge") to json.getInt("difficulty")
        } finally {
            conn.disconnect()
        }
    }

/**
 * The real request under test.
 *
 * Logs the status and, on success, only the shape of the response -- never the
 * tokens themselves, which would otherwise sit in logcat.
 */
private suspend fun postLogin(
    username: String,
    password: String,
    powChallenge: String,
    powNonce: String,
    captchaResponse: String,
): String = withContext(Dispatchers.IO) {
    val payload = JSONObject().apply {
        put("username", username)
        put("password", password)
        put("pow_challenge", powChallenge)
        put("pow_nonce", powNonce)
        put("captcha_response", captchaResponse)
    }.toString()

    val conn = URL("$BASE_URL/api/v2/auth/login").openConnection() as HttpURLConnection
    try {
        conn.requestMethod = "POST"
        conn.doOutput = true
        conn.setRequestProperty("Content-Type", "application/json")
        conn.setRequestProperty("User-Agent", USER_AGENT)
        conn.setRequestProperty("Accept", "application/json")
        conn.connectTimeout = 20_000
        conn.readTimeout = 20_000
        conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }

        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()

        if (code !in 200..299) {
            return@withContext "HTTP $code ${body.take(200)}"
        }

        // Success: report structure, never the secrets.
        val json = JSONObject(body)
        val user = json.optJSONObject("user")
        "SUCCESS HTTP $code | access_token=${json.optString("access_token").length}chars" +
            " refresh_token=${json.optString("refresh_token").length}chars" +
            " user.id=${user?.optInt("id")} user.username=${user?.optString("username")}"
    } finally {
        conn.disconnect()
    }
}

/** Rendered inline so the document origin is exactly the base URL above. */
private fun turnstileHtml(siteKey: String): String = """
<!DOCTYPE html>
<html>
<head>
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <script src="https://challenges.cloudflare.com/turnstile/v0/api.js?render=explicit"
          async defer></script>
</head>
<body style="margin:0;padding:12px">
  <div id="widget"></div>
  <script>
    window.onload = function () {
      var tries = 0;
      var timer = setInterval(function () {
        tries++;
        if (typeof turnstile !== 'undefined') {
          clearInterval(timer);
          turnstile.render('#widget', {
            sitekey: '$siteKey',
            callback: function (t) { AndroidBridge.onToken(t); },
            'error-callback': function (c) { AndroidBridge.onError(String(c), 'render'); }
          });
        } else if (tries > 100) {
          clearInterval(timer);
          AndroidBridge.onError('load', 'api.js timeout');
        }
      }, 100);
    };
  </script>
</body>
</html>
""".trimIndent()

private const val TAG = "LoginProbe"
private const val CAPTCHA_TIMEOUT_MS = 60_000L
private const val BASE_URL = "https://nhentai.net"
private const val USER_AGENT = "NhentaiClient/0.1.0 (android)"
