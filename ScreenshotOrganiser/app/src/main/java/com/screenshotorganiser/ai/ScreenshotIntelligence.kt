package com.screenshotorganiser.ai

import com.screenshotorganiser.data.ScreenshotEntity
import kotlin.math.sqrt

data class AnalysisResult(
    val category: String,
    val tags: String,
    val description: String,
    val extractedInfo: String
)

data class ScoredScreenshot(
    val item: ScreenshotEntity,
    val score: Double
)

object ScreenshotIntelligence {
    val ALL_CATEGORIES = listOf(
        "Education",
        "Programming",
        "Payments",
        "Shopping",
        "Travel",
        "Documents",
        "Conversations",
        "Social Media",
        "Entertainment",
        "Work",
        "Personal",
        "Uncategorised"
    )

    private val categoryKeywords: Map<String, List<String>> = mapOf(
        "Payments" to listOf(
            "upi", "paid", "payment", "transaction", "txn", "utr", "gpay", "phonepe", "paytm",
            "bank", "debited", "credited", "receipt", "invoice", "rs.", "inr", "₹", "imps", "neft",
            "payment successful", "transfer", "balance", "wallet", "bill paid"
        ),
        "Programming" to listOf(
            "python", "kotlin", "java", "javascript", "typescript", "traceback", "exception",
            "error", "syntaxerror", "indentationerror", "nullpointer", "gradle", "git", "github",
            "stackoverflow", "def ", "class ", "import ", "function", "compile", "debug", "sql",
            "api", "json", "docker", "linux", "bash", "vscode", "android studio", "console"
        ),
        "Education" to listOf(
            "exam", "examination", "timetable", "syllabus", "assignment", "lecture", "notes",
            "university", "college", "semester", "gate", "marks", "grade", "chapter", "theorem",
            "formula", "homework", "quiz", "course", "study", "tutorial", "question", "ncert"
        ),
        "Shopping" to listOf(
            "amazon", "flipkart", "myntra", "cart", "buy now", "add to cart", "discount", "off",
            "delivery", "order", "mrp", "price", "laptop", "phone", "specs", "processor", "ram",
            "ssd", "wishlist", "rating", "reviews", "emi", "free delivery", "checkout", "deal"
        ),
        "Travel" to listOf(
            "pnr", "irctc", "train", "flight", "boarding", "ticket", "hotel", "booking", "check-in",
            "check-out", "departure", "arrival", "seat", "coach", "berth", "airline", "indigo",
            "makemytrip", "goibibo", "uber", "ola", "metro", "bus", "itinerary", "station", "airport"
        ),
        "Documents" to listOf(
            "certificate", "aadhaar", "pan card", "passport", "license", "application form",
            "government", "verified", "id number", "registration", "dob", "date of birth",
            "signature", "official", "transcript", "marksheet", "policy", "agreement", "resume"
        ),
        "Conversations" to listOf(
            "whatsapp", "typed", "online", "last seen", "replied", "forwarded", "unread",
            "chat", "message", "telegram", "gmail", "subject:", "from:", "to:", "sent", "delivered"
        ),
        "Social Media" to listOf(
            "instagram", "facebook", "twitter", "linkedin", "reels", "followers", "following",
            "likes", "comments", "share", "retweet", "subscribe", "hashtag", "story", "post"
        ),
        "Entertainment" to listOf(
            "netflix", "spotify", "youtube", "imdb", "movie", "series", "episode", "trailer",
            "album", "song", "playlist", "podcast", "watch", "season", "cinema", "bookmyshow"
        ),
        "Work" to listOf(
            "meeting", "agenda", "zoom", "teams", "slack", "sprint", "deadline", "report",
            "client", "proposal", "presentation", "quarterly", "kpi", "revenue", "office",
            "hr", "salary", "payroll", "standup", "roadmap", "project"
        ),
        "Personal" to listOf(
            "reminder", "todo", "to-do", "checklist", "idea", "birthday", "grocery", "recipe",
            "workout", "gym", "habit", "diary", "note to self", "appointment", "doctor"
        )
    )

    private val synonymGroups: List<Set<String>> = listOf(
        setOf("payment", "paid", "upi", "transaction", "receipt", "transfer", "money", "rupee", "₹", "rs", "bank", "paytm", "gpay", "phonepe"),
        setOf("code", "programming", "python", "kotlin", "java", "error", "bug", "exception", "traceback", "indentation", "syntax", "tutorial"),
        setOf("laptop", "computer", "pc", "shopping", "product", "price", "buy", "purchase", "order", "amazon", "flipkart", "discount", "deal"),
        setOf("train", "flight", "ticket", "travel", "booking", "pnr", "irctc", "hotel", "trip", "journey", "delhi", "airport", "station"),
        setOf("timetable", "schedule", "exam", "examination", "college", "university", "education", "study", "notes", "assignment", "gate", "syllabus"),
        setOf("meeting", "work", "office", "client", "report", "deadline", "sprint", "agenda", "zoom", "teams"),
        setOf("chat", "message", "whatsapp", "email", "conversation", "mail", "reply"),
        setOf("certificate", "document", "id", "form", "passport", "pan", "aadhaar", "resume"),
        setOf("movie", "music", "song", "series", "netflix", "spotify", "youtube", "entertainment")
    )

    private val amountRegex = Regex("""(?:₹|Rs\.?|INR|\$)\s?[\d,]+(?:\.\d{1,2})?""", RegexOption.IGNORE_CASE)
    private val dateRegex = Regex(
        """\b(?:\d{1,2}\s+(?:Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec)[a-z]*(?:\s+\d{2,4})?|\d{1,2}[/-]\d{1,2}[/-]\d{2,4}|\d{4}-\d{2}-\d{2})\b""",
        RegexOption.IGNORE_CASE
    )
    private val txnIdRegex = Regex("""(?:txn|transaction|utr|ref|reference|order|pnr|booking)\s*(?:id|no\.?|number|#|:)?\s*[:#-]?\s*([A-Z0-9]{5,24})""", RegexOption.IGNORE_CASE)
    private val errorRegex = Regex("""\b([A-Za-z]+(?:Error|Exception))\b""")
    private val underPriceRegex = Regex("""(?:under|below|less than|<)\s*(?:₹|rs\.?|inr|\$)?\s*([\d,]+)""", RegexOption.IGNORE_CASE)

    fun analyze(ocrText: String, displayName: String): AnalysisResult {
        val combined = "$displayName\n$ocrText".lowercase()
        val scores = mutableMapOf<String, Int>()
        val matchedTags = linkedSetOf<String>()

        for ((category, keywords) in categoryKeywords) {
            var score = 0
            for (kw in keywords) {
                if (combined.contains(kw)) {
                    score += if (kw.length >= 6) 3 else 2
                    val cleanTag = kw.trim().replaceFirstChar { it.uppercase() }
                    if (cleanTag.length in 3..18 && cleanTag != "Rs." && cleanTag != "Def") {
                        matchedTags += cleanTag
                    }
                }
            }
            if (score > 0) scores[category] = score
        }

        val bestCategory = scores.maxByOrNull { it.value }?.key ?: "Uncategorised"
        val extracted = extractEntities(ocrText, bestCategory)
        val tags = matchedTags.take(5).joinToString(", ")
        val description = buildDescription(bestCategory, ocrText, displayName, extracted)

        return AnalysisResult(
            category = bestCategory,
            tags = tags,
            description = description,
            extractedInfo = extracted
        )
    }

    private fun extractEntities(ocrText: String, category: String): String {
        if (ocrText.isBlank()) return ""
        val parts = mutableListOf<String>()

        amountRegex.find(ocrText)?.value?.let { parts += "Amount: ${it.trim()}" }
        dateRegex.find(ocrText)?.value?.let { parts += "Date: ${it.trim()}" }
        txnIdRegex.find(ocrText)?.groupValues?.getOrNull(1)?.let {
            val label = if (category == "Travel") "Booking/PNR" else "Ref ID"
            parts += "$label: $it"
        }
        errorRegex.find(ocrText)?.groupValues?.getOrNull(1)?.let { parts += "Error: $it" }

        return parts.distinct().take(4).joinToString(" • ")
    }

    private fun buildDescription(
        category: String,
        ocrText: String,
        displayName: String,
        extracted: String
    ): String {
        val firstLine = ocrText.lineSequence()
            .map { it.trim() }
            .firstOrNull { it.length >= 6 }
            ?.take(90)

        return when {
            extracted.isNotEmpty() -> "$category screenshot ($extracted)."
            firstLine != null -> "$category screenshot: \"$firstLine\""
            else -> "$category screenshot ($displayName)."
        }
    }

    /**
     * Hybrid search: combines FTS keyword matches + pure-Kotlin semantic token/synonym cosine similarity
     * + optional price-ceiling awareness (e.g., "laptop under ₹60,000").
     */
    fun hybridSearch(
        query: String,
        allItems: List<ScreenshotEntity>,
        ftsMatches: Set<String>
    ): List<ScoredScreenshot> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return allItems.map { ScoredScreenshot(it, 1.0) }

        val queryTokens = tokenizeWithSynonyms(trimmed)
        val rawTokens = tokenize(trimmed)
        val maxPrice = underPriceRegex.find(trimmed)?.groupValues?.getOrNull(1)
            ?.replace(",", "")?.toDoubleOrNull()

        return allItems.mapNotNull { item ->
            val docText = listOf(
                item.displayName,
                item.category,
                item.tags,
                item.description,
                item.extractedInfo,
                item.notes,
                item.ocrText
            ).joinToString(" ")

            val docTokens = tokenizeWithSynonyms(docText)
            var score = cosineSimilarity(queryTokens, docTokens)

            if (item.uri in ftsMatches) score += 0.45

            val docLower = docText.lowercase()
            val exactHits = rawTokens.count { it.length >= 2 && docLower.contains(it) }
            if (rawTokens.isNotEmpty()) {
                score += 0.35 * (exactHits.toDouble() / rawTokens.size)
            }

            if (maxPrice != null) {
                val itemAmount = amountRegex.find(item.ocrText)?.value
                    ?.replace(Regex("""[^\d.]"""), "")?.toDoubleOrNull()
                if (itemAmount != null && itemAmount <= maxPrice) score += 0.30
            }

            if (score >= 0.14) ScoredScreenshot(item, score) else null
        }.sortedByDescending { it.score }
    }

    fun buildFtsQuery(raw: String): String {
        val tokens = tokenize(raw).filter { it.length >= 2 }
        if (tokens.isEmpty()) return ""
        return tokens.joinToString(" OR ") { "$it*" }
    }

    fun suggestCollections(items: List<ScreenshotEntity>): List<Pair<String, List<ScreenshotEntity>>> {
        return items
            .filter { it.category != "Uncategorised" }
            .groupBy { it.category }
            .filter { it.value.size >= 2 }
            .entries
            .sortedByDescending { it.value.size }
            .take(5)
            .map { (cat, list) ->
                val title = when (cat) {
                    "Payments" -> "Important Payments"
                    "Programming" -> "Programming & Code"
                    "Education" -> "Study & Exam Notes"
                    "Shopping" -> "Shopping Wishlist"
                    "Travel" -> "Travel Planning"
                    else -> "$cat Highlights"
                }
                title to list
            }
    }

    private fun tokenize(text: String): List<String> =
        text.lowercase()
            .replace("₹", " rupee ")
            .split(Regex("""[^a-z0-9\u0900-\u097F]+"""))
            .filter { it.length >= 2 && it !in stopWords }

    private fun tokenizeWithSynonyms(text: String): Map<String, Double> {
        val counts = mutableMapOf<String, Double>()
        for (tok in tokenize(text)) {
            counts[tok] = (counts[tok] ?: 0.0) + 1.0
            for (group in synonymGroups) {
                if (tok in group) {
                    for (syn in group) {
                        if (syn != tok) counts[syn] = (counts[syn] ?: 0.0) + 0.45
                    }
                }
            }
        }
        return counts
    }

    private fun cosineSimilarity(a: Map<String, Double>, b: Map<String, Double>): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        var dot = 0.0
        var normA = 0.0
        var normB = 0.0
        for ((k, v) in a) {
            normA += v * v
            b[k]?.let { dot += v * it }
        }
        for (v in b.values) normB += v * v
        val denom = sqrt(normA) * sqrt(normB)
        return if (denom == 0.0) 0.0 else dot / denom
    }

    private val stopWords = setOf(
        "the", "and", "for", "with", "that", "this", "from", "show", "find", "my",
        "me", "all", "are", "was", "were", "saved", "screenshot", "screenshots", "last", "week"
    )
}

