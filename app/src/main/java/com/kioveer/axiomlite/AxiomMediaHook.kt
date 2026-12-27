package com.kioveer.axiomlite

object AxiomMediaHook {

    /**
     * Injected at onPageStarted so HTMLMediaElement.prototype.play/pause and
     * navigator.mediaSession.metadata / setActionHandler are captured early
     * for Яндекс Музыка, YouTube Music, Spotify Web, VK Music, SoundCloud.
     * Explicitly ignores muted short looping <video> tags (e.g. GitHub demos).
     */
    fun getHookScript(): String {
        return """
            (function() {
              if (window.__axiomMediaHookInstalled) return;
              window.__axiomMediaHookInstalled = true;

              const handlers = {};
              let activeEl = null;
              let lastSent = 0;

              function isIgnoredVideo(el) {
                if (!el || el.tagName !== 'VIDEO') return false;
                if (el.muted) return true;
                if (el.loop && el.duration > 0 && el.duration < 25) return true;
                if (el.volume === 0) return true;
                return false;
              }

              function getSourceLabel() {
                const h = (location.hostname || '').toLowerCase();
                if (h.includes('music.yandex')) return 'Яндекс Музыка';
                if (h.includes('music.youtube')) return 'YouTube Music';
                if (h.includes('youtube.com')) return 'YouTube';
                if (h.includes('spotify.com')) return 'Spotify Web';
                if (h.includes('vk.com')) return 'VK Музыка';
                if (h.includes('soundcloud.com')) return 'SoundCloud';
                return h.replace(/^www\./, '') || 'Медиа';
              }

              function scrapeArtwork() {
                try {
                  const md = navigator.mediaSession && navigator.mediaSession.metadata;
                  if (md && md.artwork && md.artwork.length) {
                    return md.artwork[md.artwork.length - 1].src || '';
                  }
                } catch (e) {}
                return '';
              }

              function sendUpdate(force) {
                try {
                  const now = Date.now();
                  if (!force && now - lastSent < 450) return;
                  lastSent = now;
                  if (typeof AxiomBridge === 'undefined' || !AxiomBridge.onMediaUpdate) return;

                  const md = (navigator.mediaSession && navigator.mediaSession.metadata) || null;
                  const el = activeEl;
                  const playing = el ? (!el.paused && !el.ended && !isIgnoredVideo(el)) : false;
                  const duration = el && isFinite(el.duration) && el.duration > 0 ? el.duration : 0;
                  const currentTime = el && isFinite(el.currentTime) ? el.currentTime : 0;

                  const title = (md && md.title) || (el && (el.title || document.title)) || '';
                  const artist = (md && md.artist) || getSourceLabel();
                  const album = (md && md.album) || '';

                  if (!playing && !md && !title) return;
                  if (el && isIgnoredVideo(el)) return;

                  AxiomBridge.onMediaUpdate(JSON.stringify({
                    active: Boolean(playing || (md && md.title)),
                    playing: playing,
                    title: String(title).slice(0, 80),
                    artist: String(artist).slice(0, 60),
                    album: String(album).slice(0, 60),
                    source: getSourceLabel(),
                    artwork: scrapeArtwork(),
                    duration: duration,
                    currentTime: currentTime,
                    url: location.href
                  }));
                } catch (e) {}
              }

              function attachElement(el) {
                if (!el || el.__axiomAttached) return;
                el.__axiomAttached = true;
                ['play', 'playing', 'pause', 'ended', 'timeupdate', 'loadedmetadata'].forEach(evt => {
                  el.addEventListener(evt, () => {
                    if (isIgnoredVideo(el)) return;
                    if (evt === 'play' || evt === 'playing') activeEl = el;
                    sendUpdate(evt !== 'timeupdate');
                  }, { passive: true });
                });
              }

              const origPlay = HTMLMediaElement.prototype.play;
              HTMLMediaElement.prototype.play = function() {
                if (!isIgnoredVideo(this)) {
                  activeEl = this;
                  attachElement(this);
                  setTimeout(() => sendUpdate(true), 120);
                }
                return origPlay.apply(this, arguments);
              };

              const origPause = HTMLMediaElement.prototype.pause;
              HTMLMediaElement.prototype.pause = function() {
                const res = origPause.apply(this, arguments);
                if (this === activeEl) {
                  setTimeout(() => sendUpdate(true), 80);
                }
                return res;
              };

              if (navigator.mediaSession && navigator.mediaSession.setActionHandler) {
                const origSet = navigator.mediaSession.setActionHandler.bind(navigator.mediaSession);
                navigator.mediaSession.setActionHandler = function(action, fn) {
                  handlers[action] = fn;
                  return origSet(action, fn);
                };
              }

              function clickFirst(selectors) {
                for (const sel of selectors) {
                  const btn = document.querySelector(sel);
                  if (btn) {
                    btn.click();
                    return true;
                  }
                }
                return false;
              }

              window.__axiomMediaControl = function(action, seekSec) {
                try {
                  if (action === 'seek' && activeEl && isFinite(seekSec)) {
                    activeEl.currentTime = Math.max(0, seekSec);
                    sendUpdate(true);
                    return;
                  }
                  if (action === 'prev') {
                    if (typeof handlers.previoustrack === 'function') { handlers.previoustrack(); setTimeout(() => sendUpdate(true), 250); return; }
                    clickFirst([
                      'button[aria-label*="Предыдущ"]', 'button[aria-label*="Previous"]',
                      '[data-testid="control-button-skip-back"]', '.player-controls__btn_prev',
                      '.previous-button', '.skipControl__previous', '.audio_page_player_prev'
                    ]);
                    setTimeout(() => sendUpdate(true), 250);
                    return;
                  }
                  if (action === 'next') {
                    if (typeof handlers.nexttrack === 'function') { handlers.nexttrack(); setTimeout(() => sendUpdate(true), 250); return; }
                    clickFirst([
                      'button[aria-label*="Следующ"]', 'button[aria-label*="Next"]',
                      '[data-testid="control-button-skip-forward"]', '.player-controls__btn_next',
                      '.next-button', '.skipControl__next', '.audio_page_player_next'
                    ]);
                    setTimeout(() => sendUpdate(true), 250);
                    return;
                  }
                  if (action === 'toggle') {
                    if (activeEl && !isIgnoredVideo(activeEl)) {
                      if (activeEl.paused) {
                        if (typeof handlers.play === 'function') handlers.play();
                        else activeEl.play().catch(() => {});
                      } else {
                        if (typeof handlers.pause === 'function') handlers.pause();
                        else activeEl.pause();
                      }
                      setTimeout(() => sendUpdate(true), 120);
                      return;
                    }
                    clickFirst([
                      'button[aria-label*="Пауза"]', 'button[aria-label*="Pause"]',
                      'button[aria-label*="Воспроизвести"]', 'button[aria-label*="Play"]',
                      '[data-testid="control-button-playpause"]', '.player-controls__btn_play',
                      '.playControl', '.audio_page_player_play'
                    ]);
                    setTimeout(() => sendUpdate(true), 150);
                  }
                } catch (e) {}
              };

              // Watch dynamically added audio/video elements
              const mo = new MutationObserver(() => {
                document.querySelectorAll('audio, video').forEach(attachElement);
              });
              mo.observe(document.documentElement || document, { childList: true, subtree: true });
              setInterval(() => sendUpdate(false), 1800);
            })();
        """.trimIndent()
    }

    fun buildControlJs(action: String, seekSec: Double = 0.0): String {
        val safeAction = action.replace("'", "")
        return "if (window.__axiomMediaControl) { window.__axiomMediaControl('$safeAction', $seekSec); }"
    }
}
