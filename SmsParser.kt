package com.spendflow.app

object SmsParser {

    private val IGNORE_KEYWORDS = listOf(
        "otp", "one time password", "verification code", "credited",
        "received", "refund", "cashback", "is due", "bill generated",
        "statement generated", "minimum due", "offer", "win ", "apply now"
    )

    private val DEBIT_KEYWORDS = listOf(
        "debited", "spent", "paid", "sent", "withdrawn",
        "purchase", "deducted", "transferred", "dr.", "txn of", "payment of"
    )

    // Matches Rs. 1,250.50 | INR 480 | ₹6,420.00 | Rs 999
    private val AMOUNT_REGEX = Regex(
        """(?i)(?:rs\.?|inr|₹)\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)"""
    )

    // Extracts merchant from common Indian bank / UPI SMS patterns
    private val MERCHANT_PATTERNS = listOf(
        Regex("""(?i)(?:at|to|towards|for|on)\s+([A-Za-z0-9 &*._-]{2,36}?)(?:\s+(?:on|via|ref|utr|upi|using|from|avl|bal|not|if|\.|\||,))"""),
        Regex("""(?i)info:\s*(?:upi|pos|ecom|bil)?[/:\-\s]*([A-Za-z0-9 &._-]{2,32})"""),
        Regex("""(?i)vpa\s+([A-Za-z0-9._-]+@[A-Za-z]+)"""),
        Regex("""(?i)trf\s+to\s+([A-Za-z0-9 &._-]{2,30})""")
    )

    fun parse(
        smsId: String,
        sender: String,
        body: String,
        timestampMillis: Long
    ): SpendTransaction? {
        val cleanBody = body.replace("\\s+".toRegex(), " ").trim()
        val lower = cleanBody.lowercase()

        // Skip OTPs, promos, credits
        if (IGNORE_KEYWORDS.any { lower.contains(it) }) {
            // Allow if explicitly says debited even when "received" appears elsewhere
            if (!lower.contains("debited") && !lower.contains("spent")) {
                return null
            }
            if (lower.contains("otp") || lower.contains("verification code")) {
                return null
            }
        }

        // Must indicate a debit/spend
        if (DEBIT_KEYWORDS.none { lower.contains(it) }) {
            return null
        }

        val amountMatch = AMOUNT_REGEX.find(cleanBody) ?: return null
        val amount = amountMatch.groupValues[1].replace(",", "").toDoubleOrNull() ?: return null
        if (amount <= 0.0) return null

        val merchant = extractMerchant(cleanBody, sender)
        val paymentMethod = detectPaymentMethod(lower)
        val category = detectCategory("$merchant $cleanBody".lowercase())

        return SpendTransaction(
            smsId = smsId,
            timestampMillis = timestampMillis,
            amount = amount,
            merchant = merchant,
            category = category,
            paymentMethod = paymentMethod,
            sender = sender,
            rawSms = cleanBody
        )
    }

    private fun extractMerchant(body: String, sender: String): String {
        for (pattern in MERCHANT_PATTERNS) {
            val match = pattern.find(body)
            if (match != null) {
                val candidate = match.groupValues[1]
                    .trim()
                    .trimEnd('.', ',', '-', ':')
                if (candidate.length >= 2 && !candidate.all { it.isDigit() }) {
                    return candidate.take(36)
                }
            }
        }
        return sender.ifBlank { "Bank / UPI Spend" }
    }

    private fun detectPaymentMethod(lower: String): String = when {
        lower.contains("upi") || lower.contains("vpa") || lower.contains("gpay") ||
            lower.contains("phonepe") || lower.contains("paytm") -> "UPI"
        lower.contains("credit card") || lower.contains("cc ") || lower.contains("card xx") -> "Credit Card"
        lower.contains("debit card") || lower.contains("dc ") || lower.contains("atm") -> "Debit Card"
        lower.contains("imps") || lower.contains("neft") || lower.contains("rtgs") -> "NetBanking"
        else -> "Bank / Card"
    }

    fun detectCategory(text: String): String = when {
        containsAny(
            text,
            "swiggy", "zomato", "restaurant", "cafe", "coffee", "starbucks",
            "third wave", "mcdonald", "domino", "pizza", "biryani", "kfc",
            "burger", "bakery", "chai", "dining", "eats", "kitchen", "bar ", "pub "
        ) -> "Food"

        containsAny(
            text,
            "petrol", "fuel", "indianoil", "indian oil", "iocl", "hpcl",
            "hp petrol", "bharat petroleum", "bpcl", "shell", "nayara",
            "cng", "pump", "service station", "filling station"
        ) -> "Petrol"

        containsAny(
            text,
            "indigo", "air india", "akasa", "vistara", "spicejet", "flight",
            "airline", "airways", "makemytrip", "goibibo", "cleartrip",
            "ixigo", "easemytrip", "airport", "skyscanner"
        ) -> "Flights"

        containsAny(
            text,
            "blinkit", "zepto", "instamart", "bigbasket", "dmart", "d-mart",
            "reliance fresh", "supermarket", "grocery", "groceries", "jiomart",
            "nature's basket", "milk", "vegetables", "kirana"
        ) -> "Groceries"

        containsAny(
            text,
            "amazon", "flipkart", "myntra", "ajio", "nykaa", "uniqlo",
            "zara", "h&m", "decathlon", "croma", "reliance digital",
            "westside", "pantaloons", "tata cliq", "meesho", "mall"
        ) -> "Shopping"

        containsAny(
            text,
            "electricity", "tata power", "adani", "mseb", "mahavitaran",
            "bescom", "airtel", "jio", "vodafone", "vi ", "broadband",
            "recharge", "fastag", "gas", "mahanagar gas", "water bill",
            "insurance", "emi", "rent", "postpaid", "dth"
        ) -> "Bills"

        containsAny(
            text,
            "uber", "ola", "rapido", "metro", "irctc", "rail", "train",
            "hotel", "oyo", "airbnb", "taj ", "marriott", "resort", "toll",
            "redbus", "cab", "auto"
        ) -> "Travel"

        containsAny(
            text,
            "bookmyshow", "pvr", "inox", "cinepolis", "netflix", "spotify",
            "prime video", "hotstar", "youtube", "movie", "cinema", "concert"
        ) -> "Entertainment"

        containsAny(
            text,
            "pharmacy", "apollo", "1mg", "pharmeasy", "netmeds", "hospital",
            "clinic", "doctor", "medical", "diagnostic", "pathology", "lab", "medplus"
        ) -> "Health"

        else -> "Other"
    }

    private fun containsAny(text: String, vararg keywords: String): Boolean {
        return keywords.any { text.contains(it) }
    }
}
