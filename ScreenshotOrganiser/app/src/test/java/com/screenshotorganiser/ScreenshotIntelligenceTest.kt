package com.screenshotorganiser

import com.screenshotorganiser.ai.DuplicateDetector
import com.screenshotorganiser.ai.ScreenshotIntelligence
import com.screenshotorganiser.data.ScreenshotEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenshotIntelligenceTest {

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
    fun duplicateDetectorGroupsExactAndSimilar() {
        val a = ScreenshotEntity("u1", "a.png", 1, null, 100, 100, sha256 = "deadbeef", pHash = 0b10101010L)
        val b = ScreenshotEntity("u2", "b.png", 2, null, 100, 100, sha256 = "deadbeef", pHash = 0b10101010L)
        val c = ScreenshotEntity("u3", "c.png", 3, null, 100, 100, sha256 = "1111", pHash = 0b11110000L)
        val d = ScreenshotEntity("u4", "d.png", 4, null, 100, 100, sha256 = "2222", pHash = 0b11110011L) // 2 bits diff

        assertEquals(2, DuplicateDetector.hammingDistance(c.pHash!!, d.pHash!!))
        val groups = DuplicateDetector.findDuplicateGroups(listOf(a, b, c, d))
        assertEquals(2, groups.size)
        assertEquals("Exact duplicate", groups[0].reason)
        assertEquals("Visually similar", groups[1].reason)
    }
}

