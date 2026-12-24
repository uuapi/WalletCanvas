package com.uuapi.walletcanvas.core.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CardLibraryTest {
    private fun item(
        source: String = CardLibrary.SOURCE_CARDENTIFY,
        id: String = "1",
        title: String = "Test Card",
        issuer: String = "Bank",
        brand: String = "VISA",
        cardType: String = "Debit",
        country: String = "US",
        bin: String = "411111",
    ) = CardLibrary.LibraryItem(
        source = source, id = id, title = title, issuer = issuer, brand = brand,
        cardType = cardType, country = country, bin = bin,
        thumbUrl = "https://example.invalid/t.png",
        imageUrl = "https://example.invalid/i.png",
        pageUrl = "https://example.invalid/",
    )

    @Test
    fun blankQueryKeepsEverything() {
        val items = listOf(item(), item(id = "2", title = "Other"))
        assertEquals(items, CardLibrary.filterItems(items, "   "))
    }

    @Test
    fun filterMatchesTitleIssuerBrandTypeCountryAndBin() {
        val items = listOf(
            item(id = "1", title = "Visa Infinite", issuer = "China Merchants Bank", brand = "VISA", country = "CN", bin = "411111"),
            item(id = "2", title = "Bybit Card", issuer = "Bybit", brand = "Mastercard", cardType = "Prepaid", country = "AU", bin = "539900"),
        )
        assertEquals(listOf("1"), CardLibrary.filterItems(items, "merchants").map { it.id })
        assertEquals(listOf("1"), CardLibrary.filterItems(items, "visa").map { it.id })
        assertEquals(listOf("2"), CardLibrary.filterItems(items, "prepaid").map { it.id })
        assertEquals(listOf("2"), CardLibrary.filterItems(items, "539900").map { it.id })
        assertEquals(listOf("2"), CardLibrary.filterItems(items, "au").map { it.id })
        assertTrue(CardLibrary.filterItems(items, "nothing").isEmpty())
    }

    @Test
    fun libraryFilenameIsStableAndSourceScoped() {
        val cardentify = item(source = CardLibrary.SOURCE_CARDENTIFY, id = "696")
        val cardart = item(source = CardLibrary.SOURCE_CARDART, id = "DrFjtzLtyJ")
        assertEquals("cardentify_696.img", cardentify.filename)
        assertEquals("cardart_DrFjtzLtyJ.img", cardart.filename)
    }
}
