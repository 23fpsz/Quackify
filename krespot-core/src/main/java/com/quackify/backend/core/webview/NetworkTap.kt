/*
 *  _   __                          _   
 * | | / /                         | |  
 * | |/ / _ __ ___  ___ _ __   ___ | |_ 
 * |    \| '__/ _ \/ __| '_ \ / _ \| __|
 * | |\  \ | |  __/\__ \ |_) | (_) | |_ 
 * \_| \_/_|  \___||___/ .__/ \___/ \__|
 *                     | |              
 *                     |_|              
 *
 * Copyright (c) 2026 23fpsz (Quackify). All Rights Reserved.
 * Original repository: https://github.com/23fpsz/Quackify
 *
 * PROPRIETARY / SOURCE-AVAILABLE MODULE:
 * You may view and audit this source code for personal or educational inspection.
 * Copying, modifying, distributing, or integrating this module (in whole or in part)
 * into any other software or project is strictly prohibited without prior written
 * permission from the author (23fpsz).
 */

package com.quackify.backend.core.webview

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.quackify.backend.core.auth.EncoreAuth
import com.quackify.backend.core.log.Logs
import com.quackify.backend.core.net.Net
import com.quackify.backend.core.net.Pathfinder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.lang.ref.WeakReference

private val log = Logs.of(Logs.Module.NET)
private const val SPOTIFY_ORIGIN = "https://open.spotify.com"

/** A plain Android Chrome session — what the web player itself runs as on
 *  this platform, without a single WebView mark on it. */
private const val CHROME_SEC_CH_UA =
    "\"Not-A.Brand\";v=\"99\", \"Android WebView\";v=\"157\", \"Chromium\";v=\"157\""

private const val CHROME_ANDROID_UA =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) " +
        "Chrome/150.0.0.0 Safari/537.36"

/** The relay lives longer than any one page: requests in flight when the
 *  page navigates must still be able to hand their answers back. */
private val relayScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
private val relayMain = Handler(Looper.getMainLooper())
private var relayView: WeakReference<WebView>? = null

object NetworkTap {

    fun install(view: WebView, context: Context) {
        view.addJavascriptInterface(Bridge(context.applicationContext), "AndNet")
        relayView = WeakReference(view)
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            log.w("tap: DOCUMENT_START_SCRIPT unsupported, webview calls will not be logged")
            return
        }
        runCatching {
            WebViewCompat.addDocumentStartJavaScript(view, JS, setOf(SPOTIFY_ORIGIN))
            log.i("tap installed on $SPOTIFY_ORIGIN (document-start, cross-origin relay armed)")
        }.onFailure { log.e("tap install failed", it) }
    }

    class Bridge(private val context: Context) {

        private var seen = 0
        private var credSeen = false
        private var pathfinderWithoutCred = 0

        /**
         * The player page's own XHR/fetch calls leave through the WebView's
         * network stack, which stamps every cross-origin request with
         * x-requested-with (the app's package name) and Android WebView
         * sec-ch-* client hints — the exact marks the bot gate reads. The
         * accounts origin relay proved OkHttp adds none of them, so the same
         * takeover now absorbs the player's API calls: the page's request is
         * re-issued here wearing a desktop Chrome session's header set, and
         * the answer is handed back as if its own call had produced it.
         */
        @JavascriptInterface
        fun relay(request: String) {
            val o = parse(request) ?: return
            val method = o.optString("method").ifBlank { "GET" }
            val url = o.optString("url")
            val body = o.optString("body").takeIf { it.isNotBlank() }
            val headers = o.optJSONObject("headers")
            val callback = o.optString("callback")
            if (url.isBlank() || callback.isBlank()) return
            if (!isRelayTarget(url)) {
                log.w("tap relay: refusing non-API $url")
                return
            }
            log.i("tap relay: taking over $method $url")
            relayScope.launch {
                val response = Net.request(method, url, relayHeaders(url, headers), body, tag = "tap-relay")
                val outcome = if (response != null) {
                    log.i("tap relay: ${response.code} in ${response.millis}ms")
                    JSONObject()
                        .put("status", response.code)
                        .put("body", response.body)
                        .put("contentType", response.contentType)
                        .put("url", url)
                } else {
                    log.w("tap relay: request never completed")
                    JSONObject().put("status", 0).put("body", "").put("contentType", "").put("url", url)
                }
                val script = "try{window.$callback($outcome);}catch(e){}"
                relayMain.post {
                    val view = relayView?.get()
                    if (view == null) {
                        log.w("tap relay: webview gone before the answer")
                        return@post
                    }
                    runCatching { view.evaluateJavascript(script, null) }
                }
            }
        }

        /** Only the API hosts the player talks to cross-origin; everything
         *  else (CDN artwork, websocket, the page's own origin) stays on the
         *  WebView's stack, where it belongs. */
        private fun isRelayTarget(url: String): Boolean =
            url.startsWith("https://api-partner.spotify.com/") ||
                url.startsWith("https://api.spotify.com/") ||
                url.startsWith("https://spclient.wg.spotify.com/") ||
                url.startsWith("https://clienttoken.spotify.com/")

        /** The page's own headers ride along — an endpoint's authorization,
         *  client-token, app-platform and content-type belong to its request —
         *  while the headers that would identify the WebView are the relay's
         *  alone, exactly like the accounts relay. */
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
            ours["accept"] = pageHeaders?.optString("accept")?.takeIf { it.isNotBlank() } ?: "*/*"
            ours["accept-language"] = "en"
            ours["origin"] = SPOTIFY_ORIGIN
            ours["referer"] = "$SPOTIFY_ORIGIN/"
            ours["sec-ch-ua"] = CHROME_SEC_CH_UA
            ours["sec-ch-ua-mobile"] = "?1"
            ours["sec-ch-ua-platform"] = "\"Android\""
            ours["sec-fetch-dest"] = "empty"
            ours["sec-fetch-mode"] = "cors"
            ours["sec-fetch-site"] = "same-site"
            ours["user-agent"] = CHROME_ANDROID_UA
            return ours
        }

        private fun firstSeen(kind: String) {
            seen++
            if (seen == 1) log.i("tap is alive, first $kind event arrived")
        }

        @JavascriptInterface
        fun call(json: String) {
            val o = parse(json) ?: return
            if (o.optString("url").isBlank()) return
            firstSeen("call")
        }

        @JavascriptInterface
        fun pathfinder(json: String) {
            val o = parse(json) ?: return
            val op = o.optString("op")
            val hash = o.optString("hash")
            val vars = o.optString("vars")
            firstSeen("pathfinder")
            if (op.isNotBlank() && hash.isNotBlank()) {
                Pathfinder.record(context, op, hash, vars)
            }
            if (!credSeen) {
                pathfinderWithoutCred++
                if (pathfinderWithoutCred == 3) {
                    log.w("3 pathfinder calls and still no authorization header — " +
                            "credentials are probably set outside fetch/XHR"
                    )
                }
            }
        }

        @JavascriptInterface
        fun headers(json: String) {
            val o = parse(json) ?: return
            val auth = o.optString("auth")
            val clientToken = o.optString("ct")
            val bearer = auth.removePrefix("Bearer ").removePrefix("bearer ").trim()
            if (bearer.isNotBlank() || clientToken.isNotBlank()) credSeen = true
            if (bearer.isNotBlank()) {
                if (bearer != EncoreAuth.token(context)) {
                    log.i("web credentials: bearer (${bearer.length}B) from ${shorten(o.optString("url"))}"
                    )
                    EncoreAuth.saveToken(context, bearer)
                } else {
                    log.i("web credentials: bearer (${bearer.length}B) unchanged, timestamp refreshed")
                    EncoreAuth.markTokenSeen(context)
                }
            }
            if (clientToken.isNotBlank() && clientToken != EncoreAuth.clientToken(context)) {
                log.i("web credentials: client-token (${clientToken.length}B)")
                EncoreAuth.saveClientToken(context, clientToken)
            }
        }
    }

    private fun parse(json: String): JSONObject? =
        runCatching { JSONObject(json) }.getOrElse {
            log.w("tap payload not-json ${json.take(120)}")
            null
        }

    private fun shorten(url: String): String {
        val clean = url.substringBefore('?')
        return if (clean.length <= 140) clean else clean.take(140) + "…"
    }

    private val JS = """
        (function(){
            if (window.__quackifyNetTap) return;
            window.__quackifyNetTap = 1;

            function send(kind, payload){
                try {
                    if (!window.AndNet) return;
                    var s = JSON.stringify(payload);
                    if (kind === 'pf') window.AndNet.pathfinder(s);
                    else if (kind === 'cred') window.AndNet.headers(s);
                    else window.AndNet.call(s);
                } catch(e) {}
            }

            function normHeaders(h){
                var out = {};
                if (!h) return out;
                try {
                    if (typeof h.forEach === 'function' && typeof h.get === 'function') {
                        h.forEach(function(v, k){ out[String(k).toLowerCase()] = String(v); });
                    } else if (Object.prototype.toString.call(h) === '[object Array]') {
                        for (var i = 0; i < h.length; i++) {
                            var p = h[i];
                            if (p && p.length === 2) out[String(p[0]).toLowerCase()] = String(p[1]);
                        }
                    } else {
                        for (var k in h) {
                            if (Object.prototype.hasOwnProperty.call(h, k)) {
                                out[String(k).toLowerCase()] = String(h[k]);
                            }
                        }
                    }
                } catch(e) {}
                return out;
            }

            var lastAuth = '', lastCt = '';

            function reportCreds(url, h){
                if (!h) return;
                var auth = h['authorization'] || '';
                var ct = h['client-token'] || '';
                if (!auth && !ct) return;
                if (auth === lastAuth && ct === lastCt) return;
                lastAuth = auth;
                lastCt = ct;
                send('cred', { url: url, auth: auth, ct: ct });
            }

            function abs(u){
                try { return new URL(String(u), location.href).href; }
                catch(e) { return String(u); }
            }

            function isPf(u){ return u.indexOf('/pathfinder') >= 0; }

            // Cross-origin API calls are re-issued by the app (OkHttp) so
            // they stop carrying the WebView's marks: x-requested-with and
            // the Android WebView client hints. Everything else — same-origin
            // calls, media, websockets — stays on the page's own stack.
            var RELAY_PREFIXES = [
                'https://api-partner.spotify.com/',
                'https://api.spotify.com/',
                'https://spclient.wg.spotify.com/',
                'https://clienttoken.spotify.com/'
            ];
            function relayTarget(u){
                if (!window.AndNet || !window.AndNet.relay) return false;
                if (u.indexOf('https://') !== 0) return false;
                for (var i = 0; i < RELAY_PREFIXES.length; i++) {
                    if (u.indexOf(RELAY_PREFIXES[i]) === 0) return true;
                }
                return false;
            }

            function relayFetch(url, method, body, headers, resolve, reject){
                var cb = '__qr' + Math.floor(Math.random() * 1e9);
                window[cb] = function(ours){
                    delete window[cb];
                    try {
                        if (ours.status <= 0) reject(new TypeError('network error'));
                        else {
                            resolve(new Response(ours.body, {
                                status: ours.status,
                                statusText: '',
                                headers: { 'content-type': ours.contentType || 'application/json' }
                            }));
                        }
                    } catch(e) { reject(e); }
                };
                try {
                    window.AndNet.relay(JSON.stringify({
                        method: method, url: url, body: body || '',
                        headers: headers, callback: cb
                    }));
                } catch(e) {
                    delete window[cb];
                    reject(e);
                }
            }

            var of = window.fetch;
            if (of) {
                window.fetch = function(input, init){
                    var url = abs(typeof input === 'string' ? input : (input && input.url) || '');
                    var method = (init && init.method) || (input && input.method) || 'GET';
                    var body = (init && typeof init.body === 'string') ? init.body : '';
                    var headers = normHeaders(init && init.headers);
                    try {
                        reportCreds(url, headers);
                        if (input && typeof input === 'object' && input.headers) {
                            var ih = normHeaders(input.headers);
                            reportCreds(url, ih);
                            for (var k in ih) { if (!(k in headers)) headers[k] = ih[k]; }
                        }
                    } catch(e) {}
                    if (relayTarget(url)) {
                        return new Promise(function(resolve, reject){
                            relayFetch(url, method, body, headers, resolve, reject);
                        });
                    }
                    var t0 = Date.now();
                    return of.apply(this, arguments).then(function(res){
                        try { report(url, method, body, res.status, Date.now() - t0); } catch(e) {}
                        return res;
                    })['catch'](function(err){
                        try { report(url, method, body, -1, Date.now() - t0); } catch(e) {}
                        throw err;
                    });
                };
            }

            function fromQuery(url){
                var out = { op: '', hash: '', vars: '' };
                try {
                    var q = new URL(url).searchParams;
                    out.op = q.get('operationName') || '';
                    out.vars = q.get('variables') || '';
                    var ext = q.get('extensions');
                    if (ext) {
                        var j = JSON.parse(ext);
                        out.hash = (j.persistedQuery && j.persistedQuery.sha256Hash) || '';
                    }
                } catch(e) {}
                return out;
            }

            function fromBody(body){
                var out = { op: '', hash: '', vars: '' };
                if (!body) return out;
                try {
                    var b = JSON.parse(body);
                    out.op = b.operationName || '';
                    out.vars = b.variables ? JSON.stringify(b.variables) : '';
                    out.hash = (b.extensions && b.extensions.persistedQuery &&
                        b.extensions.persistedQuery.sha256Hash) || '';
                } catch(e) {}
                return out;
            }

            function report(url, method, body, status, ms){
                if (!url || url.indexOf('blob:') === 0 || url.indexOf('data:') === 0) return;
                var base = { url: url, method: method, status: status, ms: ms };
                if (isPf(url)) {
                    var q = fromQuery(url);
                    var b = fromBody(body);
                    base.op = q.op || b.op;
                    base.hash = q.hash || b.hash;
                    base.vars = (q.vars || b.vars || '').substring(0, 400);
                    send('pf', base);
                } else {
                    send('call', base);
                }
            }

            var of = window.fetch;
            if (of) {
                window.fetch = function(input, init){
                    var url = abs(typeof input === 'string' ? input : (input && input.url) || '');
                    var method = (init && init.method) || (input && input.method) || 'GET';
                    var body = (init && typeof init.body === 'string') ? init.body : '';
                    try {
                        reportCreds(url, normHeaders(init && init.headers));
                        if (input && typeof input === 'object' && input.headers) {
                            reportCreds(url, normHeaders(input.headers));
                        }
                    } catch(e) {}
                    var t0 = Date.now();
                    return of.apply(this, arguments).then(function(res){
                        try { report(url, method, body, res.status, Date.now() - t0); } catch(e) {}
                        return res;
                    })['catch'](function(err){
                        try { report(url, method, body, -1, Date.now() - t0); } catch(e) {}
                        throw err;
                    });
                };
            }

            var XP = XMLHttpRequest.prototype;
            var xo = XP.open, xs = XP.send, xh = XP.setRequestHeader;
            XP.open = function(m, u){
                try { this.__slt = { m: m, u: abs(u), b: '', h: {} }; } catch(e) {}
                return xo.apply(this, arguments);
            };
            XP.setRequestHeader = function(k, v){
                try {
                    if (this.__slt && this.__slt.h) {
                        this.__slt.h[String(k).toLowerCase()] = String(v);
                    }
                } catch(e) {}
                return xh.apply(this, arguments);
            };
            XP.send = function(b){
                var t = this.__slt || { m: 'GET', u: '', b: '', h: {} };
                if (typeof b === 'string') t.b = b;
                try { reportCreds(t.u, t.h); } catch(e) {}
                if (relayTarget(t.u)) {
                    var self = this;
                    var cb = '__qr' + Math.floor(Math.random() * 1e9);
                    window[cb] = function(ours){
                        delete window[cb];
                        try {
                            Object.defineProperty(self, 'readyState', { value: 4, configurable: true });
                            Object.defineProperty(self, 'status', { value: ours.status, configurable: true });
                            Object.defineProperty(self, 'statusText', { value: '', configurable: true });
                            Object.defineProperty(self, 'responseURL', { value: ours.url || t.u, configurable: true });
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
                        window.AndNet.relay(JSON.stringify({
                            method: t.m, url: t.u, body: t.b,
                            headers: t.h, callback: cb
                        }));
                        return;
                    } catch(e) {
                        delete window[cb];
                    }
                }
                var t0 = Date.now();
                var self2 = this;
                this.addEventListener('loadend', function(){
                    try { report(t.u, t.m, t.b, self2.status, Date.now() - t0); } catch(e) {}
                });
                return xs.apply(this, arguments);
            };
        })();
    """.trimIndent()
}
