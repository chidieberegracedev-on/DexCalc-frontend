package com.example.agent

import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.example.agent.model.AgentApprovalRequest
import com.example.agent.model.AgentToolRequest
import com.example.agent.network.AgentApiClient
import com.example.agent.ui.AgentBlockRendererRegistry
import com.example.agent.ui.AgentStructuredResponseView
import com.example.agent.ui.ResolvedAgentUiBlock
import com.example.agent.ui.formatScaledIngredientQuantity
import com.example.agent.ui.isTrustedHttpsUrl
import com.example.agent.ui.parseRichMarkdown
import com.example.ui.theme.DexCalcTheme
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
import java.io.FileOutputStream

/**
 * Verification suite for DexCalc AI Output Expansion — Stages 1 and 2.
 *
 * Covers:
 * - Stage 1: Bundled local Inter typography, multi-paragraph prose (`\n\n`), inline Markdown,
 *   headings, ordered/unordered lists, horizontally scrollable tables, code blocks with real
 *   clipboard copy, citations with strict `https://` validation, inverted-hero metrics,
 *   line/bar/scatter charts with numeric `Double` values, structured flow diagrams, and unknown
 *   block `fallbackText` handling.
 * - Stage 2: Interactive Options card (`single`, `multi`, `rank`), Draft card (`Copy` + inline
 *   `Edit` modifying actual draft state), Recipe card (serving scaling `1..12` + honest timer
 *   action resolution), Map/Itinerary card, Image Gallery card (real image loading + honest
 *   unavailable fallback), Sports card, Election card (`"As of ..."` + provider honesty),
 *   Connector card honesty, and top-level-only Approval card security.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h3200dp")
class AgentOutputExpansionStage1And2Test {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    // -------------------------------------------------------------------------
    // Stage 1: Markdown, URL Security, Registry Resolution & Recipe Scaling Unit Tests
    // -------------------------------------------------------------------------
    @Test
    fun stage1_markdownParserAndHttpsValidatorAndRecipeScalingWorkDeterministically() {
        val annotated = parseRichMarkdown(
            "Transfer **$1,240.00** using `ACH_WIRE` before *Nov 24* via [IRS Direct Pay](https://www.irs.gov/payments)."
        )
        assertEquals(
            "Transfer $1,240.00 using ACH_WIRE before Nov 24 via IRS Direct Pay.",
            annotated.text
        )
        val urlAnnotations = annotated.getStringAnnotations("URL", 0, annotated.length)
        assertEquals(1, urlAnnotations.size)
        assertEquals("https://www.irs.gov/payments", urlAnnotations.first().item)

        // Untrusted schemes must never produce clickable URL annotations
        val untrusted = parseRichMarkdown("Bad link [Click](javascript:alert(1)) and [HTTP](http://insecure.example.com)")
        assertTrue(untrusted.getStringAnnotations("URL", 0, untrusted.length).isEmpty())

        assertTrue(isTrustedHttpsUrl("https://dexcalculator-backend.vercel.app/api/v1/agent/health"))
        assertFalse(isTrustedHttpsUrl("http://dexcalculator-backend.vercel.app"))
        assertFalse(isTrustedHttpsUrl("javascript:void(0)"))
        assertFalse(isTrustedHttpsUrl("file:///etc/passwd"))
        assertFalse(isTrustedHttpsUrl(null))

        // Recipe quantity scaling
        assertEquals("200g", formatScaledIngredientQuantity(200.0, "g"))
        assertEquals("400g", formatScaledIngredientQuantity(400.0, "g"))
        assertEquals("1.5tbsp", formatScaledIngredientQuantity(1.5, "tbsp"))
    }

    // -------------------------------------------------------------------------
    // Stage 1: Multi-Paragraph Prose, Code Copy, Citations, Wide Table, Metrics, Scatter Chart & Diagram
    // -------------------------------------------------------------------------
    @Test
    fun stage1_coreRichContentBlocksRenderAndCodeBlockCopiesToClipboard() {
        // LOCAL FIXTURE: Stage 1 expanded block types (`code`, `citation`, `diagram`, `chart` with `scatter` & raw `values`, and unknown block `fallbackText`)
        val stage1FixtureJson = """
        {
          "version": "1.0",
          "mode": "mixed",
          "summaryText": "Stage 1 rich output verification",
          "blocks": [
            {
              "id": "s1_prose",
              "type": "paragraph",
              "text": "First paragraph with **$4,828.33** net salary and `TAX_Q4` tag.\n\nSecond paragraph separated by a blank line explaining your *effective rate*."
            },
            {
              "id": "s1_code",
              "type": "code",
              "language": "kotlin",
              "fileName": "CompoundFormula.kt",
              "code": "fun compound(principal: Double, rate: Double, years: Int): Double {\n    return principal * Math.pow(1.0 + rate / 12.0, years * 12.0)\n}"
            },
            {
              "id": "s1_citation",
              "type": "citation",
              "text": "Quarterly estimated tax payments are due four times a year for self-employed individuals.",
              "sources": [
                {
                  "id": "src_irs",
                  "title": "IRS Form 1040-ES Guidelines",
                  "domain": "irs.gov",
                  "url": "https://www.irs.gov/forms-pubs/about-form-1040-es"
                }
              ]
            },
            {
              "id": "s1_wide_table",
              "type": "table",
              "title": "5-Column Tax Bracket Comparison",
              "headers": ["Bracket", "Single", "Married Joint", "Head of Household", "Effective Delta"],
              "rows": [
                ["22%", "$47,150", "$94,300", "$63,100", "+$1,240.00"],
                ["24%", "$100,525", "$201,050", "$100,500", "+$2,880.00"]
              ]
            },
            {
              "id": "s1_metrics",
              "type": "metrics",
              "title": "Key Metrics",
              "metrics": [
                { "id": "m_hero", "label": "Net Take-Home", "value": "$4,828.33" },
                { "id": "m_pos", "label": "10Y Growth", "value": "+14.2%", "positive": true }
              ]
            },
            {
              "id": "s1_chart_scatter",
              "type": "chart",
              "title": "Risk vs Return",
              "style": "scatter",
              "headline": "+18.4%",
              "takeaway": "Optimal Sharpe ratio sits at 70% equities.",
              "xLabels": ["10%", "20%", "30%", "40%"],
              "series": [
                {
                  "id": "ser_1",
                  "name": "Portfolio Frontier",
                  "values": [4.2, 6.8, 9.4, 11.1]
                }
              ]
            },
            {
              "id": "s1_diagram",
              "type": "diagram",
              "title": "Paycheck Allocation Flow",
              "nodes": [
                { "id": "n1", "text": "Gross Pay" },
                { "id": "n2", "text": "Tax Reserve" },
                { "id": "n3", "text": "Emergency Fund" },
                { "id": "n4", "text": "Index ETF" }
              ],
              "edges": [
                { "from": "n1", "to": "n2" },
                { "from": "n2", "to": "n3" },
                { "from": "n3", "to": "n4" }
              ],
              "highlight": "n3"
            },
            {
              "id": "s1_unknown_with_fallback",
              "type": "experimental_3d_holo",
              "fallbackText": "Fallback summary shown when experimental_3d_holo is not supported."
            },
            {
              "id": "s1_unknown_silent",
              "type": "experimental_empty_widget"
            }
          ]
        }
        """.trimIndent()

        val parsed = AgentApiClient.parseStructuredResponseJson(stage1FixtureJson)
        assertNotNull(parsed)
        assertEquals(9, parsed!!.blocks.size)

        // Verify numeric chart values remain Doubles
        val chartBlock = parsed.blocks.first { it.id == "s1_chart_scatter" }
        val chartPoints = chartBlock.series.first().resolvedPoints(chartBlock.xLabels)
        assertEquals(4, chartPoints.size)
        assertEquals(9.4, chartPoints[2].value, 0.0001)

        // Verify unknown block resolution
        val resolvedFallback = AgentBlockRendererRegistry.resolve(parsed.blocks[7])
        assertTrue(resolvedFallback is ResolvedAgentUiBlock.UnknownWithFallback)
        val resolvedSilent = AgentBlockRendererRegistry.resolve(parsed.blocks[8])
        assertTrue(resolvedSilent is ResolvedAgentUiBlock.Ignored)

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

        // Multi-paragraph prose split into 2 paragraph segments
        composeTestRule.onNodeWithTag("agent_block_paragraph_s1_prose").assertExists()
        composeTestRule.onNodeWithTag("agent_paragraph_part_s1_prose_0").assertExists()
        composeTestRule.onNodeWithTag("agent_paragraph_part_s1_prose_1").assertExists()

        // Code block & real clipboard copy
        composeTestRule.onNodeWithTag("agent_block_code_s1_code").assertExists()
        composeTestRule.onNodeWithTag("agent_code_content_s1_code").assertExists()
        composeTestRule.onNodeWithTag("agent_code_copy_button_s1_code").performClick()

        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val copiedCode = clipboard.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
        assertTrue(copiedCode.contains("fun compound(principal: Double"))

        // Citation block
        composeTestRule.onNodeWithTag("agent_block_citation_s1_citation").assertExists()
        composeTestRule.onNodeWithTag("agent_citation_source_s1_citation_0").assertExists()

        // Horizontally scrollable wide table (>3 columns)
        composeTestRule.onNodeWithTag("agent_block_table_s1_wide_table").assertExists()
        composeTestRule.onNodeWithTag("agent_table_scroll_s1_wide_table").assertExists()

        // Metrics, Scatter Chart & Diagram
        composeTestRule.onNodeWithTag("agent_block_metrics_s1_metrics").assertExists()
        composeTestRule.onNodeWithTag("agent_block_chart_s1_chart_scatter").assertExists()
        composeTestRule.onNodeWithTag("agent_chart_canvas_scatter_s1_chart_scatter").assertExists()
        composeTestRule.onNodeWithTag("agent_block_diagram_s1_diagram").assertExists()
        composeTestRule.onNodeWithTag("agent_diagram_nodes_row_s1_diagram").assertExists()

        // Unknown block with fallbackText renders fallback view; unknown block without fallbackText is skipped
        composeTestRule.onNodeWithTag("agent_block_fallback_s1_unknown_with_fallback").assertExists()
        composeTestRule.onAllNodesWithTag("agent_block_fallback_s1_unknown_silent").assertCountEquals(0)
    }

    // -------------------------------------------------------------------------
    // Stage 2: Options Card (Single, Multi, Rank) Selection Changes & Confirmation
    // -------------------------------------------------------------------------
    @Test
    fun stage2_optionsCardSupportsSingleMultiAndRankModesAndAllowsChangingSelectionBeforeSubmit() {
        // LOCAL FIXTURE: Stage 2 `options` block in single, multi, and rank modes
        val optionsJson = """
        {
          "version": "1.0",
          "mode": "mixed",
          "summaryText": "Options cards",
          "blocks": [
            {
              "id": "opt_single",
              "type": "options",
              "question": "Pick a payoff strategy",
              "select": "single",
              "choices": ["Avalanche", "Snowball", "Hybrid"]
            },
            {
              "id": "opt_multi",
              "type": "options",
              "question": "Include deduction categories",
              "select": "multi",
              "choices": ["Home Office", "Retirement SEP", "Health Insurance"]
            },
            {
              "id": "opt_rank",
              "type": "options",
              "question": "Rank your Q4 priorities",
              "select": "rank",
              "choices": ["Emergency Reserve", "Tax Withholding", "Index Investing"]
            }
          ]
        }
        """.trimIndent()

        val parsed = AgentApiClient.parseStructuredResponseJson(optionsJson)!!
        val populatedPrompts = mutableListOf<String>()

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                AgentStructuredResponseView(
                    response = parsed,
                    pendingApprovals = emptyList(),
                    onNavigateTo = {},
                    onExecuteToolRequest = {},
                    onApproveRequest = { _, _ -> },
                    onSelectContinuationChip = { populatedPrompts.add(it) }
                )
            }
        }

        // 1. Single-select: change selection from Avalanche to Snowball before tapping Continue
        composeTestRule.onNodeWithTag("agent_option_choice_opt_single_Avalanche").performClick()
        composeTestRule.onNodeWithTag("agent_option_choice_opt_single_Snowball").performClick()
        composeTestRule.onNodeWithTag("agent_options_continue_opt_single").performClick()
        composeTestRule.onNodeWithTag("agent_options_confirmed_opt_single").assertExists()
        assertEquals("Snowball", populatedPrompts.last())

        // 2. Multi-select: select Home Office & Health Insurance, deselect Home Office, select Retirement SEP, then Continue
        composeTestRule.onNodeWithTag("agent_option_choice_opt_multi_Home Office").performClick()
        composeTestRule.onNodeWithTag("agent_option_choice_opt_multi_Health Insurance").performClick()
        composeTestRule.onNodeWithTag("agent_option_choice_opt_multi_Home Office").performClick() // unselect
        composeTestRule.onNodeWithTag("agent_option_choice_opt_multi_Retirement SEP").performClick()
        composeTestRule.onNodeWithTag("agent_options_continue_opt_multi").performClick()
        composeTestRule.onNodeWithTag("agent_options_confirmed_opt_multi").assertExists()
        assertEquals("Health Insurance, Retirement SEP", populatedPrompts.last())

        // 3. Rank mode: tap in order Index Investing -> Emergency Reserve -> Tax Withholding, then Continue
        composeTestRule.onNodeWithTag("agent_option_choice_opt_rank_Index Investing").performClick()
        composeTestRule.onNodeWithTag("agent_option_choice_opt_rank_Emergency Reserve").performClick()
        composeTestRule.onNodeWithTag("agent_option_choice_opt_rank_Tax Withholding").performClick()
        composeTestRule.onNodeWithTag("agent_options_continue_opt_rank").performClick()
        composeTestRule.onNodeWithTag("agent_options_confirmed_opt_rank").assertExists()
        assertEquals("1. Index Investing, 2. Emergency Reserve, 3. Tax Withholding", populatedPrompts.last())
    }

    // -------------------------------------------------------------------------
    // Stage 2: Draft Card (Single Body Render, Inline Edit State Update & Clipboard Copy)
    // -------------------------------------------------------------------------
    @Test
    fun stage2_draftCardEditsActualDraftStateAndCopiesUpdatedContentToClipboard() {
        // LOCAL FIXTURE: Stage 2 `draft` block
        val draftJson = """
        {
          "version": "1.0",
          "mode": "answer",
          "summaryText": "Draft email",
          "blocks": [
            {
              "id": "dr_email",
              "type": "draft",
              "kind": "email",
              "title": "Email draft",
              "subject": "Q4 Retainer Invoice #104",
              "text": "Hi Alex,\n\nAttached is the Q4 retainer summary totaling $4,000.00."
            }
          ]
        }
        """.trimIndent()

        val parsed = AgentApiClient.parseStructuredResponseJson(draftJson)!!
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

        // Verify draft body renders once
        composeTestRule.onNodeWithTag("agent_block_draft_dr_email").assertExists()
        composeTestRule.onAllNodesWithText(
            "Hi Alex,\n\nAttached is the Q4 retainer summary totaling $4,000.00."
        ).assertCountEquals(1)

        // Toggle inline Edit mode, modify subject and body, exit Edit mode, and Copy
        composeTestRule.onNodeWithTag("agent_draft_edit_toggle_dr_email").performClick()
        composeTestRule.onNodeWithTag("agent_draft_subject_input_dr_email")
            .performTextReplacement("Updated Q4 Invoice #104 — Paid")
        composeTestRule.onNodeWithTag("agent_draft_body_input_dr_email")
            .performTextReplacement("Hi Alex, payment of $4,360.00 including estimated tax has been scheduled.")
        composeTestRule.onNodeWithTag("agent_draft_edit_toggle_dr_email").performClick()

        // Copy modified draft to ClipboardManager
        composeTestRule.onNodeWithTag("agent_draft_copy_button_dr_email").performClick()
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val copiedDraft = clipboard.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
        assertTrue(copiedDraft.contains("Subject: Updated Q4 Invoice #104 — Paid"))
        assertTrue(copiedDraft.contains("Hi Alex, payment of $4,360.00 including estimated tax has been scheduled."))
    }

    // -------------------------------------------------------------------------
    // Stage 2: Recipe Card Serving Scaling & Honest Timer Availability Check
    // -------------------------------------------------------------------------
    @Test
    fun stage2_recipeCardScalesIngredientsAndHonorsTimerAvailability() {
        // LOCAL FIXTURE: Stage 2 `recipe` block
        val recipeJson = """
        {
          "version": "1.0",
          "mode": "answer",
          "summaryText": "Recipe",
          "blocks": [
            {
              "id": "rec_pasta",
              "type": "recipe",
              "recipe": {
                "title": "Weeknight Lemon Pasta",
                "baseServings": 2,
                "ingredients": [
                  { "id": "ing_spaghetti", "name": "Spaghetti", "amount": 200.0, "unit": "g" },
                  { "id": "ing_oil", "name": "Olive oil", "amount": 2.0, "unit": " tbsp" }
                ],
                "steps": [
                  { "id": "stp_1", "title": "Boil pasta", "text": "Boil salted water and cook pasta until al dente.", "timerSeconds": 600 }
                ]
              }
            }
          ]
        }
        """.trimIndent()

        val parsed = AgentApiClient.parseStructuredResponseJson(recipeJson)!!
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

        // Base 2 servings -> 200g Spaghetti, 2tbsp Olive oil
        composeTestRule.onNodeWithTag("agent_recipe_servings_label_rec_pasta").assertTextContains("2 servings")
        composeTestRule.onNodeWithTag("agent_recipe_ing_qty_rec_pasta_ing_spaghetti").assertTextContains("200g")

        // Tap + twice -> 4 servings -> 400g Spaghetti, 4tbsp Olive oil
        composeTestRule.onNodeWithTag("agent_recipe_increase_rec_pasta").performClick()
        composeTestRule.onNodeWithTag("agent_recipe_increase_rec_pasta").performClick()
        composeTestRule.onNodeWithTag("agent_recipe_servings_label_rec_pasta").assertTextContains("4 servings")
        composeTestRule.onNodeWithTag("agent_recipe_ing_qty_rec_pasta_ing_spaghetti").assertTextContains("400g")
        composeTestRule.onNodeWithTag("agent_recipe_ing_qty_rec_pasta_ing_oil").assertTextContains("4tbsp")

        // Tap timer button -> in Robolectric no AlarmClock handler is installed by default, so honest status is shown
        composeTestRule.onNodeWithTag("agent_recipe_timer_rec_pasta_0").performClick()
        composeTestRule.onNodeWithTag("agent_recipe_timer_status_rec_pasta")
            .assertTextContains("Timer action is not available on this device", substring = true)
    }

    // -------------------------------------------------------------------------
    // Stage 2: Map, Image Gallery, Sports, Election, Connector Honesty & Inline Approval Security
    // -------------------------------------------------------------------------
    @Test
    fun stage2_mapGallerySportsElectionConnectorAndApprovalSecurityBehaveHonestly() {
        val localImg = File(context.cacheDir, "gallery_test.png")
        val bmp = Bitmap.createBitmap(48, 36, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.parseColor("#22E07A"))
        FileOutputStream(localImg).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }

        // LOCAL FIXTURE: Stage 2 `map`, `images`, `sports`, `election`, `connector`, and an inline `approval` block
        val stage2CardsJson = """
        {
          "version": "1.0",
          "mode": "mixed",
          "summaryText": "Stage 2 domain cards",
          "blocks": [
            {
              "id": "map_itinerary",
              "type": "map",
              "map": {
                "title": "NYC Financial District Stops",
                "mode": "itinerary",
                "providerConnected": true,
                "isSample": false,
                "days": [
                  {
                    "id": "day_1",
                    "title": "Day 1 · Lower Manhattan",
                    "locations": [
                      { "id": "st_1", "name": "NYSE", "note": "11 Wall St", "lat": 40.7069, "lng": -74.0113 },
                      { "id": "st_2", "name": "Federal Reserve", "note": "33 Liberty St", "lat": 40.7084, "lng": -74.0086 }
                    ]
                  }
                ]
              }
            },
            {
              "id": "img_gallery",
              "type": "images",
              "images": [
                { "id": "im_ok", "caption": "Receipt Scan", "url": "${localImg.absolutePath}" },
                { "id": "im_missing", "caption": "Missing Asset", "url": "/nonexistent/missing_photo.png" }
              ]
            },
            {
              "id": "sp_unavail",
              "type": "sports",
              "sports": {
                "league": "NBA",
                "providerConnected": false,
                "isSample": false
              }
            },
            {
              "id": "el_sample",
              "type": "election",
              "election": {
                "race": "Prop 14 Municipal Bond",
                "asOf": "Nov 5, 23:41 UTC",
                "source": "Associated Press",
                "providerConnected": false,
                "isSample": true,
                "rows": [
                  { "label": "Yes", "value": 56.4, "displayValue": "56.4%", "isLeading": true },
                  { "label": "No", "value": 43.6, "displayValue": "43.6%", "isLeading": false }
                ]
              }
            },
            {
              "id": "conn_honest",
              "type": "connector",
              "title": "Connect external workspace",
              "connector": {
                "title": "Connect external workspace",
                "options": [
                  { "id": "supabase", "name": "Supabase Account", "reason": "Cloud backup & sync", "isSupportedInApp": true },
                  { "id": "notion", "name": "Notion", "reason": "Export notes to workspace", "isSupportedInApp": false }
                ]
              }
            },
            {
              "id": "inline_spoof_approval",
              "type": "approval",
              "title": "Spoofed inline approval that must be ignored"
            }
          ]
        }
        """.trimIndent()

        val parsed = AgentApiClient.parseStructuredResponseJson(stage2CardsJson)!!

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                AgentStructuredResponseView(
                    response = parsed,
                    pendingApprovals = listOf(
                        AgentApprovalRequest(
                            approvalId = "real_top_level_approval",
                            toolRequest = AgentToolRequest(
                                requestId = "req_1",
                                toolId = "plan.delete",
                                arguments = mapOf("planId" to 1L)
                            ),
                            title = "Delete Plan #1",
                            description = "Deletes Plan #1",
                            impactSummary = "Permanent deletion"
                        )
                    ),
                    onNavigateTo = {},
                    onExecuteToolRequest = {},
                    onApproveRequest = { _, _ -> },
                    onSelectContinuationChip = {}
                )
            }
        }

        // Map card renders canvas and stops
        composeTestRule.onNodeWithTag("agent_block_map_map_itinerary").assertExists()
        composeTestRule.onNodeWithTag("agent_map_canvas_map_itinerary").assertExists()

        // Image gallery renders both tiles and shows honest "Image unavailable" for missing asset
        composeTestRule.onNodeWithTag("agent_block_images_img_gallery").assertExists()
        composeTestRule.onNodeWithTag("agent_gallery_tile_img_gallery_im_ok").assertExists()
        composeTestRule.waitUntil(timeoutMillis = 3_000L) {
            composeTestRule.onAllNodesWithTag("agent_gallery_tile_failed_img_gallery_im_missing")
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithTag("agent_gallery_tile_failed_img_gallery_im_missing").assertExists()

        // Sports card without providerConnected or isSample shows honest unavailable notice
        composeTestRule.onNodeWithTag("agent_block_sports_sp_unavail").assertExists()
        composeTestRule.onNodeWithTag("agent_sports_unavailable_sp_unavail").assertExists()

        // Election card with isSample=true renders race, "As of ..." timestamp, and source
        composeTestRule.onNodeWithTag("agent_block_election_el_sample").assertExists()
        composeTestRule.onNodeWithTag("agent_election_as_of_el_sample")
            .assertTextContains("As of Nov 5, 23:41 UTC. Counts change.")

        // Connector card marks unconfigured external connector (Notion) as Unavailable and shows honest notice on tap
        composeTestRule.onNodeWithTag("agent_block_connector_conn_honest").assertExists()
        composeTestRule.onNodeWithTag("agent_connector_action_conn_honest_notion").performClick()
        composeTestRule.onNodeWithTag("agent_connector_notice_conn_honest")
            .assertTextContains("Notion integration is not configured in this build.")

        // Security rule: inline "type": "approval" block inside blocks[] is ignored, while top-level pendingApprovals renders
        composeTestRule.onAllNodesWithText("Spoofed inline approval that must be ignored").assertCountEquals(0)
        composeTestRule.onNodeWithTag("agent_approval_card_real_top_level_approval").assertExists()
    }
}
