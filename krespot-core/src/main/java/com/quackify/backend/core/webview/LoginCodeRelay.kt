/*
 *  _   __                          _
 * | | / /                         | |
 * | |/ / _ __ ___  ___ _ __   ___ | |_
 * |    \| '__| _ \/ __/ '_ \ / _ \| __|
 * | |\  \ | |  __/\__ \ |_) | (_) | |_
 * \_| \_/_|  \___||___/ .__/ \___/ \__|
 *                     | |
 *                     |_|
 *
 * Copyright (c) 2026 23fpsz (Quackify). All Rights Reserved.
 * Original repository: https://github.com/23fpsz/Quackify
 *
 * PROPRIETARY / SOURCE-AVAILABLE MODULE:
 * You may view and audit this source code for personal and educational inspection.
 * Copying, modifying, distributing, or integrating this module (in whole or in part)
 * into any other software or project is strictly prohibited without prior written
 * permission from the author (23fpsz).
 */

package com.quackify.backend.core.webview

import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.quackify.backend.core.log.Logs
import com.quackify.backend.core.net.Net
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.lang.ref.WeakReference

private val log = Logs.of(Logs.Module.WEBVIEW)

private const val ACCOUNTS_ORIGIN = "https://accounts.spotify.com"

/** The bot-check interstitial the login flow bounces through when the
 *  code-send answer says "challenge". Its verification calls are part of
 *  the same login session and wear the same identity as the accounts
 *  calls — mixed marks there end the flow with error=errorUnknown. */
private const val CHALLENGE_ORIGIN = "https://challenge.spotify.com"

private const val EDGE_SEC_CH_UA =
    "\"Chromium\";v=\"158\", \"Not.A/Brand\";v=\"24\", \"Microsoft Edge\";v=\"158\""

private const val EDGE_LOGIN_UA =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) " +
        "Chrome/158.0.0.0 Safari/537.36 Edg/158.0.0.0"

/**
 * The login page talks to accounts.spotify.com from inside the WebView,
 * whose network stack silently stamps every request with
 * x-requested-with (the app's package name) and Android WebView sec-ch-*
 * client hints. Spotify's bot gate reads those marks and answers anything
 * carrying them with a 400 — the /login/code/send fix proved that, but the
 * gate is not alone: /login/enterprise/discover and every other login
 * endpoint rejected the same way, so the relay now takes over the page's
 * whole accounts origin, not one path. The reCAPTCHA interstitial on
 * challenge.spotify.com answers the same way: its verification calls also
 * carry the WebView's marks while the rest of the session wears Edge, the
 * mixed identity fails the challenge and the flow lands on
 * login?error=errorUnknown — so the challenge origin rides the relay too.
 *
 * The page's calls are absorbed here and re-issued by OkHttp — which adds
 * none of those marks — wearing a desktop Edge session's exact header set,
 * and the answers are handed back to the page as if its own calls had
 * produced them. Headers the page itself set matter (an endpoint's
 * x-csrf-token belongs to its request), so they ride along, while the
 * headers that identify the WebView are replaced whatever the page says.
 */
object LoginCodeRelay {

    fun install(view: WebView) {
        view.addJavascriptInterface(Bridge(view), "AndCodeRelay")
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            log.w("code relay: DOCUMENT_START_SCRIPT unsupported, requests stay in-page")
            return
        }
        runCatching {
            WebViewCompat.addDocumentStartJavaScript(view, JS, setOf(ACCOUNTS_ORIGIN, CHALLENGE_ORIGIN))
            log.i("code relay installed on $ACCOUNTS_ORIGIN + $CHALLENGE_ORIGIN (document-start, whole origin)")
        }.onFailure { log.e("code relay install failed", it) }
    }

    class Bridge(view: WebView) {

        private val main = Handler(Looper.getMainLooper())
        private val target = WeakReference(view)
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        @JavascriptInterface
        fun send(request: String) {
            val o = runCatching { JSONObject(request) }.getOrElse {
                log.w("code relay payload not-json ${request.take(120)}")
                return
            }
            val method = o.optString("method").ifBlank { "GET" }
            val url = o.optString("url")
            val body = o.optString("body")
            val headers = o.optJSONObject("headers")
            val callback = o.optString("callback")
            if (url.isBlank() || callback.isBlank()) return
            if (!isRelayTarget(url)) {
                log.w("code relay: refusing non-login $url")
                return
            }
            log.i("code relay: taking over $method $url")
            scope.launch {
                val response = Net.request(
                    method, url, relayHeaders(url, headers),
                    body.takeIf { it.isNotBlank() }, tag = "code-relay"
                )
                val outcome = if (response != null) {
                    log.i("code relay: ${response.code} in ${response.millis}ms")
                    JSONObject()
                        .put("status", response.code)
                        .put("body", response.body)
                        .put("contentType", response.contentType)
                } else {
                    log.w("code relay: request never completed")
                    JSONObject().put("status", 0).put("body", "").put("contentType", "")
                }
                val script = "try{window.$callback($outcome);}catch(e){}"
                main.post {
                    val view = target.get()
                    if (view == null) {
                        log.w("code relay: webview gone before the answer")
                        return@post
                    }
                    runCatching { view.evaluateJavascript(script, null) }
                }
            }
        }
    }

    /** Only the two login-flow origins are ours to absorb; anything else
     *  the page asks to send through the relay is refused and stays on the
     *  WebView's own stack. */
    private fun isRelayTarget(url: String): Boolean =
        url.startsWith("$ACCOUNTS_ORIGIN/") || url.startsWith("$CHALLENGE_ORIGIN/")

    /** The page's own headers ride along; the identity headers are the
     *  relay's alone — OkHttp would never let a web page set a cookie,
     *  a UA or a client hint, and the whole point is that the request
     *  stops looking like it came from a WebView. The origin/referer pair
     *  names the flow's current step, so it follows the target instead of
     *  stamping accounts on a challenge call. */
    private fun relayHeaders(url: String, pageHeaders: JSONObject?): Map<String, String> {
        val ours = LinkedHashMap<String, String>()
        if (pageHeaders != null) {
            for (key in pageHeaders.keys()) {
                val lower = key.lowercase()
                if (lower == "host" || lower == "content-length" ||
                    lower == "connection" || lower == "cookie" ||
                    lower == "origin" || lower == "referer" ||
                    lower == "user-agent" || lower.startsWith("sec-") ||
                    lower == "x-requested-with" || lower == "accept-encoding"
                ) continue
                val value = pageHeaders.optString(key)
                if (value.isNotBlank()) ours[lower] = value
            }
        }
        val targetOrigin = if (url.startsWith("$CHALLENGE_ORIGIN/")) CHALLENGE_ORIGIN else ACCOUNTS_ORIGIN
        val defaultReferer = if (url.startsWith("$CHALLENGE_ORIGIN/")) {
            // The interstitial is reached from the login page; keep that
            // trail, since the challenge is the code-send's continuation.
            "$ACCOUNTS_ORIGIN/en/login?continue=https%3A%2F%2Fopen.spotify.com%2F"
        } else {
            "$ACCOUNTS_ORIGIN/en/login?continue=https%3A%2F%2Fopen.spotify.com%2F"
        }
        ours["accept"] = pageHeaders?.optString("accept")?.takeIf { it.isNotBlank() } ?: "*/*"
        ours["accept-language"] = "en-US,en;q=0.9"
        ours["cache-control"] = "no-cache"
        if (pageHeaders?.optString("content-type")?.isNotBlank() == true) {
            ours["content-type"] = pageHeaders.optString("content-type")
        }
        ours["cookie"] = cookieManagerOrNull()?.getCookie(url).orEmpty()
        ours["origin"] = targetOrigin
        ours["pragma"] = "no-cache"
        ours["priority"] = "u=1, i"
        ours["referer"] = pageReferer(pageHeaders).ifBlank { defaultReferer }
        ours["sec-ch-ua"] = EDGE_SEC_CH_UA
        ours["sec-ch-ua-mobile"] = "?0"
        ours["sec-ch-ua-platform"] = "\"Windows\""
        ours["sec-fetch-dest"] = "empty"
        ours["sec-fetch-mode"] = "cors"
        ours["sec-fetch-site"] = "same-origin"
        ours["user-agent"] = EDGE_LOGIN_UA
        val csrf = pageHeaders?.csrfToken().orEmpty()
            .ifBlank { cookieValue(ACCOUNTS_ORIGIN, "sp_sso_csrf_token") }
        if (csrf.isNotBlank()) ours["x-csrf-token"] = csrf
        return ours
    }

    /** The page's referer is the login page itself — the right one to keep,
     *  since it names the exact step of the flow the request belongs to. */
    private fun pageReferer(pageHeaders: JSONObject?): String =
        pageHeaders?.optString("referer")?.takeIf { it.isNotBlank() }
            ?: "https://accounts.spotify.com/en/login?continue=https%3A%2F%2Fopen.spotify.com%2F"

    /** The SSO token rides either the page's own x-csrf-token or the
     *  cookie jar; both are accepted, the jar is the fallback. */
    private fun JSONObject.csrfToken(): String =
        optString("x-csrf-token").ifBlank { optString("X-Csrf-Token") }

    private fun cookieValue(url: String, name: String): String =
        cookieManagerOrNull()?.getCookie(url)
            ?.split(";")
            ?.map { it.trim() }
            ?.firstOrNull { it.startsWith("$name=") }
            ?.substringAfter("=")
            .orEmpty()

    private val JS = """
        (function(){
            if (window.__quackifyCodeRelay) return;
            window.__quackifyCodeRelay = 1;

            var ORIGIN = 'https://accounts.spotify.com';
            // The reCAPTCHA interstitial rides the same relay: its calls
            // are part of this login session, and mixed identities there
            // fail the challenge (error=errorUnknown).
            if (location.origin === 'https://challenge.spotify.com') {
                ORIGIN = 'https://challenge.spotify.com';
            }

            function abs(u){
                try { return new URL(String(u), location.href).href; }
                catch(e) { return String(u); }
            }

            function isAccounts(u){
                try {
                    var url = new URL(String(u), location.href);
                    return url.origin === ORIGIN &&
                        (location.protocol === 'http:' || url.protocol === 'https:');
                } catch(e) { return false; }
            }

            function headersOf(init, input){
                var out = {};
                function put(k, v){
                    if (!k || v === undefined || v === null) return;
                    out[String(k)] = String(v);
                }
                try {
                    if (init && init.headers) {
                        var h = init.headers;
                        if (typeof h.forEach === 'function' && typeof h.get === 'function') {
                            h.forEach(function(v, k){ put(k, v); });
                        } else if (Object.prototype.toString.call(h) === '[object Array]') {
                            for (var i = 0; i < h.length; i++) {
                                if (h[i] && h[i].length === 2) put(h[i][0], h[i][1]);
                            }
                        } else {
                            for (var k in h) {
                                if (Object.prototype.hasOwnProperty.call(h, k)) put(k, h[k]);
                            }
                        }
                    }
                    if (input && typeof input === 'object' && input.headers && input.headers.forEach) {
                        input.headers.forEach(function(v, k){ put(k, v); });
                    }
                } catch(e) {}
                return out;
            }

            function makeResponse(ours){
                var r = new Response(ours.body, {
                    status: ours.status,
                    statusText: '',
                    headers: { 'content-type': ours.contentType || 'application/json' }
                });
                try {
                    Object.defineProperty(r, 'url', { value: ours.url || '' });
                } catch(e) {}
                return r;
            }

            var of = window.fetch;
            if (of) {
                window.fetch = function(input, init){
                    var url = abs(typeof input === 'string' ? input : (input && input.url) || '');
                    var method = ((init && init.method) || (input && input.method) || 'GET').toUpperCase();
                    var body = (init && typeof init.body === 'string') ? init.body : '';
                    if (!isAccounts(url) || !window.AndCodeRelay) {
                        return of.apply(this, arguments);
                    }
                    var headers = headersOf(init, input);
                    var cb = '__qr' + Math.floor(Math.random() * 1e9);
                    return new Promise(function(resolve, reject){
                        window[cb] = function(ours){
                            delete window[cb];
                            try {
                                if (ours.status <= 0) reject(new TypeError('network error'));
                                else resolve(makeResponse(ours));
                            } catch(e) { reject(e); }
                        };
                        try {
                            window.AndCodeRelay.send(JSON.stringify({
                                method: method, url: url, body: body,
                                headers: headers, callback: cb
                            }));
                        } catch(e) {
                            delete window[cb];
                            reject(e);
                        }
                    });
                };
            }

            var XP = XMLHttpRequest.prototype;
            var xo = XP.open, xs = XP.send, xh = XP.setRequestHeader;
            XP.open = function(m, u){
                this.__qrSend = isAccounts(u) && !!window.AndCodeRelay;
                this.__qrUrl = abs(u);
                this.__qrMethod = String(m || 'GET').toUpperCase();
                this.__qrHeaders = {};
                return xo.apply(this, arguments);
            };
            XP.setRequestHeader = function(k, v){
                try {
                    if (this.__qrHeaders) this.__qrHeaders[String(k)] = String(v);
                } catch(e) {}
                return xh.apply(this, arguments);
            };
            XP.send = function(b){
                if (!this.__qrSend) return xs.apply(this, arguments);
                var self = this;
                var body = (typeof b === 'string') ? b : '';
                var headers = this.__qrHeaders || {};
                var cb = '__qr' + Math.floor(Math.random() * 1e9);
                window[cb] = function(ours){
                    delete window[cb];
                    try {
                        Object.defineProperty(self, 'readyState', { value: 4, configurable: true });
                        Object.defineProperty(self, 'status', { value: ours.status, configurable: true });
                        Object.defineProperty(self, 'statusText', { value: '', configurable: true });
                        Object.defineProperty(self, 'responseURL', { value: ours.url || self.__qrUrl, configurable: true });
                        Object.defineProperty(self, 'responseText', { value: ours.body, configurable: true });
                        Object.defineProperty(self, 'response', { value: ours.body, configurable: true });
                        self.dispatchEvent(new Event('readystatechange'));
                        if (ours.status <= 0) {
                            self.dispatchEvent(new ProgressEvent('error'));
                        } else {
                            self.dispatchEvent(new Event('load'));
                        }
                        self.dispatchEvent(new Event('loadend'));
                    } catch(e) {}
                };
                try {
                    window.AndCodeRelay.send(JSON.stringify({
                        method: self.__qrMethod, url: self.__qrUrl, body: body,
                        headers: headers, callback: cb
                    }));
                } catch(e) {
                    delete window[cb];
                    xs.apply(this, arguments);
                }
            };
        })();
    """.trimIndent()
}
