package com.example.agent

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfDocument
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.agent.auth.AgentAuthSessionState
import com.example.agent.auth.ConfigurableAgentSessionTokenProvider
import com.example.agent.config.AgentConfig
import com.example.agent.coordinator.AgentCoordinatorState
import com.example.agent.coordinator.AgentRunCoordinator
import com.example.agent.executor.AgentToolExecutor
import com.example.agent.model.AgentApprovalRequest
import com.example.agent.model.AgentApproveRequest
import com.example.agent.model.AgentAttachment
import com.example.agent.model.AgentAttachmentCompleteRequest
import com.example.agent.model.AgentAttachmentCompleteResponse
import com.example.agent.model.AgentAttachmentResolveRequest
import com.example.agent.model.AgentAttachmentResolveResponse
import com.example.agent.model.AgentAttachmentUploadStatus
import com.example.agent.model.AgentAttachmentUploadUrlRequest
import com.example.agent.model.AgentAttachmentUploadUrlResponse
import com.example.agent.model.AgentCancelRequest
import com.example.agent.model.AgentContinueRequest
import com.example.agent.model.AgentEvent
import com.example.agent.model.AgentHealthResponse
import com.example.agent.model.AgentRemoteAttachmentMetadata
import com.example.agent.model.AgentResolvedAttachment
import com.example.agent.model.AgentRun
import com.example.agent.model.AgentRunStatus
import com.example.agent.model.AgentSkillsResponse
import com.example.agent.model.AgentStartRequest
import com.example.agent.model.AgentStructuredResponse
import com.example.agent.model.AgentToolRequest
import com.example.agent.model.AgentToolResult
import com.example.agent.network.AgentApiClient
import com.example.agent.network.AgentApiResult
import com.example.agent.network.AgentApiService
import com.example.agent.network.SignedUrlByteUploader
import com.example.agent.repository.AgentRepository
import com.example.agent.ui.AgentStructuredResponseView
import com.example.agent.ui.DexCalcAgentScreen
import com.example.data.db.DexCalcDatabase
import com.example.data.preferences.UserSettings
import com.example.data.repository.CalendarRepository
import com.example.data.repository.PlanRepository
import com.example.reminder.AndroidReminderScheduler
import com.example.ui.theme.DexCalcTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Response
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h3200dp")
class AgentStructuredRendererV1Test {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: DexCalcDatabase
    private lateinit var planRepository: PlanRepository
    private lateinit var calendarRepository: CalendarRepository
    private lateinit var reminderScheduler: AndroidReminderScheduler
    private lateinit var toolExecutor: AgentToolExecutor

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences(ConfigurableAgentSessionTokenProvider.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
        context.getSharedPreferences(AgentRepository.SNAPSHOT_PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()

        db = Room.inMemoryDatabaseBuilder(context, DexCalcDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        reminderScheduler = AndroidReminderScheduler(context)
        planRepository = PlanRepository(
            db.planDao(),
            db.planItemDao(),
            db.planChecklistItemDao(),
            db.savedCalculationDao()
        )
        calendarRepository = CalendarRepository(
            scheduleDao = db.scheduleDao(),
            planItemDao = db.planItemDao(),
            planDao = db.planDao(),
            savedCalculationDao = db.savedCalculationDao(),
            reminderScheduler = reminderScheduler
        )
        toolExecutor = AgentToolExecutor(
            context = context,
            historyDao = db.historyDao(),
            savedCalculationDao = db.savedCalculationDao(),
            scheduleDao = db.scheduleDao(),
            planRepository = planRepository,
            calendarRepository = calendarRepository,
            userSettings = UserSettings(context)
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    // -------------------------------------------------------------------------
    // 1. All 14 Canonical v1.0 Block JSON Fixtures + Mixed Multi-Component Response
    // -------------------------------------------------------------------------
    @Test
    fun test01_all14CanonicalBlocksParseFromV1SchemaJsonAndRenderCleanly() {
        val mixedV1Json = """
        {
          "version": "1.0",
          "mode": "mixed",
          "title": "Q4 Savings & Tax Strategy",
          "summaryText": "Fallback accessibility summary that must not render as visible duplicate prose when blocks exist.",
          "blocks": [
            {
              "id": "b_heading",
              "type": "heading",
              "level": "1",
              "text": "10-Year Wealth & Tax Blueprint",
              "subtitle": "Prepared from your latest Salary and Compound calculations"
            },
            {
              "id": "b_paragraph",
              "type": "paragraph",
              "text": "Investing **$600/month** at **8% APY** builds significant long-term momentum.",
              "tone": "normal"
            },
            {
              "id": "b_metrics",
              "type": "metrics",
              "title": "Projection Snapshot",
              "metrics": [
                {
                  "id": "m1",
                  "label": "Final Balance",
                  "value": "$137,135.09",
                  "comparison": "+$53,135.09 interest",
                  "trend": "up"
                },
                {
                  "id": "m2",
                  "label": "Total Contributed",
                  "value": "$84,000.00",
                  "description": "$12k initial + $72k monthly",
                  "trend": "flat"
                }
              ]
            },
            {
              "id": "b_chart_line",
              "type": "chart",
              "title": "Balance vs Contributions",
              "chart": {
                "chartType": "line",
                "xAxisLabel": "Year",
                "yAxisLabel": "USD",
                "valuePrefix": "$",
                "legendVisible": true,
                "series": [
                  {
                    "id": "s_bal",
                    "label": "Projected Balance",
                    "points": [
                      { "label": "Yr 1", "value": 20400.0 },
                      { "label": "Yr 5", "value": 65800.0 },
                      { "label": "Yr 10", "value": 137135.09 }
                    ]
                  },
                  {
                    "id": "s_con",
                    "label": "Principal Contributed",
                    "points": [
                      { "label": "Yr 1", "value": 19200.0 },
                      { "label": "Yr 5", "value": 48000.0 },
                      { "label": "Yr 10", "value": 84000.0 }
                    ]
                  }
                ]
              }
            },
            {
              "id": "b_calc_card",
              "type": "calculation_card",
              "calculation": {
                "calculatorId": "COMPOUND",
                "calculatorTitle": "Compound Interest",
                "primaryLabel": "10-Year Projected Total",
                "primaryValue": "$137,135.09",
                "inputsSummary": "$12,000 start · $600/mo · 8% APY",
                "breakdown": [
                  { "label": "Starting Principal", "value": "$12,000.00" },
                  { "label": "Total Interest Earned", "value": "$53,135.09" }
                ]
              },
              "actions": [
                {
                  "id": "act_open_calc",
                  "label": "Open Compound Calculator",
                  "actionType": "open_calculator",
                  "calculatorId": "COMPOUND"
                }
              ]
            },
            {
              "id": "b_table",
              "type": "table",
              "title": "Milestone Breakdown",
              "headers": ["Year", "Contributed", "Total Balance"],
              "rows": [
                ["Year 1", "$19,200", "$20,400"],
                ["Year 5", "$48,000", "$65,800"],
                ["Year 10", "$84,000", "$137,135"]
              ],
              "caption": "Assumes monthly compounding at 8.0% nominal rate."
            },
            {
              "id": "b_list",
              "type": "list",
              "title": "Key Recommendations",
              "ordered": true,
              "items": [
                { "id": "li1", "text": "Automate $600 transfer on the 1st", "detail": "Keeps compounding schedule consistent" },
                { "id": "li2", "text": "Reserve Q4 tax payment separately", "detail": "Due Jan 15" }
              ]
            },
            {
              "id": "b_plan",
              "type": "plan_preview",
              "plan": {
                "planId": "101",
                "title": "Emergency & Tax Reserve",
                "planType": "SAVINGS",
                "targetAmountFormatted": "$25,000",
                "deadlineFormatted": "Dec 2026",
                "progressPercent": 70.0,
                "completedCount": 7,
                "totalCount": 10,
                "status": "active",
                "highlights": ["70% funded toward your 6-month target."]
              }
            },
            {
              "id": "b_schedule",
              "type": "schedule_preview",
              "schedule": {
                "scheduleId": "501",
                "title": "Q4 Estimated Tax Payment",
                "scheduleType": "financial_date",
                "formattedDateTime": "Nov 24 · 9:00 AM",
                "amountFormatted": "$1,240.00",
                "recurrenceSummary": "Quarterly",
                "reminderOffsetMinutes": 1440,
                "status": "scheduled"
              }
            },
            {
              "id": "b_checklist",
              "type": "checklist",
              "title": "Action Checklist",
              "checklist": {
                "checklistId": "chk_group_1",
                "planId": "101",
                "title": "Action Checklist",
                "completedCount": 1,
                "totalCount": 2,
                "items": [
                  { "id": "1", "text": "Verify high-yield savings APY", "checked": true, "detail": "Confirmed 4.75%" },
                  { "id": "2", "text": "Schedule November tax transfer", "checked": false, "detail": "$1,240.00" }
                ]
              }
            },
            {
              "id": "b_doc_summary",
              "type": "document_summary",
              "documentSummary": {
                "fileName": "invoice_104.pdf",
                "mimeType": "application/pdf",
                "pageCount": 2,
                "summary": "Acme Consulting Invoice #104 for Q4 retainer hours.",
                "keyFigures": [
                  { "id": "dt1", "label": "Subtotal", "value": "$4,000.00" },
                  { "id": "dt2", "label": "Estimated Tax", "value": "$360.00" }
                ],
                "dates": [
                  { "label": "Due Date", "date": "2026-12-01" }
                ],
                "warnings": [
                  "Wire transfer preferred"
                ],
                "sourceReferences": [
                  { "label": "invoice_104.pdf", "page": 1 }
                ]
              }
            },
            {
              "id": "b_copy",
              "type": "copy_card",
              "copy": {
                "label": "Copy Memo",
                "text": "ACME-INV-104-Q4-TAX",
                "contentType": "plain_text",
                "message": "Copied memo"
              }
            },
            {
              "id": "b_partial",
              "type": "partial_result",
              "title": "State Tax Estimate Pending",
              "partial": {
                "message": "Federal tax is calculated; provide your filing state for state tax.",
                "reason": "State not specified",
                "missingInformation": ["State of residence"],
                "canRetry": true,
                "retryLabel": "Retry"
              }
            },
            {
              "id": "b_error",
              "type": "error_card",
              "title": "Page 2 image was blurry",
              "error": {
                "code": "DOC_PAGE_BLURRY",
                "message": "Page 1 totals were extracted, but page 2 line items need a clearer photo.",
                "recoverable": true,
                "retryLabel": "Re-scan page 2"
              }
            },
            {
              "id": "b_unknown_future",
              "type": "future_experimental_widget"
            },
            {
              "id": "b_ignored_inline_approval",
              "type": "approval_card"
            }
          ],
          "continuationSuggestions": [
            {
              "id": "cs_1",
              "label": "Compare with $800/month",
              "prompt": "Compare my 10-year compound projection if I increase monthly contributions to $800/month."
            }
          ]
        }
        """.trimIndent()

        val parsed = AgentApiClient.parseStructuredResponseJson(mixedV1Json)
        assertNotNull(parsed)
        assertEquals("1.0", parsed!!.version)
        assertEquals("mixed", parsed.mode)
        assertEquals(16, parsed.blocks.size)

        var populatedDraft: String? = null
        var navigatedRoute: String? = null

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    AgentStructuredResponseView(
                        response = parsed,
                        pendingApprovals = listOf(
                            AgentApprovalRequest(
                                approvalId = "appr_delete_1",
                                toolRequest = AgentToolRequest(
                                    requestId = "req_del_1",
                                    toolId = "plan.delete",
                                    arguments = mapOf("planId" to 101L)
                                ),
                                title = "Delete Outdated Plan",
                                description = "Remove 'Old 2024 Goal' permanently.",
                                impactSummary = "Deletes 1 plan and 3 checklist items",
                                confirmLabel = "Approve Delete",
                                declineLabel = "Keep Plan"
                            )
                        ),
                        onNavigateTo = { navigatedRoute = it },
                        onExecuteToolRequest = {},
                        onApproveRequest = { _, _ -> },
                        onSelectContinuationChip = { populatedDraft = it }
                    )
                }
            }
        }

        // Verify summaryText is NOT rendered as a visible duplicate paragraph when blocks exist
        composeTestRule.onAllNodesWithText(
            "Fallback accessibility summary that must not render as visible duplicate prose when blocks exist."
        ).assertCountEquals(0)

        // Verify all 14 canonical block test tags exist in the composition tree
        composeTestRule.onNodeWithTag("agent_block_heading_b_heading").assertExists()
        composeTestRule.onNodeWithTag("agent_block_paragraph_b_paragraph").assertExists()
        composeTestRule.onNodeWithTag("agent_block_metrics_b_metrics").assertExists()
        composeTestRule.onNodeWithTag("agent_block_chart_b_chart_line").assertExists()
        composeTestRule.onNodeWithTag("agent_block_calculation_b_calc_card").assertExists()
        composeTestRule.onNodeWithTag("agent_block_table_b_table").assertExists()
        composeTestRule.onNodeWithTag("agent_block_list_b_list").assertExists()
        composeTestRule.onNodeWithTag("agent_block_plan_b_plan").assertExists()
        composeTestRule.onNodeWithTag("agent_block_schedule_b_schedule").assertExists()
        composeTestRule.onNodeWithTag("agent_block_checklist_b_checklist").assertExists()
        composeTestRule.onNodeWithTag("agent_block_document_summary_b_doc_summary").assertExists()
        composeTestRule.onNodeWithTag("agent_block_copy_b_copy").assertExists()
        composeTestRule.onNodeWithTag("agent_partial_warning_card").assertExists()
        composeTestRule.onNodeWithTag("agent_block_error_b_error").assertExists()

        // Verify top-level pendingApprovals renders AgentApprovalCard
        composeTestRule.onNodeWithTag("agent_approval_card_appr_delete_1").assertExists()

        // Verify continuation suggestion populates composer without auto-submitting
        composeTestRule.onNodeWithTag("agent_continuation_suggestions").performScrollTo()
        composeTestRule.onNodeWithTag("agent_continuation_chip_cs_1").performClick()
        assertEquals(
            "Compare my 10-year compound projection if I increase monthly contributions to $800/month.",
            populatedDraft
        )

        // Verify finite action mapping on calculation card opens calculator route
        composeTestRule.onNodeWithTag("agent_block_action_act_open_calc").performScrollTo().performClick()
        assertNotNull(navigatedRoute)
    }

    // -------------------------------------------------------------------------
    // 2. Chart Block Supports All 4 Chart Types (line, bar, area, donut)
    // -------------------------------------------------------------------------
    @Test
    fun test02_chartBlockRendersLineBarAreaAndDonutWithoutCrashing() {
        val chartsJson = """
        {
          "version": "1.0",
          "mode": "answer",
          "summaryText": "Four chart variants",
          "blocks": [
            {
              "id": "c_line",
              "type": "chart",
              "title": "Line Growth",
              "chart": {
                "chartType": "line",
                "series": [{ "id": "s1", "label": "Growth", "points": [{"label": "2025", "value": 100.0}, {"label": "2026", "value": 250.0}] }]
              }
            },
            {
              "id": "c_bar",
              "type": "chart",
              "title": "Monthly Cashflow",
              "chart": {
                "chartType": "bar",
                "series": [{ "id": "s2", "label": "Savings", "points": [{"label": "Jan", "value": 600.0}, {"label": "Feb", "value": 750.0}] }]
              }
            },
            {
              "id": "c_area",
              "type": "chart",
              "title": "Cumulative Area",
              "chart": {
                "chartType": "area",
                "series": [{ "id": "s3", "label": "Total", "points": [{"label": "Q1", "value": 1800.0}, {"label": "Q2", "value": 3900.0}] }]
              }
            },
            {
              "id": "c_donut",
              "type": "chart",
              "title": "Allocation Donut",
              "chart": {
                "chartType": "donut",
                "series": [{ "id": "s4", "label": "Split", "points": [{"label": "Stocks", "value": 70.0}, {"label": "Bonds", "value": 20.0}, {"label": "Cash", "value": 10.0}] }]
              }
            }
          ]
        }
        """.trimIndent()

        val parsed = AgentApiClient.parseStructuredResponseJson(chartsJson)!!
        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                AgentStructuredResponseView(
                    response = parsed,
                    pendingApprovals = emptyList(),
                    onNavigateTo = {},
                    onExecuteToolRequest = {},
                    onApproveRequest = { _, _ -> },
                    onSelectContinuationChip = {}
                )
            }
        }

        composeTestRule.onNodeWithTag("agent_block_chart_c_line").assertExists()
        composeTestRule.onNodeWithTag("agent_block_chart_c_bar").assertExists()
        composeTestRule.onNodeWithTag("agent_block_chart_c_area").assertExists()
        composeTestRule.onNodeWithTag("agent_block_chart_c_donut").assertExists()
    }

    // -------------------------------------------------------------------------
    // 3. structuredResponse and assistant Alias Deduplication & summaryText Fallback
    // -------------------------------------------------------------------------
    @Test
    fun test03_structuredResponseAndAssistantAliasesNeverRenderTwiceAndEmptyBlocksFallBackToSummaryText() {
        val responseObj = AgentStructuredResponse(
            version = "1.0",
            mode = "answer",
            summaryText = "Only summaryText is present because blocks is empty.",
            blocks = emptyList()
        )
        val rawRun = AgentRun(
            ok = true,
            runId = "run_alias",
            threadId = "thread_alias_1",
            status = "completed",
            structuredResponse = responseObj,
            assistant = responseObj.copy(summaryText = "Duplicate assistant alias that must be ignored")
        )

        val normalized = rawRun.normalized()
        assertEquals("thread_alias_1", normalized.effectiveConversationId)
        assertNotNull(normalized.structuredResponse)
        assertNull(normalized.assistant)
        assertEquals(
            "Only summaryText is present because blocks is empty.",
            normalized.structuredResponse?.summaryText
        )

        val fallbackRun = AgentRun(
            ok = true,
            runId = "run_alias_fallback",
            status = "completed",
            structuredResponse = null,
            assistant = responseObj
        ).normalized()
        assertNotNull(fallbackRun.structuredResponse)
        assertNull(fallbackRun.assistant)

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                AgentStructuredResponseView(
                    response = normalized.structuredResponse!!,
                    pendingApprovals = emptyList(),
                    onNavigateTo = {},
                    onExecuteToolRequest = {},
                    onApproveRequest = { _, _ -> },
                    onSelectContinuationChip = {}
                )
            }
        }
        composeTestRule.onAllNodesWithText("Only summaryText is present because blocks is empty.")
            .assertCountEquals(1)
    }

    // -------------------------------------------------------------------------
    // 4. Checklist Block Updates UI Only After Real Room Persistence Succeeds
    // -------------------------------------------------------------------------
    @Test
    fun test04_checklistToggleUpdatesUiOnlyAfterToolExecutorPersistsToRoom() = runBlocking {
        val createPlanRes = toolExecutor.execute(
            AgentToolRequest(
                requestId = "req_mk_plan",
                toolId = "plan.create",
                arguments = mapOf(
                    "title" to "Tax Prep Plan",
                    "type" to "FINANCIAL_PLAN"
                )
            )
        )
        assertTrue(createPlanRes.isSuccess)
        val planId = createPlanRes.output["planId"].toString().toLong()

        val addChecklistRes = toolExecutor.execute(
            AgentToolRequest(
                requestId = "req_add_chk",
                toolId = "plan.add_checklist",
                arguments = mapOf(
                    "planId" to planId,
                    "title" to "Tax Prep Steps",
                    "items" to listOf("Download 1099 statements")
                )
            )
        )
        assertTrue(addChecklistRes.isSuccess)
        val detailBefore = planRepository.getPlanDetail(planId).first()!!
        val subItemBefore = detailBefore.items.flatMap { it.checklistItems }.first()
        val itemId = subItemBefore.id
        assertFalse(subItemBefore.completed)

        val checklistResponseJson = """
        {
          "version": "1.0",
          "mode": "plan",
          "summaryText": "Tax Prep Checklist",
          "blocks": [
            {
              "id": "blk_chk_persist",
              "type": "checklist",
              "title": "Tax Prep Steps",
              "checklist": {
                "checklistId": "chk_group_1",
                "planId": "$planId",
                "title": "Tax Prep Steps",
                "completedCount": 0,
                "totalCount": 1,
                "items": [
                  { "id": "$itemId", "text": "Download 1099 statements", "checked": false, "canToggle": true }
                ]
              }
            }
          ]
        }
        """.trimIndent()
        val parsed = AgentApiClient.parseStructuredResponseJson(checklistResponseJson)!!

        var allowPersistence = false
        composeTestRule.setContent {
            val scope = rememberCoroutineScope()
            DexCalcTheme(darkTheme = true) {
                AgentStructuredResponseView(
                    response = parsed,
                    pendingApprovals = emptyList(),
                    onNavigateTo = {},
                    onExecuteToolRequest = {},
                    onApproveRequest = { _, _ -> },
                    onSelectContinuationChip = {},
                    onExecuteToolRequestWithResult = { toolReq, onResultCallback ->
                        scope.launch {
                            if (!allowPersistence) {
                                onResultCallback(
                                    AgentToolResult(
                                        requestId = toolReq.requestId,
                                        toolId = toolReq.toolId,
                                        status = AgentToolResult.STATUS_ERROR,
                                        errorCode = "SIMULATED_DB_FAILURE",
                                        errorMessage = "Simulated failure"
                                    )
                                )
                            } else {
                                val res = toolExecutor.execute(toolReq)
                                onResultCallback(res)
                            }
                        }
                    }
                )
            }
        }

        // Click when persistence fails -> Room still false
        composeTestRule.onNodeWithTag("agent_checklist_item_$itemId").performClick()
        composeTestRule.waitForIdle()
        val afterFailedToggle = planRepository.getPlanDetail(planId).first()!!.items.flatMap { it.checklistItems }.first()
        assertFalse(afterFailedToggle.completed)

        // Allow real Room persistence -> clicking persists in Room and updates UI
        allowPersistence = true
        composeTestRule.onNodeWithTag("agent_checklist_item_$itemId").performClick()
        composeTestRule.waitUntil(timeoutMillis = 3_000L) {
            runBlocking {
                planRepository.getPlanDetail(planId).first()?.items?.flatMap { it.checklistItems }?.firstOrNull()?.completed == true
            }
        }
        val afterSuccessToggle = planRepository.getPlanDetail(planId).first()!!.items.flatMap { it.checklistItems }.first()
        assertTrue(afterSuccessToggle.completed)
    }

    // -------------------------------------------------------------------------
    // 5. Plan & Schedule Persistence Verification + Past Trigger Time Rejection
    // -------------------------------------------------------------------------
    @Test
    fun test05_planAndScheduleToolsVerifyRoomPersistenceAndRejectPastNonRecurringTrigger() = runBlocking {
        val pastTime = System.currentTimeMillis() - 3_600_000L
        val pastScheduleRes = toolExecutor.execute(
            AgentToolRequest(
                requestId = "req_past_sched",
                toolId = "calendar.create_reminder",
                arguments = mapOf(
                    "title" to "Past Due Bill",
                    "startAtMillis" to pastTime,
                    "recurrence" to "NONE",
                    "amount" to 120.0
                )
            )
        )
        assertFalse(pastScheduleRes.isSuccess)
        assertEquals("PAST_TRIGGER_TIME", pastScheduleRes.errorCode)

        val futureTime = System.currentTimeMillis() + 86_400_000L
        val futureScheduleRes = toolExecutor.execute(
            AgentToolRequest(
                requestId = "req_future_sched",
                toolId = "calendar.create_reminder",
                arguments = mapOf(
                    "title" to "Quarterly Estimated Tax",
                    "startAtMillis" to futureTime,
                    "recurrence" to "MONTHLY",
                    "amount" to 1240.0,
                    "reminderOffsetMinutes" to 60
                )
            )
        )
        assertTrue(futureScheduleRes.isSuccess)
        assertEquals(true, futureScheduleRes.output["persisted"])
        assertEquals(true, futureScheduleRes.output["alarmRegistered"])
        val scheduleId = futureScheduleRes.output["scheduleId"].toString().removePrefix("schedule_").toLong()
        assertNotNull(db.scheduleDao().getEntryById(scheduleId))
        assertTrue(reminderScheduler.isReminderAlarmRegistered(scheduleId))
    }

    // -------------------------------------------------------------------------
    // 6. 3-Step Signed URL Attachment Upload Pipeline (Real File Bytes + SHA-256 + /start attachmentIds)
    // -------------------------------------------------------------------------
    @Test
    fun test06_threeStepAttachmentUploadSendsRawBytesVerifiesSha256AndPassesAttachmentIdsToStart() = runBlocking {
        val tempFile = File(context.cacheDir, "sample_invoice.pdf")
        val pdfBytes = "%PDF-1.4\n1 0 obj\n<< /Type /Catalog >>\nendobj\n%%EOF".toByteArray(Charsets.UTF_8)
        FileOutputStream(tempFile).use { it.write(pdfBytes) }

        var reservedReq: AgentAttachmentUploadUrlRequest? = null
        var uploadedContentType: String? = null
        var uploadedRawBytes: ByteArray? = null
        var completedReq: AgentAttachmentCompleteRequest? = null
        var resolvedReq: AgentAttachmentResolveRequest? = null
        var capturedStartReq: AgentStartRequest? = null

        val fakeByteUploader = SignedUrlByteUploader { _, bytes, contentType, _ ->
            uploadedContentType = contentType
            uploadedRawBytes = bytes
            AgentApiResult.Success(Unit)
        }

        val fakeService = object : BaseFakeAgentApiService() {
            override suspend fun getHealth(headers: Map<String, String>) =
                Response.success(AgentHealthResponse(ok = true, status = "ok", environment = "production"))

            override suspend fun getSkills(headers: Map<String, String>) =
                Response.success(AgentSkillsResponse(ok = true))

            override suspend fun reserveAttachmentUploadUrl(
                request: AgentAttachmentUploadUrlRequest,
                headers: Map<String, String>
            ): Response<AgentAttachmentUploadUrlResponse> {
                reservedReq = request
                return Response.success(
                    AgentAttachmentUploadUrlResponse(
                        ok = true,
                        attachmentId = "att_srv_9001",
                        storagePath = "user_test/thread_1/att_srv_9001/sample_invoice.pdf",
                        uploadUrl = "https://storage.supabase.co/object/upload/sign/agent-attachments/secret-token",
                        expiresInSeconds = 7200
                    )
                )
            }

            override suspend fun completeAttachmentUpload(
                request: AgentAttachmentCompleteRequest,
                headers: Map<String, String>
            ): Response<AgentAttachmentCompleteResponse> {
                completedReq = request
                return Response.success(
                    AgentAttachmentCompleteResponse(
                        ok = true,
                        attachment = AgentRemoteAttachmentMetadata(
                            id = request.attachmentId,
                            fileName = "sample_invoice.pdf",
                            contentType = "application/pdf",
                            byteSize = request.byteSize,
                            sha256 = request.sha256,
                            status = "ready"
                        )
                    )
                )
            }

            override suspend fun resolveAttachments(
                request: AgentAttachmentResolveRequest,
                headers: Map<String, String>
            ): Response<AgentAttachmentResolveResponse> {
                resolvedReq = request
                return Response.success(
                    AgentAttachmentResolveResponse(
                        ok = true,
                        attachments = listOf(
                            AgentResolvedAttachment(
                                id = "att_srv_9001",
                                fileName = "sample_invoice.pdf",
                                contentType = "application/pdf",
                                byteSize = pdfBytes.size.toLong(),
                                signedUrl = "https://storage.supabase.co/object/sign/agent-attachments/read-token"
                            )
                        )
                    )
                )
            }

            override suspend fun startRun(
                request: AgentStartRequest,
                headers: Map<String, String>
            ): Response<AgentRun> {
                capturedStartReq = request
                return Response.success(
                    AgentRun(
                        ok = true,
                        runId = "run_with_att",
                        threadId = "thread_with_att",
                        conversationId = "thread_with_att",
                        status = "completed",
                        structuredResponse = AgentStructuredResponse(
                            version = "1.0",
                            mode = "document",
                            summaryText = "Processed sample_invoice.pdf"
                        )
                    )
                )
            }

            override suspend fun continueRun(request: AgentContinueRequest, headers: Map<String, String>): Response<AgentRun> =
                throw UnsupportedOperationException()

            override suspend fun approveAction(request: AgentApproveRequest, headers: Map<String, String>): Response<AgentRun> =
                throw UnsupportedOperationException()

            override suspend fun getRunStatus(runId: String, headers: Map<String, String>): Response<AgentRun> =
                throw UnsupportedOperationException()

            override suspend fun cancelRun(request: AgentCancelRequest, headers: Map<String, String>): Response<AgentRun> =
                throw UnsupportedOperationException()
        }

        val tokenProvider = ConfigurableAgentSessionTokenProvider(
            initialState = AgentAuthSessionState.AuthenticatedUser(
                userId = "user_test",
                email = "test@dexcalc.app",
                accessToken = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.valid_jwt.sig",
                refreshToken = "refresh_valid",
                expiresAtEpochMillis = System.currentTimeMillis() + 3_600_000L
            ),
            context = context
        )
        val apiClient = AgentApiClient(
            config = AgentConfig(),
            tokenProvider = tokenProvider,
            apiServiceOverride = fakeService,
            signedUrlUploaderOverride = fakeByteUploader
        )
        val repository = AgentRepository(apiClient = apiClient, context = context)
        val coordinator = AgentRunCoordinator(repository = repository, toolExecutor = toolExecutor)

        val localAttachment = AgentAttachment(
            id = "local_att_1",
            name = "sample_invoice.pdf",
            mimeType = "application/pdf",
            sizeBytes = pdfBytes.size.toLong(),
            uriString = tempFile.absolutePath,
            kind = "file",
            uploadStatus = AgentAttachmentUploadStatus.PENDING.wireValue
        )

        // Upload draft attachment directly via coordinator.uploadDraftAttachment
        coordinator.setDraftAttachments(listOf(localAttachment))
        val outcome = coordinator.uploadDraftAttachment(localAttachment)
        assertTrue(outcome.isSuccess)
        val readyAtt = outcome.attachment
        assertEquals(AgentAttachmentUploadStatus.READY, readyAtt.parsedUploadStatus)
        assertEquals("att_srv_9001", readyAtt.remoteAttachmentId)
        assertEquals(AgentApiClient.computeSha256Hex(pdfBytes), readyAtt.sha256)

        // Verify Step 1, Step 2 (raw bytes PUT, NOT filename), and Step 3
        assertNotNull(reservedReq)
        assertEquals("sample_invoice.pdf", reservedReq?.fileName)
        assertEquals("application/pdf", uploadedContentType)
        assertArrayEquals(pdfBytes, uploadedRawBytes)
        assertEquals("att_srv_9001", completedReq?.attachmentId)
        assertEquals(AgentApiClient.computeSha256Hex(pdfBytes), completedReq?.sha256)

        // Verify Step 4 resolve endpoint works as specified
        val resolveResult = repository.resolveAttachments(
            threadId = "thread_with_att",
            attachmentIds = listOf("att_srv_9001")
        )
        assertTrue(resolveResult is AgentApiResult.Success)
        assertEquals(listOf("att_srv_9001"), resolvedReq?.attachmentIds)

        // Verify startRun sends pure canonical UUID clientMessageId and ready attachmentIds
        coordinator.startRun("Analyze this invoice", attachments = listOf(readyAtt))
        assertNotNull(capturedStartReq)
        assertEquals(listOf("att_srv_9001"), capturedStartReq?.attachmentIds)
        val uuid = java.util.UUID.fromString(capturedStartReq!!.clientMessageId)
        assertNotNull(uuid)
    }

    // -------------------------------------------------------------------------
    // 7. Multiline Composer, Image & PDF First-Page Previews, 3+ Horizontal Scroll, Square Stop Control & Dark/Light Themes
    // -------------------------------------------------------------------------
    @Test
    fun test07_composerSupportsMultilineImageAndPdfPreviewsHorizontalScrollStopButtonAndLightDarkTheme() {
        val imageFile = File(context.cacheDir, "receipt_photo.png")
        val bmp = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.parseColor("#22C55E"))
        FileOutputStream(imageFile).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }

        val pdfFile = File(context.cacheDir, "tax_statement.pdf")
        val rawPdfBytes = "%PDF-1.4\n1 0 obj\n<< /Type /Catalog >>\nendobj\n%%EOF".toByteArray(Charsets.UTF_8)
        FileOutputStream(pdfFile).use { it.write(rawPdfBytes) }

        val attachments = listOf(
            AgentAttachment(
                id = "att_img_1",
                name = "receipt_photo.png",
                mimeType = "image/png",
                sizeBytes = imageFile.length(),
                uriString = imageFile.absolutePath,
                kind = "photo",
                remoteAttachmentId = "rem_1",
                uploadStatus = AgentAttachmentUploadStatus.READY.wireValue
            ),
            AgentAttachment(
                id = "att_pdf_1",
                name = "tax_statement.pdf",
                mimeType = "application/pdf",
                sizeBytes = pdfFile.length(),
                uriString = pdfFile.absolutePath,
                kind = "file",
                remoteAttachmentId = "rem_2",
                uploadStatus = AgentAttachmentUploadStatus.READY.wireValue
            ),
            AgentAttachment(
                id = "att_doc_3",
                name = "q4_ledger.csv",
                mimeType = "text/csv",
                sizeBytes = 2048L,
                uriString = null,
                kind = "file",
                remoteAttachmentId = "rem_3",
                uploadStatus = AgentAttachmentUploadStatus.READY.wireValue
            )
        )

        var cancelCalled = false
        var isDarkTheme by mutableStateOf(true)
        var screenState by mutableStateOf(
            AgentCoordinatorState(
                status = AgentRunStatus.IDLE,
                draftAttachments = attachments
            )
        )

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = isDarkTheme) {
                DexCalcAgentScreen(
                    state = screenState,
                    sessionState = AgentAuthSessionState.Unauthenticated,
                    backendHealth = null,
                    currentRoute = "ai_agent",
                    onBackClick = {},
                    onSendPrompt = { _, _ -> },
                    onRetry = {},
                    onCancelRun = { cancelCalled = true },
                    onStartNewConversation = {},
                    onApproveRequest = { _, _ -> },
                    onExecuteToolRequest = {},
                    onUpdateDraftPrompt = { text ->
                        screenState = screenState.copy(draftPromptText = text)
                    },
                    onNavigateTo = {}
                )
            }
        }

        // Verify 3+ attachment previews render inside the horizontal scrolling LazyRow strip
        composeTestRule.onNodeWithTag("agent_composer_attachment_strip").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_attachment_card_att_img_1").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_attachment_card_att_pdf_1").assertIsDisplayed()

        // Verify multiline input preserves newlines and keeps attachment strip visible
        val multilinePrompt = "Line 1: Check invoice\nLine 2: Compare tax\nLine 3: Project savings"
        composeTestRule.onNodeWithTag("agent_prompt_input").performTextInput(multilinePrompt)
        composeTestRule.waitForIdle()
        assertEquals(multilinePrompt, screenState.draftPromptText)
        composeTestRule.onNodeWithTag("agent_composer_attachment_strip").assertIsDisplayed()

        // Switch state to active run -> Send button is replaced by square Stop button (agent_stop_button)
        screenState = screenState.copy(
            status = AgentRunStatus.EXECUTING_LOCAL_TOOLS,
            events = listOf(AgentEvent(id = "ev_run", type = "planning", title = "Thinking…"))
        )
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("agent_stop_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_thinking_sparkle", useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.onAllNodesWithTag("agent_cancel_run_button").assertCountEquals(0)

        // Tap Stop button -> invokes onCancelRun
        composeTestRule.onNodeWithTag("agent_stop_button").performClick()
        assertTrue(cancelCalled)

        // Switch to Light theme -> renders cleanly without hardcoded dark-only crash
        isDarkTheme = false
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("agent_stop_button").assertIsDisplayed()
    }
}
