package com.example.money.domain

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

object MoneyMath {
    val ZERO: BigDecimal = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP)
    val ONE_HUNDRED: BigDecimal = BigDecimal("100")
    private val TWELVE = BigDecimal("12")
    private val FIFTY_TWO = BigDecimal("52")

    fun newUuid(): String = UUID.randomUUID().toString()

    fun centsToBigDecimal(cents: Long): BigDecimal =
        BigDecimal.valueOf(cents, 2)

    fun bigDecimalToCents(amount: BigDecimal): Long =
        amount.movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact()

    fun parseDecimalOrNull(raw: String): BigDecimal? {
        val cleaned = raw.trim().replace(",", "")
        if (cleaned.isEmpty()) return null
        return runCatching {
            BigDecimal(cleaned).setScale(2, RoundingMode.HALF_UP)
        }.getOrNull()
    }

    fun parsePositiveDecimalOrNull(raw: String): BigDecimal? {
        val value = parseDecimalOrNull(raw) ?: return null
        return if (value > BigDecimal.ZERO) value else null
    }

    fun weeklyToMonthly(amount: BigDecimal): BigDecimal =
        amount.multiply(FIFTY_TWO).divide(TWELVE, 6, RoundingMode.HALF_UP)

    fun yearlyToMonthly(amount: BigDecimal): BigDecimal =
        amount.divide(TWELVE, 6, RoundingMode.HALF_UP)

    fun subscriptionMonthly(amount: BigDecimal, cycle: String): BigDecimal = when (cycle.lowercase(Locale.US)) {
        "weekly" -> weeklyToMonthly(amount)
        "yearly" -> yearlyToMonthly(amount)
        else -> amount.setScale(6, RoundingMode.HALF_UP)
    }

    fun subscriptionYearly(amount: BigDecimal, cycle: String): BigDecimal =
        subscriptionMonthly(amount, cycle).multiply(TWELVE).setScale(2, RoundingMode.HALF_UP)

    fun roundDisplay(amount: BigDecimal, decimals: Int = 2): BigDecimal =
        amount.setScale(decimals, RoundingMode.HALF_UP)
}

data class MoneyCurrencyInfo(
    val code: String,
    val symbol: String,
    val name: String
)

object MoneyCurrencies {
    val quickCodes = listOf("USD", "EUR", "GBP", "NGN")

    val all: List<MoneyCurrencyInfo> = listOf(
        MoneyCurrencyInfo("USD", "$", "US Dollar"),
        MoneyCurrencyInfo("EUR", "€", "Euro"),
        MoneyCurrencyInfo("GBP", "£", "British Pound"),
        MoneyCurrencyInfo("NGN", "₦", "Nigerian Naira"),
        MoneyCurrencyInfo("GHS", "GH₵", "Ghanaian Cedi"),
        MoneyCurrencyInfo("KES", "KSh", "Kenyan Shilling"),
        MoneyCurrencyInfo("ZAR", "R", "South African Rand"),
        MoneyCurrencyInfo("EGP", "E£", "Egyptian Pound"),
        MoneyCurrencyInfo("MAD", "MAD", "Moroccan Dirham"),
        MoneyCurrencyInfo("TZS", "TZS", "Tanzanian Shilling"),
        MoneyCurrencyInfo("UGX", "UGX", "Ugandan Shilling"),
        MoneyCurrencyInfo("XOF", "XOF", "West African CFA Franc"),
        MoneyCurrencyInfo("XAF", "XAF", "Central African CFA Franc"),
        MoneyCurrencyInfo("RWF", "RWF", "Rwandan Franc"),
        MoneyCurrencyInfo("ETB", "ETB", "Ethiopian Birr"),
        MoneyCurrencyInfo("AED", "AED", "UAE Dirham"),
        MoneyCurrencyInfo("SAR", "SAR", "Saudi Riyal"),
        MoneyCurrencyInfo("QAR", "QAR", "Qatari Riyal"),
        MoneyCurrencyInfo("KWD", "KWD", "Kuwaiti Dinar"),
        MoneyCurrencyInfo("ILS", "₪", "Israeli Shekel"),
        MoneyCurrencyInfo("TRY", "₺", "Turkish Lira"),
        MoneyCurrencyInfo("INR", "₹", "Indian Rupee"),
        MoneyCurrencyInfo("PKR", "Rs", "Pakistani Rupee"),
        MoneyCurrencyInfo("BDT", "৳", "Bangladeshi Taka"),
        MoneyCurrencyInfo("LKR", "LKR", "Sri Lankan Rupee"),
        MoneyCurrencyInfo("NPR", "NPR", "Nepalese Rupee"),
        MoneyCurrencyInfo("CNY", "¥", "Chinese Yuan"),
        MoneyCurrencyInfo("JPY", "¥", "Japanese Yen"),
        MoneyCurrencyInfo("KRW", "₩", "South Korean Won"),
        MoneyCurrencyInfo("HKD", "HK$", "Hong Kong Dollar"),
        MoneyCurrencyInfo("SGD", "S$", "Singapore Dollar"),
        MoneyCurrencyInfo("MYR", "MYR", "Malaysian Ringgit"),
        MoneyCurrencyInfo("THB", "฿", "Thai Baht"),
        MoneyCurrencyInfo("IDR", "IDR", "Indonesian Rupiah"),
        MoneyCurrencyInfo("PHP", "₱", "Philippine Peso"),
        MoneyCurrencyInfo("VND", "₫", "Vietnamese Dong"),
        MoneyCurrencyInfo("AUD", "A$", "Australian Dollar"),
        MoneyCurrencyInfo("NZD", "NZ$", "New Zealand Dollar"),
        MoneyCurrencyInfo("CAD", "C$", "Canadian Dollar"),
        MoneyCurrencyInfo("MXN", "MX$", "Mexican Peso"),
        MoneyCurrencyInfo("BRL", "R$", "Brazilian Real"),
        MoneyCurrencyInfo("ARS", "AR$", "Argentine Peso"),
        MoneyCurrencyInfo("CLP", "CL$", "Chilean Peso"),
        MoneyCurrencyInfo("COP", "CO$", "Colombian Peso"),
        MoneyCurrencyInfo("PEN", "PEN", "Peruvian Sol"),
        MoneyCurrencyInfo("CHF", "CHF", "Swiss Franc"),
        MoneyCurrencyInfo("SEK", "SEK", "Swedish Krona"),
        MoneyCurrencyInfo("NOK", "NOK", "Norwegian Krone"),
        MoneyCurrencyInfo("DKK", "DKK", "Danish Krone"),
        MoneyCurrencyInfo("PLN", "zł", "Polish Złoty"),
        MoneyCurrencyInfo("CZK", "Kč", "Czech Koruna"),
        MoneyCurrencyInfo("HUF", "HUF", "Hungarian Forint"),
        MoneyCurrencyInfo("RON", "RON", "Romanian Leu"),
        MoneyCurrencyInfo("UAH", "₴", "Ukrainian Hryvnia"),
        MoneyCurrencyInfo("RUB", "₽", "Russian Ruble")
    )

    private val byCode = all.associateBy { it.code }

    fun find(code: String): MoneyCurrencyInfo =
        byCode[code.uppercase(Locale.US)] ?: all.first()

    fun symbolFor(code: String): String = find(code).symbol

    /**
     * Replicates reference `fm(n, d)`:
     * symbol + optional space (if symbol.length > 1) + US-grouped magnitude.
     * Negative prefix `−` is applied only when [includeNegativeSign] is true.
     */
    fun format(
        amount: BigDecimal,
        currencyCode: String,
        decimals: Int = 2,
        includeNegativeSign: Boolean = true
    ): String {
        val sym = symbolFor(currencyCode)
        val absVal = amount.abs().setScale(decimals, RoundingMode.HALF_UP)
        val symbols = DecimalFormatSymbols(Locale.US)
        val pattern = if (decimals <= 0) "#,##0" else "#,##0." + "0".repeat(decimals)
        val formattedNumber = DecimalFormat(pattern, symbols).format(absVal)
        val space = if (sym.length > 1) " " else ""
        val sign = if (includeNegativeSign && amount < BigDecimal.ZERO) "−" else ""
        return "$sign$sym$space$formattedNumber"
    }
}

/**
 * Pure local-calendar YYYY-MM-DD and UTC ISO-8601 timestamp utilities compatible with API 24+.
 */
object MoneyDate {
    private val DATE_REGEX = Regex("""^\d{4}-\d{2}-\d{2}$""")

    fun todayIso(nowMillis: Long = System.currentTimeMillis(), timeZone: TimeZone = TimeZone.getDefault()): String {
        val cal = Calendar.getInstance(timeZone, Locale.US)
        cal.timeInMillis = nowMillis
        return formatCalendarDate(cal)
    }

    fun isoDaysAgo(daysAgo: Int, todayIso: String = todayIso()): String =
        addDays(todayIso, -daysAgo)

    fun addDays(dateIso: String, deltaDays: Int): String {
        val cal = parseToUtcMidnightCalendar(dateIso) ?: return dateIso
        cal.add(Calendar.DAY_OF_MONTH, deltaDays)
        return formatCalendarDate(cal)
    }

    fun addMonths(dateIso: String, deltaMonths: Int): String {
        val cal = parseToUtcMidnightCalendar(dateIso) ?: return dateIso
        cal.add(Calendar.MONTH, deltaMonths)
        return formatCalendarDate(cal)
    }

    fun addYears(dateIso: String, deltaYears: Int): String {
        val cal = parseToUtcMidnightCalendar(dateIso) ?: return dateIso
        cal.add(Calendar.YEAR, deltaYears)
        return formatCalendarDate(cal)
    }

    fun rollSubscriptionDueDate(nextDueOn: String, cycle: String, todayIso: String): String {
        if (!isValidIsoDate(nextDueOn)) return todayIso
        var candidate = nextDueOn
        var guard = 0
        while (candidate < todayIso && guard < 1000) {
            candidate = when (cycle.lowercase(Locale.US)) {
                "weekly" -> addDays(candidate, 7)
                "yearly" -> addYears(candidate, 1)
                else -> addMonths(candidate, 1)
            }
            guard++
        }
        return candidate
    }

    fun agoDays(dateIso: String, todayIso: String = todayIso()): Int {
        val target = parseToUtcMidnightCalendar(dateIso) ?: return 0
        val base = parseToUtcMidnightCalendar(todayIso) ?: return 0
        val diffMillis = base.timeInMillis - target.timeInMillis
        return kotlin.math.round(diffMillis / 86_400_000.0).toInt()
    }

    fun isValidIsoDate(raw: String): Boolean {
        if (!DATE_REGEX.matches(raw.trim())) return false
        return parseToUtcMidnightCalendar(raw.trim()) != null
    }

    fun formatDateHeader(dateIso: String, todayIso: String = todayIso()): String {
        val days = agoDays(dateIso, todayIso)
        return when (days) {
            0 -> "Today"
            1 -> "Yesterday"
            else -> formatMonthDay(dateIso)
        }
    }

    fun formatMonthDay(dateIso: String): String {
        val cal = parseToUtcMidnightCalendar(dateIso) ?: return dateIso
        val fmt = SimpleDateFormat("MMM d", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return fmt.format(cal.time)
    }

    fun formatDueLabel(nextDueOn: String, todayIso: String = todayIso()): String {
        val daysUntil = -agoDays(nextDueOn, todayIso)
        return when {
            daysUntil <= 0 -> "Due today"
            daysUntil == 1 -> "Tomorrow"
            daysUntil < 8 -> "In $daysUntil days"
            else -> formatMonthDay(nextDueOn)
        }
    }

    fun weekdayNarrow(dateIso: String): String {
        val cal = parseToUtcMidnightCalendar(dateIso) ?: return ""
        return when (cal.get(Calendar.DAY_OF_WEEK)) {
            Calendar.SUNDAY -> "S"
            Calendar.MONDAY -> "M"
            Calendar.TUESDAY -> "T"
            Calendar.WEDNESDAY -> "W"
            Calendar.THURSDAY -> "T"
            Calendar.FRIDAY -> "F"
            Calendar.SATURDAY -> "S"
            else -> ""
        }
    }

    fun monthNarrow(yearMonth: String): String {
        val cal = parseToUtcMidnightCalendar("$yearMonth-01") ?: return ""
        return when (cal.get(Calendar.MONTH)) {
            Calendar.JANUARY -> "J"
            Calendar.FEBRUARY -> "F"
            Calendar.MARCH -> "M"
            Calendar.APRIL -> "A"
            Calendar.MAY -> "M"
            Calendar.JUNE -> "J"
            Calendar.JULY -> "J"
            Calendar.AUGUST -> "A"
            Calendar.SEPTEMBER -> "S"
            Calendar.OCTOBER -> "O"
            Calendar.NOVEMBER -> "N"
            Calendar.DECEMBER -> "D"
            else -> ""
        }
    }

    fun lastTwelveMonthsPrefixes(todayIso: String = todayIso()): List<String> {
        val cal = parseToUtcMidnightCalendar(todayIso.take(7) + "-01") ?: return emptyList()
        val result = ArrayList<String>(12)
        cal.add(Calendar.MONTH, -11)
        repeat(12) {
            result.add(formatCalendarDate(cal).take(7))
            cal.add(Calendar.MONTH, 1)
        }
        return result
    }

    fun nowUtcIso(nowMillis: Long = System.currentTimeMillis()): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return fmt.format(java.util.Date(nowMillis))
    }

    /**
     * Parses ISO-8601 UTC / offset timestamps (e.g. `2026-12-17T02:11:39.123456+00:00`,
     * `2026-12-17T02:11:39Z`, or `2026-12-17`) to UTC epoch milliseconds on API 24+.
     */
    fun parseUtcIsoToMillis(raw: String?): Long? {
        val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (DATE_REGEX.matches(trimmed)) {
            return parseToUtcMidnightCalendar(trimmed)?.timeInMillis
        }
        val match = ISO_TIMESTAMP_REGEX.matchEntire(trimmed) ?: return null
        val year = match.groupValues[1].toIntOrNull() ?: return null
        val month = match.groupValues[2].toIntOrNull() ?: return null
        val day = match.groupValues[3].toIntOrNull() ?: return null
        val hour = match.groupValues[4].toIntOrNull() ?: return null
        val minute = match.groupValues[5].toIntOrNull() ?: return null
        val second = match.groupValues[6].toIntOrNull() ?: return null
        val fractionRaw = match.groupValues[7]
        val millis = if (fractionRaw.isEmpty()) {
            0
        } else {
            fractionRaw.padEnd(3, '0').take(3).toIntOrNull() ?: 0
        }
        val zoneRaw = match.groupValues[8]
        val offsetMillis: Long = when {
            zoneRaw.equals("Z", ignoreCase = true) || zoneRaw.isEmpty() -> 0L
            else -> {
                val sign = if (zoneRaw.startsWith("-")) -1L else 1L
                val digits = zoneRaw.substring(1).replace(":", "")
                val offsetHours = digits.take(2).toIntOrNull() ?: return null
                val offsetMins = if (digits.length >= 4) digits.substring(2, 4).toIntOrNull() ?: 0 else 0
                sign * ((offsetHours * 60L + offsetMins) * 60_000L)
            }
        }
        if (month !in 1..12 || day !in 1..31 || hour !in 0..23 || minute !in 0..59 || second !in 0..59) {
            return null
        }
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"), Locale.US).apply {
            isLenient = false
            clear()
            set(year, month - 1, day, hour, minute, second)
            set(Calendar.MILLISECOND, millis)
            runCatching { timeInMillis }.getOrElse { return null }
        }
        return cal.timeInMillis - offsetMillis
    }

    /**
     * Chronologically compares two UTC ISO-8601 timestamps (returns <0, 0, >0).
     */
    fun compareUtcIso(a: String?, b: String?): Int {
        val msA = parseUtcIsoToMillis(a)
        val msB = parseUtcIsoToMillis(b)
        return when {
            msA != null && msB != null -> msA.compareTo(msB)
            msA != null -> 1
            msB != null -> -1
            else -> (a.orEmpty()).compareTo(b.orEmpty())
        }
    }

    private val ISO_TIMESTAMP_REGEX = Regex(
        """^(\d{4})-(\d{2})-(\d{2})[T ](\d{2}):(\d{2}):(\d{2})(?:\.(\d{1,9}))?(Z|[+-]\d{2}:?\d{2})?$""",
        RegexOption.IGNORE_CASE
    )

    private fun parseToUtcMidnightCalendar(dateIso: String): Calendar? {
        if (!DATE_REGEX.matches(dateIso)) return null
        val parts = dateIso.split("-")
        val y = parts[0].toIntOrNull() ?: return null
        val m = parts[1].toIntOrNull() ?: return null
        val d = parts[2].toIntOrNull() ?: return null
        if (m !in 1..12 || d !in 1..31) return null
        return Calendar.getInstance(TimeZone.getTimeZone("UTC"), Locale.US).apply {
            isLenient = false
            clear()
            set(y, m - 1, d, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
            // Triggers validation on lenient=false
            runCatching { timeInMillis }.getOrElse { return null }
        }
    }

    private fun formatCalendarDate(cal: Calendar): String {
        val y = cal.get(Calendar.YEAR)
        val m = cal.get(Calendar.MONTH) + 1
        val d = cal.get(Calendar.DAY_OF_MONTH)
        return String.format(Locale.US, "%04d-%02d-%02d", y, m, d)
    }
}
