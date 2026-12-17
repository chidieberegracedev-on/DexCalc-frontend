package com.example.money

import com.example.money.data.db.MoneyAccountEntity
import com.example.money.data.db.MoneyCategoryEntity
import com.example.money.data.db.MoneyGoalContributionEntity
import com.example.money.data.db.MoneyGoalEntity
import com.example.money.data.db.MoneyProfileEntity
import com.example.money.data.db.MoneySubscriptionEntity
import com.example.money.data.db.MoneyTransactionEntity
import com.example.money.domain.MoneyCalculations
import com.example.money.domain.MoneyCurrencies
import com.example.money.domain.MoneyDate
import com.example.money.domain.MoneyMath
import com.example.money.domain.MoneyReportPeriod
import com.example.money.export.MoneyExporter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.math.RoundingMode

class MoneyGoldenCalculationsTest {

    private val userId = "golden_user"
    private val todayIso = "2026-12-17"
    private val nowIso = "2026-12-17T10:00:00Z"

    private val categories = listOf(
        MoneyCategoryEntity("food", userId, "Food", "food", "expense", null, nowIso, nowIso),
        MoneyCategoryEntity("trn", userId, "Transport", "car", "expense", null, nowIso, nowIso),
        MoneyCategoryEntity("bil", userId, "Bills", "bolt", "expense", null, nowIso, nowIso),
        MoneyCategoryEntity("shp", userId, "Shopping", "bag", "expense", null, nowIso, nowIso),
        MoneyCategoryEntity("hlt", userId, "Health", "heart", "expense", null, nowIso, nowIso),
        MoneyCategoryEntity("fun", userId, "Fun", "star", "expense", null, nowIso, nowIso),
        MoneyCategoryEntity("sal", userId, "Salary", "case", "income", null, nowIso, nowIso),
        MoneyCategoryEntity("biz", userId, "Business", "coin", "income", null, nowIso, nowIso),
        MoneyCategoryEntity("gft", userId, "Gifts", "gift", "income", null, nowIso, nowIso)
    )

    private val accounts = listOf(
        MoneyAccountEntity("a1", userId, "Cash", "cash", "coin", 400_00L, 0, nowIso, nowIso),
        MoneyAccountEntity("a2", userId, "Main bank", "bank", "bank", 1800_00L, 1, nowIso, nowIso),
        MoneyAccountEntity("a3", userId, "Savings", "savings", "piggy", 3200_00L, 2, nowIso, nowIso),
        MoneyAccountEntity("a4", userId, "Mobile money", "mobile_money", "phone", 250_00L, 3, nowIso, nowIso)
    )

    private val transactions: List<MoneyTransactionEntity> by lazy {
        data class Spec(val daysAgo: Int, val kind: String, val cat: String, val amt: String, val note: String)
        val specs = listOf(
            Spec(23, "income", "sal", "4200.00", "November payroll"),
            Spec(9, "income", "biz", "640.00", "Logo project"),
            Spec(4, "income", "gft", "100.00", "Birthday"),
            Spec(0, "expense", "food", "18.40", "Lunch"),
            Spec(0, "expense", "trn", "12.00", "Ride home"),
            Spec(1, "expense", "food", "64.20", "Groceries"),
            Spec(2, "expense", "bil", "120.00", "Electricity"),
            Spec(3, "expense", "shp", "86.99", "Sneakers"),
            Spec(4, "expense", "fun", "24.00", "Cinema"),
            Spec(6, "expense", "hlt", "45.00", "Pharmacy"),
            Spec(7, "expense", "food", "52.10", "Groceries"),
            Spec(8, "expense", "trn", "40.00", "Fuel"),
            Spec(10, "expense", "bil", "65.00", "Internet"),
            Spec(12, "expense", "shp", "129.50", "Desk lamp"),
            Spec(14, "expense", "fun", "38.00", "Games"),
            Spec(15, "expense", "food", "31.75", "Dinner out"),
            Spec(22, "expense", "bil", "900.00", "Rent")
        )
        specs.mapIndexed { idx, s ->
            val accId = when {
                s.kind == "income" -> "a2"
                s.cat == "food" || s.cat == "trn" -> "a1"
                else -> "a2"
            }
            MoneyTransactionEntity(
                id = "tx_${idx + 1}",
                userId = userId,
                accountId = accId,
                categoryId = s.cat,
                kind = s.kind,
                amountCents = MoneyMath.bigDecimalToCents(BigDecimal(s.amt)),
                occurredOn = MoneyDate.isoDaysAgo(s.daysAgo, todayIso),
                note = s.note,
                createdAt = nowIso,
                updatedAt = nowIso
            )
        }
    }

    private val goals = listOf(
        MoneyGoalEntity("g1", userId, "Vacation", "Lisbon, June", "plane", 2500_00L, null, nowIso, nowIso),
        MoneyGoalEntity("g2", userId, "Emergency fund", "3 months of costs", "bank", 5000_00L, null, nowIso, nowIso),
        MoneyGoalEntity("g3", userId, "New laptop", "", "phone", 1200_00L, null, nowIso, nowIso)
    )

    private val contributions = listOf(
        MoneyGoalContributionEntity("c1", userId, "g1", null, 1850_00L, todayIso, "manual", nowIso, nowIso),
        MoneyGoalContributionEntity("c2", userId, "g2", null, 3100_00L, todayIso, "manual", nowIso, nowIso),
        MoneyGoalContributionEntity("c3", userId, "g3", null, 1200_00L, todayIso, "manual", nowIso, nowIso)
    )

    private val subscriptions = listOf(
        MoneySubscriptionEntity(
            "s1", userId, "Netflix", 15_49L, "monthly",
            MoneyDate.addDays(todayIso, 4), MoneyDate.isoDaysAgo(3, todayIso),
            "active", null, null, null, nowIso, nowIso
        ),
        MoneySubscriptionEntity(
            "s2", userId, "Spotify", 10_99L, "monthly",
            MoneyDate.addDays(todayIso, 9), MoneyDate.isoDaysAgo(5, todayIso),
            "active", null, null, null, nowIso, nowIso
        ),
        MoneySubscriptionEntity(
            "s3", userId, "YouTube Premium", 13_99L, "monthly",
            MoneyDate.addDays(todayIso, 12), MoneyDate.isoDaysAgo(47, todayIso),
            "active", null, null, null, nowIso, nowIso
        ),
        MoneySubscriptionEntity(
            "s4", userId, "Disney+", 7_99L, "monthly",
            MoneyDate.addDays(todayIso, 18), MoneyDate.isoDaysAgo(62, todayIso),
            "active", null, null, null, nowIso, nowIso
        ),
        MoneySubscriptionEntity(
            "s5", userId, "Cloud storage", 2_99L, "monthly",
            MoneyDate.addDays(todayIso, 2), MoneyDate.isoDaysAgo(1, todayIso),
            "active", null, null, null, nowIso, nowIso
        )
    )

    @Test
    fun goldenSection9_overviewAndAccountsMatchReferenceExactly() {
        val profile = MoneyProfileEntity(
            userId = userId,
            currencyCode = "USD",
            monthlyBudgetCents = 2000_00L,
            createdAt = nowIso,
            updatedAt = nowIso
        )
        val overview = MoneyCalculations.computeOverviewSummary(
            profile = profile,
            accounts = accounts,
            categories = categories,
            transactions = transactions,
            goals = goals,
            goalContributions = contributions,
            subscriptions = subscriptions,
            todayIso = todayIso
        )

        assertEquals(BigDecimal("4940.00"), overview.income30d)
        assertEquals(BigDecimal("1626.94"), overview.spent30d)
        assertEquals(BigDecimal("3313.06"), overview.net30d)
        assertEquals(BigDecimal("8963.06"), overview.totalBalance)
        assertEquals(BigDecimal("263.76"), overview.flaggedSubsYearlySavings)

        val accountBalances = MoneyCalculations.computeAccountSummaries(accounts, transactions)
            .associate { it.account.name to it.balance }
        assertEquals(BigDecimal("181.55"), accountBalances["Cash"])
        assertEquals(BigDecimal("5331.51"), accountBalances["Main bank"])
        assertEquals(BigDecimal("3200.00"), accountBalances["Savings"])
        assertEquals(BigDecimal("250.00"), accountBalances["Mobile money"])

        // Top 3 expense categories: Bills 1085.00 (67%), Shopping 216.49 (13%), Food 166.45 (10%)
        val top3 = overview.categoryBreakdown30d.take(3)
        assertEquals("Bills", top3[0].categoryName)
        assertEquals(BigDecimal("1085.00"), top3[0].amount)
        assertEquals(67, top3[0].percent)

        assertEquals("Shopping", top3[1].categoryName)
        assertEquals(BigDecimal("216.49"), top3[1].amount)
        assertEquals(13, top3[1].percent)

        assertEquals("Food", top3[2].categoryName)
        assertEquals(BigDecimal("166.45"), top3[2].amount)
        assertEquals(10, top3[2].percent)
    }

    @Test
    fun goldenSection9_monthBucketsAndRealYearBuckets() {
        val monthReport = MoneyCalculations.computeReportSummary(
            period = MoneyReportPeriod.MONTH,
            customStart = todayIso,
            customEnd = todayIso,
            transactions = transactions,
            categories = categories,
            todayIso = todayIso
        )
        assertEquals(5, monthReport.buckets.size)
        assertEquals(listOf("W1", "W2", "W3", "W4", "W5"), monthReport.buckets.map { it.label })

        fun assertBucket(index: Int, expectedIncome: String, expectedSpent: String) {
            assertEquals(BigDecimal(expectedIncome), monthReport.buckets[index].income.setScale(2, RoundingMode.HALF_UP))
            assertEquals(BigDecimal(expectedSpent), monthReport.buckets[index].spent.setScale(2, RoundingMode.HALF_UP))
        }
        assertBucket(0, "0.00", "0.00")
        assertBucket(1, "4200.00", "900.00")
        assertBucket(2, "0.00", "199.25")
        assertBucket(3, "640.00", "202.10")
        assertBucket(4, "100.00", "325.59")

        // Year report uses 12 real calendar months with no synthetic historical fill
        val yearReport = MoneyCalculations.computeReportSummary(
            period = MoneyReportPeriod.YEAR,
            customStart = todayIso,
            customEnd = todayIso,
            transactions = transactions,
            categories = categories,
            todayIso = todayIso
        )
        assertEquals(12, yearReport.buckets.size)
        assertEquals(BigDecimal("4940.00"), yearReport.income)
        assertEquals(BigDecimal("1626.94"), yearReport.spent)
    }

    @Test
    fun goldenSection9_subscriptionsAndGoalsMatchReference() {
        val subSummaries = MoneyCalculations.computeSubscriptionSummaries(subscriptions, todayIso)
        val perMonth = subSummaries.fold(BigDecimal.ZERO) { acc, s -> acc + s.monthlyCost }
            .setScale(2, RoundingMode.HALF_UP)
        val perYear = subSummaries.fold(BigDecimal.ZERO) { acc, s -> acc + s.yearlyCost }
            .setScale(2, RoundingMode.HALF_UP)
        val flagged = subSummaries.filter { it.isFlagged }
        val flaggedYearly = flagged.fold(BigDecimal.ZERO) { acc, s -> acc + s.yearlyCost }
            .setScale(2, RoundingMode.HALF_UP)

        assertEquals(BigDecimal("51.45"), perMonth)
        assertEquals(BigDecimal("617.40"), perYear)
        assertEquals(BigDecimal("263.76"), flaggedYearly)
        assertEquals(listOf("YouTube Premium", "Disney+"), flagged.map { it.subscription.name })

        val goalSummaries = MoneyCalculations.computeGoalSummaries(goals, contributions, todayIso)
        val totalSaved = goalSummaries.fold(BigDecimal.ZERO) { acc, g -> acc + g.savedAmount }
        val completedCount = goalSummaries.count { it.isCompleted }
        assertEquals(BigDecimal("6150.00"), totalSaved)
        assertEquals(1, completedCount)
        assertEquals(3, goalSummaries.size)
    }

    @Test
    fun keypadInputValidation_andDueDateRoll_andCsvEscaping() {
        // Empty -> '.' -> '0.'
        var amt = ""
        amt = MoneyCalculations.applyKeypadKey(amt, ".")
        assertEquals("0.", amt)
        amt = MoneyCalculations.applyKeypadKey(amt, "5")
        assertEquals("0.5", amt)
        amt = MoneyCalculations.applyKeypadKey(amt, "9")
        assertEquals("0.59", amt)
        // Third decimal rejected
        amt = MoneyCalculations.applyKeypadKey(amt, "3")
        assertEquals("0.59", amt)
        // Second dot rejected
        amt = MoneyCalculations.applyKeypadKey(amt, ".")
        assertEquals("0.59", amt)

        // Leading '0' replaced by digit
        var leadingZero = "0"
        leadingZero = MoneyCalculations.applyKeypadKey(leadingZero, "7")
        assertEquals("7", leadingZero)

        // Max 9 chars enforced
        var nineChars = "123456789"
        nineChars = MoneyCalculations.applyKeypadKey(nineChars, "0")
        assertEquals("123456789", nineChars)
        assertEquals("12345678", MoneyCalculations.applyKeypadKey(nineChars, "del"))

        // Due date auto-roll advances past dates up to or after today
        assertEquals("2026-12-19", MoneyDate.rollSubscriptionDueDate("2026-12-05", "weekly", "2026-12-17"))
        assertEquals("2027-01-10", MoneyDate.rollSubscriptionDueDate("2026-11-10", "monthly", "2026-12-17"))

        // Currency formatting negative prefix & symbol spacing
        assertEquals("−$1,250.50", MoneyCurrencies.format(BigDecimal("-1250.50"), "USD", 2))
        assertEquals("₦1,250.50", MoneyCurrencies.format(BigDecimal("1250.50"), "NGN", 2))
        assertEquals("AED 1,250.50", MoneyCurrencies.format(BigDecimal("1250.50"), "AED", 2))

        // CSV escaping for commas & quotes
        val tx = MoneyTransactionEntity(
            id = "t1",
            userId = userId,
            accountId = "a1",
            categoryId = "food",
            kind = "expense",
            amountCents = 18_40L,
            occurredOn = todayIso,
            note = "Coffee, \"latte\"",
            createdAt = nowIso,
            updatedAt = nowIso
        )
        val csv = MoneyExporter.buildTransactionsCsv("USD", listOf(tx), accounts, categories)
        assertTrue(csv.contains("Date,Type,Category,Account,Amount,Currency,Note"))
        assertTrue(csv.contains("\"Coffee, \"\"latte\"\"\""))
    }
}
