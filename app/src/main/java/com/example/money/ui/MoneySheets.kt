package com.example.money.ui

import android.app.DatePickerDialog
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.money.data.db.MoneyAccountEntity
import com.example.money.data.db.MoneyCategoryEntity
import com.example.money.data.db.MoneyGoalEntity
import com.example.money.data.db.MoneySubscriptionEntity
import com.example.money.data.db.MoneyTransactionEntity
import com.example.money.data.repository.MoneyRepository
import com.example.money.domain.MoneyCalculations
import com.example.money.domain.MoneyCurrencies
import com.example.money.domain.MoneyDate
import com.example.money.domain.MoneyGoalSummary
import com.example.money.domain.MoneyMath
import com.example.money.domain.MoneyOnboardingCatalog
import com.example.money.sync.MoneySyncStatus
import com.example.money.viewmodel.MoneySheetState
import com.example.ui.theme.OnboardingInterFamily
import java.math.BigDecimal
import java.util.Calendar
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoneyActiveSheetHost(
    sheetState: MoneySheetState,
    currencyCode: String,
    accounts: List<MoneyAccountEntity>,
    categories: List<MoneyCategoryEntity>,
    goalSummaries: List<MoneyGoalSummary>,
    monthlyBudget: BigDecimal?,
    aiDataAccessTier: String,
    aiAccessDecidedAt: String?,
    palette: MoneyPalette,
    onDismiss: () -> Unit,
    onSaveTransaction: (existingId: String?, accountId: String, categoryId: String, kind: String, amountRaw: String, occurredOn: String, note: String) -> Unit,
    onDeleteTransaction: (String) -> Unit,
    onSaveAccount: (existingId: String?, name: String, type: String, openingRaw: String) -> Unit,
    onDeleteAccount: (String) -> Unit,
    onSaveGoal: (existingId: String?, name: String, note: String, icon: String, targetRaw: String, targetDate: String?) -> Unit,
    onAddGoalContribution: (goalSummary: MoneyGoalSummary, amountToAdd: BigDecimal, sourceAccountId: String?) -> Unit,
    onDeleteGoal: (String) -> Unit,
    onSaveSubscription: (existingId: String?, name: String, amountRaw: String, cycle: String, nextDueOn: String, usedDaysAgo: Int) -> Unit,
    onDeleteSubscription: (String) -> Unit,
    onSaveCategory: (existingId: String?, name: String, icon: String, kind: String) -> Unit,
    onDeleteCategory: (String) -> Unit,
    onSelectQuickCurrency: (String) -> Unit,
    onOpenCurrencyPicker: () -> Unit,
    onOpenOpeningBalances: () -> Unit,
    onUpdateBudget: (String) -> Unit,
    onUpdateAiAccess: (String) -> Unit,
    onTakeTourAgain: () -> Unit,
    onRedoSetup: () -> Unit,
    onExportAllCsv: () -> Unit,
    onBackToDexCalc: () -> Unit,
    syncStatus: MoneySyncStatus = MoneySyncStatus.Idle,
    pendingSyncCount: Int = 0,
    userId: String = MoneyRepository.LOCAL_USER_ID,
    onSyncNow: () -> Unit = {}
) {
    if (sheetState is MoneySheetState.None) return

    val modalSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = modalSheetState,
        containerColor = palette.surface,
        contentColor = palette.primaryText,
        dragHandle = null,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)
    ) {
        BackHandler { onDismiss() }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 640.dp)
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 18.dp)
        ) {
            when (sheetState) {
                is MoneySheetState.Transaction -> {
                    MoneyTransactionSheetContent(
                        existing = sheetState.existing,
                        currencyCode = currencyCode,
                        accounts = accounts,
                        categories = categories,
                        palette = palette,
                        onDismiss = onDismiss,
                        onSave = { accountId, categoryId, kind, amountRaw, occurredOn, note ->
                            onSaveTransaction(
                                sheetState.existing?.id,
                                accountId,
                                categoryId,
                                kind,
                                amountRaw,
                                occurredOn,
                                note
                            )
                        },
                        onDelete = {
                            sheetState.existing?.id?.let(onDeleteTransaction)
                        }
                    )
                }

                is MoneySheetState.Account -> {
                    MoneyAccountSheetContent(
                        existing = sheetState.existing,
                        currentBalance = sheetState.currentBalance,
                        currencyCode = currencyCode,
                        palette = palette,
                        onDismiss = onDismiss,
                        onSave = { name, type, openingRaw ->
                            onSaveAccount(sheetState.existing?.id, name, type, openingRaw)
                        },
                        onDelete = {
                            sheetState.existing?.id?.let(onDeleteAccount)
                        }
                    )
                }

                is MoneySheetState.Goal -> {
                    val liveSummary = sheetState.existing?.let { ex ->
                        goalSummaries.firstOrNull { it.goal.id == ex.id }
                    }
                    MoneyGoalSheetContent(
                        existing = sheetState.existing,
                        savedAmount = liveSummary?.savedAmount ?: sheetState.savedAmount,
                        liveSummary = liveSummary,
                        currencyCode = currencyCode,
                        accounts = accounts,
                        palette = palette,
                        onDismiss = onDismiss,
                        onAddContribution = { amountToAdd, sourceAccountId ->
                            if (liveSummary != null) {
                                onAddGoalContribution(liveSummary, amountToAdd, sourceAccountId)
                            }
                        },
                        onSave = { name, note, icon, targetRaw, targetDate ->
                            onSaveGoal(sheetState.existing?.id, name, note, icon, targetRaw, targetDate)
                        },
                        onDelete = {
                            sheetState.existing?.id?.let(onDeleteGoal)
                        }
                    )
                }

                is MoneySheetState.Subscription -> {
                    MoneySubscriptionSheetContent(
                        existing = sheetState.existing,
                        initialDaysUnused = sheetState.daysUnused,
                        palette = palette,
                        onDismiss = onDismiss,
                        onSave = { name, amountRaw, cycle, nextDueOn, usedDaysAgo ->
                            onSaveSubscription(
                                sheetState.existing?.id,
                                name,
                                amountRaw,
                                cycle,
                                nextDueOn,
                                usedDaysAgo
                            )
                        },
                        onDelete = {
                            sheetState.existing?.id?.let(onDeleteSubscription)
                        }
                    )
                }

                is MoneySheetState.Category -> {
                    MoneyCategorySheetContent(
                        existing = sheetState.existing,
                        initialKind = sheetState.initialKind,
                        palette = palette,
                        onDismiss = onDismiss,
                        onSave = { name, icon, kind ->
                            onSaveCategory(sheetState.existing?.id, name, icon, kind)
                        },
                        onDelete = {
                            sheetState.existing?.id?.let(onDeleteCategory)
                        }
                    )
                }

                is MoneySheetState.Settings -> {
                    MoneySettingsSheetContent(
                        currencyCode = currencyCode,
                        monthlyBudget = monthlyBudget,
                        aiDataAccessTier = aiDataAccessTier,
                        aiAccessDecidedAt = aiAccessDecidedAt,
                        syncStatus = syncStatus,
                        pendingSyncCount = pendingSyncCount,
                        userId = userId,
                        palette = palette,
                        onDismiss = onDismiss,
                        onSelectQuickCurrency = onSelectQuickCurrency,
                        onOpenCurrencyPicker = onOpenCurrencyPicker,
                        onOpenOpeningBalances = onOpenOpeningBalances,
                        onUpdateBudget = onUpdateBudget,
                        onUpdateAiAccess = onUpdateAiAccess,
                        onSyncNow = onSyncNow,
                        onTakeTourAgain = onTakeTourAgain,
                        onRedoSetup = onRedoSetup,
                        onExportAllCsv = onExportAllCsv,
                        onBackToDexCalc = onBackToDexCalc
                    )
                }

                MoneySheetState.None -> Unit
            }
        }
    }
}

@Composable
private fun SheetHeader(
    title: String,
    palette: MoneyPalette,
    onDismiss: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            fontFamily = OnboardingInterFamily,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = palette.primaryText
        )
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .testTag("money_sheet_close")
                .clickable(role = Role.Button, onClick = onDismiss),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(palette.secondarySurface),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Close",
                    tint = palette.primaryText,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun SegmentedTwoWayToggle(
    leftLabel: String,
    leftSelected: Boolean,
    rightLabel: String,
    palette: MoneyPalette,
    leftTag: String,
    rightTag: String,
    onSelectLeft: () -> Unit,
    onSelectRight: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(palette.secondarySurface)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .height(44.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(if (leftSelected) palette.primaryAction else Color.Transparent)
                .testTag(leftTag)
                .clickable(role = Role.Tab, onClick = onSelectLeft),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = leftLabel,
                fontFamily = OnboardingInterFamily,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (leftSelected) palette.onPrimaryAction else palette.secondaryText
            )
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .height(44.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(if (!leftSelected) palette.primaryAction else Color.Transparent)
                .testTag(rightTag)
                .clickable(role = Role.Tab, onClick = onSelectRight),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = rightLabel,
                fontFamily = OnboardingInterFamily,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (!leftSelected) palette.onPrimaryAction else palette.secondaryText
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MoneyTransactionSheetContent(
    existing: MoneyTransactionEntity?,
    currencyCode: String,
    accounts: List<MoneyAccountEntity>,
    categories: List<MoneyCategoryEntity>,
    palette: MoneyPalette,
    onDismiss: () -> Unit,
    onSave: (accountId: String, categoryId: String, kind: String, amountRaw: String, occurredOn: String, note: String) -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    var kind by remember(existing?.id) { mutableStateOf(existing?.kind ?: "expense") }
    var amountText by remember(existing?.id) {
        mutableStateOf(
            existing?.amountCents?.let {
                MoneyMath.centsToBigDecimal(it).stripTrailingZeros().toPlainString()
            } ?: ""
        )
    }
    var selectedCategoryId by remember(existing?.id) { mutableStateOf(existing?.categoryId) }
    var selectedAccountId by remember(existing?.id, accounts) {
        mutableStateOf(existing?.accountId ?: accounts.firstOrNull()?.id.orEmpty())
    }
    var occurredOn by remember(existing?.id) { mutableStateOf(existing?.occurredOn ?: MoneyDate.todayIso()) }
    var note by remember(existing?.id) { mutableStateOf(existing?.note ?: "") }

    val filteredCategories = remember(categories, kind) {
        categories.filter { it.kind == kind }
    }
    val currencySymbol = remember(currencyCode) { MoneyCurrencies.symbolFor(currencyCode) }
    val validAmount = MoneyMath.parsePositiveDecimalOrNull(amountText) != null
    val canSave = validAmount && !selectedCategoryId.isNullOrBlank() && selectedAccountId.isNotBlank()

    SheetHeader(
        title = if (existing != null) "Edit transaction" else "New transaction",
        palette = palette,
        onDismiss = onDismiss
    )

    SegmentedTwoWayToggle(
        leftLabel = "Expense",
        leftSelected = kind == "expense",
        rightLabel = "Income",
        palette = palette,
        leftTag = "tx_kind_expense",
        rightTag = "tx_kind_income",
        onSelectLeft = {
            if (kind != "expense") {
                kind = "expense"
                selectedCategoryId = null
            }
        },
        onSelectRight = {
            if (kind != "income") {
                kind = "income"
                selectedCategoryId = null
            }
        }
    )

    Spacer(modifier = Modifier.height(14.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center
    ) {
        Text(
            text = currencySymbol + if (currencySymbol.length > 1) " " else "",
            fontFamily = OnboardingInterFamily,
            fontSize = 36.sp,
            fontWeight = FontWeight.Bold,
            color = palette.secondaryText,
            modifier = Modifier.alignByBaseline()
        )
        Text(
            text = amountText.ifEmpty { "0" },
            fontFamily = OnboardingInterFamily,
            fontSize = 44.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-1.2).sp,
            color = palette.primaryText,
            modifier = Modifier
                .alignByBaseline()
                .testTag("tx_amount_display")
        )
    }

    Spacer(modifier = Modifier.height(14.dp))
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        filteredCategories.forEach { cat ->
            MoneyChip(
                label = cat.name,
                selected = selectedCategoryId == cat.id,
                leadingIcon = MoneyIcons.resolve(cat.icon),
                palette = palette,
                testTagName = "tx_cat_${cat.name.lowercase(Locale.US).replace(" ", "_")}",
                onClick = { selectedCategoryId = cat.id }
            )
        }
    }

    Spacer(modifier = Modifier.height(14.dp))
    Text(
        text = "Account",
        fontFamily = OnboardingInterFamily,
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
        color = palette.secondaryText,
        modifier = Modifier.padding(start = 4.dp, bottom = 6.dp)
    )
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        accounts.forEach { acc ->
            MoneyChip(
                label = acc.name,
                selected = selectedAccountId == acc.id,
                leadingIcon = MoneyIcons.resolve(acc.icon),
                palette = palette,
                onClick = { selectedAccountId = acc.id }
            )
        }
    }

    Spacer(modifier = Modifier.height(12.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .height(54.dp)
                .clip(RoundedCornerShape(25.dp))
                .background(palette.secondarySurface)
                .clickable(role = Role.Button) {
                    showAndroidDatePicker(context, occurredOn) { picked -> occurredOn = picked }
                }
                .padding(horizontal = 16.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Text(
                text = occurredOn,
                fontFamily = OnboardingInterFamily,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = palette.primaryText
            )
        }
        Box(modifier = Modifier.weight(1.3f)) {
            MoneyStyledTextField(
                value = note,
                onValueChange = { note = it },
                placeholder = "Note (optional)",
                palette = palette,
                testTagName = "tx_note_input"
            )
        }
    }

    Spacer(modifier = Modifier.height(12.dp))
    val keys = listOf(
        listOf("1", "2", "3"),
        listOf("4", "5", "6"),
        listOf("7", "8", "9"),
        listOf(".", "0", "del")
    )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        keys.forEach { rowKeys ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                rowKeys.forEach { k ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .background(palette.secondarySurface)
                            .testTag("tx_keypad_${if (k == ".") "dot" else k}")
                            .clickable(role = Role.Button) {
                                amountText = MoneyCalculations.applyKeypadKey(amountText, k)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        if (k == "del") {
                            Icon(
                                imageVector = MoneyIcons.resolve("del"),
                                contentDescription = "Delete digit",
                                tint = palette.primaryText,
                                modifier = Modifier.size(20.dp)
                            )
                        } else {
                            Text(
                                text = k,
                                fontFamily = OnboardingInterFamily,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.primaryText
                            )
                        }
                    }
                }
            }
        }
    }

    Spacer(modifier = Modifier.height(14.dp))
    MoneyPrimaryPillButton(
        text = if (existing != null) "Save changes" else "Save",
        enabled = canSave,
        palette = palette,
        testTagName = "tx_save_button",
        onClick = {
            val catId = selectedCategoryId ?: return@MoneyPrimaryPillButton
            onSave(selectedAccountId, catId, kind, amountText, occurredOn, note)
        }
    )

    if (existing != null) {
        Spacer(modifier = Modifier.height(8.dp))
        MoneyOutlinePillButton(
            text = "Delete",
            palette = palette,
            testTagName = "tx_delete_button",
            onClick = onDelete
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MoneyAccountSheetContent(
    existing: MoneyAccountEntity?,
    currentBalance: BigDecimal,
    currencyCode: String,
    palette: MoneyPalette,
    onDismiss: () -> Unit,
    onSave: (name: String, type: String, openingRaw: String) -> Unit,
    onDelete: () -> Unit
) {
    var name by remember(existing?.id) { mutableStateOf(existing?.name ?: "") }
    var type by remember(existing?.id) { mutableStateOf(existing?.type ?: "bank") }
    var openingText by remember(existing?.id) {
        mutableStateOf(
            existing?.openingBalanceCents?.takeIf { it != 0L }?.let {
                MoneyMath.centsToBigDecimal(it).stripTrailingZeros().toPlainString()
            } ?: ""
        )
    }

    val openingDecimal = MoneyMath.parseDecimalOrNull(openingText) ?: MoneyMath.ZERO
    val netTxDelta = remember(existing?.id, currentBalance) {
        val oldOpening = existing?.openingBalanceCents?.let { MoneyMath.centsToBigDecimal(it) } ?: MoneyMath.ZERO
        currentBalance - oldOpening
    }
    val liveCurrentBalance = openingDecimal + netTxDelta

    SheetHeader(
        title = existing?.name ?: "New account",
        palette = palette,
        onDismiss = onDismiss
    )

    Text(
        text = "Account name",
        fontFamily = OnboardingInterFamily,
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
        color = palette.secondaryText,
        modifier = Modifier.padding(start = 4.dp, bottom = 6.dp)
    )
    MoneyStyledTextField(
        value = name,
        onValueChange = { name = it },
        placeholder = "For example Main bank",
        palette = palette,
        testTagName = "account_name_input"
    )

    Spacer(modifier = Modifier.height(12.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        Column(modifier = Modifier.weight(1.2f)) {
            Text(
                text = "Opening balance",
                fontFamily = OnboardingInterFamily,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = palette.secondaryText,
                modifier = Modifier.padding(start = 4.dp, bottom = 6.dp)
            )
            MoneyStyledTextField(
                value = openingText,
                onValueChange = { openingText = it },
                placeholder = "0.00",
                keyboardType = KeyboardType.Decimal,
                palette = palette,
                testTagName = "account_opening_balance_input"
            )
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(22.dp))
                .background(palette.secondarySurface)
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Text(
                text = "Current balance",
                fontFamily = OnboardingInterFamily,
                fontSize = 12.sp,
                color = palette.secondaryText
            )
            Text(
                text = MoneyCurrencies.format(liveCurrentBalance, currencyCode, 2),
                fontFamily = OnboardingInterFamily,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = palette.primaryText,
                modifier = Modifier.testTag("account_computed_current_balance")
            )
        }
    }

    Spacer(modifier = Modifier.height(14.dp))
    Text(
        text = "Type",
        fontFamily = OnboardingInterFamily,
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
        color = palette.secondaryText,
        modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
    )
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        MoneyOnboardingCatalog.accountTypes.forEach { (typeKey, iconKey) ->
            MoneyChip(
                label = MoneyOnboardingCatalog.accountTypeLabel(typeKey),
                selected = type == typeKey,
                leadingIcon = MoneyIcons.resolve(iconKey),
                palette = palette,
                onClick = { type = typeKey }
            )
        }
    }

    Spacer(modifier = Modifier.height(16.dp))
    MoneyPrimaryPillButton(
        text = "Save account",
        palette = palette,
        testTagName = "account_save_button",
        onClick = { onSave(name, type, openingText) }
    )
    if (existing != null) {
        Spacer(modifier = Modifier.height(8.dp))
        MoneyOutlinePillButton(
            text = "Delete account",
            palette = palette,
            testTagName = "account_delete_button",
            onClick = onDelete
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MoneyGoalSheetContent(
    existing: MoneyGoalEntity?,
    savedAmount: BigDecimal,
    liveSummary: MoneyGoalSummary?,
    currencyCode: String,
    accounts: List<MoneyAccountEntity>,
    palette: MoneyPalette,
    onDismiss: () -> Unit,
    onAddContribution: (amountToAdd: BigDecimal, sourceAccountId: String?) -> Unit,
    onSave: (name: String, note: String, icon: String, targetRaw: String, targetDate: String?) -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    var name by remember(existing?.id) { mutableStateOf(existing?.name ?: "") }
    var note by remember(existing?.id) { mutableStateOf(existing?.note ?: "") }
    var targetText by remember(existing?.id) {
        mutableStateOf(
            existing?.targetAmountCents?.let {
                MoneyMath.centsToBigDecimal(it).stripTrailingZeros().toPlainString()
            } ?: ""
        )
    }
    var targetDate by remember(existing?.id) { mutableStateOf(existing?.targetDate ?: "") }
    var icon by remember(existing?.id) { mutableStateOf(existing?.icon ?: "plane") }
    var selectedSourceAccountId by remember(existing?.id) { mutableStateOf<String?>(null) }

    val displaySaved = liveSummary?.savedAmount ?: savedAmount

    SheetHeader(
        title = existing?.name ?: "New goal",
        palette = palette,
        onDismiss = onDismiss
    )

    Text(
        text = "Goal name",
        fontFamily = OnboardingInterFamily,
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
        color = palette.secondaryText,
        modifier = Modifier.padding(start = 4.dp, bottom = 6.dp)
    )
    MoneyStyledTextField(
        value = name,
        onValueChange = { name = it },
        placeholder = "For example Emergency fund",
        palette = palette,
        testTagName = "goal_name_input"
    )

    Spacer(modifier = Modifier.height(12.dp))
    Text(
        text = "Note (optional)",
        fontFamily = OnboardingInterFamily,
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
        color = palette.secondaryText,
        modifier = Modifier.padding(start = 4.dp, bottom = 6.dp)
    )
    MoneyStyledTextField(
        value = note,
        onValueChange = { note = it },
        placeholder = "For example 3 months of costs",
        palette = palette
    )

    Spacer(modifier = Modifier.height(12.dp))
    Text(
        text = "Target amount",
        fontFamily = OnboardingInterFamily,
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
        color = palette.secondaryText,
        modifier = Modifier.padding(start = 4.dp, bottom = 6.dp)
    )
    MoneyStyledTextField(
        value = targetText,
        onValueChange = { targetText = it },
        placeholder = "2500",
        keyboardType = KeyboardType.Decimal,
        palette = palette,
        testTagName = "goal_target_input"
    )

    Spacer(modifier = Modifier.height(12.dp))
    Text(
        text = "Target date (optional)",
        fontFamily = OnboardingInterFamily,
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
        color = palette.secondaryText,
        modifier = Modifier.padding(start = 4.dp, bottom = 6.dp)
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .height(52.dp)
                .clip(RoundedCornerShape(25.dp))
                .background(palette.secondarySurface)
                .clickable(role = Role.Button) {
                    val seedDate = targetDate.takeIf { MoneyDate.isValidIsoDate(it) }
                        ?: MoneyDate.addMonths(MoneyDate.todayIso(), 6)
                    showAndroidDatePicker(context, seedDate) { picked -> targetDate = picked }
                }
                .padding(horizontal = 16.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Text(
                text = targetDate.ifBlank { "Pick target date" },
                fontFamily = OnboardingInterFamily,
                fontSize = 14.sp,
                color = if (targetDate.isBlank()) palette.secondaryText else palette.primaryText
            )
        }
        if (targetDate.isNotBlank()) {
            MoneyChip(
                label = "Clear",
                selected = false,
                palette = palette,
                onClick = { targetDate = "" }
            )
        }
    }

    if (existing != null) {
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = "Add money (${MoneyCurrencies.format(displaySaved, currencyCode, 0)} saved)",
            fontFamily = OnboardingInterFamily,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = palette.secondaryText,
            modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(10, 50, 100, 500).forEach { addVal ->
                val dec = BigDecimal(addVal)
                MoneyChip(
                    label = "+${MoneyCurrencies.format(dec, currencyCode, 0)}",
                    selected = false,
                    palette = palette,
                    testTagName = "goal_quick_add_$addVal",
                    onClick = { onAddContribution(dec, selectedSourceAccountId) }
                )
            }
        }

        if (accounts.isNotEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "From account (optional)",
                fontFamily = OnboardingInterFamily,
                fontSize = 12.sp,
                color = palette.secondaryText,
                modifier = Modifier.padding(start = 4.dp, bottom = 6.dp)
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MoneyChip(
                    label = "Not linked",
                    selected = selectedSourceAccountId == null,
                    palette = palette,
                    onClick = { selectedSourceAccountId = null }
                )
                accounts.forEach { acc ->
                    MoneyChip(
                        label = acc.name,
                        selected = selectedSourceAccountId == acc.id,
                        leadingIcon = MoneyIcons.resolve(acc.icon),
                        palette = palette,
                        onClick = { selectedSourceAccountId = acc.id }
                    )
                }
            }
        }
    }

    Spacer(modifier = Modifier.height(14.dp))
    Text(
        text = "Icon",
        fontFamily = OnboardingInterFamily,
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
        color = palette.secondaryText,
        modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
    )
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        MoneyIcons.goalIconKeys.forEach { iconKey ->
            val selected = icon == iconKey
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(if (selected) palette.primaryAction else palette.secondarySurface)
                    .clickable(role = Role.Button) { icon = iconKey },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = MoneyIcons.resolve(iconKey),
                    contentDescription = MoneyIcons.labelFor(iconKey),
                    tint = if (selected) palette.onPrimaryAction else palette.primaryText,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }

    Spacer(modifier = Modifier.height(16.dp))
    MoneyPrimaryPillButton(
        text = "Save goal",
        palette = palette,
        testTagName = "goal_save_button",
        onClick = {
            onSave(name, note, icon, targetText, targetDate.takeIf { it.isNotBlank() })
        }
    )
    if (existing != null) {
        Spacer(modifier = Modifier.height(8.dp))
        MoneyOutlinePillButton(
            text = "Delete goal",
            palette = palette,
            testTagName = "goal_delete_button",
            onClick = onDelete
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MoneySubscriptionSheetContent(
    existing: MoneySubscriptionEntity?,
    initialDaysUnused: Int,
    palette: MoneyPalette,
    onDismiss: () -> Unit,
    onSave: (name: String, amountRaw: String, cycle: String, nextDueOn: String, usedDaysAgo: Int) -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    var name by remember(existing?.id) { mutableStateOf(existing?.name ?: "") }
    var amountText by remember(existing?.id) {
        mutableStateOf(
            existing?.amountCents?.let {
                MoneyMath.centsToBigDecimal(it).stripTrailingZeros().toPlainString()
            } ?: ""
        )
    }
    var cycle by remember(existing?.id) { mutableStateOf(existing?.cycle ?: "monthly") }
    var nextDueOn by remember(existing?.id) {
        mutableStateOf(existing?.nextDueOn ?: MoneyDate.addDays(MoneyDate.todayIso(), 7))
    }
    var usedDaysAgo by remember(existing?.id) {
        mutableIntStateOf(
            when {
                initialDaysUnused <= 7 -> 3
                initialDaysUnused <= 30 -> 14
                initialDaysUnused <= 60 -> 45
                else -> 90
            }
        )
    }

    SheetHeader(
        title = existing?.name ?: "New subscription",
        palette = palette,
        onDismiss = onDismiss
    )

    Text(
        text = "Name",
        fontFamily = OnboardingInterFamily,
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
        color = palette.secondaryText,
        modifier = Modifier.padding(start = 4.dp, bottom = 6.dp)
    )
    MoneyStyledTextField(
        value = name,
        onValueChange = { name = it },
        placeholder = "For example Spotify",
        palette = palette,
        testTagName = "sub_name_input"
    )

    Spacer(modifier = Modifier.height(12.dp))
    Text(
        text = "Amount",
        fontFamily = OnboardingInterFamily,
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
        color = palette.secondaryText,
        modifier = Modifier.padding(start = 4.dp, bottom = 6.dp)
    )
    MoneyStyledTextField(
        value = amountText,
        onValueChange = { amountText = it },
        placeholder = "10.99",
        keyboardType = KeyboardType.Decimal,
        palette = palette,
        testTagName = "sub_amount_input"
    )

    Spacer(modifier = Modifier.height(12.dp))
    Text(
        text = "Repeat",
        fontFamily = OnboardingInterFamily,
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
        color = palette.secondaryText,
        modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
    )
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        listOf("weekly" to "Weekly", "monthly" to "Monthly", "yearly" to "Yearly").forEach { (key, label) ->
            MoneyChip(
                label = label,
                selected = cycle.equals(key, ignoreCase = true),
                palette = palette,
                onClick = { cycle = key }
            )
        }
    }

    Spacer(modifier = Modifier.height(12.dp))
    Text(
        text = "Next payment",
        fontFamily = OnboardingInterFamily,
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
        color = palette.secondaryText,
        modifier = Modifier.padding(start = 4.dp, bottom = 6.dp)
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(RoundedCornerShape(25.dp))
            .background(palette.secondarySurface)
            .clickable(role = Role.Button) {
                showAndroidDatePicker(context, nextDueOn) { picked -> nextDueOn = picked }
            }
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Text(
            text = nextDueOn,
            fontFamily = OnboardingInterFamily,
            fontSize = 14.sp,
            color = palette.primaryText
        )
    }

    Spacer(modifier = Modifier.height(12.dp))
    Text(
        text = "How often do you use it?",
        fontFamily = OnboardingInterFamily,
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
        color = palette.secondaryText,
        modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
    )
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        listOf(3 to "Often", 14 to "Sometimes", 45 to "Rarely", 90 to "Never").forEach { (days, label) ->
            MoneyChip(
                label = label,
                selected = usedDaysAgo == days,
                palette = palette,
                onClick = { usedDaysAgo = days }
            )
        }
    }

    Spacer(modifier = Modifier.height(16.dp))
    MoneyPrimaryPillButton(
        text = "Save",
        palette = palette,
        testTagName = "sub_save_button",
        onClick = { onSave(name, amountText, cycle, nextDueOn, usedDaysAgo) }
    )
    if (existing != null) {
        Spacer(modifier = Modifier.height(8.dp))
        MoneyOutlinePillButton(
            text = "Delete",
            palette = palette,
            testTagName = "sub_delete_button",
            onClick = onDelete
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MoneyCategorySheetContent(
    existing: MoneyCategoryEntity?,
    initialKind: String,
    palette: MoneyPalette,
    onDismiss: () -> Unit,
    onSave: (name: String, icon: String, kind: String) -> Unit,
    onDelete: () -> Unit
) {
    var name by remember(existing?.id) { mutableStateOf(existing?.name ?: "") }
    var icon by remember(existing?.id) { mutableStateOf(existing?.icon ?: "star") }
    var kind by remember(existing?.id) { mutableStateOf(existing?.kind ?: initialKind) }

    SheetHeader(
        title = if (existing != null) "Edit category" else "New category",
        palette = palette,
        onDismiss = onDismiss
    )

    if (existing == null) {
        SegmentedTwoWayToggle(
            leftLabel = "Expense",
            leftSelected = kind == "expense",
            rightLabel = "Income",
            palette = palette,
            leftTag = "cat_kind_expense",
            rightTag = "cat_kind_income",
            onSelectLeft = { kind = "expense" },
            onSelectRight = { kind = "income" }
        )
        Spacer(modifier = Modifier.height(12.dp))
    }

    MoneyStyledTextField(
        value = name,
        onValueChange = { name = it },
        placeholder = "Category name",
        palette = palette,
        testTagName = "cat_name_input"
    )

    Spacer(modifier = Modifier.height(14.dp))
    Text(
        text = "Icon",
        fontFamily = OnboardingInterFamily,
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
        color = palette.secondaryText,
        modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
    )
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        MoneyIcons.allCategoryIconKeys.forEach { iconKey ->
            val selected = icon == iconKey
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(if (selected) palette.primaryAction else palette.secondarySurface)
                    .clickable(role = Role.Button) { icon = iconKey },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = MoneyIcons.resolve(iconKey),
                    contentDescription = MoneyIcons.labelFor(iconKey),
                    tint = if (selected) palette.onPrimaryAction else palette.primaryText,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }

    Spacer(modifier = Modifier.height(16.dp))
    MoneyPrimaryPillButton(
        text = "Save category",
        palette = palette,
        testTagName = "cat_save_button",
        onClick = { onSave(name, icon, kind) }
    )
    if (existing != null) {
        Spacer(modifier = Modifier.height(8.dp))
        MoneyOutlinePillButton(
            text = "Delete category",
            palette = palette,
            testTagName = "cat_delete_button",
            onClick = onDelete
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MoneySettingsSheetContent(
    currencyCode: String,
    monthlyBudget: BigDecimal?,
    aiDataAccessTier: String,
    aiAccessDecidedAt: String?,
    syncStatus: MoneySyncStatus,
    pendingSyncCount: Int,
    userId: String,
    palette: MoneyPalette,
    onDismiss: () -> Unit,
    onSelectQuickCurrency: (String) -> Unit,
    onOpenCurrencyPicker: () -> Unit,
    onOpenOpeningBalances: () -> Unit,
    onUpdateBudget: (String) -> Unit,
    onUpdateAiAccess: (String) -> Unit,
    onSyncNow: () -> Unit,
    onTakeTourAgain: () -> Unit,
    onRedoSetup: () -> Unit,
    onExportAllCsv: () -> Unit,
    onBackToDexCalc: () -> Unit
) {
    var budgetText by remember(monthlyBudget) {
        mutableStateOf(
            monthlyBudget?.takeIf { it > BigDecimal.ZERO }?.stripTrailingZeros()?.toPlainString() ?: ""
        )
    }

    SheetHeader(
        title = "Settings",
        palette = palette,
        onDismiss = onDismiss
    )

    // Currency section (NO Dark/Light switch; theme follows DexCalc app theme)
    Text(
        text = "Default currency",
        fontFamily = OnboardingInterFamily,
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
        color = palette.secondaryText,
        modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
    )
    MoneyCurrencyChipsRow(
        selectedCode = currencyCode,
        palette = palette,
        onSelectQuick = onSelectQuickCurrency,
        onOpenMore = onOpenCurrencyPicker
    )

    Spacer(modifier = Modifier.height(14.dp))
    // Opening balances row -> navigates to Manage > Accounts (per Spec §4 / Approval #2)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(palette.secondarySurface)
            .testTag("settings_opening_balances_row")
            .clickable(role = Role.Button, onClick = onOpenOpeningBalances)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Opening balances",
                fontFamily = OnboardingInterFamily,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.primaryText
            )
            Text(
                text = "Set opening balance per account in Manage → Accounts",
                fontFamily = OnboardingInterFamily,
                fontSize = 12.sp,
                color = palette.secondaryText
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = "Open accounts",
            tint = palette.secondaryText,
            modifier = Modifier.size(20.dp)
        )
    }

    Spacer(modifier = Modifier.height(14.dp))
    val isGuestUser = userId == MoneyRepository.LOCAL_USER_ID || userId.startsWith("guest:")
    val syncSubtitle = when {
        isGuestUser || syncStatus is MoneySyncStatus.LocalOnly ->
            "Guest mode stays on this device. Sign in to back up and sync."
        syncStatus is MoneySyncStatus.Syncing ->
            if (pendingSyncCount > 0) "Syncing $pendingSyncCount pending changes…" else "Syncing with your account…"
        syncStatus is MoneySyncStatus.Synced -> {
            val count = maxOf(pendingSyncCount, syncStatus.pendingCount)
            if (count > 0) "Up to date except $count pending local edits" else "Up to date with your DexCalc account"
        }
        syncStatus is MoneySyncStatus.Offline ->
            if (pendingSyncCount > 0) "Offline — $pendingSyncCount changes queued" else "Offline — will sync when connected"
        syncStatus is MoneySyncStatus.AuthRequired ->
            syncStatus.reason.ifBlank { "Sign in again to resume cloud sync" }
        syncStatus is MoneySyncStatus.Error ->
            syncStatus.message.ifBlank { "Sync paused. Tap retry to try again." }
        else ->
            if (pendingSyncCount > 0) "$pendingSyncCount changes ready to sync" else "Ready to sync"
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(palette.secondarySurface)
            .testTag("settings_sync_status_row")
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Cloud sync",
                fontFamily = OnboardingInterFamily,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.primaryText
            )
            Text(
                text = syncSubtitle,
                fontFamily = OnboardingInterFamily,
                fontSize = 12.sp,
                color = palette.secondaryText
            )
        }
        if (!isGuestUser && syncStatus !is MoneySyncStatus.LocalOnly) {
            val isSyncingNow = syncStatus is MoneySyncStatus.Syncing
            val actionLabel = when {
                isSyncingNow -> "Syncing…"
                syncStatus is MoneySyncStatus.Offline || syncStatus is MoneySyncStatus.Error -> "Retry"
                else -> "Sync now"
            }
            Box(
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .testTag("settings_sync_now_button")
                    .clickable(enabled = !isSyncingNow, role = Role.Button, onClick = onSyncNow),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(palette.surface)
                        .border(1.dp, palette.divider, RoundedCornerShape(16.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = actionLabel,
                        fontFamily = OnboardingInterFamily,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.primaryText
                    )
                }
            }
        }
    }

    Spacer(modifier = Modifier.height(14.dp))
    Text(
        text = "Monthly spending budget",
        fontFamily = OnboardingInterFamily,
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
        color = palette.secondaryText,
        modifier = Modifier.padding(start = 4.dp, bottom = 6.dp)
    )
    MoneyStyledTextField(
        value = budgetText,
        onValueChange = {
            budgetText = it
            onUpdateBudget(it)
        },
        placeholder = "Optional",
        keyboardType = KeyboardType.Decimal,
        palette = palette,
        testTagName = "settings_budget_input"
    )

    Spacer(modifier = Modifier.height(14.dp))
    Text(
        text = "AI access",
        fontFamily = OnboardingInterFamily,
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
        color = palette.secondaryText,
        modifier = Modifier.padding(start = 4.dp, bottom = 4.dp)
    )
    Text(
        text = if (aiAccessDecidedAt.isNullOrBlank()) {
            "Not yet confirmed — finish onboarding or pick a tier below."
        } else {
            "Current access: ${
                when (aiDataAccessTier) {
                    "full" -> "Full (transactions & notes)"
                    "summary" -> "Summary only"
                    else -> "Off"
                }
            }"
        },
        fontFamily = OnboardingInterFamily,
        fontSize = 12.sp,
        color = palette.secondaryText,
        modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
    )
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        listOf(
            "full" to "Full access",
            "summary" to "Summary only",
            "off" to "Turn off"
        ).forEach { (tier, label) ->
            MoneyChip(
                label = label,
                selected = aiDataAccessTier == tier && !aiAccessDecidedAt.isNullOrBlank(),
                palette = palette,
                testTagName = "settings_ai_tier_$tier",
                onClick = { onUpdateAiAccess(tier) }
            )
        }
    }

    Spacer(modifier = Modifier.height(18.dp))
    MoneySecondaryPillButton(
        text = "Take the tour again",
        palette = palette,
        testTagName = "settings_take_tour",
        onClick = onTakeTourAgain
    )
    Spacer(modifier = Modifier.height(8.dp))
    MoneySecondaryPillButton(
        text = "Redo setup questions",
        palette = palette,
        testTagName = "settings_redo_setup",
        onClick = onRedoSetup
    )
    Spacer(modifier = Modifier.height(8.dp))
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(palette.secondarySurface)
            .testTag("settings_export_all")
            .clickable(role = Role.Button, onClick = onExportAllCsv),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)
    ) {
        Icon(
            imageVector = MoneyIcons.resolve("dl"),
            contentDescription = null,
            tint = palette.primaryText,
            modifier = Modifier.size(19.dp)
        )
        Text(
            text = "Export all data",
            fontFamily = OnboardingInterFamily,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.primaryText
        )
    }
    Spacer(modifier = Modifier.height(8.dp))
    MoneyOutlinePillButton(
        text = "Back to DexCalc",
        palette = palette,
        testTagName = "settings_back_to_dexcalc",
        onClick = onBackToDexCalc
    )
}

@Composable
fun MoneyCurrencyPickerOverlay(
    selectedCode: String,
    palette: MoneyPalette,
    onSelectCurrency: (String) -> Unit,
    onClose: () -> Unit
) {
    BackHandler { onClose() }
    var search by remember { mutableStateOf("") }
    val filtered = remember(search) {
        val q = search.trim().lowercase(Locale.US)
        if (q.isEmpty()) MoneyCurrencies.all
        else MoneyCurrencies.all.filter {
            it.code.lowercase(Locale.US).contains(q) || it.name.lowercase(Locale.US).contains(q)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 14.dp)
            .testTag("money_currency_picker")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(palette.surface)
                    .clickable(role = Role.Button, onClick = onClose),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = palette.primaryText,
                    modifier = Modifier.size(20.dp)
                )
            }
            Text(
                text = "Default currency",
                fontFamily = OnboardingInterFamily,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = palette.primaryText
            )
        }

        MoneyStyledTextField(
            value = search,
            onValueChange = { search = it },
            placeholder = "Search currency or code",
            palette = palette,
            testTagName = "currency_picker_search"
        )
        Spacer(modifier = Modifier.height(10.dp))

        if (filtered.isEmpty()) {
            Text(
                text = "No match. Try the currency code.",
                fontFamily = OnboardingInterFamily,
                fontSize = 14.sp,
                color = palette.secondaryText,
                modifier = Modifier.padding(top = 12.dp)
            )
        } else {
            LazyColumn(modifier = Modifier.weight(1f)) {
                items(filtered, key = { it.code }) { currency ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 56.dp)
                            .clickable(role = Role.Button) { onSelectCurrency(currency.code) }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(palette.secondarySurface),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (currency.symbol.length > 3) currency.code else currency.symbol,
                                fontFamily = OnboardingInterFamily,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = palette.primaryText
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = currency.name,
                                fontFamily = OnboardingInterFamily,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.primaryText
                            )
                            Text(
                                text = currency.code,
                                fontFamily = OnboardingInterFamily,
                                fontSize = 12.sp,
                                color = palette.secondaryText
                            )
                        }
                        if (currency.code.equals(selectedCode, ignoreCase = true)) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = "Selected",
                                tint = palette.positiveAccent,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    HorizontalDivider(color = palette.rowDivider)
                }
            }
        }
    }
}

fun showAndroidDatePicker(
    context: Context,
    initialIsoDate: String,
    onPicked: (String) -> Unit
) {
    val parts = initialIsoDate.split("-")
    val cal = Calendar.getInstance(Locale.US)
    val year = parts.getOrNull(0)?.toIntOrNull() ?: cal.get(Calendar.YEAR)
    val month = (parts.getOrNull(1)?.toIntOrNull() ?: (cal.get(Calendar.MONTH) + 1)) - 1
    val day = parts.getOrNull(2)?.toIntOrNull() ?: cal.get(Calendar.DAY_OF_MONTH)
    DatePickerDialog(
        context,
        { _, y, m, d ->
            onPicked(String.format(Locale.US, "%04d-%02d-%02d", y, m + 1, d))
        },
        year,
        month,
        day
    ).show()
}
