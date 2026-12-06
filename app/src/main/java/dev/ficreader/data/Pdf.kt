package dev.ficreader.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.graphics.text.LineBreaker
import android.net.Uri
import android.os.Environment
import android.os.LocaleList
import android.provider.MediaStore
import android.text.Layout
import android.text.SpannableString
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.LeadingMarginSpan
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.text.style.UnderlineSpan
import androidx.core.graphics.withTranslation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

sealed interface ExportState {
    /** [waiting]: the site asked for a pause, the download will continue by itself. */
    data class Running(val done: Int, val total: Int, val waiting: Boolean = false) : ExportState
    /** The download stopped, but the fetched chapters are kept: it can be resumed from the same place. */
    data class Paused(val done: Int, val total: Int, val error: Throwable) : ExportState
    data class Done(val uri: Uri, val fileName: String) : ExportState
    data class Failed(val error: Throwable) : ExportState
}

/**
 * Saves a work to PDF right on the phone: chapters are downloaded one by one,
 * the layout is done with StaticLayout (hyphenation, justification), the file goes to the app folder in Downloads.
 *
 * The site dislikes many requests in a row and responds with a "browser check".
 * So chapters are downloaded slowly, network failures are retried, and when the export stops
 * nothing downloaded is lost: it resumes from the same chapter.
 */
class PdfExporter(
    private val context: Context,
    private val repo: FicbookRepository,
    /** Changes after a login or a passed browser check. */
    sessionChanged: Flow<Int>,
) {
    /** An unfinished export: what has been downloaded so far. */
    private class Partial(val ficUrl: String) {
        var fic: FicDetails? = null
        val chapters = HashMap<String, ChapterContent>()
        var total = 1
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val jobs = ConcurrentHashMap<String, Job>()
    private val partials = ConcurrentHashMap<String, Partial>()
    private val _state = MutableStateFlow<Map<String, ExportState>>(emptyMap())
    /** State by work id. */
    val state: StateFlow<Map<String, ExportState>> = _state.asStateFlow()

    init {
        // The check is passed: exports stopped because of it resume by themselves.
        scope.launch {
            sessionChanged.drop(1).collect {
                _state.value.forEach { (id, s) ->
                    if (s is ExportState.Paused && s.error is ChallengeException) resume(id)
                }
            }
        }
    }

    fun start(ficUrl: String, ficId: String) {
        if (_state.value[ficId] is ExportState.Running) return
        val p = partials.getOrPut(ficId) { Partial(ficUrl) }
        jobs[ficId] = scope.launch {
            fun running(waiting: Boolean = false) =
                _state.update { it + (ficId to ExportState.Running(p.chapters.size, p.total, waiting)) }
            try {
                running()
                val result = export(p, ::running)
                partials.remove(ficId)
                _state.update { it + (ficId to result) }
            } catch (e: CancellationException) {
                // Cancelled (and not restarted): the progress card disappears.
                if (jobs[ficId] == null) _state.update { it - ficId }
                throw e
            } catch (e: IOException) {
                // Network, browser check, login: the downloaded part stays and the export can be resumed.
                _state.update { it + (ficId to ExportState.Paused(p.chapters.size, p.total, e)) }
            } catch (e: Throwable) {
                partials.remove(ficId)
                _state.update { it + (ficId to ExportState.Failed(e)) }
            }
        }
    }

    /** Resumes a stopped export from the same place. */
    fun resume(ficId: String) {
        partials[ficId]?.let { start(it.ficUrl, ficId) }
    }

    fun cancel(ficId: String) {
        jobs.remove(ficId)?.cancel()
        partials.remove(ficId)
        _state.update { it - ficId }
    }

    fun dismiss(ficId: String) { _state.update { it - ficId } }

    private suspend fun export(p: Partial, running: (waiting: Boolean) -> Unit): ExportState.Done {
        val fic = p.fic ?: fetch(running) { repo.fic(p.ficUrl) }.also { p.fic = it }
        val sources = fic.chapters.map { it.url }.ifEmpty { listOf(fic.url) }
        p.total = sources.size
        running(false)
        for (url in sources) {
            if (url in p.chapters) continue
            delay(CHAPTER_PAUSE_MS)
            p.chapters[url] = fetch(running) { repo.chapter(url, remember = false) }
            running(false)
        }
        val chapters = sources.map { p.chapters.getValue(it) }
        val fileName = safeName("${fic.title} — ${fic.authors.firstOrNull()?.name ?: "ficbook"}") + ".pdf"
        // The finished document is written straight to the file, without an intermediate copy in memory.
        val doc = withContext(Dispatchers.Default) { render(fic, chapters) }
        val uri = try {
            withContext(Dispatchers.IO) { save(fileName) { out -> doc.writeTo(out) } }
        } finally {
            doc.close()
        }
        return ExportState.Done(uri, fileName)
    }

    /**
     * A request with retries. A network failure gets up to three attempts with a growing pause.
     * A "browser check" usually means "too often": wait once and try again,
     * and only then stop and ask the user to pass the check.
     */
    private suspend fun <T> fetch(running: (waiting: Boolean) -> Unit, block: suspend () -> T): T {
        var netRetries = 0
        var challengeRetried = false
        while (true) {
            try {
                return block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: LoginRequiredException) {
                throw e
            } catch (e: ChallengeException) {
                if (challengeRetried) throw e
                challengeRetried = true
                running(true)
                delay(CHALLENGE_WAIT_MS)
            } catch (e: IOException) {
                if (netRetries >= NET_RETRY_MS.size) throw e
                delay(NET_RETRY_MS[netRetries++])
            }
            running(false)
        }
    }

    private companion object {
        /** Pause between chapters: anything faster the site takes for a robot. */
        const val CHAPTER_PAUSE_MS = 800L
        const val CHALLENGE_WAIT_MS = 30_000L
        val NET_RETRY_MS = longArrayOf(2_000, 5_000, 10_000)
    }

    private fun safeName(s: String) = s.replace(Regex("[\\\\/:*?\"<>|\\n\\r\\t]"), " ").replace(Regex("\\s+"), " ").trim().take(100)

    private fun save(fileName: String, write: (OutputStream) -> Unit): Uri {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, fileName)
            put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Фикридер")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: error("Не удалось создать файл в «Загрузках»")
        try {
            resolver.openOutputStream(uri)?.buffered()?.use(write) ?: error("Не удалось записать файл")
        } catch (e: Throwable) {
            // Do not leave an empty placeholder in Downloads.
            val _ = runCatching { resolver.delete(uri, null, null) }
            throw e
        }
        values.clear()
        values.put(MediaStore.Downloads.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        return uri
    }

    // ------------------------------------------------------------ layout

    private class Pager(val doc: PdfDocument) {
        // A narrow "phone" page: when shown at full screen width the text is large
        val width = 300
        val height = 500
        val margin = 20f
        val top = 30f
        val bottom = height - 32f
        val textWidth = (width - 2 * margin).toInt()
        var page: PdfDocument.Page? = null
        var number = 0
        var y = top

        val canvas: Canvas get() = page!!.canvas

        private val footer = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 9f; color = Color.GRAY; textAlign = Paint.Align.CENTER
        }

        fun newPage() {
            finish()
            number++
            page = doc.startPage(PdfDocument.PageInfo.Builder(width, height, number).create())
            y = top
        }

        fun finish() {
            page?.let {
                if (number > 1) it.canvas.drawText("$number", width / 2f, height - 14f, footer)
                doc.finishPage(it)
            }
            page = null
        }

        fun space(dy: Float) {
            y += dy
            if (y > bottom) newPage()
        }

        /** Draws the layout, moving lines over to the following pages. */
        fun draw(layout: StaticLayout) {
            var line = 0
            while (line < layout.lineCount) {
                if (page == null) newPage()
                val available = bottom - y
                var last = line
                while (last < layout.lineCount && layout.getLineBottom(last) - layout.getLineTop(line) <= available) last++
                if (last == line) {
                    if (y == top) last = line + 1 else { newPage(); continue }
                }
                val from = layout.getLineTop(line).toFloat()
                val to = layout.getLineBottom(last - 1).toFloat()
                canvas.withTranslation(margin, y - from) {
                    clipRect(0f, from, textWidth.toFloat(), to)
                    layout.draw(this)
                }
                y += to - from
                line = last
                if (line < layout.lineCount) newPage()
            }
        }
    }

    private val ru = Locale.forLanguageTag("ru")

    private fun paint(size: Float, typeface: Typeface = Typeface.SERIF, color: Int = Color.BLACK) =
        TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            this.typeface = typeface
            this.color = color
            textLocales = LocaleList(ru)
        }

    private val body = paint(13f)
    private val notesPaint = paint(11.5f, Typeface.create(Typeface.SERIF, Typeface.ITALIC), Color.DKGRAY)

    private fun layout(
        text: CharSequence,
        paint: TextPaint,
        width: Int,
        align: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL,
        justify: Boolean = false,
        spacing: Float = 1.3f,
    ): StaticLayout = StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
        .setAlignment(align)
        .setLineSpacing(0f, spacing)
        .setIncludePad(false)
        .setBreakStrategy(LineBreaker.BREAK_STRATEGY_HIGH_QUALITY)
        .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_FULL)
        .setJustificationMode(if (justify) LineBreaker.JUSTIFICATION_MODE_INTER_WORD else LineBreaker.JUSTIFICATION_MODE_NONE)
        .build()

    private fun Paragraph.spannable(indent: Int): CharSequence {
        val s = SpannableString(text)
        for (r in styles) {
            val span: Any = when (r.kind) {
                SpanKind.BOLD -> StyleSpan(Typeface.BOLD)
                SpanKind.ITALIC -> StyleSpan(Typeface.ITALIC)
                SpanKind.UNDERLINE -> UnderlineSpan()
                SpanKind.STRIKE -> StrikethroughSpan()
            }
            s.setSpan(span, r.start, r.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        if (indent > 0 && !centered) s.setSpan(LeadingMarginSpan.Standard(indent, 0), 0, s.length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
        return s
    }

    private fun Pager.paragraphs(list: List<Paragraph>, paint: TextPaint, indent: Int, gap: Float) {
        for (p in list) {
            val align = if (p.centered) Layout.Alignment.ALIGN_CENTER else Layout.Alignment.ALIGN_NORMAL
            draw(layout(p.spannable(indent), paint, textWidth, align, justify = !p.centered))
            y += gap
        }
    }

    private fun Pager.centered(text: String, paint: TextPaint, after: Float = 6f) {
        if (text.isBlank()) return
        draw(layout(text, paint, textWidth, Layout.Alignment.ALIGN_CENTER, spacing = 1.15f))
        y += after
    }

    private fun Pager.block(label: String, text: String) {
        if (text.isBlank()) return
        draw(layout(label, paint(10.5f, Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD), Color.rgb(0x8B, 0x4A, 0x12)), textWidth))
        y += 2f
        draw(layout(text, paint(11.5f), textWidth, spacing = 1.25f))
        y += 8f
    }

    /** Returns the laid-out document; the caller must close it. */
    private fun render(fic: FicDetails, chapters: List<ChapterContent>): PdfDocument {
        val doc = PdfDocument()
        val pg = Pager(doc)
        try {
            // Title page
            pg.newPage()
            pg.y = 44f
            pg.centered(fic.title, paint(21f, Typeface.create(Typeface.SERIF, Typeface.BOLD)), 12f)
            pg.centered(fic.authors.joinToString { a -> a.name + (a.role?.takeIf { it != "автор" }?.let { " ($it)" } ?: "") }, paint(13f), 18f)
            pg.centered(listOfNotNull(fic.rating, fic.direction, fic.status).joinToString(" · "), paint(11f, Typeface.SANS_SERIF, Color.DKGRAY), 22f)
            pg.block("Фэндом", fic.fandoms.joinToString { it.name })
            pg.block("Пэйринг и персонажи", fic.pairings.joinToString { it.name })
            pg.block("Размер", fic.size.orEmpty())
            pg.block("Метки", fic.tags.joinToString(", ") { it.name })
            pg.block("Описание", fic.description.orEmpty())
            fic.info.forEach { pg.block(it.label, it.text) }
            pg.y += 10f
            val date = SimpleDateFormat("d MMMM yyyy", ru).format(Date())
            pg.draw(layout("Источник: ${fic.url}\nСохранено в Фикридере $date", paint(9.5f, Typeface.SANS_SERIF, Color.GRAY), pg.textWidth))

            // Chapters: each starts on a new page
            val indent = (body.textSize * 1.5f).toInt()
            val multi = chapters.size > 1
            for (ch in chapters) {
                pg.newPage()
                if (multi || ch.title != fic.title) {
                    pg.y = 44f
                    pg.centered(ch.title, paint(17f, Typeface.create(Typeface.SERIF, Typeface.BOLD)), 4f)
                    ch.date?.let { pg.centered(it, paint(10f, Typeface.SANS_SERIF, Color.GRAY), 0f) }
                    pg.y += 18f
                }
                if (ch.notesBefore.isNotEmpty()) {
                    pg.paragraphs(ch.notesBefore, notesPaint, 0, 3f)
                    pg.space(12f)
                }
                pg.paragraphs(ch.paragraphs, body, indent, 3f)
                if (ch.notesAfter.isNotEmpty()) {
                    pg.space(14f)
                    pg.paragraphs(ch.notesAfter, notesPaint, 0, 3f)
                }
            }
            pg.finish()
            return doc
        } catch (e: Throwable) {
            doc.close()
            throw e
        }
    }
}
