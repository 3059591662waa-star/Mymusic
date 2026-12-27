package com.example.player

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import org.json.JSONObject

/**
 * Hardware-accelerated Widevine/DRM WebView MusicKit JS playback bridge for Apple Music full-track streaming.
 * WebView is created lazily on first Apple Music full-track playback so app startup and Robolectric UI tests
 * do not allocate WebView unless needed.
 */
class AppleMusicWebPlayer(
    private val context: Context,
    private val credentialStore: AppleCredentialStore? = null,
) {
    interface Listener {
        fun onStateChanged(
            sessionId: Long,
            isPlaying: Boolean,
            positionMs: Long,
            durationMs: Long,
            storefront: String,
        )

        fun onEnded(sessionId: Long)

        fun onFailure(
            sessionId: Long,
            reason: String,
            previewOnly: Boolean,
        )

        fun onAuthMessage(sessionId: Long, message: String) {}
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private var hostContainer: ViewGroup? = null
    private var webView: WebView? = null
    private var loadedStorefront: String = ""
    private var pageReady: Boolean = false
    private var flushedForCurrentSession: Boolean = false

    @Volatile
    private var activeSessionId: Long = 0L

    @Volatile
    private var activeListener: Listener? = null

    @Volatile
    private var activeExpectedDurationMs: Long = 0L

    @Volatile
    private var activeStorefront: String = "cn"

    @Volatile
    private var activeVolume: Float = 1.0f

    @Volatile
    private var isActive: Boolean = false

    @Volatile
    private var pendingCommandToken: Long = 0L

    private data class PendingPlayRequest(
        val sessionId: Long,
        val trackId: String,
        val title: String,
        val artist: String,
        val expectedDurationMs: Long,
        val storefront: String,
        val developerToken: String,
        val userToken: String,
        val startPositionMs: Long,
        val autoPlay: Boolean,
        val listener: Listener,
        var cookieReloadAttempted: Boolean = false,
    )

    private var pendingRequest: PendingPlayRequest? = null

    fun isPlaybackActive(): Boolean = isActive

    fun attachHostContainer(container: ViewGroup?) {
        mainHandler.post {
            if (hostContainer === container) return@post
            val existing = webView
            if (existing != null) {
                (existing.parent as? ViewGroup)?.removeView(existing)
                container?.addView(
                    existing,
                    ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    ),
                )
            }
            hostContainer = container
        }
    }

    fun playTrack(
        sessionId: Long,
        trackId: String,
        title: String,
        artist: String,
        expectedDurationMs: Long,
        storefront: String,
        developerToken: String,
        userToken: String,
        startPositionMs: Long,
        autoPlay: Boolean,
        listener: Listener,
    ) {
        val normalizedSf = AppleMusicWebViewConfig.normalizeStorefront(storefront)
        activeSessionId = sessionId
        activeListener = listener
        activeExpectedDurationMs = expectedDurationMs
        activeStorefront = normalizedSf
        flushedForCurrentSession = false
        isActive = true

        val request = PendingPlayRequest(
            sessionId = sessionId,
            trackId = trackId.trim(),
            title = title,
            artist = artist,
            expectedDurationMs = expectedDurationMs,
            storefront = normalizedSf,
            developerToken = developerToken.trim(),
            userToken = userToken.trim(),
            startPositionMs = startPositionMs.coerceAtLeast(0L),
            autoPlay = autoPlay,
            listener = listener,
        )

        mainHandler.post {
            if (activeSessionId != sessionId) return@post
            pendingRequest = request
            pendingCommandToken++
            syncAppleCookies(normalizedSf, request.userToken)
            val wv = ensureWebView()
            val targetUrl = AppleMusicWebViewConfig.buildStorefrontUrl(normalizedSf)
            if (!pageReady || loadedStorefront != normalizedSf || wv.url.isNullOrBlank()) {
                pageReady = false
                loadedStorefront = normalizedSf
                // Rebuild / cold-start always loads music.apple.com/{storefront}/ fresh; never reuse stale DRM URLs.
                wv.loadUrl(targetUrl)
            } else {
                dispatchPlayScript(wv, request, pendingCommandToken)
            }
        }
    }

    fun pause() {
        mainHandler.post {
            webView?.evaluateJavascript(
                "try{if(window.MusicKit&&window.MusicKit.getInstance){var i=window.MusicKit.getInstance();if(i)i.pause();}}catch(e){}",
                null,
            )
        }
    }

    fun resume() {
        mainHandler.post {
            webView?.evaluateJavascript(
                "try{if(window.MusicKit&&window.MusicKit.getInstance){var i=window.MusicKit.getInstance();if(i){i.volume=${activeVolume};i.play();}}}catch(e){}",
                null,
            )
        }
    }

    fun seekTo(positionMs: Long) {
        val seconds = (positionMs.coerceAtLeast(0L) / 1000.0)
        mainHandler.post {
            webView?.evaluateJavascript(
                "try{if(window.MusicKit&&window.MusicKit.getInstance){var i=window.MusicKit.getInstance();if(i&&i.seekToTime)i.seekToTime($seconds);}}catch(e){}",
                null,
            )
        }
    }

    fun setVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        activeVolume = clamped
        mainHandler.post {
            webView?.evaluateJavascript(
                "try{if(window.MusicKit&&window.MusicKit.getInstance){var i=window.MusicKit.getInstance();if(i)i.volume=$clamped;}}catch(e){}",
                null,
            )
        }
    }

    fun stop() {
        activeSessionId = 0L
        activeListener = null
        isActive = false
        mainHandler.post {
            pendingRequest = null
            pendingCommandToken++
            webView?.evaluateJavascript(
                """
                try {
                  if (window.__mmApplePollTimer) { clearInterval(window.__mmApplePollTimer); window.__mmApplePollTimer = null; }
                  if (window.MusicKit && window.MusicKit.getInstance) {
                    var i = window.MusicKit.getInstance();
                    if (i) { i.pause(); if (i.stop) i.stop(); }
                  }
                } catch (e) {}
                """.trimIndent(),
                null,
            )
        }
    }

    fun release() {
        stop()
        mainHandler.post {
            val wv = webView ?: return@post
            webView = null
            pageReady = false
            loadedStorefront = ""
            (wv.parent as? ViewGroup)?.removeView(wv)
            runCatching {
                wv.stopLoading()
                wv.removeJavascriptInterface("AndroidAppleBridge")
                wv.destroy()
            }
        }
    }

    fun flushCookies() {
        AppleMusicWebViewConfig.flushCookies()
    }

    private fun syncAppleCookies(storefront: String, userToken: String) {
        if (userToken.isBlank()) return
        runCatching {
            val cm = CookieManager.getInstance()
            cm.setAcceptCookie(true)
            val encoded = java.net.URLEncoder.encode(userToken, "UTF-8")
            val cookieStr = "media-user-token=$encoded; Domain=.apple.com; Path=/; Secure"
            cm.setCookie("https://music.apple.com", cookieStr)
            cm.setCookie(AppleMusicWebViewConfig.buildStorefrontUrl(storefront), cookieStr)
            cm.flush()
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun ensureWebView(): WebView {
        webView?.let { existing ->
            if (hostContainer != null && existing.parent !== hostContainer) {
                (existing.parent as? ViewGroup)?.removeView(existing)
                hostContainer?.addView(
                    existing,
                    ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    ),
                )
            }
            return existing
        }

        val wv = WebView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            AppleMusicWebViewConfig.configureDrmWebView(this, desktopMode = true)
            addJavascriptInterface(JsBridge(), "AndroidAppleBridge")
            webChromeClient = object : WebChromeClient() {
                override fun onPermissionRequest(request: PermissionRequest?) {
                    if (!AppleMusicWebViewConfig.handlePermissionRequest(request, this@apply)) {
                        super.onPermissionRequest(request)
                    }
                }
            }
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?,
                ): Boolean {
                    val url = request?.url?.toString().orEmpty()
                    return !(url.startsWith("http://") || url.startsWith("https://"))
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    pageReady = true
                    AppleMusicWebViewConfig.flushCookies()
                    val currentUrl = url.orEmpty()
                    val req = pendingRequest ?: return
                    if (req.sessionId != activeSessionId) return

                    // Only trigger Keystore credential auto-fill when Apple actually redirects to a login page
                    if (AppleLoginPageDetector.isAppleLoginUrl(currentUrl)) {
                        tryAutoFillLoginPage(this@apply, req.sessionId)
                        return
                    }

                    val detectedSf = AppleMusicWebViewConfig.extractStorefrontFromUrl(currentUrl)
                    if (!detectedSf.isNullOrBlank() && detectedSf != req.storefront && !req.cookieReloadAttempted) {
                        req.cookieReloadAttempted = true
                        loadedStorefront = req.storefront
                        view?.loadUrl(AppleMusicWebViewConfig.buildStorefrontUrl(req.storefront))
                        return
                    }
                    dispatchPlayScript(this@apply, req, pendingCommandToken)
                }
            }
        }
        hostContainer?.addView(wv)
        webView = wv
        return wv
    }

    private fun tryAutoFillLoginPage(wv: WebView, sessionId: Long) {
        val store = credentialStore ?: return
        if (!store.hasCredentials()) {
            activeListener?.onAuthMessage(sessionId, "Apple Music 登录会话已过期，请在平台管理页重新登录")
            return
        }
        if (!store.rateLimiter.tryAcquire()) {
            activeListener?.onAuthMessage(sessionId, "Apple ID 自动填充已触发限频，请稍后手动完成登录")
            return
        }
        val creds = store.load() ?: return
        val emailJs = JSONObject.quote(creds.appleId)
        val pwdJs = JSONObject.quote(creds.password)
        val fillScript = """
            (function() {
              try {
                var bodyText = (document.body && document.body.innerText || "").toLowerCase();
                var twoFaInput = document.querySelector('input[autocomplete="one-time-code"], input[id*="verify"], input[name*="securityCode"], input[class*="code"]');
                if (twoFaInput || bodyText.indexOf("验证码") >= 0 || bodyText.indexOf("two-factor") >= 0 || bodyText.indexOf("verification code") >= 0) {
                  return "TWO_FACTOR";
                }
                var emailInput = document.querySelector('input[type="email"], input#account_name_text_field, input[autocomplete="username"]');
                var pwdInput = document.querySelector('input[type="password"], input#password_text_field');
                if (!emailInput && !pwdInput) return "NO_FORM";
                function setNativeValue(el, val) {
                  var setter = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, "value").set;
                  if (setter) setter.call(el, val); else el.value = val;
                  el.dispatchEvent(new Event("input", { bubbles: true }));
                  el.dispatchEvent(new Event("change", { bubbles: true }));
                }
                if (emailInput && !emailInput.value) {
                  setNativeValue(emailInput, $emailJs);
                }
                if (pwdInput && !pwdInput.value) {
                  setNativeValue(pwdInput, $pwdJs);
                }
                return "FILLED";
              } catch (e) {
                return "ERR";
              }
            })();
        """.trimIndent()
        wv.evaluateJavascript(fillScript) { raw ->
            val result = raw.orEmpty().replace("\"", "")
            when (result) {
                "TWO_FACTOR" -> activeListener?.onAuthMessage(
                    sessionId,
                    "检测到 Apple 双重认证验证码，请手动打开 Apple Music 登录页输入验证码",
                )
                "FILLED" -> activeListener?.onAuthMessage(
                    sessionId,
                    "已使用本地加密凭证自动填充 Apple ID，如需验证码请手动输入",
                )
            }
        }
    }

    private fun dispatchPlayScript(
        wv: WebView,
        req: PendingPlayRequest,
        cmdToken: Long,
    ) {
        val songIdJs = JSONObject.quote(req.trackId)
        val devTokJs = JSONObject.quote(req.developerToken)
        val userTokJs = JSONObject.quote(req.userToken)
        val sfJs = JSONObject.quote(req.storefront)
        val titleJs = JSONObject.quote(req.title)
        val artistJs = JSONObject.quote(req.artist)
        val seekSec = req.startPositionMs / 1000.0
        val autoPlayBool = if (req.autoPlay) "true" else "false"

        val script = """
            (function() {
              var sessionId = ${req.sessionId};
              var cmdToken = $cmdToken;
              var songId = $songIdJs;
              var devToken = $devTokJs;
              var userToken = $userTokJs;
              var targetSf = $sfJs;
              var trackTitle = $titleJs;
              var trackArtist = $artistJs;
              var startSec = $seekSec;
              var autoPlay = $autoPlayBool;
              var targetVol = ${activeVolume};

              window.__mmActiveCmd = cmdToken;
              if (window.__mmApplePollTimer) {
                clearInterval(window.__mmApplePollTimer);
                window.__mmApplePollTimer = null;
              }

              if (userToken) {
                try {
                  document.cookie = "media-user-token=" + encodeURIComponent(userToken) + "; domain=.apple.com; path=/; Secure";
                } catch (e) {}
              }

              var attempts = 0;
              async function bootAndPlay() {
                if (window.__mmActiveCmd !== cmdToken) return;
                attempts++;
                var mk = window.MusicKit;
                var inst = null;
                try {
                  if (mk && typeof mk.getInstance === "function") {
                    inst = mk.getInstance();
                  }
                } catch (e) {
                  inst = null;
                }
                if (!inst && mk && typeof mk.configure === "function" && devToken && attempts > 6) {
                  try {
                    inst = await mk.configure({
                      developerToken: devToken,
                      storefrontId: targetSf,
                      app: { name: "MyMusic", build: "1.0" }
                    });
                  } catch (e) {}
                }
                if (!inst) {
                  if (attempts < 45) {
                    setTimeout(bootAndPlay, 250);
                  } else {
                    AndroidAppleBridge.onPlaybackError(sessionId, "Apple Music 网页播放器初始化超时", false);
                  }
                  return;
                }

                try {
                  if (userToken && !inst.isAuthorized) {
                    try { inst.musicUserToken = userToken; } catch (e) {}
                  }
                  var actualSf = String(inst.storefrontId || targetSf || "cn").toLowerCase();
                  if (!inst.isAuthorized) {
                    AndroidAppleBridge.onPlaybackError(
                      sessionId,
                      "Apple Music 未授权或订阅地区(" + actualSf.toUpperCase() + ")不匹配，无法播放完整曲目",
                      true
                    );
                    return;
                  }

                  inst.volume = targetVol;
                  var queued = false;
                  try {
                    await inst.setQueue({ song: songId });
                    queued = true;
                  } catch (qErr) {
                    // Fallback: search catalog in the user's actual storefront by title + artist
                    try {
                      if (inst.api && inst.api.music) {
                        var term = (trackTitle + " " + trackArtist).trim();
                        var resp = await inst.api.music("/v1/catalog/" + actualSf + "/search", {
                          term: term,
                          types: "songs",
                          limit: 5
                        });
                        var hits = resp && resp.data && resp.data.results && resp.data.results.songs && resp.data.results.songs.data;
                        if (hits && hits.length > 0 && hits[0].id) {
                          await inst.setQueue({ song: String(hits[0].id) });
                          queued = true;
                        }
                      }
                    } catch (sErr) {}
                    if (!queued) {
                      AndroidAppleBridge.onPlaybackError(
                        sessionId,
                        "Apple Music (" + actualSf.toUpperCase() + ") 无法加载该曲目：" + (qErr && qErr.message ? qErr.message : String(qErr)),
                        true
                      );
                      return;
                    }
                  }

                  if (window.__mmActiveCmd !== cmdToken) return;
                  if (autoPlay) {
                    await inst.play();
                  }
                  if (startSec > 0.5 && typeof inst.seekToTime === "function") {
                    try { await inst.seekToTime(startSec); } catch (e) {}
                  }

                  var endedSent = false;
                  var prevWasPlaying = false;
                  window.__mmApplePollTimer = setInterval(function() {
                    if (window.__mmActiveCmd !== cmdToken) {
                      clearInterval(window.__mmApplePollTimer);
                      window.__mmApplePollTimer = null;
                      return;
                    }
                    try {
                      var playing = !!inst.isPlaying;
                      var posMs = Math.max(0, Math.round((inst.currentPlaybackTime || 0) * 1000));
                      var durMs = Math.max(0, Math.round((inst.currentPlaybackDuration || 0) * 1000));
                      var pState = inst.playbackState;
                      AndroidAppleBridge.onPlaybackTick(sessionId, playing, posMs, durMs, actualSf);

                      // MusicKit PlaybackStates: completed = 10, ended = 5/10 depending on v1/v3
                      var completedState = (mk && mk.PlaybackStates && (pState === mk.PlaybackStates.completed || pState === mk.PlaybackStates.ended));
                      var naturalNearEnd = (durMs > 5000 && posMs >= durMs - 600 && !playing && prevWasPlaying);
                      if (!endedSent && (completedState || naturalNearEnd)) {
                        endedSent = true;
                        clearInterval(window.__mmApplePollTimer);
                        window.__mmApplePollTimer = null;
                        AndroidAppleBridge.onPlaybackEnded(sessionId, durMs, posMs);
                      }
                      prevWasPlaying = playing;
                    } catch (tickErr) {}
                  }, 300);
                } catch (err) {
                  AndroidAppleBridge.onPlaybackError(
                    sessionId,
                    "Apple Music DRM 播放失败：" + (err && err.message ? err.message : String(err)),
                    true
                  );
                }
              }

              bootAndPlay();
            })();
        """.trimIndent()

        wv.evaluateJavascript(script, null)
    }

    private inner class JsBridge {
        @JavascriptInterface
        fun onPlaybackTick(
            sessionId: Long,
            playing: Boolean,
            positionMs: Long,
            durationMs: Long,
            storefront: String,
        ) {
            if (sessionId != activeSessionId || !isActive) return
            val expected = activeExpectedDurationMs
            // Detect forced 30-second preview downgrade on a full-length song
            if (expected >= 45_000L && durationMs in 25_000L..33_500L && positionMs >= 1_000L) {
                val listener = activeListener
                stop()
                mainHandler.post {
                    listener?.onFailure(
                        sessionId,
                        "Apple Music 仅返回 30 秒试听流，请确认会员状态及地区(${storefront.uppercase()})与账号一致",
                        true,
                    )
                }
                return
            }
            if (playing && !flushedForCurrentSession) {
                flushedForCurrentSession = true
                AppleMusicWebViewConfig.flushCookies()
                credentialStore?.rateLimiter?.reset()
            }
            activeListener?.onStateChanged(
                sessionId = sessionId,
                isPlaying = playing,
                positionMs = positionMs,
                durationMs = durationMs,
                storefront = storefront,
            )
        }

        @JavascriptInterface
        fun onPlaybackEnded(sessionId: Long, durationMs: Long, positionMs: Long) {
            if (sessionId != activeSessionId || !isActive) return
            val expected = activeExpectedDurationMs
            if (expected >= 45_000L && durationMs in 25_000L..33_500L && positionMs <= 34_000L) {
                val listener = activeListener
                stop()
                mainHandler.post {
                    listener?.onFailure(
                        sessionId,
                        "Apple Music 在 30 秒处停止，账号订阅地区与网页地区(${activeStorefront.uppercase()})可能不一致",
                        true,
                    )
                }
                return
            }
            isActive = false
            activeListener?.onEnded(sessionId)
        }

        @JavascriptInterface
        fun onPlaybackError(sessionId: Long, reason: String, previewOnly: Boolean) {
            if (sessionId != activeSessionId) return
            isActive = false
            activeListener?.onFailure(sessionId, reason, previewOnly)
        }
    }
}
