package dev.ficreader.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.jsoup.Jsoup
import java.io.File

class ParserTest {
    private val dir = System.getProperty("fixtures")?.let(::File)

    private fun page(name: String): String {
        assumeTrue("FICBOOK_FIXTURES is not set", dir != null && File(dir, name).exists())
        return File(dir, name).readText()
    }

    @Test fun paragraphsKeepStylesAndBreaks() {
        val el = Jsoup.parse("<div id=c>&nbsp;&nbsp;First <b>bold</b> paragraph\n&nbsp;&nbsp;Second <i>italic<br>break</i><center>***</center></div>").getElementById("c")!!
        val p = Parser.paragraphs(el)
        assertEquals(listOf("First bold paragraph", "Second italic", "break", "***"), p.map { it.text })
        assertEquals(StyleRange(6, 10, SpanKind.BOLD), p[0].styles.single())
        assertEquals(StyleRange(7, 13, SpanKind.ITALIC), p[1].styles.single())
        assertEquals(StyleRange(0, 5, SpanKind.ITALIC), p[2].styles.single())
        assertTrue(p[3].centered)
    }

    @Test fun universeCountsAsFandomAndHotWorkAsPromoted() {
        fun card(id: Int, badge: String, label: String) = """<article class="fanfic-inline">
            <h3 class="fanfic-inline-title"><a href="/readfic/$id">Work</a></h3>$badge
            <dl class="fanfic-inline-info"><dt>$label:</dt><dd><a href="/fandom_universe/272521">Naruto</a></dd></dl></article>"""
        val hot = """<a class="ds-label ds-label-hot" title="Работа размещена в разделе в качестве платной услуги">Горячая работа</a>"""
        val items = Parser.ficList(card(1, hot, "Вселенная") + card(2, "", "Фэндом"), "https://ficbook.net/x").items
        assertEquals(listOf(true, false), items.map { it.promoted })
        assertTrue(items.all { it.fandoms.single().name == "Naruto" })
    }

    @Test fun fandomList() {
        val r = Parser.ficList(page("fandom.html"), "https://ficbook.net/fanfiction/anime_and_manga/naruto")
        println("fandom: ${r.items.size} items, hasNext=${r.hasNext}")
        r.items.take(3).forEach { println("  $it") }
        assertTrue(r.items.size >= 10)
        assertTrue(r.hasNext)
        val f = r.items.first()
        assertTrue(f.title.isNotBlank() && f.authors.isNotEmpty() && f.rating != null)
        assertTrue(r.items.all { it.fandoms.isNotEmpty() })
    }

    @Test fun searchList() {
        val r = Parser.ficList(page("search.html"), "https://ficbook.net/find-fanfics-846555?title=x")
        println("search: ${r.items.size} items, hasNext=${r.hasNext}, promoted=${r.items.count { it.promoted }}")
        assertTrue(r.items.isNotEmpty())
    }

    @Test fun ficPage() {
        val d = Parser.fic(page("fic.html"), "https://ficbook.net/readfic/9498426")
        println("fic: ${d.title} by ${d.authors} [${d.direction}/${d.rating}/${d.status}] likes=${d.likeCount} follows=${d.followCount}")
        println("  fandoms=${d.fandoms} pairings=${d.pairings.map { it.name }} size=${d.size}")
        println("  tags=${d.tags.size} spoilers=${d.tags.count { it.spoiler }} info=${d.info.map { it.label }}")
        println("  description=${d.description?.take(80)}")
        println("  chapters=${d.chapters.size}: ${d.chapters.take(2)}")
        assertEquals("Утешение", d.title)
        assertEquals(11, d.chapters.size)
        assertTrue(d.authors.isNotEmpty() && d.fandoms.isNotEmpty() && d.size != null && d.description != null)
        assertEquals(null, d.singleChapter)
    }

    @Test fun chapterPage() {
        val c = Parser.chapter(page("part.html"), "https://ficbook.net/readfic/9498426/24384274")
        println("chapter: ${c.title} (${c.date}) paragraphs=${c.paragraphs.size} prev=${c.prevUrl} next=${c.nextUrl}")
        c.paragraphs.take(2).forEach { println("  ${it.text.take(100)}") }
        assertTrue(c.paragraphs.size > 20)
        assertEquals("https://ficbook.net/readfic/9498426/24370834", c.prevUrl)
        assertEquals("https://ficbook.net/readfic/9498426/24420413", c.nextUrl)
    }

    @Test fun categoryFandoms() {
        val r = Parser.fandomList(page("cat.html"), "https://ficbook.net/fanfiction/anime_and_manga")
        println("category: ${r.items.size} fandoms, hasNext=${r.hasNext}; ${r.items.take(2)}")
        assertTrue(r.items.size >= 10)
    }

    @Test fun popularFandoms() {
        val g = Parser.popularFandoms(page("home.html"))
        g.forEach { println("popular: ${it.category}: ${it.fandoms.size} — ${it.fandoms.take(3).map { f -> f.name }}") }
        assertTrue(g.isNotEmpty())
    }

    @Test fun universeFandoms() {
        val r = Parser.universe(page("universe.html"), "https://ficbook.net/fandom_universe/272521")
        r.items.forEach { println("universe: $it") }
        assertTrue(r.items.any { it.name == "Naruto" && it.count != null })
    }

    @Test fun userInfoLoggedOut() {
        assertEquals(false, Parser.userInfo(page("part.html")).loggedIn)
        assertEquals(true, Parser.userInfo("userInfo: { id: 123, slug: 'abc', isLoggedIn: true, }").loggedIn)
    }
}
