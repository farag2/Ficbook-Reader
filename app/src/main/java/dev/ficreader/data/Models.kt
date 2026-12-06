package dev.ficreader.data

import kotlinx.serialization.Serializable

const val BASE_URL = "https://ficbook.net"

data class LinkRef(val name: String, val url: String)

data class FicTag(val name: String, val url: String, val spoiler: Boolean, val adult: Boolean)

/** A fanfic card in lists (fandom, search, favorites). */
data class FicSummary(
    val id: String,
    val title: String,
    val url: String,
    val authors: List<LinkRef>,
    val fandoms: List<LinkRef>,
    val pairings: List<String>,
    val direction: String?,
    val rating: String?,
    val status: String?,
    val likes: Int?,
    val size: String?,
    val updated: String?,
    val tags: List<FicTag>,
    val description: String,
    /** Paid promotion: the "hot work" badge, a premium impression, a promo block. */
    val promoted: Boolean,
    /** The "hot work" badge: on the site it is a paid service. */
    val hot: Boolean = false,
)

data class Page<T>(val items: List<T>, val page: Int, val hasNext: Boolean)

data class Chapter(val id: String, val title: String, val url: String, val date: String?)

data class AuthorRef(val name: String, val url: String, val role: String?)

data class InfoBlock(val label: String, val text: String)

data class FicDetails(
    val id: String,
    /** Numeric work id: the site's buttons (like, follow, collections) expect it. The URL may contain a UUID instead. */
    val actionId: String = id,
    val title: String,
    val url: String,
    val authors: List<AuthorRef>,
    val direction: String?,
    val rating: String?,
    val status: String?,
    val promoted: Boolean,
    val hot: Boolean = false,
    val fandoms: List<LinkRef>,
    val pairings: List<LinkRef>,
    val tags: List<FicTag>,
    val size: String?,
    val description: String?,
    /** Other header blocks: notes, dedication, etc. */
    val info: List<InfoBlock>,
    val chapters: List<Chapter>,
    /** If the work has a single part, its text is right on the fanfic page. */
    val singleChapter: ChapterContent?,
    val liked: Boolean,
    val likeCount: Int,
    val followed: Boolean,
    val followCount: Int,
    val loggedIn: Boolean,
)

enum class SpanKind { BOLD, ITALIC, UNDERLINE, STRIKE }

data class StyleRange(val start: Int, val end: Int, val kind: SpanKind)

data class Paragraph(val text: String, val styles: List<StyleRange>, val centered: Boolean)

data class ChapterContent(
    val ficId: String,
    val chapterId: String?,
    val title: String,
    val date: String?,
    val notesBefore: List<Paragraph>,
    val paragraphs: List<Paragraph>,
    val notesAfter: List<Paragraph>,
    val prevUrl: String?,
    val nextUrl: String?,
)

data class Category(val name: String, val slug: String) {
    val url get() = "$BASE_URL/fanfiction/$slug"
}

data class Fandom(val name: String, val url: String, val count: String?, val subtitle: String?)

data class FandomGroup(val category: String, val fandoms: List<Fandom>)

data class CollectionRef(val name: String, val url: String, val info: String?)

/** An account section: liked works, followed works, etc. */
data class AccountSection(val title: String, val url: String)

data class UserInfo(val loggedIn: Boolean, val id: String?, val name: String?)

/** A list on an account page: either fanfics or collections. */
data class ListingPage(
    val fics: List<FicSummary>,
    val collections: List<CollectionRef>,
    val page: Int,
    val hasNext: Boolean,
)

/** A user's collection as returned by /ajax/collections/listforfanfic. */
data class UserCollection(
    val id: String,
    val name: String,
    val isPublic: Boolean,
    val containsFic: Boolean,
    val count: Int,
)

/** A history entry: stored locally together with the reading position. */
@Serializable
data class HistoryEntry(
    val ficId: String,
    val title: String,
    val author: String,
    val chapterUrl: String,
    val chapterTitle: String,
    val chapterIndex: Int,
    val chapterCount: Int,
    val paragraph: Int,
    val offset: Int,
    val updatedAt: Long,
)

val CATEGORIES = listOf(
    Category("Аниме и манга", "anime_and_manga"),
    Category("Книги", "books"),
    Category("Мультфильмы", "cartoons"),
    Category("Комиксы", "comics"),
    Category("Компьютерные игры", "games"),
    Category("Фильмы и сериалы", "movies_and_tv_series"),
    Category("Мюзиклы", "musicals"),
    Category("Известные люди (RPF)", "rpf"),
    Category("Ориджиналы", "no_fandom"),
    Category("Другое", "other"),
)
