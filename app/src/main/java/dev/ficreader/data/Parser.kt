package dev.ficreader.data

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode

/** Parses ficbook.net HTML pages. Selectors are checked against the site markup (December 2026). */
object Parser {

    private val ficIdRe = Regex("/readfic/([^/?#]+)")
    private val partIdRe = Regex("/readfic/[^/?#]+/([^/?#]+)")
    private val digitsRe = Regex("[^0-9]")

    fun ficIdFrom(url: String): String? = ficIdRe.find(url)?.groupValues?.get(1)

    /** Strips tracking parameters (?source=premium, from_promo …) and the anchor. */
    fun cleanFicUrl(url: String): String = url.substringBefore('#').substringBefore('?')

    private fun doc(html: String, url: String): Document = Jsoup.parse(html, url)

    private fun Element.absHref(): String = attr("abs:href").ifBlank { BASE_URL + attr("href") }

    private fun String.toIntLoose(): Int? = replace(digitsRe, "").toIntOrNull()

    private val userBlockRe = Regex("userInfo\\s*:\\s*\\{([^}]*)\\}")
    private val loggedInRe = Regex("isLoggedIn\\s*:\\s*true")
    private val userIdRe = Regex("\\bid\\s*:\\s*'?(\\d+)")
    private val userSlugRe = Regex("slug\\s*:\\s*'([^']*)'")

    fun userInfo(html: String): UserInfo {
        val block = userBlockRe.find(html)?.groupValues?.get(1) ?: return UserInfo(false, null, null)
        val logged = loggedInRe.containsMatchIn(block)
        val id = userIdRe.find(block)?.groupValues?.get(1)
        val slug = userSlugRe.find(block)?.groupValues?.get(1)?.ifBlank { null }
        return UserInfo(logged, id, slug)
    }

    // ---------------------------------------------------------------- lists

    private fun pageOf(url: String): Int =
        url.toHttpUrlOrNull()?.queryParameter("p")?.toIntOrNull() ?: 1

    private fun hasNextPage(d: Document, page: Int): Boolean =
        d.select("a[href]").any { a ->
            val h = a.attr("href")
            h.contains("p=") && pageOf(a.absHref()) == page + 1
        }

    fun ficList(html: String, url: String): Page<FicSummary> {
        val d = doc(html, url)
        val page = pageOf(url)
        val items = d.select("article.fanfic-inline").mapNotNull { card(it) }.distinctBy { it.id }
        return Page(items, page, hasNextPage(d, page))
    }

    private fun card(el: Element): FicSummary? {
        val a = el.selectFirst("h3.fanfic-inline-title a") ?: el.selectFirst("a[href*=/readfic/]") ?: return null
        val rawHref = a.absHref()
        val id = ficIdFrom(rawHref) ?: return null
        var authors = emptyList<LinkRef>()
        var fandoms = emptyList<LinkRef>()
        var pairings = emptyList<String>()
        var size: String? = null
        var updated: String? = null
        for (dl in el.select("dl.fanfic-inline-info")) {
            val dt = dl.selectFirst("dt")?.text().orEmpty().lowercase()
            val dd = dl.selectFirst("dd") ?: continue
            when {
                dt.startsWith("автор") || dt.startsWith("переводчик") || dt.startsWith("соавтор") ->
                    authors = authors + dd.select("a[href*=/authors/]").map { LinkRef(it.text(), it.absHref()) }
                // A "universe" groups related fandoms and appears instead of the fandom or next to it.
                dt.startsWith("фэндом") || dt.startsWith("вселенная") ->
                    fandoms = fandoms + dd.select("a").map { LinkRef(it.text(), it.absHref()) }
                dt.startsWith("пэйринг") -> pairings = dd.select("a").map { it.text() }
                dt.startsWith("размер") -> size = dd.text()
                dt.contains("дата") || dt.contains("обновл") -> updated = dd.text()
            }
        }
        val hot = el.selectFirst(".ds-label-hot") != null
        return FicSummary(
            id = id,
            title = a.text(),
            url = cleanFicUrl(rawHref),
            authors = authors,
            fandoms = fandoms,
            pairings = pairings,
            direction = el.selectFirst(".direction")?.text()?.ifBlank { null },
            rating = el.selectFirst("[class*=ds-label-rating-]")?.text()?.ifBlank { null },
            status = el.selectFirst("[class*=ds-label-status-]")?.text()?.ifBlank { null },
            likes = el.selectFirst(".js-like-count")?.text()?.toIntLoose(),
            size = size,
            updated = updated,
            tags = tags(el),
            description = el.selectFirst(".fanfic-description-text")?.wholeText()?.trim().orEmpty(),
            promoted = hot || rawHref.contains("premiumVisit") || rawHref.contains("from_promo"),
            hot = hot,
        )
    }

    private fun tags(scope: Element): List<FicTag> =
        scope.select(".tags a.tag").map {
            FicTag(it.text(), it.absHref(), it.hasClass("tag-spoiler"), it.hasClass("tag-adult"))
        }

    /** The fandom list of a category (alphabetical). */
    fun fandomList(html: String, url: String): Page<Fandom> {
        val d = doc(html, url)
        val page = pageOf(url)
        val path = url.toHttpUrlOrNull()?.encodedPath.orEmpty().trimEnd('/')
        val items = d.select("div.mb-15").mapNotNull { box ->
            val a = box.selectFirst("a[href^=/fanfiction/]") ?: return@mapNotNull null
            val href = a.absHref()
            if (!href.contains("$path/")) return@mapNotNull null
            Fandom(
                name = a.text(),
                url = href,
                count = box.selectFirst(".small-text")?.text()?.trim('(', ')', ' '),
                subtitle = box.selectFirst(".text-muted")?.text()?.ifBlank { null },
            )
        }.distinctBy { it.url }
        return Page(items, page, hasNextPage(d, page))
    }

    private val fandomHrefRe = Regex("^/fanfiction/([a-z_]+)/([^/?#]+)$")

    /** The popular fandoms block on the home page. */
    fun popularFandoms(html: String): List<FandomGroup> {
        val box = doc(html, "$BASE_URL/").select("h3").firstOrNull { it.text().startsWith("Популярные фэндомы") }
            ?.closest(".regular-box") ?: return emptyList()
        val byCat = linkedMapOf<String, MutableList<Fandom>>()
        for (a in box.select("a[href^=/fanfiction/]")) {
            val m = fandomHrefRe.find(a.attr("href")) ?: continue
            val name = a.text().trim()
            if (name.isBlank()) continue
            val list = byCat.getOrPut(m.groupValues[1]) { mutableListOf() }
            val url = a.absHref()
            if (list.none { it.url == url }) list += Fandom(name, url, null, null)
        }
        val names = CATEGORIES.associate { it.slug to it.name }
        return byCat.filterKeys { it in names }.map { (slug, list) -> FandomGroup(names.getValue(slug), list) }
    }

    /** A universe page: the fandoms it includes. */
    fun universe(html: String, url: String): Page<Fandom> {
        val items = doc(html, url).select(".card-list a.bordered-card[href^=/fanfiction/]").mapNotNull { a ->
            val title = a.selectFirst(".card-title") ?: return@mapNotNull null
            Fandom(
                name = title.ownText(),
                url = a.absHref(),
                count = title.selectFirst(".num")?.text()?.trim('(', ')', ' '),
                subtitle = a.selectFirst(".card-descr")?.text()?.ifBlank { null },
            )
        }.distinctBy { it.url }
        return Page(items, 1, hasNext = false)
    }

    // --------------------------------------------------- account pages

    private val collectionUrlRe = Regex("/collections/\\d+")
    private val blankLinesRe = Regex("\\n\\s*\\n\\s*")

    fun listing(html: String, url: String): ListingPage {
        val d = doc(html, url)
        val page = pageOf(url)
        val fics = d.select("article.fanfic-inline").mapNotNull { card(it) }.distinctBy { it.id }
        // The collection list exists only outside a collection (inside there are filter links such as "reset").
        val insideCollection = collectionUrlRe.containsMatchIn(url)
        val collections = if (fics.isNotEmpty() || insideCollection) emptyList() else
            d.select("a[href~=^/collections/\\d+]").mapNotNull { a ->
                val name = a.text().trim()
                if (name.isBlank()) return@mapNotNull null
                val info = a.closest("div, li, article")?.text()?.removePrefix(name)?.trim()?.take(120)
                CollectionRef(name, a.absHref().substringBefore('?'), info?.ifBlank { null })
            }.distinctBy { it.url }
        return ListingPage(fics, collections, page, hasNextPage(d, page))
    }

    // ------------------------------------------------------ fanfic and chapter

    fun fic(html: String, url: String): FicDetails {
        val d = doc(html, url)
        val id = ficIdFrom(url) ?: ""
        val badges = d.selectFirst("section.fanfic-badges") ?: d
        val like = d.selectFirst("fanfic-like-button, fanfic-like-label")
        val follow = d.selectFirst("fanfic-follow-button")
        val numericId = listOfNotNull(like, follow, d.selectFirst("fanfic-like-label"), d.selectFirst("fanfic-reward-label"))
            .map { it.attr(":fanfic-id").trim() }.firstOrNull { it.all(Char::isDigit) && it.isNotEmpty() }

        val authors = d.select(".fanfic-hat-body a.word-break[href^=/authors/]").map { a ->
            val role = a.parent()?.parent()?.selectFirst(".ds-badge")?.text()
            AuthorRef(a.text(), a.absHref(), role)
        }.distinctBy { it.url + it.role }

        var fandoms = emptyList<LinkRef>()
        var pairings = emptyList<LinkRef>()
        var size: String? = null
        var description: String? = null
        val info = mutableListOf<InfoBlock>()
        val hat = d.selectFirst(".fanfic-hat-body .description") ?: d.selectFirst(".fanfic-hat-body")
        hat?.select("div.mb-10")?.forEach { block ->
            val label = block.selectFirst("strong")?.text()?.trimEnd(':', ' ') ?: return@forEach
            val body = block.clone().also { it.selectFirst("strong")?.remove() }
            when {
                label.startsWith("Фэндом") || label.startsWith("Вселенная") ->
                    fandoms = fandoms + body.select("a").map { LinkRef(it.text(), it.absHref()) }
                label.startsWith("Пэйринг") -> pairings = body.select("a").map { LinkRef(it.text(), it.absHref()) }
                label.startsWith("Размер") -> size = body.text()
                label.startsWith("Метки") -> Unit
                label.startsWith("Описание") -> description = body.wholeText().trim()
                else -> body.wholeText().trim().takeIf { it.isNotBlank() }?.let { info += InfoBlock(label, it.replace(blankLinesRe, "\n\n")) }
            }
        }

        val chapters = d.select("ul.list-of-fanfic-parts li.part").mapNotNull { li ->
            val a = li.selectFirst("a.part-link") ?: return@mapNotNull null
            val href = a.absHref().substringBefore('#')
            Chapter(
                id = partIdRe.find(href)?.groupValues?.get(1) ?: href,
                title = li.selectFirst(".part-title")?.text() ?: a.text(),
                url = href,
                date = li.selectFirst(".part-info span[title]")?.attr("title"),
            )
        }
        val title = d.selectFirst("h1[itemprop=name]")?.text() ?: d.selectFirst("h1")?.text().orEmpty()
        val single = if (chapters.isEmpty() && d.selectFirst("#content") != null) chapterFromDoc(d, id, null, title) else null

        return FicDetails(
            id = id,
            actionId = numericId ?: id,
            title = title,
            url = cleanFicUrl(url),
            authors = authors,
            direction = badges.selectFirst(".direction")?.text()?.ifBlank { null },
            rating = badges.selectFirst("[class*=ds-label-rating-]")?.text()?.ifBlank { null },
            status = badges.selectFirst("[class*=ds-label-status-]")?.text()?.ifBlank { null },
            promoted = false,
            hot = badges.selectFirst(".ds-label-hot") != null,
            fandoms = fandoms,
            pairings = pairings,
            tags = hat?.let { tags(it) } ?: tags(d),
            size = size,
            description = description,
            info = info,
            chapters = chapters,
            singleChapter = single,
            liked = like?.attr(":is-liked") == "true",
            likeCount = like?.attr(":like-count")?.toIntLoose() ?: 0,
            followed = follow?.attr(":is-followed") == "true",
            followCount = follow?.attr(":follow-count")?.toIntLoose() ?: 0,
            loggedIn = userInfo(html).loggedIn,
        )
    }

    fun chapter(html: String, url: String): ChapterContent {
        val d = doc(html, url)
        val ficId = ficIdFrom(url) ?: ""
        val partId = partIdRe.find(url)?.groupValues?.get(1)
        return chapterFromDoc(d, ficId, partId, d.selectFirst("h1[itemprop=name]")?.text())
    }

    private fun chapterFromDoc(d: Document, ficId: String, partId: String?, fallbackTitle: String?): ChapterContent {
        val content = d.selectFirst("#content")
        val title = d.selectFirst(".title-area h2")?.text() ?: fallbackTitle ?: ""
        fun nav(cls: String) = d.selectFirst("a.$cls[href*=/readfic/]")?.absHref()?.substringBefore('#')
        return ChapterContent(
            ficId = ficId,
            chapterId = partId,
            title = title,
            date = d.selectFirst(".part-date span")?.text(),
            notesBefore = d.selectFirst(".part-comment-top")?.let { notes(it) }.orEmpty(),
            paragraphs = content?.let { paragraphs(it) }.orEmpty(),
            notesAfter = d.selectFirst(".part-comment-bottom")?.let { notes(it) }.orEmpty(),
            prevUrl = nav("btn-prev"),
            nextUrl = nav("btn-next"),
        )
    }

    private fun notes(el: Element): List<Paragraph> {
        val c = el.clone()
        c.select("strong").firstOrNull { it.text().startsWith("Примечани") }?.remove()
        return paragraphs(c)
    }

    // ------------------------------------------ HTML → styled paragraphs

    private class Open(val kind: SpanKind, var start: Int)

    private class Acc {
        val out = mutableListOf<Paragraph>()
        val sb = StringBuilder()
        val ranges = mutableListOf<StyleRange>()
        val open = mutableListOf<Open>()
        var centerDepth = 0
        var centered = false

        fun text(s: String) {
            var first = true
            for (line in s.split('\n')) {
                if (!first) flush()
                first = false
                if (line.isNotEmpty()) {
                    if (centerDepth > 0) centered = true
                    sb.append(line)
                }
            }
        }

        fun flush() {
            for (o in open) if (sb.length > o.start) ranges += StyleRange(o.start, sb.length, o.kind)
            val raw = sb.toString()
            val lead = raw.indexOfFirst { !(it.isWhitespace() || it == ' ') }.let { if (it < 0) raw.length else it }
            val text = raw.substring(lead).trimEnd { it.isWhitespace() || it == ' ' }
            if (text.isNotEmpty()) {
                val styles = ranges.mapNotNull {
                    val s = (it.start - lead).coerceIn(0, text.length)
                    val e = (it.end - lead).coerceIn(0, text.length)
                    if (e > s) StyleRange(s, e, it.kind) else null
                }
                out += Paragraph(text.replace(' ', ' '), styles, centered)
            }
            sb.setLength(0)
            ranges.clear()
            open.forEach { it.start = 0 }
            centered = false
        }
    }

    private val blockTags = setOf("p", "div", "center", "h1", "h2", "h3", "h4", "h5", "h6", "blockquote", "li", "ul", "ol", "hr", "table", "tr")

    fun paragraphs(root: Element): List<Paragraph> {
        val acc = Acc()
        walk(root, acc)
        acc.flush()
        return acc.out
    }

    private fun walk(node: Node, acc: Acc) {
        for (child in node.childNodes()) {
            when (child) {
                is TextNode -> acc.text(child.wholeText)
                is Element -> {
                    val tag = child.normalName()
                    if (tag == "br") { acc.flush(); continue }
                    if (tag == "script" || tag == "style" || child.hasClass("fb-ad-slot")) continue
                    val block = tag in blockTags
                    val center = tag == "center" || child.attr("align").equals("center", true) ||
                        child.attr("style").replace(" ", "").contains("text-align:center")
                    val kind = when (tag) {
                        "b", "strong" -> SpanKind.BOLD
                        "i", "em" -> SpanKind.ITALIC
                        "u" -> SpanKind.UNDERLINE
                        "s", "strike", "del" -> SpanKind.STRIKE
                        else -> null
                    }
                    if (block) acc.flush()
                    if (center) acc.centerDepth++
                    if (kind != null) acc.open += Open(kind, acc.sb.length)
                    walk(child, acc)
                    if (kind != null) {
                        val o = acc.open.removeAt(acc.open.lastIndex)
                        if (acc.sb.length > o.start) acc.ranges += StyleRange(o.start, acc.sb.length, o.kind)
                    }
                    if (center) acc.centerDepth--
                    if (block) acc.flush()
                }
            }
        }
    }
}
