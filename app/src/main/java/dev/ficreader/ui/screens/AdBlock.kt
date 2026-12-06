package dev.ficreader.ui.screens

import android.net.Uri
import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream

/**
 * Ad blocking in the site window (WebView).
 * 1) Requests to ad networks and trackers get an empty response.
 * 2) A script hides ad blocks, the "install the app" banner and paid promotion.
 */
object AdBlock {
    /** Whole domains (and all their subdomains). */
    private val hosts = hashSetOf(
        "tds.bid", "adfox.ru", "an.yandex.ru", "yabs.yandex.ru", "mc.yandex.ru", "mc.yandex.com",
        "yandexadexchange.net", "adriver.ru", "googlesyndication.com", "doubleclick.net",
        "googletagservices.com", "googleadservices.com", "google-analytics.com", "googletagmanager.com",
        "adservice.google.com", "adhigh.net", "betweendigital.com", "buzzoola.com", "otm-r.com", "hybrid.ai",
        "digitaltarget.ru", "criteo.com", "criteo.net", "mytarget.ru", "ad.mail.ru", "top-fwz1.mail.ru",
        "ads.vk.com", "relap.io", "smi2.ru", "smi2.net", "admitad.com", "sape.ru", "adlook.me", "acint.net",
        "adx.com.ru", "rtb.com.ru", "bidswitch.net", "adnxs.com", "rubiconproject.com", "pubmatic.com",
        "openx.net", "amazon-adsystem.com", "moatads.com", "adsafeprotected.com", "sync.adkernel.com",
    )

    fun isAd(url: Uri): Boolean {
        val host = url.host?.lowercase() ?: return false
        val path = url.path.orEmpty().lowercase()
        if (blockedHost(host)) return true
        if (host.endsWith("teinon.net") && path.contains("advertisement")) return true
        if ((host.endsWith("yandex.ru") || host.endsWith("yandex.net")) && (path.startsWith("/ads") || path.startsWith("/an/"))) return true
        if (host.endsWith("yastatic.net") && (path.contains("pcode") || path.contains("partner-code") || path.contains("/safeframe"))) return true
        return false
    }

    /** The domain itself or any of its parents is in the list. Called for every page request, so it does not scan the whole list. */
    private fun blockedHost(host: String): Boolean {
        var h = host
        while (true) {
            if (h in hosts) return true
            val dot = h.indexOf('.')
            if (dot < 0) return false
            h = h.substring(dot + 1)
        }
    }

    fun empty(url: Uri): WebResourceResponse {
        val mime = if (url.path.orEmpty().endsWith(".js")) "application/javascript" else "text/plain"
        return WebResourceResponse(mime, "utf-8", ByteArrayInputStream(ByteArray(0)))
    }

    /** Injected into every page; a repeated call does nothing. */
    const val CLEAN_JS = """
(function(){
  if (window.__fikriderAds) return; window.__fikriderAds = true;
  var css = '.fb-ad-slot,.js-fb-ad-slot,[class*="fb-ad-slot"],[class*="app-install"],[class*="AppInstall"],' +
    '[class*="smartbanner"],[class*="smart-banner"],[id^="yandex_rtb"],[id^="adfox"],[class*="adfox"],' +
    'iframe[src*="tds.bid"],iframe[src*="yandex.ru/ads"],iframe[src*="an.yandex"],iframe[src*="googlesyndication"],' +
    '.fanfic-promo-carousel,.js-fanfic-promo-carousel,.fanfic-promo-grid,.home-promo,.js-promo-fanfic' +
    '{display:none!important}';
  var st = document.createElement('style'); st.textContent = css;
  (document.head || document.documentElement).appendChild(st);
  var marks = ['Установить в Google Play', 'Breakpoint SIA'];
  function hideBox(node, limit) {
    var el = node.nodeType === 3 ? node.parentElement : node;
    while (el && el.parentElement && el.parentElement !== document.body &&
           (el.parentElement.innerText || '').length < limit) el = el.parentElement;
    if (el && el !== document.body) el.style.setProperty('display', 'none', 'important');
  }
  function sweep() {
    if (!document.body) return;
    var w = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT), n, hit = [];
    while ((n = w.nextNode())) {
      var t = n.nodeValue.trim();
      if (!t) continue;
      if (t === 'Реклама' || t === 'Advertisement') hit.push([n, 400]);
      else if (marks.some(function(m){ return t.indexOf(m) >= 0; })) hit.push([n, 200]);
    }
    hit.forEach(function(h){ hideBox(h[0], h[1]); });
  }
  var timer = 0;
  new MutationObserver(function(){ clearTimeout(timer); timer = setTimeout(sweep, 150); })
    .observe(document.documentElement, {childList: true, subtree: true});
  sweep();
})();
"""
}
