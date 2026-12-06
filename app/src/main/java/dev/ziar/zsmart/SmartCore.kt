package dev.ziar.zsmart

import java.io.InputStream
import java.security.MessageDigest
import java.text.Normalizer
import java.util.Locale
import java.util.zip.ZipInputStream

enum class Kind(val extensions: Set<String>) {
    Images(setOf("jpg", "jpeg", "png", "heic", "webp", "gif", "svg", "dng", "avif")),
    Videos(setOf("mp4", "webm", "mkv", "mov", "avi", "3gp")),
    Audio(setOf("mp3", "ogg", "wav", "flac", "m4a", "aac", "opus")),
    Documents(setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "odt", "csv", "md")),
    Installers(setOf("apk", "apks", "xapk")),
    Archives(setOf("zip", "rar", "7z", "tar", "gz", "bz2", "xz")),
    Projects(setOf("kt", "java", "py", "php", "js", "ts", "html", "css", "ipynb", "pkt", "gns3", "go", "rs", "swift")),
    Other(emptySet());

    companion object {
        fun of(name: String, mime: String): Kind {
            val extension = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
            return entries.firstOrNull { extension in it.extensions } ?: when {
                mime.startsWith("image/") -> Images
                mime.startsWith("video/") -> Videos
                mime.startsWith("audio/") -> Audio
                mime.startsWith("text/") -> Documents
                else -> Other
            }
        }
    }
}

data class Rule(val category: String, val keyword: String)
data class Match(val category: String, val confidence: Int, val reason: String)

object Organizer {
    private val defaults = linkedMapOf(
        "CCNA" to "ccna|network fundamentals|packet tracer",
        "CCNP" to "ccnp|encor|enarsi",
        "Network Security" to "network security|firewall policy|د شبکې امنیت|امنیت شبکه",
        "Cybersecurity" to "cybersecurity|information security|امنیت سایبري|امنیت سایبری",
        "Networking" to "networking|ospf|vlan|routing|شبکې|شبکه",
        "Linux" to "linux|ubuntu|bash|لینوکس",
        "Python" to "python|پایتون",
        "PHP" to "php|لاراول",
        "HCI" to "hci|human computer interaction|usability",
        "Research" to "research|methodology|literature review|څېړنه|تحقیق|پژوهش",
        "Android Projects" to "androidmanifest|android studio|jetpack compose|gradlew",
        "Programming" to "programming|software engineering|برنامه نویسی|پروګرام",
        "University" to "university|semester|پوهنتون|دانشگاه|محصل|سمستر",
        "Education" to "education|lecture|textbook|زده کړه|آموزش|درس",
        "Personal Documents" to "passport|tazkira|identity card|تذکره|پاسپورت",
        "Backups" to "backup|پشتیبان"
    )

    private val patterns = defaults.mapValues { (_, terms) ->
        terms.split('|').map { term ->
            term to Regex("(?<![\\p{L}\\p{N}])" + Regex.escape(normalize(term)) + "(?![\\p{L}\\p{N}])")
        }
    }

    fun classify(name: String, path: String, mime: String, body: String, rules: List<Rule>): Match {
        val title = normalize(name)
        val location = normalize(path)
        val content = normalize(body)
        val custom = rules.firstOrNull {
            val term = normalize(it.keyword).trim()
            term.isNotEmpty() && (title.contains(term) || location.contains(term) || content.contains(term))
        }
        if (custom != null) return Match(custom.category, 98, custom.keyword)
        var best: Match? = null
        patterns.forEach { (category, terms) ->
            terms.forEach { (term, pattern) ->
                val score = when {
                    pattern.containsMatchIn(title) -> 91
                    pattern.containsMatchIn(content) -> 78
                    pattern.containsMatchIn(location) -> 67
                    else -> 0
                }
                if (score > (best?.confidence ?: 0)) best = Match(category, score, term)
            }
        }
        return best ?: when (Kind.of(name, mime)) {
            Kind.Images -> Match("Photos", 95, name.substringAfterLast('.', mime))
            Kind.Videos -> Match("Videos", 95, name.substringAfterLast('.', mime))
            Kind.Audio -> Match("Audio", 95, name.substringAfterLast('.', mime))
            Kind.Installers -> Match("Software", 95, name.substringAfterLast('.', mime))
            Kind.Archives -> Match("Archives", 90, name.substringAfterLast('.', mime))
            Kind.Projects -> Match("Source Code", 90, name.substringAfterLast('.', mime))
            else -> Match("Other", 0, "")
        }
    }

    fun normalize(value: String): String = Normalizer.normalize(value, Normalizer.Form.NFKC)
        .lowercase(Locale.ROOT).replace('ي', 'ی').replace('ك', 'ک')
        .replace(Regex("[\\u064B-\\u065F\\u0640]"), "")
}

class InvalidName : IllegalArgumentException()

fun checkedName(raw: String): String {
    val name = raw.trim()
    if (name.isBlank() || name == "." || name == ".." ||
        name.any { it == '/' || it == '\\' || it.isISOControl() } ||
        name.toByteArray(Charsets.UTF_8).size > 255
    ) throw InvalidName()
    return name
}

fun digest(input: InputStream, output: java.io.OutputStream? = null, check: () -> Unit = {}): ByteArray {
    val hash = MessageDigest.getInstance("SHA-256")
    val bytes = ByteArray(64 * 1024)
    while (true) {
        check()
        val count = input.read(bytes)
        if (count < 0) break
        hash.update(bytes, 0, count)
        output?.write(bytes, 0, count)
    }
    return hash.digest()
}

private const val TEXT_LIMIT = 64 * 1024

fun documentText(name: String, open: () -> InputStream, check: () -> Unit = {}): String {
    return when (name.substringAfterLast('.', "").lowercase(Locale.ROOT)) {
        "txt", "md", "csv", "log", "kt", "py", "php", "java", "js", "html" ->
            open().use { it.readNBytesCompat(TEXT_LIMIT).toString(Charsets.UTF_8) }
        "docx", "pptx", "xlsx", "odt" -> open().use { raw ->
            // Bound decompression across both selected and skipped entries.
            val text = StringBuilder()
            ZipInputStream(raw).use archiveRead@{ archive ->
                var remaining = 512 * 1024
                repeat(60) {
                    check()
                    if (remaining <= 0 || text.length >= TEXT_LIMIT) return@archiveRead
                    val entry = archive.nextEntry ?: return@archiveRead
                    val bytes = archive.readNBytesCompat(minOf(remaining + 1, 96 * 1024))
                    remaining -= bytes.size
                    if (entry.name == "word/document.xml" || entry.name == "content.xml" ||
                        entry.name == "xl/sharedStrings.xml" || entry.name.matches(Regex("ppt/slides/slide[0-9]+\\.xml"))
                    ) {
                        val xml = bytes.toString(Charsets.UTF_8)
                        text.append(xml.replace(Regex("<[^>]{0,1000}>"), " ").take(TEXT_LIMIT - text.length))
                        text.append(' ')
                    }
                    if (bytes.size >= 96 * 1024) return@archiveRead
                }
            }
            text.take(TEXT_LIMIT).toString()
        }
        else -> ""
    }
}

fun InputStream.readNBytesCompat(maximum: Int): ByteArray {
    val output = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(minOf(4096, maximum))
    while (output.size() < maximum) {
        val count = read(buffer, 0, minOf(buffer.size, maximum - output.size()))
        if (count < 0) break
        output.write(buffer, 0, count)
    }
    return output.toByteArray()
}
