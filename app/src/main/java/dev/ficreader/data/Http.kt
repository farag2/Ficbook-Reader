package dev.ficreader.data

import android.content.Context
import android.webkit.CookieManager
import android.webkit.WebSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

/** The site showed a Cloudflare check: it has to be passed in the built-in browser. */
class ChallengeException(val url: String) : IOException("Требуется проверка браузера")

/** The page is available only after login. */
class LoginRequiredException : IOException("Нужно войти в аккаунт")

/**
 * Cookies shared by WebView and OkHttp: a login or a passed check in WebView
 * immediately applies to the app's own requests too.
 */
class WebViewCookieJar : CookieJar {
    private val cm: CookieManager get() = CookieManager.getInstance()

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        val u = url.toString()
        // Cookies are flushed to disk when the app goes to the background (MainActivity.onStop), not after every response.
        cookies.forEach { cm.setCookie(u, it.toString()) }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val raw = cm.getCookie(url.toString()) ?: return emptyList()
        return raw.split(';').mapNotNull { Cookie.parse(url, it.trim()) }
    }
}

class Http(context: Context) {
    /** The same User-Agent as WebView: Cloudflare cookies are bound to it. */
    val userAgent: String = WebSettings.getDefaultUserAgent(context)

    private val json = Json { ignoreUnknownKeys = true }

    private val client = OkHttpClient.Builder()
        .cookieJar(WebViewCookieJar())
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            chain.proceed(
                chain.request().newBuilder()
                    .header("User-Agent", userAgent)
                    .header("Accept-Language", "ru-RU,ru;q=0.9,en;q=0.6")
                    .build()
            )
        }
        .build()

    data class HtmlResult(val html: String, val finalUrl: String)

    suspend fun get(url: String): HtmlResult = withContext(Dispatchers.IO) {
        val req = Request.Builder().url(url)
            .header("Accept", "text/html,application/xhtml+xml")
            .build()
        client.newCall(req).execute().use { r ->
            val body = r.body.string()
            if ((r.code == 403 || r.code == 503 || r.code == 429) &&
                (r.header("cf-mitigated") != null || body.contains("challenge-platform") || body.contains("cf-chl"))
            ) throw ChallengeException(url)
            if (!r.isSuccessful) throw IOException("Ошибка сервера: HTTP ${r.code}")
            val final = r.request.url
            if (final.encodedPath.trimEnd('/') == "/login" && !url.contains("/login")) {
                throw LoginRequiredException()
            }
            HtmlResult(body, final.toString())
        }
    }

    /** POST like the site's frontend: form-urlencoded, the response is JSON {result, data, error}. */
    suspend fun post(path: String, params: Map<String, String>): JsonObject = withContext(Dispatchers.IO) {
        val form = FormBody.Builder().apply { params.forEach { (k, v) -> add(k, v) } }.build()
        val req = Request.Builder().url(BASE_URL + path)
            .post(form)
            .header("Accept", "application/json, text/plain, */*")
            .header("X-Requested-With", "XMLHttpRequest")
            .header("Origin", BASE_URL)
            .header("Referer", "$BASE_URL/")
            .build()
        client.newCall(req).execute().use { r ->
            val body = r.body.string()
            if (r.code == 401 || r.code == 403) {
                if (body.contains("challenge-platform")) throw ChallengeException(BASE_URL)
                throw LoginRequiredException()
            }
            if (!r.isSuccessful) throw IOException("Ошибка сервера: HTTP ${r.code}")
            try {
                json.parseToJsonElement(body).jsonObject
            } catch (e: Exception) {
                throw IOException("Сайт вернул неожиданный ответ")
            }
        }
    }

    fun clearCookies() {
        CookieManager.getInstance().removeAllCookies(null)
        CookieManager.getInstance().flush()
    }
}
