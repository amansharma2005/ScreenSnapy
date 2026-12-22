package com.screenshotorganiser.ai

import com.screenshotorganiser.data.ScreenshotEntity
import kotlin.math.sqrt

data class AnalysisResult(
    val category: String,
    val tags: String,
    val description: String,
    val extractedInfo: String,
    val sourceApp: String,
    val contentType: String,
    val confidence: Float,
    val needsReview: Boolean
)

data class ScoredScreenshot(
    val item: ScreenshotEntity,
    val score: Double
)

object ScreenshotIntelligence {
    const val CONFIDENCE_REVIEW_THRESHOLD = 0.45f
    private const val CONFIDENCE_UNCATEGORISED_THRESHOLD = 0.28f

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

    // Source application detection is strictly SEPARATE from primary category
    private val sourceAppSignals: List<Pair<String, List<String>>> = listOf(
        "Amazon" to listOf("amazon", "amzn", "prime delivery", "add to cart"),
        "Flipkart" to listOf("flipkart", "f-assured", "supercoin"),
        "Myntra" to listOf("myntra"),
        "Meesho" to listOf("meesho"),
        "Ajio" to listOf("ajio"),
        "Nykaa" to listOf("nykaa"),
        "Blinkit" to listOf("blinkit"),
        "Zepto" to listOf("zepto"),
        "Swiggy" to listOf("swiggy"),
        "Zomato" to listOf("zomato"),
        "Instagram" to listOf("instagram", "reels", "instagr.am", "liked by", "view all comments"),
        "WhatsApp" to listOf("whatsapp", "last seen", "end-to-end encrypted", "type a message"),
        "GPay" to listOf("google pay", "gpay", "paid using google pay"),
        "PhonePe" to listOf("phonepe"),
        "Paytm" to listOf("paytm"),
        "IRCTC" to listOf("irctc", "indian railways"),
        "YouTube" to listOf("youtube", "subscribe", "subscribers"),
        "LinkedIn" to listOf("linkedin", "1st", "2nd", "connections"),
        "GitHub" to listOf("github", "pull request", "commits", "repository"),
        "Gmail" to listOf("gmail", "inbox", "reply all"),
        "Telegram" to listOf("telegram"),
        "X / Twitter" to listOf("retweet", "repost", "twitter", "x.com"),
        "Netflix" to listOf("netflix"),
        "Spotify" to listOf("spotify")
    )

    // Subject/intent keywords (note: app names alone like "Instagram" do NOT force Social Media)
    private val categoryKeywords: Map<String, List<String>> = mapOf(
        "Payments" to listOf(
            "upi", "paid", "payment", "transaction", "txn", "utr", "debited", "credited",
            "receipt", "invoice", "rs.", "inr", "₹", "imps", "neft", "payment successful",
            "transfer", "balance", "wallet", "bill paid", "paid to"
        ),
        "Programming" to listOf(
            "python", "kotlin", "java", "javascript", "typescript", "traceback", "exception",
            "error", "syntaxerror", "indentationerror", "nullpointer", "gradle", "git", "def ",
            "class ", "import ", "function", "compile", "debug", "sql", "api", "json",
            "docker", "linux", "bash", "vscode", "android studio", "console", "algorithm"
        ),
        "Education" to listOf(
            "exam", "examination", "timetable", "syllabus", "assignment", "lecture", "study notes",
            "university", "college", "semester", "gate", "marks", "chapter", "theorem",
            "formula", "homework", "quiz", "course", "study", "tutorial", "ncert",
            "infographic", "cheat sheet", "learn", "explained", "roadmap", "concept", "lesson",
            "classroom", "professor", "textbook", "exam date"
        ),
        "Shopping" to listOf(
            "cart", "buy now", "add to cart", "add to bag", "shop now", "discount", "% off",
            "free delivery", "free shipping", "cash on delivery", "place order", "order now",
            "mrp", "price", "laptop", "specs", "processor", "ram", "ssd", "wishlist",
            "reviews", "emi", "checkout", "deal", "sale", "coupon", "limited offer",
            "product", "electronics", "sponsored", "in stock", "out of stock", "sold by",
            "seller", "select size", "return policy", "amazon", "flipkart", "myntra",
            "meesho", "ajio", "nykaa", "blinkit", "zepto", "swiggy", "zomato", "jiomart"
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
            "typed", "online", "last seen", "replied", "forwarded", "unread",
            "chat", "message", "subject:", "from:", "to:", "sent", "delivered"
        ),
        "Social Media" to listOf(
            "followers", "following", "likes", "comments", "share", "retweet", "hashtag", "story", "reel"
        ),
        "Entertainment" to listOf(
            "movie", "series", "episode", "trailer", "album", "song", "playlist", "podcast",
            "watch", "season", "cinema", "bookmyshow", "imdb"
        ),
        "Work" to listOf(
            "meeting", "agenda", "zoom", "teams", "slack", "sprint", "deadline", "report",
            "client", "proposal", "presentation", "quarterly", "kpi", "revenue", "office",
            "hr", "salary", "payroll", "standup", "project"
        ),
        "Personal" to listOf(
            "reminder", "todo", "to-do", "checklist", "idea", "birthday", "grocery", "recipe",
            "workout", "gym", "habit", "diary", "note to self", "appointment", "doctor"
        )
    )

    private val synonymGroups: List<Set<String>> = listOf(
        setOf("payment", "paid", "upi", "transaction", "receipt", "transfer", "money", "rupee", "₹", "rs", "bank", "paytm", "gpay", "phonepe", "bhugtan", "paise", "kharcha", "rasid", "bill"),
        setOf("code", "programming", "python", "kotlin", "java", "error", "bug", "exception", "traceback", "indentation", "syntax", "tutorial"),
        setOf("laptop", "computer", "pc", "shopping", "product", "price", "buy", "purchase", "order", "amazon", "flipkart", "myntra", "meesho", "discount", "deal", "kharidna", "sasta", "daam"),
        setOf("train", "flight", "ticket", "travel", "booking", "pnr", "irctc", "hotel", "trip", "journey", "delhi", "airport", "station", "rail", "gaadi", "yatra"),
        setOf("timetable", "schedule", "exam", "examination", "college", "university", "education", "study", "notes", "assignment", "gate", "syllabus", "padhai", "pariksha"),
        setOf("meeting", "work", "office", "client", "report", "deadline", "sprint", "agenda", "zoom", "teams", "kaam"),
        setOf("chat", "message", "whatsapp", "email", "conversation", "mail", "reply", "baat"),
        setOf("certificate", "document", "id", "form", "passport", "pan", "aadhaar", "resume", "kagaz"),
        setOf("movie", "music", "song", "series", "netflix", "spotify", "youtube", "entertainment", "film", "gaana")
    )

    private val amountRegex = Regex("""(?:₹|Rs\.?|INR|\$)\s?[\d,]+(?:\.\d{1,2})?""", RegexOption.IGNORE_CASE)
    private val dateRegex = Regex(
        """\b(?:\d{1,2}\s+(?:Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec)[a-z]*(?:\s+\d{2,4})?|\d{1,2}[/-]\d{1,2}[/-]\d{2,4}|\d{4}-\d{2}-\d{2})\b""",
        RegexOption.IGNORE_CASE
    )
    private val txnIdRegex = Regex("""(?:txn|transaction|utr|ref|reference|order|pnr|booking)\s*(?:id|no\.?|number|#|:)?\s*[:#-]?\s*([A-Z0-9]{5,24})""", RegexOption.IGNORE_CASE)
    private val errorRegex = Regex("""\b([A-Za-z]+(?:Error|Exception))\b""")
    private val underPriceRegex = Regex("""(?:under|below|less than|<)\s*(?:₹|rs\.?|inr|\$)?\s*([\d,]+)""", RegexOption.IGNORE_CASE)

    fun analyze(
        ocrText: String,
        displayName: String,
        relativePath: String? = null
    ): AnalysisResult {
        val combined = listOfNotNull(displayName, relativePath, ocrText).joinToString("\n").lowercase()
        val sourceApp = detectSourceApp(combined)
        val isAd = combined.contains("sponsored") || combined.contains("shop now") ||
            combined.contains("limited offer") || combined.contains("promoted")

        val scores = mutableMapOf<String, Float>()
        val matchedTags = linkedSetOf<String>()

        for ((category, keywords) in categoryKeywords) {
            var score = 0f
            for (kw in keywords) {
                if (combined.contains(kw)) {
                    score += if (kw.length >= 6) 3f else 2f
                    val cleanTag = kw.trim().replaceFirstChar { it.uppercase() }
                    if (cleanTag.length in 3..18 && cleanTag != "Rs." && cleanTag != "Def") {
                        matchedTags += cleanTag
                    }
                }
            }
            if (score > 0f) scores[category] = score
        }

        // Key rule: Social platform chrome alone should not override substantive content (Education, Shopping, Programming, etc.)
        val substantiveBest = scores.filterKeys { it != "Social Media" }.maxByOrNull { it.value }
        if (substantiveBest != null && substantiveBest.value >= 2f && scores.containsKey("Social Media")) {
            scores["Social Media"] = (scores["Social Media"] ?: 0f) * 0.35f
        }

        if (isAd && (amountRegex.containsMatchIn(ocrText) || combined.contains("off") || combined.contains("shop"))) {
            scores["Shopping"] = (scores["Shopping"] ?: 0f) + 3.5f
        }

        // Strong e-commerce signal: known shopping app OR (currency price + shopping cue) beats Education noise
        val isEcommerceApp = sourceApp in setOf("Amazon", "Flipkart", "Myntra", "Meesho", "Ajio", "Nykaa", "Blinkit", "Zepto", "Swiggy", "Zomato")
        if (isEcommerceApp) {
            scores["Shopping"] = (scores["Shopping"] ?: 0f) + 5.0f
        } else if (amountRegex.containsMatchIn(ocrText) && (combined.contains("cart") || combined.contains("buy") || combined.contains("delivery") || combined.contains("mrp") || combined.contains("off"))) {
            scores["Shopping"] = (scores["Shopping"] ?: 0f) + 3.5f
        }

        val ranked = scores.entries.sortedByDescending { it.value }
        val top = ranked.firstOrNull()
        val second = ranked.getOrNull(1)

        val confidence: Float = if (top == null) {
            0.10f
        } else {
            val strength = (top.value / 10f).coerceIn(0f, 1f)
            val margin = if (second == null) 1f else ((top.value - second.value) / top.value).coerceIn(0f, 1f)
            (0.18f + 0.57f * strength + 0.25f * margin).coerceIn(0.10f, 0.99f)
        }

        val bestCategory = if (top == null || confidence < CONFIDENCE_UNCATEGORISED_THRESHOLD) {
            "Uncategorised"
        } else {
            top.key
        }
        val needsReview = bestCategory == "Uncategorised" || confidence < CONFIDENCE_REVIEW_THRESHOLD

        val contentType = detectContentType(bestCategory, sourceApp, combined, isAd)
        if (sourceApp.isNotBlank()) matchedTags += sourceApp
        val tags = matchedTags.take(5).joinToString(", ")
        val extracted = extractEntities(ocrText, bestCategory)
        val description = buildDescription(bestCategory, sourceApp, contentType, ocrText, displayName, extracted)

        return AnalysisResult(
            category = bestCategory,
            tags = tags,
            description = description,
            extractedInfo = extracted,
            sourceApp = sourceApp,
            contentType = contentType,
            confidence = confidence,
            needsReview = needsReview
        )
    }

    private fun detectSourceApp(combinedLower: String): String {
        for ((app, signals) in sourceAppSignals) {
            if (signals.any { combinedLower.contains(it) }) return app
        }
        return ""
    }

    private fun detectContentType(
        category: String,
        sourceApp: String,
        combinedLower: String,
        isAd: Boolean
    ): String = when {
        isAd -> "Advertisement"
        category == "Shopping" -> if (combinedLower.contains("order") || combinedLower.contains("delivered")) "Order" else "Product Listing"
        category == "Education" && sourceApp in setOf("Instagram", "LinkedIn", "X / Twitter", "YouTube") -> "Educational Post"
        category == "Education" -> if (combinedLower.contains("timetable")) "Timetable" else "Study Notes"
        category == "Payments" -> "Receipt"
        category == "Programming" -> if (combinedLower.contains("error") || combinedLower.contains("exception")) "Error Trace" else "Code Snippet"
        category == "Travel" -> if (combinedLower.contains("hotel")) "Hotel Booking" else "Ticket"
        category == "Documents" -> if (combinedLower.contains("certificate")) "Certificate" else "Document"
        category == "Conversations" -> "Chat"
        category == "Social Media" -> "Social Post"
        category == "Work" -> "Work Note"
        else -> "General"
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
        sourceApp: String,
        contentType: String,
        ocrText: String,
        displayName: String,
        extracted: String
    ): String {
        val origin = if (sourceApp.isNotBlank()) " from $sourceApp" else ""
        val firstLine = ocrText.lineSequence()
            .map { it.trim() }
            .firstOrNull { it.length >= 6 }
            ?.take(85)

        return when {
            extracted.isNotEmpty() -> "$contentType$origin ($extracted)."
            firstLine != null -> "$contentType$origin: \"$firstLine\""
            else -> "$category $contentType$origin ($displayName)."
        }
    }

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
                item.sourceApp,
                item.contentType,
                item.tags,
                item.searchKeywords,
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

    /**
     * Decides whether a query needs Gemini query-to-filter understanding or if local search is sufficient.
     */
    fun needsCloudQueryParsing(query: String, localResultCount: Int): Boolean {
        val trimmed = query.trim()
        if (trimmed.length < 3) return false
        val hasNonAscii = trimmed.any { it.code > 127 }
        val wordCount = trimmed.split(Regex("""\s+""")).size
        return localResultCount < 2 || hasNonAscii || wordCount >= 3
    }

    /**
     * Executes structured filters returned by Gemini /parse-query locally against Room screenshots.
     */
    fun applyStructuredFilters(
        filters: ParsedQueryFilters,
        allItems: List<ScreenshotEntity>,
        nowEpochSeconds: Long = System.currentTimeMillis() / 1000L
    ): List<ScoredScreenshot> {
        val catSet = filters.categories.map { it.lowercase() }.toSet()
        val kwTokens = filters.keywords.flatMap { tokenize(it) }.distinct()
        val minEpoch = filters.dateRangeDays?.let { nowEpochSeconds - it * 86_400L }

        return allItems.mapNotNull { item ->
            if (minEpoch != null && item.dateAddedSeconds > 0 && item.dateAddedSeconds < minEpoch) {
                return@mapNotNull null
            }
            val docLower = listOf(
                item.displayName, item.category, item.sourceApp, item.contentType,
                item.tags, item.searchKeywords, item.description, item.extractedInfo, item.ocrText
            ).joinToString(" ").lowercase()

            var score = 0.0
            if (catSet.isNotEmpty() && item.category.lowercase() in catSet) score += 0.45
            if (!filters.sourceApp.isNullOrBlank() && item.sourceApp.equals(filters.sourceApp, ignoreCase = true)) {
                score += 0.30
            }
            if (kwTokens.isNotEmpty()) {
                val hits = kwTokens.count { docLower.contains(it) }
                score += 0.65 * (hits.toDouble() / kwTokens.size)
            }
            if (filters.maxPrice != null || filters.minPrice != null) {
                val amt = amountRegex.find("${item.extractedInfo} ${item.ocrText}")?.value
                    ?.replace(Regex("""[^\d.]"""), "")?.toDoubleOrNull()
                if (amt != null) {
                    val withinMax = filters.maxPrice == null || amt <= filters.maxPrice
                    val withinMin = filters.minPrice == null || amt >= filters.minPrice
                    if (withinMax && withinMin) score += 0.35 else score -= 0.25
                }
            }
            if (score >= 0.22) ScoredScreenshot(item, score) else null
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
