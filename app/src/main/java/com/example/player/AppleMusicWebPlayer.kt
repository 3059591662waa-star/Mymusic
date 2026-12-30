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
 * Tracks consecutive Apple Music 30-second preview / auth-downgrade failures per track.
 * Returns 1..maxRetries while automatic retry should occur, or null once retries are exhausted
 * so the caller prompts the user to re-login.
 */
class ApplePreviewRetryTracker(
    private val maxRetries: Int = 1,
) {
    private val failureCounts = HashMap<String, Int>()

    @Synchronized
    fun recordFailureAndNextRetry(trackKey: String): Int? {
        val next = (failureCounts[trackKey] ?: 0) + 1
        if (next > maxRetries) {
            failureCounts.remove(trackKey)
            return null
        }
        failureCounts[trackKey] = next
        return next
    }

    @Synchronized
    fun reset(trackKey: String) {
        failureCounts.remove(trackKey)
    }

    @Synchronized
    fun attemptsFor(trackKey: String): Int = failureCounts[trackKey] ?: 0
}

/**
 * Hardware-accelerated Widevine/DRM WebView MusicKit JS playback bridge for Apple Music full-track streaming.
 * WebView is created lazily on first Apple Music full-track playback so app startup and Robolectric UI tests
 * do not allocate WebView unless needed.
 */
class AppleMusicWebPlayer(
    private val context: Context,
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
            failureType: ApplePlaybackFailureType = if (previewOnly) {
                ApplePlaybackFailureType.PREVIEW_DOWNGRADE
            } else {
                ApplePlaybackFailureType.GENERAL_ERROR
            },
        )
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
        val tokenValidated: Boolean,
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
        tokenValidated: Boolean = false,
        startPositionMs: Long,
        autoPlay: Boolean,
        listener: Listener,
        forceReload: Boolean = false,
    ) {
        val normalizedSf = AppleMusicWebViewConfig.normalizeStorefront(storefront)
        activeSessionId = sessionId
        activeListener = listener
        activeExpectedDurationMs = expectedDurationMs
        activeStorefront = normalizedSf
        flushedForCurrentSession = false
        isActive = true

        val safeUserToken = if (tokenValidated) userToken.trim() else ""
        val request = PendingPlayRequest(
            sessionId = sessionId,
            trackId = trackId.trim(),
            title = title,
            artist = artist,
            expectedDurationMs = expectedDurationMs,
            storefront = normalizedSf,
            developerToken = developerToken.trim(),
            userToken = safeUserToken,
            tokenValidated = tokenValidated,
            startPositionMs = startPositionMs.coerceAtLeast(0L),
            autoPlay = autoPlay,
            listener = listener,
        )

        mainHandler.post {
            if (activeSessionId != sessionId) return@post
            pendingRequest = request
            pendingCommandToken++
            // Sync existing auth cookies from authorize/mediaauth domains without overwriting with stale tokens
            AppleMusicWebViewConfig.syncAppleAuthCookiesToRootDomains(normalizedSf)
            val regionChanged = loadedStorefront.isNotBlank() && loadedStorefront != normalizedSf
            if (regionChanged) {
                destroyCurrentWebViewInternal(clearAuthData = false)
            }
            val wv = ensureWebView()
            val targetUrl = AppleMusicWebViewConfig.buildStorefrontUrl(normalizedSf)
            if (forceReload || regionChanged || !pageReady || loadedStorefront != normalizedSf || wv.url.isNullOrBlank()) {
                pageReady = false
                loadedStorefront = normalizedSf
                // Fresh navigation to music.apple.com/{storefront}/ without reusing stale DRM URLs.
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
                  if (typeof window.__mmAppleCleanup === "function") { window.__mmAppleCleanup(); }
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

    fun resetSessionAndDestroy(clearAuthData: Boolean = false) {
        stop()
        mainHandler.post {
            destroyCurrentWebViewInternal(clearAuthData = clearAuthData)
        }
    }

    fun release() {
        resetSessionAndDestroy(clearAuthData = false)
    }

    fun flushCookies() {
        AppleMusicWebViewConfig.flushCookies()
    }

    private fun destroyCurrentWebViewInternal(clearAuthData: Boolean) {
        val wv = webView
        webView = null
        pageReady = false
        loadedStorefront = ""
        if (clearAuthData) {
            AppleMusicWebViewConfig.clearAppleAuthData(wv)
        }
        if (wv != null) {
            runCatching { wv.removeJavascriptInterface("AndroidAppleBridge") }
            AppleMusicWebViewConfig.destroyWebViewSafely(wv)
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
            // Keep UA consistent with mobile-only Apple Music web login
            AppleMusicWebViewConfig.configureDrmWebView(this, desktopMode = false)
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
                    AppleMusicWebViewConfig.syncAppleAuthCookiesToRootDomains(activeStorefront)
                    AppleMusicWebViewConfig.flushCookies()
                    val currentUrl = url.orEmpty()
                    val req = pendingRequest ?: return
                    if (req.sessionId != activeSessionId) return

                    if (AppleMusicWebViewConfig.isAppleLoginPageUrl(currentUrl)) {
                        val listener = activeListener
                        stop()
                        mainHandler.post {
                            listener?.onFailure(
                                req.sessionId,
                                "Apple Music 登录会话已失效，请重新登录。",
                                false,
                                ApplePlaybackFailureType.AUTH_EXPIRED,
                            )
                        }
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

    private fun dispatchPlayScript(
        wv: WebView,
        req: PendingPlayRequest,
        cmdToken: Long,
    ) {
        val songIdJs = JSONObject.quote(req.trackId)
        val devTokJs = JSONObject.quote(req.developerToken)
        val userTokJs = JSONObject.quote(req.userToken)
        val tokenValidatedBool = if (req.tokenValidated && req.userToken.isNotBlank()) "true" else "false"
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
              var tokenValidated = $tokenValidatedBool;
              var targetSf = $sfJs;
              var trackTitle = $titleJs;
              var trackArtist = $artistJs;
              var startSec = $seekSec;
              var autoPlay = $autoPlayBool;
              var targetVol = ${activeVolume};

              window.__mmActiveCmd = cmdToken;
              if (typeof window.__mmAppleCleanup === "function") {
                try { window.__mmAppleCleanup(); } catch (e) {}
              }
              if (window.__mmApplePollTimer) {
                clearInterval(window.__mmApplePollTimer);
                window.__mmApplePollTimer = null;
              }

              // Never overwrite an existing fresh WebView cookie with a stored token
              if (tokenValidated && userToken && document.cookie.indexOf("media-user-token=") < 0) {
                try {
                  document.cookie = "media-user-token=" + encodeURIComponent(userToken) + "; domain=.apple.com; path=/; Secure";
                } catch (e) {}
              }

              function classifyError(err) {
                var msg = (err && (err.message || err.description || String(err))) || "";
                var lower = String(msg).toLowerCase();
                var status = (err && (err.status || err.statusCode)) || 0;
                if (status === 401 || status === 403 || lower.indexOf("401") >= 0 || lower.indexOf("403") >= 0 ||
                    lower.indexOf("unauthorized") >= 0 || lower.indexOf("not authorized") >= 0 ||
                    lower.indexOf("invalid token") >= 0 || lower.indexOf("expired") >= 0) {
                  return "AUTH_EXPIRED";
                }
                if (lower.indexOf("subscription") >= 0 || lower.indexOf("not subscribed") >= 0 ||
                    lower.indexOf("membership") >= 0 || lower.indexOf("not eligible") >= 0) {
                  return "NO_SUBSCRIPTION";
                }
                if (lower.indexOf("storefront") >= 0 || lower.indexOf("territory") >= 0 ||
                    lower.indexOf("not available in your country") >= 0 || lower.indexOf("region") >= 0) {
                  return "REGION_OR_VPN_MISMATCH";
                }
                if (lower.indexOf("network") >= 0 || lower.indexOf("failed to fetch") >= 0 ||
                    lower.indexOf("timeout") >= 0 || lower.indexOf("offline") >= 0 ||
                    lower.indexOf("load failed") >= 0) {
                  return "NETWORK_ERROR";
                }
                return "GENERAL_ERROR";
              }

              function safeMs(sec) {
                var n = Number(sec);
                if (!Number.isFinite(n) || n < 0) return 0;
                return Math.round(n * 1000);
              }

              function findMediaElement(root, depth) {
                if (!root || depth > 3) return null;
                var list = null;
                try { list = root.querySelectorAll("audio, video"); } catch (e) {}
                if (list) {
                  var fallback = null;
                  for (var i = 0; i < list.length; i++) {
                    var el = list[i];
                    if (!el) continue;
                    if (!el.paused && !el.ended) return el;
                    if ((el.currentTime || 0) > 0 && !fallback) fallback = el;
                  }
                  if (fallback) return fallback;
                }
                if (depth < 3) {
                  var all = null;
                  try { all = root.querySelectorAll("*"); } catch (e) {}
                  if (all) {
                    var limit = Math.min(all.length, 250);
                    for (var j = 0; j < limit; j++) {
                      var sr = all[j] && all[j].shadowRoot;
                      if (sr) {
                        var found = findMediaElement(sr, depth + 1);
                        if (found) return found;
                      }
                    }
                  }
                }
                return null;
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
                    AndroidAppleBridge.onPlaybackFailure(
                      sessionId,
                      "网络较慢，Apple Music 网页播放器初始化超时，请检查网络或 VPN",
                      false,
                      "NETWORK_ERROR"
                    );
                  }
                  return;
                }

                try {
                  if (tokenValidated && userToken && !inst.isAuthorized) {
                    try { inst.musicUserToken = userToken; } catch (e) {}
                  }
                  var actualSf = String(inst.storefrontId || targetSf || "cn").toLowerCase();
                  if (!inst.isAuthorized) {
                    AndroidAppleBridge.onPlaybackFailure(
                      sessionId,
                      "Apple Music 未登录或登录已失效，请重新登录",
                      false,
                      "AUTH_EXPIRED"
                    );
                    return;
                  }
                  if (targetSf && actualSf && actualSf !== targetSf) {
                    AndroidAppleBridge.onPlaybackFailure(
                      sessionId,
                      "地区不一致：页面地区为 " + targetSf.toUpperCase() + "，账号实际地区为 " + actualSf.toUpperCase() + "，请切换一致或检查 VPN",
                      false,
                      "REGION_OR_VPN_MISMATCH"
                    );
                    return;
                  }

                  inst.volume = targetVol;
                  var queued = false;
                  try {
                    await inst.setQueue({ song: songId });
                    queued = true;
                  } catch (qErr) {
                    var qKind = classifyError(qErr);
                    if (qKind === "AUTH_EXPIRED" || qKind === "NO_SUBSCRIPTION" || qKind === "NETWORK_ERROR") {
                      AndroidAppleBridge.onPlaybackFailure(
                        sessionId,
                        "Apple Music 无法播放该曲目：" + (qErr && qErr.message ? qErr.message : String(qErr)),
                        false,
                        qKind
                      );
                      return;
                    }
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
                      AndroidAppleBridge.onPlaybackFailure(
                        sessionId,
                        "Apple Music (" + actualSf.toUpperCase() + ") 暂未找到或无法加载该曲目：" + (qErr && qErr.message ? qErr.message : String(qErr)),
                        false,
                        qKind
                      );
                      return;
                    }
                  }

                  if (window.__mmActiveCmd !== cmdToken) return;

                  var endedSent = false;
                  var prevWasPlaying = false;
                  var hasEverPlayed = false;
                  var lastEvtPosMs = 0;
                  var lastEvtDurMs = 0;
                  var seekDone = false;

                  function readAndEmit(forceCompleted) {
                    if (window.__mmActiveCmd !== cmdToken) return false;
                    var mediaEl = findMediaElement(document, 0);
                    var pState = inst.playbackState;
                    var playingStateCode = (mk && mk.PlaybackStates && mk.PlaybackStates.playing != null)
                      ? mk.PlaybackStates.playing
                      : 2;
                    var mediaPlaying = !!(mediaEl && !mediaEl.paused && !mediaEl.ended &&
                      (mediaEl.readyState >= 2 || (mediaEl.currentTime || 0) > 0));
                    var playing = !!(inst.isPlaying || pState === playingStateCode || mediaPlaying);

                    var posMs = safeMs(inst.currentPlaybackTime);
                    if (posMs <= 0 && mediaEl) posMs = safeMs(mediaEl.currentTime);
                    if (posMs <= 0 && lastEvtPosMs > 0) posMs = lastEvtPosMs;

                    var durMs = safeMs(inst.currentPlaybackDuration);
                    if (durMs <= 0 && mediaEl) durMs = safeMs(mediaEl.duration);
                    if (durMs <= 0 && inst.nowPlayingItem && inst.nowPlayingItem.attributes && inst.nowPlayingItem.attributes.durationInMillis) {
                      var attrDur = Number(inst.nowPlayingItem.attributes.durationInMillis);
                      if (Number.isFinite(attrDur) && attrDur > 0) durMs = Math.round(attrDur);
                    }
                    if (durMs <= 0 && lastEvtDurMs > 0) durMs = lastEvtDurMs;

                    if (playing || posMs > 0) {
                      hasEverPlayed = true;
                      if (!seekDone && startSec > 0.5 && typeof inst.seekToTime === "function") {
                        seekDone = true;
                        try { inst.seekToTime(startSec); } catch (e) {}
                      }
                    }

                    if (typeof AndroidAppleBridge !== "undefined" && AndroidAppleBridge.onPlaybackTick) {
                      AndroidAppleBridge.onPlaybackTick(sessionId, playing, posMs, durMs, actualSf);
                    }

                    var completedState = !!(forceCompleted || (mk && mk.PlaybackStates &&
                      (pState === mk.PlaybackStates.completed || pState === mk.PlaybackStates.ended)));
                    var naturalNearEnd = (durMs > 5000 && posMs >= durMs - 600 && !playing && prevWasPlaying);
                    if (!endedSent && (completedState || naturalNearEnd)) {
                      endedSent = true;
                      cleanup();
                      if (typeof AndroidAppleBridge !== "undefined" && AndroidAppleBridge.onPlaybackEnded) {
                        AndroidAppleBridge.onPlaybackEnded(sessionId, durMs, posMs);
                      }
                    }
                    prevWasPlaying = playing;
                    return playing;
                  }

                  function onTimeEvent(evt) {
                    try {
                      if (evt && evt.currentPlaybackTime != null) {
                        lastEvtPosMs = safeMs(evt.currentPlaybackTime);
                      }
                      if (evt && evt.currentPlaybackDuration != null) {
                        var ed = safeMs(evt.currentPlaybackDuration);
                        if (ed > 0) lastEvtDurMs = ed;
                      }
                      readAndEmit(false);
                    } catch (e) {}
                  }

                  function onStateEvent() {
                    try { readAndEmit(false); } catch (e) {}
                  }

                  var boundEvents = [];
                  function bindEvt(name, handler) {
                    try {
                      if (inst && typeof inst.addEventListener === "function") {
                        inst.addEventListener(name, handler);
                        boundEvents.push([name, handler]);
                      }
                    } catch (e) {}
                  }

                  function cleanup() {
                    if (window.__mmApplePollTimer) {
                      clearInterval(window.__mmApplePollTimer);
                      window.__mmApplePollTimer = null;
                    }
                    for (var i = 0; i < boundEvents.length; i++) {
                      try {
                        if (inst && typeof inst.removeEventListener === "function") {
                          inst.removeEventListener(boundEvents[i][0], boundEvents[i][1]);
                        }
                      } catch (e) {}
                    }
                    boundEvents = [];
                    if (window.__mmAppleCleanup === cleanup) {
                      window.__mmAppleCleanup = null;
                    }
                  }
                  window.__mmAppleCleanup = cleanup;

                  bindEvt("playbackTimeDidChange", onTimeEvent);
                  bindEvt("playbackStateDidChange", onStateEvent);
                  bindEvt("mediaItemDidChange", onStateEvent);
                  bindEvt("nowPlayingItemDidChange", onStateEvent);

                  // Start polling BEFORE calling play() so hung play() promises never freeze UI/progress
                  window.__mmApplePollTimer = setInterval(function() {
                    if (window.__mmActiveCmd !== cmdToken) {
                      cleanup();
                      return;
                    }
                    try { readAndEmit(false); } catch (tickErr) {}
                  }, 250);

                  if (autoPlay) {
                    try {
                      Promise.resolve(inst.play()).then(function() {
                        if (window.__mmActiveCmd !== cmdToken) return;
                        if (!seekDone && startSec > 0.5 && typeof inst.seekToTime === "function") {
                          seekDone = true;
                          try { inst.seekToTime(startSec); } catch (e) {}
                        }
                        try { readAndEmit(false); } catch (e) {}
                      }).catch(function(playErr) {
                        if (window.__mmActiveCmd !== cmdToken) return;
                        setTimeout(function() {
                          if (window.__mmActiveCmd !== cmdToken) return;
                          if (hasEverPlayed || readAndEmit(false)) return;
                          var kind = classifyError(playErr);
                          cleanup();
                          AndroidAppleBridge.onPlaybackFailure(
                            sessionId,
                            "Apple Music 播放失败：" + (playErr && playErr.message ? playErr.message : String(playErr)),
                            false,
                            kind
                          );
                        }, 1200);
                      });
                    } catch (syncPlayErr) {
                      setTimeout(function() {
                        if (window.__mmActiveCmd !== cmdToken) return;
                        if (hasEverPlayed || readAndEmit(false)) return;
                        var kind = classifyError(syncPlayErr);
                        cleanup();
                        AndroidAppleBridge.onPlaybackFailure(
                          sessionId,
                          "Apple Music 播放失败：" + (syncPlayErr && syncPlayErr.message ? syncPlayErr.message : String(syncPlayErr)),
                          false,
                          kind
                        );
                      }, 1200);
                    }
                  }
                } catch (err) {
                  var kind = classifyError(err);
                  AndroidAppleBridge.onPlaybackFailure(
                    sessionId,
                    "Apple Music 播放失败：" + (err && err.message ? err.message : String(err)),
                    false,
                    kind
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
                        "Apple Music 仅返回 30 秒试听流，请确认会员状态及地区(${storefront.uppercase()})与 VPN 一致",
                        true,
                        ApplePlaybackFailureType.PREVIEW_DOWNGRADE,
                    )
                }
                return
            }
            if (playing && !flushedForCurrentSession) {
                flushedForCurrentSession = true
                val sfToSync = activeStorefront
                mainHandler.post {
                    AppleMusicWebViewConfig.syncAppleAuthCookiesToRootDomains(sfToSync)
                    AppleMusicWebViewConfig.flushCookies()
                }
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
                        "Apple Music 在 30 秒处停止，账号订阅地区与网页地区(${activeStorefront.uppercase()})或 VPN 可能不一致",
                        true,
                        ApplePlaybackFailureType.PREVIEW_DOWNGRADE,
                    )
                }
                return
            }
            isActive = false
            activeListener?.onEnded(sessionId)
        }

        @JavascriptInterface
        fun onPlaybackFailure(
            sessionId: Long,
            reason: String,
            previewOnly: Boolean,
            failureTypeName: String,
        ) {
            if (sessionId != activeSessionId) return
            isActive = false
            val type = runCatching { ApplePlaybackFailureType.valueOf(failureTypeName) }
                .getOrElse {
                    if (previewOnly) ApplePlaybackFailureType.PREVIEW_DOWNGRADE
                    else ApplePlaybackFailureType.GENERAL_ERROR
                }
            activeListener?.onFailure(sessionId, reason, previewOnly, type)
        }

        @JavascriptInterface
        fun onPlaybackError(sessionId: Long, reason: String, previewOnly: Boolean) {
            onPlaybackFailure(
                sessionId = sessionId,
                reason = reason,
                previewOnly = previewOnly,
                failureTypeName = if (previewOnly) {
                    ApplePlaybackFailureType.PREVIEW_DOWNGRADE.name
                } else {
                    ApplePlaybackFailureType.GENERAL_ERROR.name
                },
            )
        }
    }
}
