package ani.dantotsu.util

/**
 * Alternate titles an extension wrote into its synopsis. Extensions have no field for them, so
 * each cites them under a label of its own. The shapes, swept from the Keiyoushi and Aniyomi
 * extension sources:
 *
 * - the shared Markdown builder: `**Alternative Names:**` then one `- title` line per name, or
 *   `**Label:** a, b · **Other field:** c` when a source adds them as a field;
 * - plain text: `Alternative Name: a, b`, `Other names: a; b`, `Tên khác: a | b`;
 * - a label on its own line with the names on the lines after it, as a list or not:
 *   `Альтернативные названия:\na / b`.
 *
 * Labels come in many languages; [LABEL] has the ones the extensions use.
 */
object AltTitleExtractor {

    private val LABEL = listOf(
        // English
        """alt\.?""",
        """alt(?:ernative|ernate)?\.?[ -]?(?:names?|titles?)""",
        """alternat(?:ive|e)s?""",
        """(?:other|associated|full|original|japanese|english|romaji|native)\s+(?:names?|titles?)""",
        """also\s+known\s+as""",
        """a\.?k\.?a\.?""",
        """synonyms?""",
        // Spanish, Portuguese
        """(?:nombres?|nomes?|t[ií]tulos?)\s+(?:alternativ[oa]s?|originale?s?|latinos?)""",
        """nome\(s\)\s+alternativo\(s\)""",
        """(?:otros|outros)\s+(?:nombres|nomes|t[ií]tulos)""",
        """alternativ[oa]s?""",
        // French
        """(?:noms?|titres?)\s+(?:alternatifs?|originale?s?)""",
        """autres?\s+(?:noms?|titres?)""",
        // Italian
        """titol[oi]\s+(?:alternativ[oi]|originale)""",
        """altri\s+(?:nomi|titoli)""",
        // German
        """alternative[rn]?\s+titel""",
        """(?:alternativ|original)titel""",
        """andere\s+(?:namen|titel)""",
        // Turkish
        """alternatif(?:\s+(?:isimler|isim|adlar|ad|başlıklar|başlık))?""",
        """diğer\s+(?:adlar|adı|isimleri|isimler|isim|başlıklar)""",
        """orijinal\s+(?:isim|ad|başlık)""",
        // Indonesian, Malay
        """(?:judul|nama)\s+(?:alternatif|lain)""",
        // Vietnamese
        """tên\s+khác""",
        // Polish, Czech, Serbo-Croatian
        """(?:alternatywne|inne)\s+(?:tytuły|nazwy)""",
        """alternativní\s+názvy""",
        """alternativn[ia]\s+naziv[ia]?""",
        // Russian, Ukrainian
        """альт\.?\s*назван\p{L}*""",
        """альтернативн\p{L}*\s+назв\p{L}*""",
        """(?:другие|інші)\s+назв\p{L}*""",
        """оригинальное\s+название""",
        """оригінальна\s+назва""",
        // Arabic
        """(?:ال)?[أا]سماء\s+(?:[أا]ُ?خرى|ال[أا]ُ?خرى|بديلة|البديلة|الثانوية)""",
        """ال[أا]سم\s+البديل""",
        // Chinese, Japanese, Korean
        """作品别名|别名|別名|又名|其[他它]名称|其[他它]名稱|ほかの名前|別タイトル|異名|原名""",
        """다른\s*(?:제목|이름)|별칭|원제""",
        // Thai
        """ชื่อ(?:เรื่อง)?อื่น""",
        // Indic
        """अन्य नाम|इतर नावे|অন্যান্য নাম|અન્ય નામો|பிற பெயர்கள்|ఇతర పేర్లు|ಇತರ ಹೆಸರುಗಳು|മറ്റ് പേരുകൾ""",
    ).joinToString("|", prefix = "(?:", postfix = ")")

    /**
     * Light novel titles are whole sentences: MangaDex lists Russian and Thai ones past 200
     * characters. Longer than this is prose, not a title.
     */
    private const val MAX_LENGTH = 300

    private const val PLURAL = """(?:\s*\((?:s|es)\))?"""

    /** `Label: names`, with the names maybe empty. A dash separates too in some plain-text ones. */
    private val labelLine = Regex(
        """^\s*$LABEL$PLURAL\s*(?:[:：]+|\s[-–—]\s)\s*(.*)$""",
        RegexOption.IGNORE_CASE,
    )

    /** A label alone on its line, as a heading over a list. */
    private val labelHeading =
        Regex("""^\s*$LABEL$PLURAL\s*$""", RegexOption.IGNORE_CASE)

    private val bullet = Regex("""^\s*(?:[-*•·・‣▪►–—+]|\d+[.)])\s+(.+?)\s*$""")

    /** Any other `Label:` line, which ends the names that follow a heading. */
    private val otherLabel = Regex("""^[^:：]{1,40}[:：]""")

    /** The next field of a `**A:** x · **B:** y` run, where the names end. */
    private val nextField = Regex("""\s·\s(?=[^·:：]{1,40}[:：])""")

    private val emphasis = Regex("""(?<!\\)(?:\*\*|__|\*)""")
    private val escaped = Regex("""\\(.)""")
    private val heading = Regex("""^\s{0,3}#{1,6}\s+""")

    private val strongSeparators = Regex("""\s+/\s+|[;；|｜・·、，،]""")

    private val placeholders = setOf("updating", "n/a", "na", "none", "unknown", "-", "?", "no alternative titles.")

    fun extract(description: String?): List<String> {
        if (description.isNullOrBlank()) return emptyList()
        val lines = description.replace("\r", "").split('\n').map(::clean)
        val results = mutableListOf<String>()
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val inline = labelLine.matchEntire(line)?.groupValues?.get(1)?.trim()
                ?: if (labelHeading.matches(line)) "" else null
            if (inline == null) {
                i++
                continue
            }
            if (inline.isNotEmpty()) results += splitInline(inline.split(nextField).first())
            var j = i + 1
            // A blank line or two can sit between a heading and its list.
            if (inline.isEmpty()) while (j < lines.size && lines[j].isBlank() && j < i + 3) j++
            while (j < lines.size) {
                val next = lines[j]
                if (next.isBlank()) break
                val item = bullet.matchEntire(next)?.groupValues?.get(1)
                when {
                    item != null -> results += item.trim()
                    // Names on plain lines only follow a label that had none of its own.
                    inline.isEmpty() && !otherLabel.containsMatchIn(next) && next.length <= MAX_LENGTH ->
                        results += splitInline(next)
                    else -> break
                }
                j++
            }
            i = maxOf(j, i + 1)
        }
        return results
            .map { it.trim().trim('"', '\'', '“', '”', '‘', '’', '「', '」', '『', '』') }
            .filter { it.length in 2..MAX_LENGTH && it.lowercase() !in placeholders }
            .distinctBy { it.lowercase() }
    }

    private fun clean(line: String): String = line
        .replace(heading, "")
        .replace(emphasis, "")
        .replace(escaped, "$1")
        .trim()

    private fun splitInline(text: String): List<String> {
        val parts = if (strongSeparators.containsMatchIn(text)) text.split(strongSeparators)
        else text.split(',')
        return parts.map { it.trim() }.filter { it.isNotEmpty() }
    }
}
