package com.example.ytmacro

/**
 * سكربت الوضع التلقائي داخل WebView يوتيوب:
 * يبدأ التشغيل، يرفع الجودة لأعلى دقة متاحة، يتأكد من تغيير الدقة الفعلي وظهور الإطار، ثم يُبلّغ التطبيق لالتقاط الشاشة.
 */
object YoutubeAutoQuality {

    fun buildScript(runId: Int): String = """
        (function() {
            var RUN_ID = $runId;
            if (window.__ytAutoRunId === RUN_ID && window.__ytAutoTimer) {
                return;
            }
            window.__ytAutoRunId = RUN_ID;
            if (window.__ytAutoTimer) {
                clearInterval(window.__ytAutoTimer);
                window.__ytAutoTimer = null;
            }

            var QUALITY_RANK = {
                'highres': 9,
                'hd2160': 8,
                'hd1440': 7,
                'hd1080': 6,
                'hd720': 5,
                'large': 4,
                'medium': 3,
                'small': 2,
                'tiny': 1
            };

            var QUALITY_LABELS = {
                'highres': '4320p Max',
                'hd2160': '2160p 4K',
                'hd1440': '1440p 2K',
                'hd1080': '1080p HD',
                'hd720': '720p HD',
                'large': '480p',
                'medium': '360p',
                'small': '240p',
                'tiny': '144p'
            };

            var QUALITY_MIN_HEIGHT = {
                'highres': 2160,
                'hd2160': 2160,
                'hd1440': 1440,
                'hd1080': 1080,
                'hd720': 720,
                'large': 480,
                'medium': 360,
                'small': 240,
                'tiny': 144
            };

            var startTime = Date.now();
            var requestedQuality = null;
            var seekNudged = false;
            var domTried = false;
            var confirmCount = 0;
            var done = false;

            function notifyProgress(stage, label) {
                try {
                    if (window.AndroidAutoBridge && window.__ytAutoRunId === RUN_ID) {
                        window.AndroidAutoBridge.onAutoProgress(RUN_ID, stage, String(label || ''));
                    }
                } catch (e) {}
            }

            function finish(ok, label, w, h) {
                if (done || window.__ytAutoRunId !== RUN_ID) return;
                done = true;
                if (window.__ytAutoTimer) {
                    clearInterval(window.__ytAutoTimer);
                    window.__ytAutoTimer = null;
                }
                try {
                    if (window.AndroidAutoBridge) {
                        window.AndroidAutoBridge.onQualityVerified(
                            RUN_ID,
                            !!ok,
                            String(label || ''),
                            Number(w || 0),
                            Number(h || 0)
                        );
                    }
                } catch (e) {}
            }

            function pickHighestQuality(player) {
                var levels = [];
                try {
                    if (typeof player.getAvailableQualityData === 'function') {
                        var qData = player.getAvailableQualityData();
                        if (Array.isArray(qData)) {
                            for (var i = 0; i < qData.length; i++) {
                                var item = qData[i];
                                if (item && item.quality && item.quality !== 'auto' && item.isPlayable !== false) {
                                    levels.push(item.quality);
                                }
                            }
                        }
                    }
                } catch (e) {}

                if (levels.length === 0) {
                    try {
                        if (typeof player.getAvailableQualityLevels === 'function') {
                            var raw = player.getAvailableQualityLevels();
                            if (Array.isArray(raw)) {
                                for (var j = 0; j < raw.length; j++) {
                                    if (raw[j] && raw[j] !== 'auto' && raw[j] !== 'unknown') {
                                        levels.push(raw[j]);
                                    }
                                }
                            }
                        }
                    } catch (e) {}
                }

                if (levels.length === 0) return null;
                levels.sort(function(a, b) {
                    return (QUALITY_RANK[b] || 0) - (QUALITY_RANK[a] || 0);
                });
                return levels[0];
            }

            function tryDomQualityMenu() {
                if (domTried) return;
                domTried = true;
                try {
                    var settingsBtn = document.querySelector(
                        '.ytp-settings-button, button[aria-label*="Settings"], button[aria-label*="الإعدادات"], ytm-player-settings-button button, .player-settings-icon'
                    );
                    if (settingsBtn && typeof settingsBtn.click === 'function') {
                        settingsBtn.click();
                        setTimeout(function() {
                            if (window.__ytAutoRunId !== RUN_ID || done) return;
                            var items = document.querySelectorAll('.ytp-menuitem, ytm-menu-item, [role="menuitem"], [role="option"]');
                            for (var i = 0; i < items.length; i++) {
                                var txt = (items[i].textContent || '').toLowerCase();
                                if (txt.indexOf('quality') !== -1 || txt.indexOf('الجودة') !== -1) {
                                    items[i].click();
                                    setTimeout(function() {
                                        if (window.__ytAutoRunId !== RUN_ID || done) return;
                                        var opts = document.querySelectorAll('.ytp-menuitem, ytm-menu-item, [role="menuitem"], [role="menuitemradio"], [role="option"]');
                                        var bestOpt = null;
                                        var bestRes = -1;
                                        for (var k = 0; k < opts.length; k++) {
                                            var t = opts[k].textContent || '';
                                            var m = t.match(/(\d{3,4})p/i);
                                            if (m) {
                                                var res = parseInt(m[1], 10);
                                                if (res > bestRes) {
                                                    bestRes = res;
                                                    bestOpt = opts[k];
                                                }
                                            }
                                        }
                                        if (bestOpt && typeof bestOpt.click === 'function') {
                                            bestOpt.click();
                                        }
                                    }, 350);
                                    break;
                                }
                            }
                        }, 350);
                    }
                } catch (e) {}
            }

            function hideTransientOverlays() {
                try {
                    window.scrollTo(0, 0);
                    var menu = document.querySelector('.ytp-settings-menu');
                    if (menu && menu.style && menu.style.display !== 'none') {
                        var btn = document.querySelector('.ytp-settings-button');
                        if (btn) btn.click();
                    }
                } catch (e) {}
            }

            notifyProgress('loading', 'جاري تحميل الفيديو...');

            window.__ytAutoTimer = setInterval(function() {
                if (window.__ytAutoRunId !== RUN_ID || done) {
                    clearInterval(window.__ytAutoTimer);
                    window.__ytAutoTimer = null;
                    return;
                }

                var elapsed = Date.now() - startTime;
                var player = document.getElementById('movie_player') || document.querySelector('.html5-video-player');
                var video = document.querySelector('video.html5-main-video') || document.querySelector('video');

                var isAd = player && (player.classList.contains('ad-showing') || player.classList.contains('ad-interrupting'));
                if (isAd) {
                    notifyProgress('ad', 'جاري تخطي الإعلان...');
                    if (elapsed > 24000) {
                        finish(false, 'تعذر تخطي الإعلان', 0, 0);
                    }
                    return;
                }

                if (!player || !video) {
                    if (elapsed > 18000) {
                        finish(false, 'لم يتم العثور على مشغل الفيديو', 0, 0);
                    }
                    return;
                }

                try {
                    if (video.paused) {
                        if (typeof player.playVideo === 'function') player.playVideo();
                        var p = video.play();
                        if (p && typeof p.catch === 'function') p.catch(function() {});
                    }
                } catch (e) {}

                if (!requestedQuality) {
                    var best = pickHighestQuality(player);
                    if (best) {
                        requestedQuality = best;
                        notifyProgress('raising', 'رفع الدقة إلى ' + (QUALITY_LABELS[best] || best) + '...');
                        try {
                            if (typeof player.setPlaybackQualityRange === 'function') {
                                player.setPlaybackQualityRange(best, best);
                            }
                            if (typeof player.setPlaybackQuality === 'function') {
                                player.setPlaybackQuality(best);
                            }
                        } catch (e) {}
                        if (!seekNudged && video.readyState >= 2 && video.currentTime > 0.2) {
                            seekNudged = true;
                            try {
                                var t0 = video.currentTime + 0.15;
                                if (typeof player.seekTo === 'function') {
                                    player.seekTo(t0, true);
                                } else {
                                    video.currentTime = t0;
                                }
                            } catch (e) {}
                        }
                    } else if (elapsed > 5000) {
                        tryDomQualityMenu();
                    }
                } else {
                    var curQ = '';
                    try {
                        if (typeof player.getPlaybackQuality === 'function') {
                            curQ = player.getPlaybackQuality() || '';
                        }
                    } catch (e) {}

                    var vh = video.videoHeight || 0;
                    var vw = video.videoWidth || 0;
                    var minTargetH = QUALITY_MIN_HEIGHT[requestedQuality] || 0;
                    var curRank = QUALITY_RANK[curQ] || 0;
                    var reqRank = QUALITY_RANK[requestedQuality] || 0;

                    var qualityMatches = (curQ === requestedQuality) ||
                        (curRank >= reqRank && reqRank > 0) ||
                        (minTargetH > 0 && vh >= minTargetH);
                    var frameReady = video.readyState >= 2 && vw > 0 && vh > 0 && video.currentTime > 0.1;

                    if (qualityMatches && frameReady) {
                        confirmCount++;
                        var confirmedLabel = QUALITY_LABELS[curQ] ||
                            (vh > 0 ? (vh + 'p') : (QUALITY_LABELS[requestedQuality] || requestedQuality));
                        notifyProgress('verifying', 'تم التأكد: ' + confirmedLabel);
                        if (confirmCount >= 2) {
                            hideTransientOverlays();
                            finish(true, confirmedLabel, vw, vh);
                        }
                    } else {
                        confirmCount = 0;
                        if (elapsed > 3500 && !seekNudged && video.readyState >= 2) {
                            seekNudged = true;
                            try {
                                if (typeof player.setPlaybackQualityRange === 'function') {
                                    player.setPlaybackQualityRange(requestedQuality, requestedQuality);
                                }
                                if (typeof player.setPlaybackQuality === 'function') {
                                    player.setPlaybackQuality(requestedQuality);
                                }
                                if (typeof player.seekTo === 'function') {
                                    player.seekTo(Math.max(0.5, video.currentTime + 0.15), true);
                                }
                            } catch (e) {}
                        }
                        if (elapsed > 8000 && !domTried) {
                            tryDomQualityMenu();
                        }
                        if (elapsed > 22000) {
                            if (frameReady) {
                                var fallbackLabel = QUALITY_LABELS[curQ] || (vh > 0 ? (vh + 'p') : requestedQuality);
                                hideTransientOverlays();
                                finish(true, fallbackLabel, vw, vh);
                            } else {
                                finish(false, 'انتهى وقت انتظار تحميل الفيديو', vw, vh);
                            }
                        }
                    }
                }

                if (!requestedQuality && elapsed > 20000) {
                    var ready = video.readyState >= 2 && video.videoWidth > 0 && video.videoHeight > 0;
                    if (ready) {
                        hideTransientOverlays();
                        finish(true, video.videoHeight + 'p', video.videoWidth, video.videoHeight);
                    } else {
                        finish(false, 'تعذر تحديد دقة الفيديو', 0, 0);
                    }
                }
            }, 400);
        })();
    """.trimIndent()
}
