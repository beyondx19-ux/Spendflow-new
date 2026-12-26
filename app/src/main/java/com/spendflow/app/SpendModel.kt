package com.spendflow.app

import androidx.compose.ui.graphics.Color
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class SpendTransaction(
    val id: Long = 0L,
    val smsId: String,
    val timestampMillis: Long,
    val amount: Double,
    val merchant: String,
    val category: String,
    val paymentMethod: String,
    val sender: String,
    val rawSms: String
) {
    val localDate: LocalDate
        get() = Instant.ofEpochMilli(timestampMillis)
            .atZone(ZoneId.systemDefault())
            .toLocalDate()
}

enum class PeriodMode(val label: String) {
    DAY("Day"),
    MONTH("Month"),
    YEAR("Year"),
    CUSTOM("Custom"),
    ALL("All")
}

object SpendCategories {
    val DEFAULT_LIST = listOf(
        "Food",
        "Petrol",
        "Flights",
        "Groceries",
        "Shopping",
        "Bills",
        "Travel",
        "Entertainment",
        "Health",
        "Other"
    )

    fun colorFor(category: String): Color = when (category.lowercase()) {
        "food" -> Color(0xFFF97316)
        "petrol" -> Color(0xFFEF4444)
        "flights" -> Color(0xFF0EA5E9)
        "groceries" -> Color(0xFF10B981)
        "shopping" -> Color(0xFF8B5CF6)
        "bills" -> Color(0xFF6366F1)
        "travel" -> Color(0xFF14B8A6)
        "entertainment" -> Color(0xFFEC4899)
        "health" -> Color(0xFF06B6D4)
        else -> Color(0xFF64748B)
    }
}
