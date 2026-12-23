package com.screenshotorganiser

import com.screenshotorganiser.ai.ParsedQueryFilters
import com.screenshotorganiser.ai.ScreenshotIntelligence
import com.screenshotorganiser.data.ImageTypeClassifier
import com.screenshotorganiser.data.ScreenshotEntity
import com.screenshotorganiser.data.ScreenshotScanner
import com.screenshotorganiser.update.AppUpdater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenshotIntelligenceTest {

    @Test
    fun separatesCategorySourceAppAndContentType() {
        // Example 1: Amazon laptop product
        val amazon = ScreenshotIntelligence.analyze(
            "Amazon Prime Delivery ProBook Laptop 16GB RAM 512GB SSD Price ₹54,999 Add to Cart",
            "Screenshot_amazon.png"
        )
        assertEquals("Shopping", amazon.category)
        assertEquals("Amazon", amazon.sourceApp)
        assertEquals("Product Listing", amazon.contentType)

        // Example 2: Educational infographic on Instagram (must NOT be Social Media)
        val eduIg = ScreenshotIntelligence.analyze(
            "Instagram Liked by 1,240 View all comments Python Data Structures Cheat Sheet Study Notes Exam Concept Explained",
            "Screenshot_ig_edu.png"
        )
        assertEquals("Education", eduIg.category)
        assertEquals("Instagram", eduIg.sourceApp)
        assertEquals("Educational Post", eduIg.contentType)

        // Example 3: Shopping advertisement on Instagram (must NOT be Social Media)
        val adIg = ScreenshotIntelligence.analyze(
            "Instagram Sponsored Limited Offer 50% off Wireless Earbuds ₹1,299 Shop Now",
            "Screenshot_ig_ad.png"
        )
        assertEquals("Shopping", adIg.category)
        assertEquals("Instagram", adIg.sourceApp)
        assertEquals("Advertisement", adIg.contentType)

        // Example 4: Little or no text -> Uncategorised + needsReview
        val empty = ScreenshotIntelligence.analyze("", "Screenshot_blank.png")
        assertEquals("Uncategorised", empty.category)
        assertTrue(empty.needsReview)
    }

    @Test
    fun structuredGeminiFiltersRankLocalScreenshots() {
        val now = 1_700_000_000L
        val blueLaptop = ScreenshotEntity(
            uri = "u_laptop",
            displayName = "shot1.png",
            dateAddedSeconds = now - 86_400L,
            relativePath = null,
            width = 1080,
            height = 2400,
            category = "Shopping",
            sourceApp = "Amazon",
            extractedInfo = "Amount: ₹54,999",
            searchKeywords = "blue laptop, ultrabook, electronics"
        )
        val oldPayment = ScreenshotEntity(
            uri = "u_pay",
            displayName = "shot2.png",
            dateAddedSeconds = now - 86_400L * 40,
            relativePath = null,
            width = 1080,
            height = 2400,
            category = "Payments",
            extractedInfo = "Amount: ₹2,500"
        )
        val filters = ParsedQueryFilters(
            categories = listOf("Shopping"),
            keywords = listOf("blue", "laptop"),
            sourceApp = "Amazon",
            maxPrice = 60_000.0,
            minPrice = null,
            dateRangeDays = 7
        )
        val ranked = ScreenshotIntelligence.applyStructuredFilters(filters, listOf(blueLaptop, oldPayment), nowEpochSeconds = now)
        assertEquals(1, ranked.size)
        assertEquals("u_laptop", ranked.first().item.uri)
    }

    @Test
    fun classifiesPaymentAndExtractsEntities() {
        val ocr = """
            Payment Successful
            Paid to Rahul
            Amount: ₹2,500
            Transaction Date: 21 December 2026
            Transaction ID: ABC123456
        """.trimIndent()

        val result = ScreenshotIntelligence.analyze(ocr, "Screenshot_20261221.png")
        assertEquals("Payments", result.category)
        assertTrue(result.extractedInfo.contains("₹2,500"))
        assertTrue(result.extractedInfo.contains("21 December 2026"))
        assertTrue(result.extractedInfo.contains("ABC123456"))
    }

    @Test
    fun classifiesProgrammingAndDetectsError() {
        val ocr = "Traceback (most recent call last):\nFile main.py, line 12\nIndentationError: unexpected indent"
        val result = ScreenshotIntelligence.analyze(ocr, "Screenshot_code.png")
        assertEquals("Programming", result.category)
        assertTrue(result.extractedInfo.contains("IndentationError"))
    }

    @Test
    fun hybridSearchRanksSemanticMatchesFirst() {
        val payment = ScreenshotEntity(
            uri = "content://1",
            displayName = "Screenshot_1.png",
            dateAddedSeconds = 100L,
            relativePath = "Pictures/Screenshots/",
            width = 1080,
            height = 2400,
            ocrText = "UPI Payment Successful to Rahul ₹2,500",
            category = "Payments",
            tags = "Upi, Payment"
        )
        val laptop = ScreenshotEntity(
            uri = "content://2",
            displayName = "Screenshot_2.png",
            dateAddedSeconds = 200L,
            relativePath = "Pictures/Screenshots/",
            width = 1080,
            height = 2400,
            ocrText = "Amazon Deal: ThinkPad Laptop 16GB RAM 512GB SSD Price ₹54,999",
            category = "Shopping",
            tags = "Amazon, Laptop, Price"
        )
        val train = ScreenshotEntity(
            uri = "content://3",
            displayName = "Screenshot_3.png",
            dateAddedSeconds = 300L,
            relativePath = "Pictures/Screenshots/",
            width = 1080,
            height = 2400,
            ocrText = "IRCTC e-Ticket PNR 4521890312 New Delhi Rajdhani Express",
            category = "Travel",
            tags = "Irctc, Train, Pnr"
        )
        val all = listOf(payment, laptop, train)

        val payRes = ScreenshotIntelligence.hybridSearch("my ₹2,500 payment to Rahul", all, emptySet())
        assertEquals("content://1", payRes.first().item.uri)

        val shopRes = ScreenshotIntelligence.hybridSearch("laptop under ₹60,000", all, emptySet())
        assertEquals("content://2", shopRes.first().item.uri)

        val travelRes = ScreenshotIntelligence.hybridSearch("train ticket to Delhi", all, emptySet())
        assertEquals("content://3", travelRes.first().item.uri)
    }

    @Test
    fun imageTypeClassifierSeparatesGallerySourcesWithoutGuessing() {
        assertEquals("Screenshot", ImageTypeClassifier.classify("Pictures/Screenshots/", "Screenshot_20261221.png"))
        assertEquals(
            "WhatsApp Screenshot",
            ImageTypeClassifier.classify("Pictures/Screenshots/", "Screenshot_whatsapp_chat.png", sourceApp = "WhatsApp")
        )
        assertEquals(
            "WhatsApp Image",
            ImageTypeClassifier.classify("Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images/", "IMG-20261212-WA0004.jpg")
        )
        assertEquals("Instagram Image", ImageTypeClassifier.classify("Pictures/Instagram/", "IMG_20261210.jpg"))
        assertEquals("Telegram Image", ImageTypeClassifier.classify("Pictures/Telegram/", "photo_1.jpg"))
        assertEquals("Downloaded Image", ImageTypeClassifier.classify("Download/", "brochure.png"))
        assertEquals("Camera Photo", ImageTypeClassifier.classify("DCIM/Camera/", "PXL_20261212_101010.jpg"))
        assertEquals("Camera Photo", ImageTypeClassifier.classify("Pictures/", "IMG_20261222_145859_1.jpg"))
        assertEquals("Document Image", ImageTypeClassifier.classify("Pictures/CamScanner/", "scan_01.jpg"))
        assertEquals("Other Image", ImageTypeClassifier.classify("Pictures/Misc/", "random_image.jpg"))

        // Only actual screenshots may ever be uploaded to Gemini Cloud
        assertEquals(setOf("Screenshot", "WhatsApp Screenshot"), ImageTypeClassifier.CLOUD_ELIGIBLE_TYPES)
    }

    @Test
    fun imageDateAndStorageHelpersUseReliableTimestampsOnly() {
        val taken = 1_797_033_600_000L // Dec 2026 in millis
        val modified = 1_796_000_000L
        val added = 1_795_000_000L

        assertEquals(taken, ImageTypeClassifier.resolveCaptureTimestampMillis(taken, modified, added))
        assertEquals(modified * 1000L, ImageTypeClassifier.resolveCaptureTimestampMillis(0L, modified, added))
        assertEquals(added * 1000L, ImageTypeClassifier.resolveCaptureTimestampMillis(0L, 0L, added))
        assertEquals(0L, ImageTypeClassifier.resolveCaptureTimestampMillis(0L, 0L, 0L))

        assertEquals("Date unavailable", ImageTypeClassifier.formatCaptureDate(0L, 0L))
        assertTrue(ImageTypeClassifier.formatCaptureDate(taken).contains("2026"))
        assertEquals("2.5 MB", ImageTypeClassifier.formatStorageSize((2.5 * 1024 * 1024).toLong()))
        assertEquals("0 KB", ImageTypeClassifier.formatStorageSize(0L))
    }

    @Test
    fun defaultScanScopeIncludesOnlyScreenshotsUntilOtherFoldersEnabled() {
        assertTrue(ScreenshotScanner.isScreenshotEntry("Pictures/Screenshots/", "Screenshot_20261221.png", "Screenshots"))
        assertTrue(ScreenshotScanner.isScreenshotEntry("DCIM/Screenshots/", "screen_01.png", "Screenshots"))
        assertFalse(ScreenshotScanner.isScreenshotEntry("DCIM/Camera/", "PXL_20261222_101010.jpg", "Camera"))
        assertFalse(ScreenshotScanner.isScreenshotEntry("Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images/", "IMG-20261212-WA0001.jpg", "WhatsApp Images"))
        assertFalse(ScreenshotScanner.isScreenshotEntry("Pictures/Instagram/", "IMG_1234.jpg", "Instagram"))

        // Camera photos saved to either DCIM/Camera/ or AOSP Pictures/IMG_* unify under Camera album
        val dcimCam = ScreenshotScanner.resolveAlbum("DCIM/Camera/", "PXL_20261215_093000.jpg", "11", "Camera")
        val aospCam = ScreenshotScanner.resolveAlbum("Pictures/", "IMG_20261223_113922.jpg", "22", "Pictures")
        assertEquals(ScreenshotScanner.ALBUM_CAMERA, dcimCam.first)
        assertEquals(ScreenshotScanner.ALBUM_CAMERA, aospCam.first)
        assertEquals("Camera", aospCam.second)
    }

    @Test
    fun updaterEnforcesHttpsTrustedGitHubHostsAndSemver() {
        assertTrue(AppUpdater.isAllowedApkUrl("https://github.com/amansharma2005/ScreenSnapy/releases/download/v0.6.0/ScreenSnapy-v0.6.0.apk"))
        assertTrue(AppUpdater.isAllowedApkUrl("https://objects.githubusercontent.com/github-production-release-asset/12345.apk"))
        assertFalse(AppUpdater.isAllowedApkUrl("http://github.com/amansharma2005/ScreenSnapy/releases/download/v0.6.0/app.apk"))
        assertFalse(AppUpdater.isAllowedApkUrl("https://evil.example.com/ScreenSnapy.apk"))
        assertTrue(AppUpdater.isNewerVersion("v0.6.0", "0.5.0"))
        assertFalse(AppUpdater.isNewerVersion("v0.5.0", "0.5.0"))
    }
}

