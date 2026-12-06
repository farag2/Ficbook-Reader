package dev.ficreader.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.io.IOException

class FicbookRepository(private val http: Http) {

    private val _user = MutableStateFlow(UserInfo(false, null, null))
    val user: StateFlow<UserInfo> = _user.asStateFlow()

    /** Whether at least one site page has responded: then the login state is known without an extra request. */
    @Volatile private var userKnown = false

    /** A small thread-safe LRU cache: both the screen and the background PDF export use it. */
    private class Lru<V : Any>(private val max: Int) {
        private val map = object : LinkedHashMap<String, V>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, V>?) = size > max
        }
        @Synchronized fun get(key: String): V? = map[key]
        @Synchronized fun put(key: String, value: V) { map[key] = value }
        @Synchronized fun clear() = map.clear()
    }

    /** Chapters kept in memory so that paging back and forth is instant. */
    private val chapterCache = Lru<ChapterContent>(12)

    /** Work pages: the reader needs only the title and the table of contents, so the page is not downloaded twice. */
    private val ficCache = Lru<FicDetails>(8)

    /**
     * Loads a page and parses it on a background thread. The HTML is parsed once;
     * the login state is taken from the same page.
     */
    private suspend fun <T> load(url: String, parse: (Http.HtmlResult) -> T): T {
        val r = http.get(url)
        return withContext(Dispatchers.Default) {
            val info = Parser.userInfo(r.html)
            if (info.loggedIn || _user.value.loggedIn) _user.value = info
            userKnown = true
            parse(r)
        }
    }

    private fun withPage(url: String, page: Int): String =
        if (page <= 1) url else url.toHttpUrl().newBuilder().setQueryParameter("p", page.toString()).build().toString()

    suspend fun refreshUser(): UserInfo {
        load("$BASE_URL/") { }
        return _user.value
    }

    /** Checks the login with a request only if the state is still unknown. */
    suspend fun ensureUserKnown() {
        if (!userKnown) refreshUser()
    }

    fun logout() {
        http.clearCookies()
        _user.value = UserInfo(false, null, null)
        ficCache.clear()
    }

    suspend fun ficList(url: String, page: Int): Page<FicSummary> =
        load(withPage(url, page)) { Parser.ficList(it.html, it.finalUrl) }.copy(page = page)

    suspend fun search(query: String, page: Int): Page<FicSummary> {
        val url = "$BASE_URL/find-fanfics-846555".toHttpUrl().newBuilder()
            .addQueryParameter("title", query).build().toString()
        return ficList(url, page)
    }

    suspend fun fandoms(category: Category, page: Int): Page<Fandom> =
        load(withPage(category.url, page)) { Parser.fandomList(it.html, it.finalUrl) }.copy(page = page)

    suspend fun universe(url: String): Page<Fandom> =
        load(url) { Parser.universe(it.html, it.finalUrl) }

    suspend fun popularFandoms(): List<FandomGroup> =
        load("$BASE_URL/") { Parser.popularFandoms(it.html) }

    /** A fresh work page (likes, follow, table of contents). */
    suspend fun fic(url: String): FicDetails {
        val clean = Parser.cleanFicUrl(url)
        val d = load(clean) { Parser.fic(it.html, it.finalUrl) }
        d.singleChapter?.let { chapterCache.put(d.url, it) }
        ficCache.put(clean, d)
        ficCache.put(d.url, d)
        return d
    }

    /** For the reader: if the work page has just been loaded, it is taken from memory. */
    suspend fun ficForReader(url: String): FicDetails =
        ficCache.get(Parser.cleanFicUrl(url)) ?: fic(url)

    /** [remember] = false: do not occupy the reader cache (bulk chapter loading for PDF). */
    suspend fun chapter(url: String, remember: Boolean = true): ChapterContent {
        val key = url.substringBefore('#')
        chapterCache.get(key)?.let { return it }
        val c = load(key) { r ->
            val parsed = Parser.chapter(r.html, r.finalUrl)
            // A single-part fanfic: the work page itself is the "chapter".
            if (parsed.paragraphs.isEmpty()) Parser.fic(r.html, r.finalUrl).singleChapter ?: parsed else parsed
        }
        if (remember) chapterCache.put(key, c)
        return c
    }

    // ----------------------------------------------------- account

    /**
     * Favorites tabs: the user's collections, then the fixed sections.
     * The collection list request also tells whether the user is logged in (no separate check needed).
     */
    suspend fun accountSections(): List<AccountSection> {
        val collections = try {
            myCollectionTabs()
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            throw e // network, login, Cloudflare check: the screen shows the error and a retry button
        } catch (e: Exception) {
            emptyList() // the collections page failed to parse: the regular sections remain
        }
        if (!_user.value.loggedIn) throw LoginRequiredException()
        if (collections.isEmpty()) return DEFAULT_SECTIONS
        // Collections go first as separate tabs; the general collections list is then not needed.
        return collections + DEFAULT_SECTIONS.filterNot { it.url.endsWith("/home/collections") }
    }

    /** The user's collections: the favorites and read-later ones first, the rest in the site's order. */
    private suspend fun myCollectionTabs(): List<AccountSection> {
        val all = mutableListOf<CollectionRef>()
        var page = 1
        while (page <= 5) {
            val l = listing("$BASE_URL/home/collections", page)
            all += l.collections
            if (!l.hasNext) break
            page++
        }
        val first = listOf("избранное", "прочитать позже")
        return all.distinctBy { it.url }
            .sortedBy { c -> first.indexOf(c.name.trim().lowercase()).let { if (it < 0) 99 else it } }
            .map { AccountSection(it.name.trim(), it.url) }
    }

    suspend fun listing(url: String, page: Int): ListingPage =
        load(withPage(url, page)) { Parser.listing(it.html, it.finalUrl) }.copy(page = page)

    // ------------------------------------------------------------ actions

    private fun JsonObject.check(): JsonObject {
        val ok = this["result"]?.jsonPrimitive?.booleanOrNull ?: false
        if (!ok) {
            val err = (this["error"] as? JsonPrimitive)?.contentOrNull
            throw IOException(err ?: "Сайт отклонил действие")
        }
        return this
    }

    private fun requireLogin() {
        if (!_user.value.loggedIn) throw LoginRequiredException()
    }

    suspend fun setLiked(ficId: String, liked: Boolean) {
        requireLogin()
        http.post(if (liked) "/api/fanfic/mark" else "/api/fanfic/unmark", mapOf("fanfic_id" to ficId)).check()
    }

    suspend fun setFollowed(ficId: String, followed: Boolean) {
        requireLogin()
        http.post(if (followed) "/fanfic_follow/follow" else "/fanfic_follow/unfollow", mapOf("fanfic_id" to ficId)).check()
    }

    suspend fun setRead(ficId: String, read: Boolean) {
        requireLogin()
        http.post(if (read) "/fanfic_read/read" else "/fanfic_read/unread", mapOf("fanfic_id" to ficId)).check()
    }

    /** The "read" state from the server; null if the site did not report it. */
    suspend fun readState(ficId: String): Boolean? = runCatching {
        requireLogin()
        val data = http.post("/ajax/fanfic_actions_state", mapOf("fanfic_id" to ficId))["data"] as? JsonObject
            ?: return null
        data.entries.firstOrNull { it.key.contains("read", true) }?.value
            ?.let { (it as? JsonPrimitive)?.booleanOrNull }
    }.getOrNull()

    suspend fun collectionsFor(ficId: String): List<UserCollection> {
        requireLogin()
        val res = http.post("/ajax/collections/listforfanfic", mapOf("fanficId" to ficId)).check()
        val data = res["data"]?.jsonObject ?: return emptyList()
        val arr = data["collections"] as? JsonArray ?: return emptyList()
        return arr.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            UserCollection(
                id = o["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null,
                name = o["name"]?.jsonPrimitive?.contentOrNull ?: "Сборник",
                isPublic = o["is_public"]?.jsonPrimitive?.let { it.booleanOrNull ?: (it.intOrNull == 1) } ?: false,
                containsFic = o["is_in_this_collection"]?.jsonPrimitive?.let { it.booleanOrNull ?: (it.intOrNull == 1) } ?: false,
                count = o["work_cnt"]?.jsonPrimitive?.intOrNull ?: 0,
            )
        }
    }

    suspend fun addToCollection(collectionId: String, ficId: String) {
        requireLogin()
        http.post("/ajax/collections/addfanfic", mapOf("collection_id" to collectionId, "fanfic_id" to ficId)).check()
    }

    suspend fun removeFromCollection(collectionId: String, ficId: String) {
        requireLogin()
        http.post("/ajax/collection", mapOf("collection_id" to collectionId, "fanfic_id" to ficId, "action" to "delete")).check()
    }

    suspend fun createCollection(name: String, isPublic: Boolean, ficId: String) {
        requireLogin()
        http.post(
            "/ajax/collections/createandadd",
            mapOf("title" to name, "description" to "", "is_public" to if (isPublic) "true" else "false", "fanfic_id" to ficId),
        ).check()
    }

    companion object {
        val DEFAULT_SECTIONS = listOf(
            AccountSection("Понравившиеся", "$BASE_URL/home/liked_fanfics"),
            AccountSection("Жду продолжения", "$BASE_URL/home/followList"),
            AccountSection("Сборники", "$BASE_URL/home/collections"),
            AccountSection("Прочитанные", "$BASE_URL/home/readedList"),
            AccountSection("Посещённые", "$BASE_URL/home/visitedList"),
        )
    }
}
