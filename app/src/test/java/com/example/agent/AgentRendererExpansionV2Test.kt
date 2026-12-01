package com.example.agent

import android.net.Uri
import android.webkit.WebView
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import com.example.agent.config.AgentConfig
import com.example.agent.model.*
import com.example.agent.network.AgentApiClient
import com.example.agent.network.AgentApiResult
import com.example.agent.network.AgentApiService
import com.example.agent.repository.AgentRepository
import com.example.agent.registry.AgentLocalToolRegistry
import com.example.agent.ui.*
import kotlinx.coroutines.runBlocking
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Response

/**
 * Comprehensive verification suite for DEXCALC — AGENT RENDERER EXPANSION V2:
 * Charts, Diagrams, Interactive Calculators, Website Preview, Downloads, Bundles,
 * Artifact endpoints, and WebView Security Isolation.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w412dp-h3200dp-xxhdpi")
class AgentRendererExpansionV2Test {

    @get:Rule
    val composeRule = createComposeRule()

    // ========================================================================
    // 1 & 2 & 3. ChartBlock: Line, Bar, Scatter, Area, Donut + Local Stats + Inline Editing
    // ========================================================================

    @Test
    fun chartLocalStatistics_computesDeterministicHighLowAverageChange() {
        val points = listOf(
            AgentChartPoint("Jan", 42.0),
            AgentChartPoint("Feb", 38.0),
            AgentChartPoint("Mar", 51.0),
            AgentChartPoint("Apr", 47.0),
            AgentChartPoint("May", 63.0),
            AgentChartPoint("Jun", 58.0),
            AgentChartPoint("Jul", 72.0),
            AgentChartPoint("Aug", 66.0),
            AgentChartPoint("Sep", 81.0),
            AgentChartPoint("Oct", 74.0),
            AgentChartPoint("Nov", 92.0),
            AgentChartPoint("Dec", 88.0)
        )
        val stats = computeLocalChartStatistics(points)
        assertEquals(92.0, stats.high, 0.001)
        assertEquals(38.0, stats.low, 0.001)
        assertEquals(64.333, stats.average, 0.01)
        assertEquals(42.0, stats.startValue, 0.001)
        assertEquals(88.0, stats.latestValue, 0.001)
        // (88 - 42) / 42 = +109.52% -> rounds to +110%
        assertEquals("+110%", formatSignedPercentChange(stats.changePercent))
    }

    @Test
    fun chartRenderer_supportsDateRangeFilteringAndTemporaryInlineDataEditing() {
        val revenuePoints = listOf(
            AgentChartPoint("Jan", 42.0),
            AgentChartPoint("Feb", 38.0),
            AgentChartPoint("Mar", 51.0),
            AgentChartPoint("Apr", 47.0),
            AgentChartPoint("May", 63.0),
            AgentChartPoint("Jun", 58.0),
            AgentChartPoint("Jul", 72.0),
            AgentChartPoint("Aug", 66.0),
            AgentChartPoint("Sep", 81.0),
            AgentChartPoint("Oct", 74.0),
            AgentChartPoint("Nov", 92.0),
            AgentChartPoint("Dec", 88.0)
        )
        val chartSpec = AgentChartSpec(
            chartType = "area",
            valuePrefix = "$",
            valueSuffix = "k",
            series = listOf(
                AgentChartSeries(
                    id = "rev",
                    label = "Monthly revenue · sample",
                    points = revenuePoints
                )
            ),
            interaction = AgentChartInteractionSpec(
                inspectable = true,
                allowDataEditing = true
            )
        )
        val response = AgentStructuredResponse(
            blocks = listOf(
                AgentUiBlock(
                    id = "chart_v2",
                    type = "chart",
                    title = "Monthly revenue · sample",
                    chart = chartSpec
                )
            )
        )

        composeRule.setContent {
            AgentStructuredResponseView(
                response = response,
                onNavigateTo = {},
                onExecuteToolRequest = {},
                onApproveRequest = { _, _ -> },
                onSelectContinuationChip = {}
            )
        }

        // Verify local stats row is rendered from the 12-month dataset
        composeRule.onNodeWithTag("agent_block_chart_chart_v2").assertExists()
        composeRule.onNodeWithTag("agent_chart_stats_row_chart_v2").assertExists()
        composeRule.onNodeWithText("$92k").assertExists() // High
        composeRule.onNodeWithText("$38k").assertExists() // Low
        composeRule.onNodeWithText("$64k").assertExists() // Average

        // Switch date range to 3M (Oct=74, Nov=92, Dec=88 -> Low becomes $74k)
        composeRule.onNodeWithTag("agent_chart_range_chart_v2_3M").performClick()
        composeRule.onNodeWithText("$74k").assertExists()

        // Switch back to 12M and open inline temporary data editor
        composeRule.onNodeWithTag("agent_chart_range_chart_v2_12M").performClick()
        composeRule.onNodeWithTag("agent_chart_edit_toggle_chart_v2").performClick()
        composeRule.onNodeWithTag("agent_chart_edit_grid_chart_v2").assertExists()

        // Edit Dec value from 88 to 120 -> High becomes $120k and latest headline becomes $120k
        composeRule.onNodeWithTag("agent_chart_edit_cell_chart_v2_11").performTextReplacement("120")
        composeRule.onAllNodesWithText("$120k").assertCountEquals(2)
    }

    @Test
    fun chartRenderer_hidesEditDataButtonWhenAllowDataEditingIsFalse() {
        val chartSpec = AgentChartSpec(
            chartType = "bar",
            series = listOf(
                AgentChartSeries(
                    label = "Quarterly Sales",
                    points = listOf(
                        AgentChartPoint("Q1", 10.0),
                        AgentChartPoint("Q2", 20.0),
                        AgentChartPoint("Q3", 30.0)
                    )
                )
            ),
            interaction = AgentChartInteractionSpec(
                allowDataEditing = false
            )
        )
        composeRule.setContent {
            AgentV2ChartBlock(
                blockId = "bar_readonly",
                title = "Quarterly Sales",
                description = null,
                chart = chartSpec
            )
        }
        composeRule.onNodeWithTag("agent_chart_canvas_bar_bar_readonly").assertExists()
        composeRule.onNodeWithTag("agent_chart_edit_toggle_bar_readonly").assertDoesNotExist()
    }

    // ========================================================================
    // 4, 5, 6 & 7. DiagramBlock: Automatic Layered Layout + Expanded Sheet + Selection & Zoom
    // ========================================================================

    @Test
    fun diagramLayeredLayout_assignsMultiColumnPositionsWhenCoordinatesAreNull() {
        val nodes = listOf(
            AgentDiagramNode(id = "u1", label = "User message", group = "input"),
            AgentDiagramNode(id = "u2", label = "Voice", group = "input"),
            AgentDiagramNode(id = "u3", label = "Uploads", group = "input"),
            AgentDiagramNode(id = "p1", label = "Planner", group = "planner"),
            AgentDiagramNode(id = "t1", label = "Web search", group = "tools"),
            AgentDiagramNode(id = "t2", label = "Code sandbox", group = "tools"),
            AgentDiagramNode(id = "t3", label = "Connectors", group = "tools"),
            AgentDiagramNode(id = "t4", label = "Device", group = "tools"),
            AgentDiagramNode(id = "t5", label = "Memory", group = "tools"),
            AgentDiagramNode(id = "b1", label = "Block builder", group = "builder"),
            AgentDiagramNode(id = "o1", label = "Text", group = "output"),
            AgentDiagramNode(id = "o2", label = "Charts", group = "output"),
            AgentDiagramNode(id = "o3", label = "Website", group = "output"),
            AgentDiagramNode(id = "o4", label = "Files", group = "output"),
            AgentDiagramNode(id = "o5", label = "Approval", group = "output")
        )
        val edges = listOf(
            AgentDiagramEdge(from = "u1", to = "p1"),
            AgentDiagramEdge(from = "u2", to = "p1"),
            AgentDiagramEdge(from = "u3", to = "p1"),
            AgentDiagramEdge(from = "p1", to = "t1"),
            AgentDiagramEdge(from = "p1", to = "t2"),
            AgentDiagramEdge(from = "p1", to = "t3"),
            AgentDiagramEdge(from = "p1", to = "t4"),
            AgentDiagramEdge(from = "p1", to = "t5"),
            AgentDiagramEdge(from = "t1", to = "b1"),
            AgentDiagramEdge(from = "t2", to = "b1"),
            AgentDiagramEdge(from = "t3", to = "b1"),
            AgentDiagramEdge(from = "t4", to = "b1"),
            AgentDiagramEdge(from = "t5", to = "b1"),
            AgentDiagramEdge(from = "b1", to = "o1"),
            AgentDiagramEdge(from = "b1", to = "o2"),
            AgentDiagramEdge(from = "b1", to = "o3"),
            AgentDiagramEdge(from = "b1", to = "o4"),
            AgentDiagramEdge(from = "b1", to = "o5")
        )
        val groups = listOf(
            AgentDiagramGroup("input", "INPUT"),
            AgentDiagramGroup("planner", "PLANNER"),
            AgentDiagramGroup("tools", "TOOLS"),
            AgentDiagramGroup("builder", "BUILDER"),
            AgentDiagramGroup("output", "OUTPUT")
        )
        val diagram = AgentDiagramData(
            title = "Canvas diagram · expands to a sheet",
            layout = "horizontal",
            nodes = nodes,
            edges = edges,
            groups = groups
        )

        val layout = computeLayeredDiagramLayout(diagram)
        assertEquals(15, layout.nodes.size)
        assertEquals(5, layout.groupHeaders.size)

        // Verify 5 distinct columns (never collapsed into a single row)
        val distinctColumns = layout.nodes.map { it.layerIndex }.toSet()
        assertEquals(setOf(0, 1, 2, 3, 4), distinctColumns)

        // Verify Planner sits between Input and Tools horizontally
        val inputNode = layout.nodes.first { it.node.id == "u1" }
        val plannerNode = layout.nodes.first { it.node.id == "p1" }
        val toolNode = layout.nodes.first { it.node.id == "t1" }
        val builderNode = layout.nodes.first { it.node.id == "b1" }
        val outputNode = layout.nodes.first { it.node.id == "o1" }
        assertTrue(inputNode.xDp < plannerNode.xDp)
        assertTrue(plannerNode.xDp < toolNode.xDp)
        assertTrue(toolNode.xDp < builderNode.xDp)
        assertTrue(builderNode.xDp < outputNode.xDp)
    }

    @Test
    fun diagramRenderer_expandsToInteractiveCanvasSheetAndSupportsNodeSelectionAndZoom() {
        val diagram = AgentDiagramData(
            title = "Canvas diagram · expands to a sheet",
            nodes = listOf(
                AgentDiagramNode(id = "u1", label = "User message", group = "input"),
                AgentDiagramNode(id = "u2", label = "Voice", group = "input"),
                AgentDiagramNode(id = "p1", label = "Planner", group = "planner"),
                AgentDiagramNode(id = "t1", label = "Web search", group = "tools"),
                AgentDiagramNode(id = "b1", label = "Block builder", group = "builder"),
                AgentDiagramNode(id = "o1", label = "Charts", group = "output")
            ),
            edges = listOf(
                AgentDiagramEdge(from = "u1", to = "p1"),
                AgentDiagramEdge(from = "u2", to = "p1"),
                AgentDiagramEdge(from = "p1", to = "t1"),
                AgentDiagramEdge(from = "t1", to = "b1"),
                AgentDiagramEdge(from = "b1", to = "o1")
            ),
            groups = listOf(
                AgentDiagramGroup("input", "INPUT"),
                AgentDiagramGroup("planner", "PLANNER"),
                AgentDiagramGroup("tools", "TOOLS"),
                AgentDiagramGroup("builder", "BUILDER"),
                AgentDiagramGroup("output", "OUTPUT")
            )
        )

        composeRule.setContent {
            AgentV2DiagramBlock(
                blockId = "arch_diag",
                diagram = diagram
            )
        }

        // Inline overview card shows node count pill and Expand button
        composeRule.onNodeWithTag("agent_block_diagram_arch_diag").assertExists()
        composeRule.onNodeWithText("6 nodes").assertExists()
        composeRule.onNodeWithTag("agent_diagram_expand_button_arch_diag").performClick()

        // Expanded interactive canvas sheet appears
        composeRule.onNodeWithTag("agent_diagram_expanded_sheet_arch_diag").assertExists()
        composeRule.onNodeWithTag("agent_diagram_detail_panel_arch_diag").assertExists()

        // Select "Block builder" node and verify connected detail updates
        composeRule.onNodeWithTag("agent_diagram_sheet_node_arch_diag_b1").performClick()
        composeRule.onNodeWithText("From: Web search · To: Charts", substring = true).assertExists()

        // Zoom controls and layout orientation toggle work
        composeRule.onNodeWithTag("agent_diagram_zoom_in_arch_diag").performClick()
        composeRule.onNodeWithTag("agent_diagram_zoom_out_arch_diag").performClick()
        composeRule.onNodeWithTag("agent_diagram_zoom_fit_arch_diag").performClick()
        composeRule.onNodeWithTag("agent_diagram_layout_toggle_arch_diag").performClick()
    }

    // ========================================================================
    // 8 & 9. InteractiveCalculatorBlock: availableCalculatorIds & Local Engine Execution
    // ========================================================================

    @Test
    fun startAgentRun_sendsAvailableCalculatorIdsInClientContext() = runBlocking {
        var capturedRequest: AgentStartRequest? = null
        val fakeService = object : BaseFakeAgentApiService() {
            override suspend fun getHealth(headers: Map<String, String>): Response<AgentHealthResponse> =
                Response.success(AgentHealthResponse(ok = true))

            override suspend fun getSkills(headers: Map<String, String>): Response<AgentSkillsResponse> =
                Response.success(AgentSkillsResponse())

            override suspend fun startRun(
                request: AgentStartRequest,
                headers: Map<String, String>
            ): Response<AgentRun> {
                capturedRequest = request
                return Response.success(
                    AgentRun(
                        runId = "run_calc_ids",
                        conversationId = "conv_1",
                        status = "completed"
                    )
                )
            }

            override suspend fun getRunStatus(
                runId: String,
                headers: Map<String, String>
            ): Response<AgentRun> = Response.success(AgentRun(runId = runId))

            override suspend fun continueRun(
                request: AgentContinueRequest,
                headers: Map<String, String>
            ): Response<AgentRun> = Response.success(AgentRun(runId = request.runId))

            override suspend fun approveAction(
                request: AgentApproveRequest,
                headers: Map<String, String>
            ): Response<AgentRun> = Response.success(AgentRun(runId = request.runId))

            override suspend fun cancelRun(
                request: AgentCancelRequest,
                headers: Map<String, String>
            ): Response<AgentRun> = Response.success(AgentRun(runId = request.runId))
        }

        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val tokenProvider = com.example.agent.auth.ConfigurableAgentSessionTokenProvider(
            initialState = com.example.agent.auth.AgentAuthSessionState.AuthenticatedUser(
                userId = "user_1",
                email = "user@dexcalc.ai",
                accessToken = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJzdWIiOiJ1c2VyXzEiLCJyb2xlIjoiYXV0aGVudGljYXRlZCJ9.sig",
                refreshToken = "refresh_123",
                expiresAtEpochMillis = System.currentTimeMillis() + 3_600_000L
            ),
            context = context
        )
        val apiClient = AgentApiClient(
            config = AgentConfig(baseUrl = "https://dexcalculator-backend.vercel.app/"),
            tokenProvider = tokenProvider,
            apiServiceOverride = fakeService
        )
        val repository = AgentRepository(apiClient = apiClient, context = context)

        repository.startAgentRun(
            prompt = "Show an interactive compound growth widget",
            conversationId = "conv_1",
            currentRoute = "ai_agent",
            attachments = emptyList()
        )

        assertNotNull(capturedRequest)
        val sentIds = capturedRequest!!.clientContext.availableCalculatorIds
        assertEquals(AgentLocalToolRegistry.SUPPORTED_CALCULATOR_IDS, sentIds)
        assertTrue(sentIds.containsAll(listOf("COMPOUND", "MORTGAGE", "LOAN", "SALARY", "TAX", "ROI", "MARGIN", "BREAKEVEN", "DISCOUNT", "PERCENTAGE", "CURRENCY")))
    }

    @Test
    fun interactiveCalculatorBridge_executesLocalCompoundAndRejectsUnknownCalculatorOrInputKeys() {
        val validSpec = AgentInteractiveCalculatorData(
            calculatorId = "COMPOUND",
            title = "Interactive widget · Compound growth",
            currency = "USD",
            inputs = listOf(
                AgentCalculatorInputSpec(key = "monthlyContribution", label = "Monthly", type = "currency", value = 300.0, min = 50.0, max = 2000.0, step = 25.0),
                AgentCalculatorInputSpec(key = "annualRate", label = "Rate", type = "percentage", value = 8.5, min = 1.0, max = 15.0, step = 0.5),
                AgentCalculatorInputSpec(key = "years", label = "Years", type = "integer", value = 10.0, min = 1.0, max = 40.0, step = 1.0)
            )
        )
        val result = AgentLocalCalculatorBridge.evaluate(
            spec = validSpec,
            currentValues = mapOf("monthlyContribution" to 300.0, "annualRate" to 8.5, "years" to 10.0)
        )
        assertTrue(result.isValid)
        assertEquals("$56,442", result.primaryFormattedValue)

        // Unknown calculator ID must be rejected safely
        val unknownCalcSpec = validSpec.copy(calculatorId = "CRYPTO_OPTIONS_EVAL")
        val unknownCalcResult = AgentLocalCalculatorBridge.evaluate(
            spec = unknownCalcSpec,
            currentValues = mapOf("monthlyContribution" to 300.0)
        )
        assertFalse(unknownCalcResult.isValid)

        // Unknown input key must be rejected safely
        val unknownKeySpec = validSpec.copy(
            inputs = validSpec.inputs + AgentCalculatorInputSpec(
                key = "arbitraryScriptFormula",
                label = "Script",
                value = 1.0
            )
        )
        val unknownKeyResult = AgentLocalCalculatorBridge.evaluate(
            spec = unknownKeySpec,
            currentValues = mapOf("monthlyContribution" to 300.0, "annualRate" to 8.5, "years" to 10.0, "arbitraryScriptFormula" to 1.0)
        )
        assertFalse(unknownKeyResult.isValid)
    }

    @Test
    fun interactiveCalculatorBlock_rendersSlidersAndFallbackForUnsupportedSpec() {
        val validBlock = AgentUiBlock(
            id = "calc_compound",
            type = "interactive_calculator",
            interactiveCalculator = AgentInteractiveCalculatorData(
                calculatorId = "COMPOUND",
                title = "Interactive widget · Compound growth",
                currency = "USD",
                inputs = listOf(
                    AgentCalculatorInputSpec(key = "monthlyContribution", label = "Monthly", type = "currency", value = 300.0, min = 50.0, max = 2000.0, step = 25.0),
                    AgentCalculatorInputSpec(key = "annualRate", label = "Rate", type = "percentage", value = 8.5, min = 1.0, max = 15.0, step = 0.5),
                    AgentCalculatorInputSpec(key = "years", label = "Years", type = "integer", value = 10.0, min = 1.0, max = 40.0, step = 1.0)
                )
            )
        )
        val invalidBlock = AgentUiBlock(
            id = "calc_unknown",
            type = "interactive_calculator",
            fallbackText = "Compound growth total: $56,442 over 10 years.",
            interactiveCalculator = AgentInteractiveCalculatorData(
                calculatorId = "UNSUPPORTED_ENGINE",
                title = "Unsupported widget",
                inputs = listOf(
                    AgentCalculatorInputSpec(key = "foo", label = "Foo", value = 10.0)
                )
            )
        )

        composeRule.setContent {
            AgentStructuredResponseView(
                response = AgentStructuredResponse(blocks = listOf(validBlock, invalidBlock)),
                onNavigateTo = {},
                onExecuteToolRequest = {},
                onApproveRequest = { _, _ -> },
                onSelectContinuationChip = {}
            )
        }

        composeRule.onNodeWithTag("agent_block_interactive_calc_calc_compound").assertExists()
        composeRule.onNodeWithTag("agent_calc_result_value_calc_compound").assertTextEquals("$56,442")

        // Unknown calculator renders safe fallback card
        composeRule.onNodeWithTag("agent_calc_fallback_calc_unknown").assertExists()
        composeRule.onNodeWithText("Compound growth total: $56,442 over 10 years.").assertExists()
    }

    // ========================================================================
    // 10, 11, 12 & 13. WebsiteBlock, Preview Sheet, Artifact Resolution, WebView Security, Download & Bundle
    // ========================================================================

    @Test
    fun websitePreviewSheet_retrievesSourceViaResolveFileAndSupportsDeviceModesAndOverflowMenu() {
        var resolveFileCalled = false
        val fakeService = object : BaseFakeAgentApiService() {
            override suspend fun getHealth(headers: Map<String, String>): Response<AgentHealthResponse> =
                Response.success(AgentHealthResponse(ok = true))

            override suspend fun getSkills(headers: Map<String, String>): Response<com.example.agent.model.AgentSkillsResponse> =
                Response.success(com.example.agent.model.AgentSkillsResponse())

            override suspend fun startRun(request: AgentStartRequest, headers: Map<String, String>): Response<com.example.agent.model.AgentRun> =
                Response.success(com.example.agent.model.AgentRun(runId = "run_1"))

            override suspend fun continueRun(request: AgentContinueRequest, headers: Map<String, String>): Response<com.example.agent.model.AgentRun> =
                Response.success(com.example.agent.model.AgentRun(runId = "run_1"))

            override suspend fun approveAction(request: com.example.agent.model.AgentApproveRequest, headers: Map<String, String>): Response<com.example.agent.model.AgentRun> =
                Response.success(com.example.agent.model.AgentRun(runId = "run_1"))

            override suspend fun cancelRun(request: com.example.agent.model.AgentCancelRequest, headers: Map<String, String>): Response<com.example.agent.model.AgentRun> =
                Response.success(com.example.agent.model.AgentRun(runId = "run_1"))

            override suspend fun getRunStatus(runId: String, headers: Map<String, String>): Response<com.example.agent.model.AgentRun> =
                Response.success(com.example.agent.model.AgentRun(runId = runId))

            override suspend fun getArtifactPreview(
                artifactId: String,
                token: String?,
                headers: Map<String, String>
            ): Response<ResponseBody> {
                return Response.success("<!doctype html><html><body><h1>NeuraFlow Landing</h1></body></html>".toResponseBody(null))
            }

            override suspend fun resolveArtifactFile(
                request: AgentArtifactResolveFileRequest,
                headers: Map<String, String>
            ): Response<AgentArtifactResolveFileResponse> {
                resolveFileCalled = true
                assertEquals("art_neuraflow", request.artifactId)
                assertEquals("neuraflow.html", request.path)
                return Response.success(
                    AgentArtifactResolveFileResponse(
                        ok = true,
                        artifactId = "art_neuraflow",
                        file = AgentResolvedFilePayload(
                            path = "neuraflow.html",
                            contentType = "text/html",
                            content = "<!doctype html>\n<html><body><h1>NeuraFlow Persisted Source</h1></body></html>"
                        )
                    )
                )
            }
        }

        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val tokenProvider = com.example.agent.auth.ConfigurableAgentSessionTokenProvider(
            initialState = com.example.agent.auth.AgentAuthSessionState.AuthenticatedUser(
                userId = "user_1",
                email = "user@dexcalc.ai",
                accessToken = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJzdWIiOiJ1c2VyXzEiLCJyb2xlIjoiYXV0aGVudGljYXRlZCJ9.sig",
                refreshToken = "refresh_123",
                expiresAtEpochMillis = System.currentTimeMillis() + 3_600_000L
            ),
            context = context
        )
        val repository = AgentRepository(
            apiClient = AgentApiClient(
                config = AgentConfig(baseUrl = "https://dexcalculator-backend.vercel.app/"),
                tokenProvider = tokenProvider,
                apiServiceOverride = fakeService
            ),
            context = context
        )

        // Persisted website block with html = null (cleared by backend after storage upload)
        val websiteBlock = AgentUiBlock(
            id = "web_1",
            type = "website",
            website = AgentWebsiteBlockData(
                artifactId = "art_neuraflow",
                title = "NeuraFlow AI SaaS",
                description = "Responsive landing page",
                entryFile = "neuraflow.html",
                html = null,
                previewUrl = "https://dexcalculator-backend.vercel.app/api/v1/agent/artifacts/preview?artifactId=art_neuraflow&token=tok1",
                downloadUrl = "https://dexcalculator-backend.vercel.app/api/v1/agent/artifacts/download?artifactId=art_neuraflow",
                files = listOf(AgentArtifactFileEntry(path = "neuraflow.html", type = "text/html", byteSize = 4120L))
            )
        )

        composeRule.setContent {
            AgentStructuredResponseView(
                response = AgentStructuredResponse(blocks = listOf(websiteBlock)),
                artifactRepository = repository,
                onNavigateTo = {},
                onExecuteToolRequest = {},
                onApproveRequest = { _, _ -> },
                onSelectContinuationChip = {}
            )
        }

        // Compact website artifact card is rendered in conversation
        composeRule.onNodeWithTag("agent_block_website_web_1").assertExists()
        composeRule.onNodeWithText("NeuraFlow AI SaaS").assertExists()

        // Tap Open preview -> launches Claude-style Website Preview sheet
        composeRule.onNodeWithTag("agent_website_open_preview_web_1").performClick()
        composeRule.onNodeWithTag("agent_website_preview_sheet").assertExists()
        composeRule.onNodeWithText("neuraflow.html").assertExists()

        // Viewport device selector buttons exist and switch viewport
        composeRule.onNodeWithTag("agent_website_device_tablet").performClick()
        composeRule.onNodeWithTag("agent_website_device_desktop").performClick()
        composeRule.onNodeWithTag("agent_website_device_phone").performClick()

        // Open 3-dot overflow menu and verify Publish is marked Unavailable and Code view works
        composeRule.onNodeWithTag("agent_website_preview_overflow_button").performClick()
        composeRule.onNodeWithTag("agent_website_overflow_menu").assertExists()
        composeRule.onNodeWithTag("agent_website_menu_publish").assertExists()
        composeRule.onNodeWithText("Unavailable").assertExists()

        // Switch to Code view via overflow menu -> triggers resolve-file since html was null
        composeRule.onNodeWithTag("agent_website_menu_code").performClick()
        composeRule.waitForIdle()
        assertTrue(resolveFileCalled)
        composeRule.onNodeWithTag("agent_website_code_viewer").assertExists()
        composeRule.onNodeWithText("NeuraFlow Persisted Source", substring = true).assertExists()
    }

    @Test
    fun expiredPreviewAndDownloadUrls_refreshViaArtifactResolveEndpoint() = runBlocking {
        var resolveCalls = 0
        var previewCalls = 0
        val fakeService = object : BaseFakeAgentApiService() {
            override suspend fun getHealth(headers: Map<String, String>): Response<AgentHealthResponse> =
                Response.success(AgentHealthResponse(ok = true))

            override suspend fun getSkills(headers: Map<String, String>): Response<com.example.agent.model.AgentSkillsResponse> =
                Response.success(com.example.agent.model.AgentSkillsResponse())

            override suspend fun startRun(request: AgentStartRequest, headers: Map<String, String>): Response<com.example.agent.model.AgentRun> =
                Response.success(com.example.agent.model.AgentRun(runId = "run_1"))

            override suspend fun continueRun(request: AgentContinueRequest, headers: Map<String, String>): Response<com.example.agent.model.AgentRun> =
                Response.success(com.example.agent.model.AgentRun(runId = "run_1"))

            override suspend fun approveAction(request: com.example.agent.model.AgentApproveRequest, headers: Map<String, String>): Response<com.example.agent.model.AgentRun> =
                Response.success(com.example.agent.model.AgentRun(runId = "run_1"))

            override suspend fun cancelRun(request: com.example.agent.model.AgentCancelRequest, headers: Map<String, String>): Response<com.example.agent.model.AgentRun> =
                Response.success(com.example.agent.model.AgentRun(runId = "run_1"))

            override suspend fun getRunStatus(runId: String, headers: Map<String, String>): Response<com.example.agent.model.AgentRun> =
                Response.success(com.example.agent.model.AgentRun(runId = runId))

            override suspend fun getArtifactPreview(
                artifactId: String,
                token: String?,
                headers: Map<String, String>
            ): Response<ResponseBody> {
                previewCalls += 1
                return if (token == "expired_token") {
                    Response.error(403, "Expired preview token".toResponseBody(null))
                } else {
                    Response.success("<!doctype html><html><body>Refreshed Preview HTML</body></html>".toResponseBody(null))
                }
            }

            override suspend fun resolveArtifact(
                request: AgentArtifactResolveRequest,
                headers: Map<String, String>
            ): Response<AgentArtifactResolveResponse> {
                resolveCalls += 1
                return Response.success(
                    AgentArtifactResolveResponse(
                        ok = true,
                        artifact = AgentResolvedArtifactPayload(
                            artifactId = request.artifactId,
                            entryFile = "index.html",
                            previewUrl = "https://dexcalculator-backend.vercel.app/api/v1/agent/artifacts/preview?artifactId=${request.artifactId}&token=fresh_token",
                            downloadUrl = "https://dexcalculator-backend.vercel.app/api/v1/agent/artifacts/preview?artifactId=${request.artifactId}&token=fresh_token"
                        )
                    )
                )
            }
        }

        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val tokenProvider = com.example.agent.auth.ConfigurableAgentSessionTokenProvider(
            initialState = com.example.agent.auth.AgentAuthSessionState.AuthenticatedUser(
                userId = "user_1",
                email = "user@dexcalc.ai",
                accessToken = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJzdWIiOiJ1c2VyXzEiLCJyb2xlIjoiYXV0aGVudGljYXRlZCJ9.sig",
                refreshToken = "refresh_123",
                expiresAtEpochMillis = System.currentTimeMillis() + 3_600_000L
            ),
            context = context
        )
        val repository = AgentRepository(
            apiClient = AgentApiClient(
                config = AgentConfig(baseUrl = "https://dexcalculator-backend.vercel.app/"),
                tokenProvider = tokenProvider,
                apiServiceOverride = fakeService
            ),
            context = context
        )

        val expiredWebsite = AgentWebsiteBlockData(
            artifactId = "art_expired_1",
            title = "Expired Preview Site",
            entryFile = "index.html",
            html = null,
            previewUrl = "https://dexcalculator-backend.vercel.app/api/v1/agent/artifacts/preview?artifactId=art_expired_1&token=expired_token"
        )

        val htmlResult = repository.loadWebsitePreviewHtml(expiredWebsite)
        assertTrue(htmlResult is AgentApiResult.Success)
        assertEquals(1, resolveCalls)
        assertEquals(2, previewCalls)
        val loadedHtml = (htmlResult as AgentApiResult.Success).data
        assertTrue(loadedHtml.contains("Refreshed Preview HTML"))
    }

    @Test
    fun isolatedPreviewWebView_enforcesStrictCspAndBlocksExternalRequestsAndStorage() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val webView = WebView(context)
        configureIsolatedPreviewWebView(webView)

        val settings = webView.settings
        assertFalse(settings.allowFileAccess)
        assertFalse(settings.allowContentAccess)
        assertFalse(settings.domStorageEnabled)
        assertFalse(settings.databaseEnabled)
        assertFalse(settings.javaScriptCanOpenWindowsAutomatically)

        // Strict CSP is injected into untrusted HTML
        val sandboxed = prepareSandboxedPreviewHtml("<html><head><title>Test</title></head><body>Hello</body></html>")
        assertTrue(sandboxed.contains("Content-Security-Policy"))
        assertTrue(sandboxed.contains("connect-src 'none'"))

        // Network interception blocks all external http/https/file/content requests
        assertTrue(isAllowedInIsolatedWebView(Uri.parse("about:blank")))
        assertTrue(isAllowedInIsolatedWebView(Uri.parse("data:image/png;base64,iVBORw0KGgo=")))
        assertFalse(isAllowedInIsolatedWebView(Uri.parse("https://dexcalculator-backend.vercel.app/api/v1/agent/start")))
        assertFalse(isAllowedInIsolatedWebView(Uri.parse("https://evil.example.com/exfil.js")))
        assertFalse(isAllowedInIsolatedWebView(Uri.parse("file:///data/data/com.example/databases/dexcalc.db")))
        assertFalse(isAllowedInIsolatedWebView(Uri.parse("content://com.example.provider/secret")))
    }

    @Test
    fun downloadAndBundleCards_renderMetadataAndSanitizedRelativePaths() {
        val downloadBlock = AgentUiBlock(
            id = "dl_1",
            type = "download",
            download = AgentDownloadBlockData(
                artifactId = "art_csv_1",
                fileName = "amortization_schedule.csv",
                mimeType = "text/csv",
                byteSize = 18432L,
                downloadUrl = "https://dexcalculator-backend.vercel.app/api/v1/agent/artifacts/download?artifactId=art_csv_1"
            )
        )
        val bundleBlock = AgentUiBlock(
            id = "bdl_1",
            type = "bundle",
            bundle = AgentBundleBlockData(
                artifactId = "art_bundle_1",
                projectName = "neuraflow-landing-bundle",
                entryFile = "index.html",
                byteSize = 24576L,
                files = listOf(
                    AgentArtifactFileEntry(path = "users/u123/artifacts/art_bundle_1/index.html", type = "text/html", byteSize = 12288L),
                    AgentArtifactFileEntry(path = "../styles/main.css", type = "text/css", byteSize = 8192L),
                    AgentArtifactFileEntry(path = "scripts/app.js", type = "application/javascript", byteSize = 4096L)
                )
            )
        )

        composeRule.setContent {
            AgentStructuredResponseView(
                response = AgentStructuredResponse(blocks = listOf(downloadBlock, bundleBlock)),
                onNavigateTo = {},
                onExecuteToolRequest = {},
                onApproveRequest = { _, _ -> },
                onSelectContinuationChip = {}
            )
        }

        // Single-file DownloadBlock
        composeRule.onNodeWithTag("agent_block_download_dl_1").assertExists()
        composeRule.onNodeWithText("amortization_schedule.csv").assertExists()
        composeRule.onNodeWithText("text/csv · 18.0 KB", substring = true).assertExists()
        composeRule.onNodeWithTag("agent_download_button_dl_1").assertExists()

        // Multi-file BundleBlock with sanitized relative paths (never exposing users/.../artifacts/... storage path)
        composeRule.onNodeWithTag("agent_block_bundle_bdl_1").assertExists()
        composeRule.onNodeWithText("neuraflow-landing-bundle").assertExists()
        composeRule.onNodeWithText("index.html").assertExists()
        composeRule.onNodeWithText("styles/main.css").assertExists()
        composeRule.onNodeWithText("scripts/app.js").assertExists()
        composeRule.onNodeWithTag("agent_bundle_download_all_bdl_1").assertExists()
    }
}
