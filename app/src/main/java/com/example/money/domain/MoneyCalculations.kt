package com.example.money.domain

import com.example.money.data.db.MoneyAccountEntity
import com.example.money.data.db.MoneyAgentActionEntity
import com.example.money.data.db.MoneyCategoryEntity
import com.example.money.data.db.MoneyCheckinEntity
import com.example.money.data.db.MoneyGoalContributionEntity
import com.example.money.data.db.MoneyGoalEntity
import com.example.money.data.db.MoneyInsightEntity
import com.example.money.data.db.MoneyProfileEntity
import com.example.money.data.db.MoneyScoreSnapshotEntity
import com.example.money.data.db.MoneySubscriptionEntity
import com.example.money.data.db.MoneyTransactionEntity
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale
import kotlin.math.floor
import kotlin.math.roundToInt

enum class MoneyReportPeriod(val key: String, val label: String) {
    DAY("D", "Day"),
    WEEK("W", "Week"),
    MONTH("M", "Month"),
    YEAR("Y", "Year"),
    CUSTOM("C", "Custom")
}

enum class MoneyHistoryFilter(val key: String, val label: String) {
    ALL("all", "All"),
    INCOME("income", "Income"),
    EXPENSES("expense", "Expenses")
}

enum class MoneyManageSection(val key: String, val label: String) {
    ACCOUNTS("ac", "Accounts"),
    GOALS("gl", "Goals"),
    SUBSCRIPTIONS("sb", "Subscriptions"),
    CATEGORIES("ca", "Categories")
}

enum class MoneyTab(val key: String, val label: String) {
    OVERVIEW("ov", "Overview"),
    HISTORY("hi", "History"),
    REPORTS("re", "Reports"),
    MANAGE("mg", "Manage")
}

data class MoneyOnboardingGoalOption(
    val key: String,
    val title: String,
    val subtitle: String,
    val planDescription: String,
    val icon: String
)

data class MoneyTrackingMethodOption(
    val key: String,
    val title: String,
    val planIntro: String,
    val icon: String
)

object MoneyOnboardingCatalog {
    val goals: List<MoneyOnboardingGoalOption> = listOf(
        MoneyOnboardingGoalOption(
            key = "track",
            title = "Track every expense",
            subtitle = "See where money goes",
            planDescription = "Tap + to log in seconds. Review everything in History.",
            icon = "list"
        ),
        MoneyOnboardingGoalOption(
            key = "save",
            title = "Save more",
            subtitle = "Keep more of what comes in",
            planDescription = "Your Overview shows how much you keep.",
            icon = "piggy"
        ),
        MoneyOnboardingGoalOption(
            key = "budget",
            title = "Stick to a budget",
            subtitle = "Set a monthly limit",
            planDescription = "A budget card shows what’s left, live.",
            icon = "bars"
        ),
        MoneyOnboardingGoalOption(
            key = "income",
            title = "Know my income",
            subtitle = "Follow every source",
            planDescription = "Give each income source its own category.",
            icon = "coin"
        ),
        MoneyOnboardingGoalOption(
            key = "debt",
            title = "Pay off debt",
            subtitle = "Log repayments clearly",
            planDescription = "We added a Debt category for repayments.",
            icon = "bank"
        ),
        MoneyOnboardingGoalOption(
            key = "biz",
            title = "Run business money",
            subtitle = "Keep costs separate",
            planDescription = "We added Business costs, kept apart from personal spending.",
            icon = "case"
        ),
        MoneyOnboardingGoalOption(
            key = "subs",
            title = "Cut subscription costs",
            subtitle = "Spot what you don’t use",
            planDescription = "We track renewals and flag the ones you rarely use.",
            icon = "film"
        )
    )

    val trackingMethods: List<MoneyTrackingMethodOption> = listOf(
        MoneyTrackingMethodOption(
            key = "head",
            title = "In my head",
            planIntro = "Moving it out of your head takes about 10 seconds per entry.",
            icon = "star"
        ),
        MoneyTrackingMethodOption(
            key = "sheet",
            title = "Notes or spreadsheets",
            planIntro = "Set opening balances in Manage → Accounts and carry on where you left off.",
            icon = "book"
        ),
        MoneyTrackingMethodOption(
            key = "app",
            title = "Another app",
            planIntro = "Set opening balances per account to switch over smoothly.",
            icon = "phone"
        ),
        MoneyTrackingMethodOption(
            key = "none",
            title = "I don’t yet",
            planIntro = "Starting fresh is fine. Log what you remember today.",
            icon = "plus"
        )
    )

    fun goalByKey(key: String): MoneyOnboardingGoalOption? = goals.firstOrNull { it.key == key }
    fun trackingByKey(key: String): MoneyTrackingMethodOption? = trackingMethods.firstOrNull { it.key == key }

    val accountTypes: List<Pair<String, String>> = listOf(
        "cash" to "coin",
        "bank" to "bank",
        "savings" to "piggy",
        "mobile_money" to "phone",
        "card" to "bag"
    )

    fun accountTypeLabel(type: String): String = when (type.lowercase(Locale.US)) {
        "cash" -> "Cash"
        "bank" -> "Bank"
        "savings" -> "Savings"
        "mobile_money" -> "Mobile money"
        "card" -> "Card"
        else -> type.replaceFirstChar { it.uppercase() }
    }

    fun iconForAccountType(type: String): String =
        accountTypes.firstOrNull { it.first.equals(type, ignoreCase = true) }?.second ?: "bank"
}

data class MoneyAccountSummary(
    val account: MoneyAccountEntity,
    val balance: BigDecimal,
    val positiveShareFraction: Float
)

data class MoneyCategorySpend(
    val categoryId: String,
    val categoryName: String,
    val categoryIcon: String,
    val amount: BigDecimal,
    val percent: Int
)

data class MoneyGoalFocusStat(
    val key: String,
    val label: String,
    val valueText: String
)

data class MoneyGoalSummary(
    val goal: MoneyGoalEntity,
    val targetAmount: BigDecimal,
    val savedAmount: BigDecimal,
    val remainingAmount: BigDecimal,
    val progressFraction: Float,
    val progressPercent: Int,
    val isCompleted: Boolean,
    val paceLabel: String?
)

data class MoneySubscriptionSummary(
    val subscription: MoneySubscriptionEntity,
    val amount: BigDecimal,
    val monthlyCost: BigDecimal,
    val yearlyCost: BigDecimal,
    val daysSinceLastUsed: Int,
    val isFlagged: Boolean,
    val dueLabel: String
)

data class MoneyReportBucket(
    val label: String,
    val income: BigDecimal,
    val spent: BigDecimal
)

data class MoneyReportSummary(
    val period: MoneyReportPeriod,
    val customStart: String,
    val customEnd: String,
    val buckets: List<MoneyReportBucket>,
    val net: BigDecimal,
    val income: BigDecimal,
    val spent: BigDecimal,
    val categoryBreakdown: List<MoneyCategorySpend>,
    val periodTransactions: List<MoneyTransactionEntity>
)

data class MoneyOverviewSummary(
    val totalBalance: BigDecimal,
    val income30d: BigDecimal,
    val spent30d: BigDecimal,
    val net30d: BigDecimal,
    val transactionCount30d: Int,
    val budgetAmount: BigDecimal?,
    val budgetRemainingOrOver: BigDecimal?,
    val isOverBudget: Boolean,
    val budgetProgressFraction: Float,
    val goalFocusStats: List<MoneyGoalFocusStat>,
    val topSpendCategory: MoneyCategorySpend?,
    val flaggedSubsYearlySavings: BigDecimal,
    val firstIncompleteGoal: MoneyGoalSummary?,
    val categoryBreakdown30d: List<MoneyCategorySpend>,
    val recentTransactions: List<MoneyTransactionEntity>
)

data class MoneyHistoryGroup(
    val dateIso: String,
    val headerLabel: String,
    val items: List<MoneyTransactionEntity>
)

data class MoneyCheckinOption(
    val answerKey: String,
    val label: String,
    val feedbackText: String,
    val usedDaysOverride: Int? = null
)

data class MoneyCheckinPrompt(
    val stepIndex: Int,
    val displayNumber: Int,
    val totalCount: Int,
    val questionKey: String,
    val subjectId: String?,
    val promptText: String,
    val options: List<MoneyCheckinOption>
)

data class MoneyWorkspaceData(
    val userId: String,
    val profile: MoneyProfileEntity?,
    val accounts: List<MoneyAccountEntity>,
    val categories: List<MoneyCategoryEntity>,
    val transactions: List<MoneyTransactionEntity>,
    val goals: List<MoneyGoalEntity>,
    val goalContributions: List<MoneyGoalContributionEntity>,
    val subscriptions: List<MoneySubscriptionEntity>,
    val checkins: List<MoneyCheckinEntity>,
    val latestScore: MoneyScoreSnapshotEntity?,
    val insights: List<MoneyInsightEntity>,
    val pendingActions: List<MoneyAgentActionEntity>
)

object MoneyCalculations {
    private val HUNDRED = BigDecimal("100")

    fun filterTransactionsInWindow(
        transactions: List<MoneyTransactionEntity>,
        days: Int,
        todayIso: String
    ): List<MoneyTransactionEntity> =
        transactions.filter { tx ->
            val ago = MoneyDate.agoDays(tx.occurredOn, todayIso)
            ago in 0 until days
        }

    fun filterTransactionsInRange(
        transactions: List<MoneyTransactionEntity>,
        startIso: String,
        endIso: String
    ): List<MoneyTransactionEntity> {
        val low = minOf(startIso, endIso)
        val high = maxOf(startIso, endIso)
        return transactions.filter { tx -> tx.occurredOn >= low && tx.occurredOn <= high }
    }

    fun sumTransactions(transactions: List<MoneyTransactionEntity>, kind: String): BigDecimal {
        var totalCents = 0L
        for (tx in transactions) {
            if (tx.kind == kind) {
                totalCents += tx.amountCents
            }
        }
        return MoneyMath.centsToBigDecimal(totalCents)
    }

    fun computeAccountBalance(
        account: MoneyAccountEntity,
        transactions: List<MoneyTransactionEntity>
    ): BigDecimal {
        var cents = account.openingBalanceCents
        for (tx in transactions) {
            if (tx.accountId == account.id) {
                if (tx.kind == "income") {
                    cents += tx.amountCents
                } else if (tx.kind == "expense") {
                    cents -= tx.amountCents
                }
            }
        }
        return MoneyMath.centsToBigDecimal(cents)
    }

    fun computeAccountSummaries(
        accounts: List<MoneyAccountEntity>,
        transactions: List<MoneyTransactionEntity>
    ): List<MoneyAccountSummary> {
        val balances = accounts.map { acc -> acc to computeAccountBalance(acc, transactions) }
        val positiveSum = balances.fold(BigDecimal.ZERO) { acc, (_, bal) ->
            acc + if (bal > BigDecimal.ZERO) bal else BigDecimal.ZERO
        }
        return balances.map { (account, balance) ->
            val share = if (positiveSum > BigDecimal.ZERO && balance > BigDecimal.ZERO) {
                balance.divide(positiveSum, 6, RoundingMode.HALF_UP).toFloat().coerceIn(0f, 1f)
            } else {
                0f
            }
            MoneyAccountSummary(
                account = account,
                balance = balance,
                positiveShareFraction = share
            )
        }
    }

    fun computeCategoryBreakdown(
        transactions: List<MoneyTransactionEntity>,
        categories: List<MoneyCategoryEntity>
    ): List<MoneyCategorySpend> {
        val categoryById = categories.associateBy { it.id }
        val expenses = transactions.filter { it.kind == "expense" }
        val totalExpense = sumTransactions(expenses, "expense")
        if (expenses.isEmpty() || totalExpense <= BigDecimal.ZERO) return emptyList()

        val totalsByCategory = linkedMapOf<String, Long>()
        for (tx in expenses) {
            totalsByCategory[tx.categoryId] = (totalsByCategory[tx.categoryId] ?: 0L) + tx.amountCents
        }
        return totalsByCategory.entries
            .sortedByDescending { it.value }
            .map { (categoryId, cents) ->
                val cat = categoryById[categoryId]
                val amount = MoneyMath.centsToBigDecimal(cents)
                val pct = amount.multiply(HUNDRED)
                    .divide(totalExpense, 2, RoundingMode.HALF_UP)
                    .toDouble()
                    .roundToInt()
                MoneyCategorySpend(
                    categoryId = categoryId,
                    categoryName = cat?.name ?: "Other",
                    categoryIcon = cat?.icon ?: "coin",
                    amount = amount,
                    percent = pct
                )
            }
    }

    fun computeGoalSummaries(
        goals: List<MoneyGoalEntity>,
        contributions: List<MoneyGoalContributionEntity>,
        todayIso: String
    ): List<MoneyGoalSummary> {
        val savedByGoal = contributions.groupBy { it.goalId }
            .mapValues { (_, list) -> list.sumOf { it.amountCents } }

        return goals.map { goal ->
            val target = MoneyMath.centsToBigDecimal(goal.targetAmountCents)
            val savedCents = (savedByGoal[goal.id] ?: 0L).coerceAtLeast(0L)
            val saved = MoneyMath.centsToBigDecimal(savedCents)
            val remaining = (target - saved).max(MoneyMath.ZERO)
            val ratio = if (target > BigDecimal.ZERO) {
                saved.divide(target, 6, RoundingMode.HALF_UP)
            } else {
                BigDecimal.ZERO
            }
            val clampedRatio = ratio.min(BigDecimal.ONE).max(BigDecimal.ZERO)
            val percent = ratio.multiply(HUNDRED).setScale(0, RoundingMode.HALF_UP).toInt()
            val completed = goal.targetAmountCents > 0L && savedCents >= goal.targetAmountCents
            val paceLabel = buildGoalPaceLabel(goal, clampedRatio, completed, todayIso)
            MoneyGoalSummary(
                goal = goal,
                targetAmount = target,
                savedAmount = saved,
                remainingAmount = remaining,
                progressFraction = clampedRatio.toFloat(),
                progressPercent = percent,
                isCompleted = completed,
                paceLabel = paceLabel
            )
        }
    }

    private fun buildGoalPaceLabel(
        goal: MoneyGoalEntity,
        progressRatio: BigDecimal,
        completed: Boolean,
        todayIso: String
    ): String? {
        val targetDate = goal.targetDate?.takeIf { MoneyDate.isValidIsoDate(it) } ?: return null
        if (completed) return "Goal reached"
        val createdDate = goal.createdAt.take(10).takeIf { MoneyDate.isValidIsoDate(it) } ?: todayIso
        val totalDays = -MoneyDate.agoDays(targetDate, createdDate)
        if (totalDays <= 0) return "Target ${MoneyDate.formatMonthDay(targetDate)}"
        val elapsedDays = MoneyDate.agoDays(createdDate, todayIso).coerceIn(0, totalDays)
        val expected = elapsedDays.toDouble() / totalDays.toDouble()
        val daysLeft = (-MoneyDate.agoDays(targetDate, todayIso)).coerceAtLeast(0)
        return when {
            daysLeft == 0 -> "Due today"
            progressRatio.toDouble() + 0.05 >= expected -> "On track · ${daysLeft}d left"
            else -> "Behind pace · ${daysLeft}d left"
        }
    }

    fun computeSubscriptionSummaries(
        subscriptions: List<MoneySubscriptionEntity>,
        todayIso: String
    ): List<MoneySubscriptionSummary> {
        return subscriptions
            .filter { it.status == "active" }
            .sortedBy { it.nextDueOn }
            .map { sub ->
                val amount = MoneyMath.centsToBigDecimal(sub.amountCents)
                val monthly = MoneyMath.subscriptionMonthly(amount, sub.cycle)
                val yearly = MoneyMath.subscriptionYearly(amount, sub.cycle)
                val referenceUsed = sub.lastUsedOn?.takeIf { MoneyDate.isValidIsoDate(it) }
                    ?: sub.createdAt.take(10).takeIf { MoneyDate.isValidIsoDate(it) }
                    ?: todayIso
                val daysUnused = MoneyDate.agoDays(referenceUsed, todayIso).coerceAtLeast(0)
                val flagged = daysUnused > 30
                MoneySubscriptionSummary(
                    subscription = sub,
                    amount = amount,
                    monthlyCost = monthly,
                    yearlyCost = yearly,
                    daysSinceLastUsed = daysUnused,
                    isFlagged = flagged,
                    dueLabel = MoneyDate.formatDueLabel(sub.nextDueOn, todayIso)
                )
            }
    }

    fun computeOverviewSummary(
        profile: MoneyProfileEntity?,
        accounts: List<MoneyAccountEntity>,
        categories: List<MoneyCategoryEntity>,
        transactions: List<MoneyTransactionEntity>,
        goals: List<MoneyGoalEntity>,
        goalContributions: List<MoneyGoalContributionEntity>,
        subscriptions: List<MoneySubscriptionEntity>,
        todayIso: String
    ): MoneyOverviewSummary {
        val currencyCode = profile?.currencyCode ?: "USD"
        val accountSummaries = computeAccountSummaries(accounts, transactions)
        val totalBalance = accountSummaries.fold(MoneyMath.ZERO) { acc, s -> acc + s.balance }

        val window30 = filterTransactionsInWindow(transactions, 30, todayIso)
        val income30d = sumTransactions(window30, "income")
        val spent30d = sumTransactions(window30, "expense")
        val net30d = income30d - spent30d

        val budget = profile?.monthlyBudgetCents?.takeIf { it > 0L }?.let { MoneyMath.centsToBigDecimal(it) }
        val isOverBudget = budget != null && spent30d > budget
        val budgetRemainingOrOver = if (budget != null) {
            if (isOverBudget) spent30d - budget else budget - spent30d
        } else null
        val budgetProgress = if (budget != null && budget > BigDecimal.ZERO) {
            spent30d.divide(budget, 4, RoundingMode.HALF_UP).min(BigDecimal.ONE).max(BigDecimal.ZERO).toFloat()
        } else 0f

        val breakdown = computeCategoryBreakdown(window30, categories)
        val topSpend = breakdown.firstOrNull()

        val subSummaries = computeSubscriptionSummaries(subscriptions, todayIso)
        val flaggedSubsSavings = subSummaries.filter { it.isFlagged }
            .fold(MoneyMath.ZERO) { acc, s -> acc + s.yearlyCost }

        val goalSummaries = computeGoalSummaries(goals, goalContributions, todayIso)
        val firstIncompleteGoal = goalSummaries.firstOrNull { !it.isCompleted }

        val debtCategoryIds = categories.filter {
            it.systemKey == "debt" || it.name.equals("Debt", ignoreCase = true)
        }.map { it.id }.toSet()
        val bizCategoryIds = categories.filter {
            it.systemKey == "business_costs" || it.name.equals("Business costs", ignoreCase = true)
        }.map { it.id }.toSet()

        val debtPaid30d = sumTransactions(
            window30.filter { it.kind == "expense" && it.categoryId in debtCategoryIds },
            "expense"
        )
        val bizSpent30d = sumTransactions(
            window30.filter { it.kind == "expense" && it.categoryId in bizCategoryIds },
            "expense"
        )
        val incomeCategoriesCount = window30.filter { it.kind == "income" }.map { it.categoryId }.toSet().size

        val goalKeys = profile?.onboardingGoalsCsv
            ?.split(",")
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            .orEmpty()

        val goalFocusStats = goalKeys.mapNotNull { key ->
            val info = MoneyOnboardingCatalog.goalByKey(key) ?: return@mapNotNull null
            val value = when (key) {
                "track" -> "${window30.size} transactions"
                "save" -> "${MoneyCurrencies.format((income30d - spent30d).max(BigDecimal.ZERO), currencyCode, 0)} kept"
                "budget" -> if (budget != null && budget > BigDecimal.ZERO) {
                    val pct = spent30d.multiply(HUNDRED).divide(budget, 0, RoundingMode.HALF_UP).toInt()
                    "$pct% used"
                } else {
                    "Set one in Settings"
                }
                "income" -> "$incomeCategoriesCount sources"
                "debt" -> "${MoneyCurrencies.format(debtPaid30d, currencyCode, 0)} paid"
                "biz" -> "${MoneyCurrencies.format(bizSpent30d, currencyCode, 0)} spent"
                "subs" -> "${MoneyCurrencies.format(flaggedSubsSavings, currencyCode, 0)}/yr at risk"
                else -> ""
            }
            MoneyGoalFocusStat(key = key, label = info.title, valueText = value)
        }

        val recent5 = transactions
            .sortedWith(
                compareByDescending<MoneyTransactionEntity> { it.occurredOn }
                    .thenByDescending { it.createdAt }
                    .thenByDescending { it.id }
            )
            .take(5)

        return MoneyOverviewSummary(
            totalBalance = totalBalance,
            income30d = income30d,
            spent30d = spent30d,
            net30d = net30d,
            transactionCount30d = window30.size,
            budgetAmount = budget,
            budgetRemainingOrOver = budgetRemainingOrOver,
            isOverBudget = isOverBudget,
            budgetProgressFraction = budgetProgress,
            goalFocusStats = goalFocusStats,
            topSpendCategory = topSpend,
            flaggedSubsYearlySavings = flaggedSubsSavings,
            firstIncompleteGoal = firstIncompleteGoal,
            categoryBreakdown30d = breakdown,
            recentTransactions = recent5
        )
    }

    fun computeReportSummary(
        period: MoneyReportPeriod,
        customStart: String,
        customEnd: String,
        transactions: List<MoneyTransactionEntity>,
        categories: List<MoneyCategoryEntity>,
        todayIso: String
    ): MoneyReportSummary {
        val buckets: List<MoneyReportBucket>
        val periodTxs: List<MoneyTransactionEntity>

        when (period) {
            MoneyReportPeriod.DAY -> {
                val list = filterTransactionsInWindow(transactions, 1, todayIso)
                periodTxs = list
                buckets = listOf(
                    MoneyReportBucket(
                        label = "Today",
                        income = sumTransactions(list, "income"),
                        spent = sumTransactions(list, "expense")
                    )
                )
            }
            MoneyReportPeriod.WEEK -> {
                periodTxs = filterTransactionsInWindow(transactions, 7, todayIso)
                buckets = (6 downTo 0).map { offset ->
                    val dateIso = MoneyDate.isoDaysAgo(offset, todayIso)
                    val list = transactions.filter { it.occurredOn == dateIso }
                    MoneyReportBucket(
                        label = MoneyDate.weekdayNarrow(dateIso),
                        income = sumTransactions(list, "income"),
                        spent = sumTransactions(list, "expense")
                    )
                }
            }
            MoneyReportPeriod.MONTH -> {
                periodTxs = filterTransactionsInWindow(transactions, 30, todayIso)
                buckets = (4 downTo 0).map { k ->
                    val list = periodTxs.filter { tx ->
                        val ago = MoneyDate.agoDays(tx.occurredOn, todayIso)
                        ago in 0 until 30 && floor(ago / 6.0).toInt() == k
                    }
                    MoneyReportBucket(
                        label = "W${5 - k}",
                        income = sumTransactions(list, "income"),
                        spent = sumTransactions(list, "expense")
                    )
                }
            }
            MoneyReportPeriod.YEAR -> {
                val monthPrefixes = MoneyDate.lastTwelveMonthsPrefixes(todayIso)
                val firstMonthPrefix = monthPrefixes.firstOrNull() ?: todayIso.take(7)
                val startOfWindow = "$firstMonthPrefix-01"
                periodTxs = transactions.filter { it.occurredOn >= startOfWindow && it.occurredOn <= todayIso }
                buckets = monthPrefixes.map { ym ->
                    val list = periodTxs.filter { it.occurredOn.startsWith(ym) }
                    MoneyReportBucket(
                        label = MoneyDate.monthNarrow(ym),
                        income = sumTransactions(list, "income"),
                        spent = sumTransactions(list, "expense")
                    )
                }
            }
            MoneyReportPeriod.CUSTOM -> {
                val list = filterTransactionsInRange(transactions, customStart, customEnd)
                periodTxs = list
                buckets = listOf(
                    MoneyReportBucket(
                        label = "Range",
                        income = sumTransactions(list, "income"),
                        spent = sumTransactions(list, "expense")
                    )
                )
            }
        }

        val income = buckets.fold(MoneyMath.ZERO) { acc, b -> acc + b.income }
        val spent = buckets.fold(MoneyMath.ZERO) { acc, b -> acc + b.spent }
        val net = income - spent
        val breakdown = computeCategoryBreakdown(periodTxs, categories)

        return MoneyReportSummary(
            period = period,
            customStart = customStart,
            customEnd = customEnd,
            buckets = buckets,
            net = net,
            income = income,
            spent = spent,
            categoryBreakdown = breakdown,
            periodTransactions = periodTxs.sortedWith(
                compareByDescending<MoneyTransactionEntity> { it.occurredOn }
                    .thenByDescending { it.createdAt }
                    .thenByDescending { it.id }
            )
        )
    }

    fun buildHistoryGroups(
        transactions: List<MoneyTransactionEntity>,
        categories: List<MoneyCategoryEntity>,
        filter: MoneyHistoryFilter,
        query: String,
        todayIso: String
    ): List<MoneyHistoryGroup> {
        val catNames = categories.associate { it.id to it.name }
        val trimmedQuery = query.trim().lowercase(Locale.US)
        val filtered = transactions.filter { tx ->
            val matchesFilter = when (filter) {
                MoneyHistoryFilter.ALL -> true
                MoneyHistoryFilter.INCOME -> tx.kind == "income"
                MoneyHistoryFilter.EXPENSES -> tx.kind == "expense"
            }
            if (!matchesFilter) return@filter false
            if (trimmedQuery.isEmpty()) return@filter true
            val catName = catNames[tx.categoryId].orEmpty()
            (tx.note + " " + catName).lowercase(Locale.US).contains(trimmedQuery)
        }.sortedWith(
            compareByDescending<MoneyTransactionEntity> { it.occurredOn }
                .thenByDescending { it.createdAt }
                .thenByDescending { it.id }
        )

        val groups = linkedMapOf<String, MutableList<MoneyTransactionEntity>>()
        for (tx in filtered) {
            groups.getOrPut(tx.occurredOn) { mutableListOf() }.add(tx)
        }
        return groups.entries.map { (dateIso, list) ->
            MoneyHistoryGroup(
                dateIso = dateIso,
                headerLabel = MoneyDate.formatDateHeader(dateIso, todayIso),
                items = list
            )
        }
    }

    fun buildCheckinPrompt(
        stepIndex: Int,
        flaggedSubscriptions: List<MoneySubscriptionSummary>,
        currencyCode: String
    ): MoneyCheckinPrompt? {
        val firstFlagged = flaggedSubscriptions.firstOrNull()
        val hasQ1 = firstFlagged != null
        val totalCount = if (hasQ1) 3 else 2

        val effectiveIndex = if (!hasQ1 && stepIndex == 0) 1 else stepIndex
        val displayNumber = if (hasQ1) effectiveIndex + 1 else effectiveIndex

        return when (effectiveIndex) {
            0 -> {
                val sub = firstFlagged ?: return null
                val yearlyText = MoneyCurrencies.format(sub.yearlyCost, currencyCode, 0)
                MoneyCheckinPrompt(
                    stepIndex = 0,
                    displayNumber = displayNumber,
                    totalCount = totalCount,
                    questionKey = "subscription_use",
                    subjectId = sub.subscription.id,
                    promptText = "Are you still using ${sub.subscription.name}?",
                    options = listOf(
                        MoneyCheckinOption(
                            answerKey = "often",
                            label = "Yes, often",
                            feedbackText = "Great, we’ll keep it.",
                            usedDaysOverride = 3
                        ),
                        MoneyCheckinOption(
                            answerKey = "sometimes",
                            label = "Sometimes",
                            feedbackText = "Great, we’ll keep it.",
                            usedDaysOverride = 14
                        ),
                        MoneyCheckinOption(
                            answerKey = "rarely",
                            label = "Rarely",
                            feedbackText = "Thanks. ${sub.subscription.name} costs $yearlyText a year. You can cancel it with the provider, then mark it in Manage.",
                            usedDaysOverride = 45
                        ),
                        MoneyCheckinOption(
                            answerKey = "not_anymore",
                            label = "Not anymore",
                            feedbackText = "Thanks. ${sub.subscription.name} costs $yearlyText a year. You can cancel it with the provider, then mark it in Manage.",
                            usedDaysOverride = 90
                        )
                    )
                )
            }
            1 -> MoneyCheckinPrompt(
                stepIndex = 1,
                displayNumber = displayNumber,
                totalCount = totalCount,
                questionKey = "month_feel",
                subjectId = null,
                promptText = "How did this month feel for your money?",
                options = listOf(
                    MoneyCheckinOption(
                        answerKey = "comfortable",
                        label = "Comfortable",
                        feedbackText = "Nice. Keep logging so your insights stay sharp."
                    ),
                    MoneyCheckinOption(
                        answerKey = "tight",
                        label = "A bit tight",
                        feedbackText = "Noted. A monthly budget can help. Set one in Settings."
                    ),
                    MoneyCheckinOption(
                        answerKey = "overspent",
                        label = "Overspent",
                        feedbackText = "Thanks for being honest. Reports shows where it went."
                    )
                )
            )
            2 -> MoneyCheckinPrompt(
                stepIndex = 2,
                displayNumber = displayNumber,
                totalCount = totalCount,
                questionKey = "next_priority",
                subjectId = null,
                promptText = "What matters most in the next 3 months?",
                options = listOf(
                    MoneyCheckinOption(
                        answerKey = "build_savings",
                        label = "Build savings",
                        feedbackText = "We’ll keep your goals front and centre."
                    ),
                    MoneyCheckinOption(
                        answerKey = "cut_costs",
                        label = "Cut costs",
                        feedbackText = "We’ll watch subscriptions and your top spending."
                    ),
                    MoneyCheckinOption(
                        answerKey = "pay_down_debt",
                        label = "Pay down debt",
                        feedbackText = "Add a Debt category and log each repayment."
                    ),
                    MoneyCheckinOption(
                        answerKey = "grow_income",
                        label = "Grow income",
                        feedbackText = "Track each income source in its own category."
                    )
                )
            )
            else -> null
        }
    }

    /**
     * Custom transaction keypad rules matching section 3.7:
     * - Max 9 characters total
     * - Max 2 decimal places
     * - Only one '.'
     * - Leading '0' is replaced by the next digit (not '.')
     * - '.' on empty string becomes '0.'
     */
    fun applyKeypadKey(current: String, key: String): String {
        if (key == "del") {
            return if (current.isEmpty()) "" else current.dropLast(1)
        }
        if (key == ".") {
            if (current.contains(".")) return current
            val next = if (current.isEmpty()) "0." else "$current."
            return if (next.length <= 9) next else current
        }
        if (key.length == 1 && key[0].isDigit()) {
            val dotIndex = current.indexOf('.')
            if (dotIndex >= 0 && current.length - dotIndex - 1 >= 2) {
                return current
            }
            if (current.length >= 9) return current
            return if (current == "0") key else current + key
        }
        return current
    }
}
