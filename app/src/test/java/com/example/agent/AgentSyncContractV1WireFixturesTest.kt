package com.example.agent

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.agent.executor.AgentToolExecutor
import com.example.agent.model.AgentBundleBlockData
import com.example.agent.model.AgentCalculatorInputSpec
import com.example.agent.model.AgentChartPoint
import com.example.agent.model.AgentChartSeries
import com.example.agent.model.AgentChartSpec
import com.example.agent.model.AgentContinuationSuggestion
import com.example.agent.model.AgentDownloadBlockData
import com.example.agent.model.AgentInteractiveCalculatorData
import com.example.agent.model.AgentPartialResultData
import com.example.agent.model.AgentStructuredResponse
import com.example.agent.model.AgentToolRequest
import com.example.agent.model.AgentToolResult
import com.example.agent.model.AgentUiBlock
import com.example.agent.model.AgentWebsiteBlockData
import com.example.agent.network.AgentApiClient
import com.example.agent.ui.AgentBlockRendererRegistry
import com.example.agent.ui.AgentLocalCalculatorBridge
import com.example.agent.ui.AgentStructuredResponseView
import com.example.agent.ui.LocalCalculatorEvaluation
import com.example.agent.ui.ResolvedAgentUiBlock
import com.example.data.db.DexCalcDatabase
import com.example.data.preferences.UserSettings
import com.example.data.repository.CalendarRepository
import com.example.data.repository.PlanRepository
import com.example.reminder.AndroidReminderScheduler
import com.example.ui.theme.DexCalcTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class AgentSyncContractV1WireFixturesTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: DexCalcDatabase
    private lateinit var toolExecutor: AgentToolExecutor

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, DexCalcDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val planRepository = PlanRepository(
            db.planDao(),
            db.planItemDao(),
            db.planChecklistItemDao(),
            db.savedCalculationDao()
        )
        val reminderScheduler = AndroidReminderScheduler(context)
        val calendarRepository = CalendarRepository(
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
            userSettings = UserSettings(context),
            reminderScheduler = reminderScheduler
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun resolveFixturesDir(): File {
        val candidates = listOf(
            File("tests/fixtures/agent-ui"),
            File("../tests/fixtures/agent-ui"),
            File("/app/applet/tests/fixtures/agent-ui")
        )
        return candidates.firstOrNull { it.exists() && it.isDirectory }
            ?: error("Could not locate tests/fixtures/agent-ui from working dir ${File(".").absolutePath}")
    }

    @Test
    fun all33WireFixtures_parseAndRenderWithoutError() {
        val dir = resolveFixturesDir()
        val wireFiles = dir.listFiles { f -> f.isFile && f.name.endsWith(".wire.json") }
            ?.sortedBy { it.name }
            .orEmpty()

        assertEquals("Expected 33 .wire.json golden fixtures", 33, wireFiles.size)

        var currentResponse by mutableStateOf<AgentStructuredResponse?>(null)
        composeTestRule.setContent {
            DexCalcTheme {
                currentResponse?.let { response ->
                    AgentStructuredResponseView(
                        response = response,
                        onNavigateTo = {},
                        onExecuteToolRequest = {},
                        onApproveRequest = { _, _ -> },
                        onSelectContinuationChip = {},
                        animationsDisabledOverride = true
                    )
                }
            }
        }

        for (file in wireFiles) {
            val rawJson = file.readText()
            val parsed = AgentApiClient.parseStructuredResponseJson(rawJson)
            assertNotNull("Failed to parse ${file.name}", parsed)
            val response = parsed!!
            assertEquals("Expected 1 block in ${file.name}", 1, response.blocks.size)

            val block = response.blocks.first()
            val resolved = AgentBlockRendererRegistry.resolve(block)
            assertFalse(
                "Wire fixture ${file.name} (block type=${block.type}) resolved to Ignored!",
                resolved is ResolvedAgentUiBlock.Ignored
            )

            currentResponse = response
            composeTestRule.waitForIdle()
        }
    }

    @Test
    fun a1_tolerantParsing_unknownBlockShowsFallbackTextAndUnknownFieldsIgnored() {
        val rawJson = """
            {
              "version": "1.0",
              "mode": "answer",
              "unexpectedRootField": { "nested": 123 },
              "blocks": [
                {
                  "id": "blk_future_1",
                  "type": "future_quantum_widget",
                  "fallbackText": "Quantum widget fallback summary.",
                  "unexpectedBlockField": [1, 2, 3]
                },
                {
                  "id": "blk_future_empty",
                  "type": "future_silent_widget",
                  "fallbackText": null
                }
              ]
            }
        """.trimIndent()

        val parsed = AgentApiClient.parseStructuredResponseJson(rawJson)
        assertNotNull(parsed)
        val blocks = parsed!!.blocks
        assertEquals(2, blocks.size)

        val resolvedFirst = AgentBlockRendererRegistry.resolve(blocks[0])
        assertTrue(resolvedFirst is ResolvedAgentUiBlock.UnknownWithFallback)
        assertEquals(
            "Quantum widget fallback summary.",
            (resolvedFirst as ResolvedAgentUiBlock.UnknownWithFallback).fallbackText
        )

        val resolvedSecond = AgentBlockRendererRegistry.resolve(blocks[1])
        assertTrue(resolvedSecond is ResolvedAgentUiBlock.Ignored)
    }

    @Test
    fun a2_partialResultReasonLabels_andContinuationIconTypesRender() {
        assertEquals("Missing information", AgentPartialResultData.formatReasonLabel("missing_information"))
        assertEquals("Couldn't read attachment", AgentPartialResultData.formatReasonLabel("unreadable_attachment"))
        assertEquals("Incomplete data", AgentPartialResultData.formatReasonLabel("incomplete_data"))
        assertEquals("Action failed", AgentPartialResultData.formatReasonLabel("tool_failed"))
        assertEquals("Permission needed", AgentPartialResultData.formatReasonLabel("permission_required"))
        assertEquals("Partly processed", AgentPartialResultData.formatReasonLabel("partial_processing"))

        val allIconTypes = AgentContinuationSuggestion.ALLOWED_ICON_TYPES.toList() + listOf(null, "unknown_future_icon")
        val suggestions = allIconTypes.mapIndexed { idx, icon ->
            AgentContinuationSuggestion(
                id = "sug_$idx",
                label = "Action $idx",
                prompt = "Run action $idx",
                iconType = icon
            )
        }

        val response = AgentStructuredResponse(
            blocks = listOf(
                AgentUiBlock(
                    id = "partial_1",
                    type = "partial_result",
                    partial = AgentPartialResultData(
                        message = "Some pages could not be parsed.",
                        reason = "unreadable_attachment"
                    )
                )
            ),
            continuationSuggestions = suggestions
        )

        composeTestRule.setContent {
            DexCalcTheme {
                AgentStructuredResponseView(
                    response = response,
                    onNavigateTo = {},
                    onExecuteToolRequest = {},
                    onApproveRequest = { _, _ -> },
                    onSelectContinuationChip = {},
                    animationsDisabledOverride = true
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Couldn't read attachment").assertIsDisplayed()
    }

    @Test
    fun a3_interactiveCalculator_supportsAllSection6KeysAndFixedInputs() {
        val wireCompoundFile = File(resolveFixturesDir(), "interactive_calculator.wire.json")
        val parsed = AgentApiClient.parseStructuredResponseJson(wireCompoundFile.readText())
        assertNotNull(parsed)
        val calcSpec = parsed!!.blocks.first().effectiveInteractiveCalculator
        assertNotNull(calcSpec)

        val evaluated = AgentLocalCalculatorBridge.evaluate(
            spec = calcSpec!!,
            currentValues = mapOf(
                "principal" to 10000.0,
                "monthlyContribution" to 250.0,
                "annualRatePercent" to 7.0,
                "years" to 10.0
            )
        )
        assertTrue("Expected compound_interest evaluation to succeed", evaluated is LocalCalculatorEvaluation.Success)
        assertTrue((evaluated as LocalCalculatorEvaluation.Success).primaryFormattedValue.contains("₦"))

        // Verify mortgage with Section 6 keys
        val mortgageSpec = AgentInteractiveCalculatorData(
            calculatorId = "mortgage",
            title = "Mortgage Simulator",
            inputs = listOf(
                AgentCalculatorInputSpec(key = "homePrice", label = "Home Price", defaultValue = 400000.0),
                AgentCalculatorInputSpec(key = "downPayment", label = "Down Payment", defaultValue = 80000.0),
                AgentCalculatorInputSpec(key = "loanTermYears", label = "Term", defaultValue = 30.0),
                AgentCalculatorInputSpec(key = "annualInterestRatePercent", label = "Rate", defaultValue = 6.5)
            )
        )
        val mortgageEval = AgentLocalCalculatorBridge.evaluate(
            spec = mortgageSpec,
            currentValues = mapOf(
                "homePrice" to 400000.0,
                "downPayment" to 80000.0,
                "loanTermYears" to 30.0,
                "annualInterestRatePercent" to 6.5,
                "propertyTaxAnnual" to 4800.0,
                "insuranceAnnual" to 1500.0,
                "hoaMonthly" to 100.0,
                "pmiRatePercent" to 0.5,
                "extraMonthlyPayment" to 0.0
            )
        )
        assertTrue(mortgageEval is LocalCalculatorEvaluation.Success)
        assertTrue((mortgageEval as LocalCalculatorEvaluation.Success).primaryFormattedValue.isNotBlank())
    }

    @Test
    fun a4_calcGetSchema_returnsExpandedInputAndFixedInputSpecsForAll11Calculators() = runBlocking {
        val all11Ids = listOf(
            "CURRENCY", "SALARY", "TAX", "COMPOUND", "MORTGAGE",
            "LOAN", "MARGIN", "ROI", "BREAKEVEN", "DISCOUNT", "PERCENTAGE"
        )
        for ((idx, calcId) in all11Ids.withIndex()) {
            val result = toolExecutor.execute(
                AgentToolRequest(
                    requestId = "req_schema_$idx",
                    toolId = "calc.get_schema",
                    arguments = mapOf("calculatorId" to calcId)
                )
            )
            assertEquals(AgentToolResult.STATUS_SUCCESS, result.status)
            val data = result.output
            assertNotNull("Missing output for $calcId", data)
            assertEquals(calcId, data!!["calculatorId"])

            @Suppress("UNCHECKED_CAST")
            val inputs = data["inputs"] as? List<Map<String, Any?>>
            assertNotNull("Expected inputs list for $calcId", inputs)
            assertTrue("Expected non-empty inputs list for $calcId", inputs!!.isNotEmpty())

            for (input in inputs) {
                assertTrue(input.containsKey("key"))
                assertTrue(input.containsKey("label"))
                assertTrue(input.containsKey("type"))
                assertTrue(input.containsKey("required"))
                assertTrue(input.containsKey("min"))
                assertTrue(input.containsKey("max"))
                assertTrue(input.containsKey("step"))
                assertTrue(input.containsKey("defaultValue"))
            }
            assertTrue("Expected fixedInputs key for $calcId", data.containsKey("fixedInputs"))
        }
    }

    @Test
    fun a5_chart_respectsShowStatisticsAndShowRangeSelectorFlags() {
        val chartSpec = AgentChartSpec(
            chartType = "line",
            showStatistics = false,
            showRangeSelector = false,
            series = listOf(
                AgentChartSeries(
                    id = "s1",
                    label = "Balance",
                    points = listOf(
                        AgentChartPoint(label = "Jan", value = 100.0),
                        AgentChartPoint(label = "Feb", value = 150.0),
                        AgentChartPoint(label = "Mar", value = 210.0),
                        AgentChartPoint(label = "Apr", value = 260.0)
                    )
                )
            )
        )

        composeTestRule.setContent {
            DexCalcTheme {
                AgentStructuredResponseView(
                    response = AgentStructuredResponse(
                        blocks = listOf(
                            AgentUiBlock(
                                id = "c1",
                                type = "chart",
                                title = "Balance Trend",
                                chart = chartSpec
                            )
                        )
                    ),
                    onNavigateTo = {},
                    onExecuteToolRequest = {},
                    onApproveRequest = { _, _ -> },
                    onSelectContinuationChip = {},
                    animationsDisabledOverride = true
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onAllNodesWithTag("agent_chart_stats_c1").assertCountEquals(0)
        composeTestRule.onAllNodesWithTag("agent_chart_ranges_c1").assertCountEquals(0)
    }

    @Test
    fun a7_artifactsPreparingState_andPdfDownloadMimeType() {
        val preparingResponse = AgentStructuredResponse(
            blocks = listOf(
                AgentUiBlock(
                    id = "web_prep",
                    type = "website",
                    website = AgentWebsiteBlockData(
                        title = "Pending site",
                        artifactId = null,
                        downloadUrl = null,
                        previewUrl = null
                    )
                ),
                AgentUiBlock(
                    id = "dl_prep",
                    type = "download",
                    download = AgentDownloadBlockData(
                        fileName = "report.pdf",
                        mimeType = "application/pdf",
                        artifactId = null,
                        downloadUrl = null,
                        content = null
                    )
                ),
                AgentUiBlock(
                    id = "bdl_prep",
                    type = "bundle",
                    bundle = AgentBundleBlockData(
                        title = "Pending bundle",
                        artifactId = null,
                        downloadUrl = null
                    )
                )
            )
        )

        val pdfDownload = AgentDownloadBlockData(
            fileName = "amortization_report",
            mimeType = "application/pdf",
            artifactId = "art_pdf_1"
        )
        assertTrue(pdfDownload.isPdf)
        assertEquals("amortization_report.pdf", pdfDownload.effectiveDownloadFileName)

        composeTestRule.setContent {
            DexCalcTheme {
                AgentStructuredResponseView(
                    response = preparingResponse,
                    onNavigateTo = {},
                    onExecuteToolRequest = {},
                    onApproveRequest = { _, _ -> },
                    onSelectContinuationChip = {},
                    animationsDisabledOverride = true
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("agent_website_preparing_web_prep").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_download_preparing_dl_prep").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_bundle_preparing_bdl_prep").assertIsDisplayed()
    }
}
