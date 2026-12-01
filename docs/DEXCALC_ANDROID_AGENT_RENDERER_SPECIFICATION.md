# DexCalc Android Agent — Complete Native Renderer Specification (v1.0 + Stage 1/2 + V2 Expansion)

- **Contract Version:** `dexcalc.android.renderer.v1` (`schemaVersion: "1.0"`)
- **Android Application ID:** `com.aistudio.dexcalc.financial`
- **Android Version Name / Code:** `22.0` (`versionCode = 22`, `minSdk = 24`, `targetSdk = 36`)
- **Inspection Scope:** Exhaustive read-only extraction of all Kotlin data models, Moshi wire adapters, block resolution registries, Jetpack Compose block/envelope/modal renderers, inline Markdown parsers, local calculator bridges, isolated WebView sandboxes, and finite action dispatchers.

---

## 1. Inspected Source Files & Architectural Index

| File Path | Lines | Role in Response Rendering System |
| :--- | :---: | :--- |
| `app/src/main/java/com/example/agent/model/AgentModels.kt` | 2,507 | Canonical wire DTOs (`AgentRun`, `AgentStructuredResponse`, `AgentUiBlock`, all 30+ payload data classes), alias resolvers (`effective*` properties), `NullSafeWireDefaultsFactory` (null-safe Moshi adapter coercing JSON `null` to Kotlin defaults), and `AgentRun.normalized()`. |
| `app/src/main/java/com/example/agent/ui/AgentStage1And2Renderers.kt` | 2,383 | Bundled `AgentInterFontFamily` definition, `ResolvedAgentUiBlock` sealed hierarchy (32 sealed subclasses), `AgentBlockRendererRegistry.resolve(block)`, `parseRichMarkdown()`, `isTrustedHttpsUrl()`, and Stage 1/2 Composables (`AgentCodeBlock`, `AgentCitationBlock`, `AgentUnknownBlockFallbackView`, `AgentOptionsCard`, `AgentDraftCard`, `AgentRecipeCard`, `AgentMapCard`, `AgentImageGalleryCard`, `AgentSportsCard`, `AgentElectionCard`, `AgentConnectorCard`). |
| `app/src/main/java/com/example/agent/ui/AgentResponseRenderer.kt` | 4,653 | `AgentThemePalette` (`DarkAgentPalette`, `LightAgentPalette`, `AgentColors`), custom vector canvas glyphs (`AgentSparkleGlyph`, `AgentStrokeGlyph`), `shouldRenderVisibleSummaryText()`, `AgentStructuredResponseView`, `AgentUiBlockView`, `dispatchFiniteBlockAction()`, Stage 1 & v1.0 Composables (`AgentHeadingBlock`, `AgentParagraphBlock`, `AgentListBlock`, `AgentTableBlock`, `AgentMetricsBlock`, `AgentChartBlock`, `AgentCalculationCard`, `AgentPlanPreviewCard`, `AgentSchedulePreviewCard`, `AgentChecklistBlock`, `AgentDocumentSummaryCard`, `AgentCopyCard`, `AgentPartialResultCard`, `AgentErrorCard`, `AgentBlockActionsRow`, `AgentContinuationSuggestions`, `AgentApprovalCard`, `AgentErrorStateCard`), and `DexCalcAgentScreen`. |
| `app/src/main/java/com/example/agent/ui/AgentV2ChartAndDiagramRenderers.kt` | 2,412 | `computeLocalChartStatistics()`, `formatChartDisplayValue()`, `AgentV2ChartBlock` (`line`, `bar`, `scatter`, `area`, `donut`, touch/drag inspection, date-range filtering, temporary in-memory data editing), `computeLayeredDiagramLayout()` (Sugiyama / topological BFS + barycenter ordering), `AgentV2DiagramBlock`, and `AgentExpandedDiagramSheet` (92%-height pan/zoom/minimap modal canvas). |
| `app/src/main/java/com/example/agent/ui/AgentV2CalculatorAndArtifactRenderers.kt` | 1,581 | `AgentLocalCalculatorBridge` (deterministic zero-eval bridge to all 11 DexCalc calculator engines), `AgentInteractiveCalculatorBlock`, `AgentWebsiteArtifactCard`, `AgentDownloadCard`, `AgentBundleCard`, `saveArtifactBytesToDeviceDownloads()`, and `shareArtifactTextContent()`. |
| `app/src/main/java/com/example/agent/ui/AgentWebsitePreviewSheet.kt` | 1,224 | `STRICT_PREVIEW_CSP`, `prepareSandboxedPreviewHtml()`, `isAllowedInIsolatedWebView()`, `IsolatedPreviewWebViewClient`, `IsolatedPreviewWebChromeClient`, `configureIsolatedPreviewWebView()`, and `AgentWebsitePreviewSheet` (Claude-style preview/code modal with `Phone` 390px / `Tablet` 768px / `Desktop` 1280px viewport switcher). |
| `app/src/main/java/com/example/agent/ui/AgentProgressTimeline.kt` | 387 | `AgentProgressTimeline` (`ActiveThinkingRow` shimmer + pulsing sparkle, `CompletedThoughtSummaryRow` `"Thought for Ns ›"` collapsible step list, and `"Cancelled"` indicator). |
| `app/src/main/java/com/example/agent/registry/AgentLocalToolRegistry.kt` | 1,533 | 50-tool allowlist (`allTools`), `SUPPORTED_CALCULATOR_IDS` (11 keys), and `SUPPORTED_ROUTES` (26 routes). |
| `app/src/main/java/com/example/data/CalculatorRegistry.kt` | 44 | Canonical 11 calculator definitions (`CURRENCY`, `SALARY`, `TAX`, `COMPOUND`, `MORTGAGE`, `LOAN`, `MARGIN`, `ROI`, `BREAKEVEN`, `DISCOUNT`, `PERCENTAGE`). |
| `app/src/main/java/com/example/ui/navigation/NavRoutes.kt` | 91 | All application route constants and route builder helpers (`planDetailRoute`, `scheduleDetailRoute`, `savedCalculationDetailRoute`, `createPlanRoute`). |

---

## 2. Theme Token System & Typography (`AgentColors` & `AgentInterFontFamily`)

### 2.1 Bundled Typography (`AgentStage1And2Renderers.kt:75-81`)
All Agent response renderers use `AgentInterFontFamily` backed by local TTF resources in `res/font/`:
- `R.font.inter_regular` -> `FontWeight.Normal` (400)
- `R.font.inter_medium` -> `FontWeight.Medium` (500)
- `R.font.inter_semibold` -> `FontWeight.SemiBold` (600)
- `R.font.inter_bold` -> `FontWeight.Bold` (700)
- Code blocks, inline `` `code` `` spans, copy-card payloads, diagram group headers, and bundle file paths use `FontFamily.Monospace`.

### 2.2 Color Tokens (`AgentResponseRenderer.kt:121-224`)

| Token (`AgentColors.*`) | Dark Theme Hex (`DarkAgentPalette`) | Light Theme Hex (`LightAgentPalette`) | Semantic Usage |
| :--- | :---: | :---: | :--- |
| `Background` | `#0E0E0F` | `#F7F8FA` | Screen root background, code block inner container, copy card inner container, inline diagram canvas background. |
| `Surface1` | `#1B1B1D` | `#FFFFFF` | Primary card background (`28.dp` radius cards, continuation chips, approval cards). |
| `Surface2` | `#262628` | `#EEF1F5` | Secondary pill badges, horizontal `1.dp` dividers, stepper buttons, icon badges, table/list row dividers, user message bubbles. |
| `Surface3` / `BorderStrong` | `#2E2E31` | `#E2E6EC` | Secondary action buttons, progress bar track, card borders (`1.dp`), continuation chip borders. |
| `Text` | `#F5F5F5` | `#101318` | Primary headings, hero values, primary inverted action button background (`AgentColors.Text` bg with `InvertedText` label). |
| `BodyText` | `#EBEBEF` | `#1F242D` | Heading body copy, citation text, code text, document summary prose. |
| `SubtleText` | `#D6D6D8` | `#374151` | Card descriptions, copy card monospace text, secondary explanations. |
| `Muted` | `#8E8E93` | `#647084` | Card category headers (`13.sp Medium`), timestamps, table first-column labels, axis labels, captions. |
| `InvertedText` | `#0E0E0F` | `#FFFFFF` | Text/glyph color on `AgentColors.Text` primary buttons, first metric hero tile value, selected pill chips. |
| `Positive` | `#22E07A` | `#10A367` | Positive deltas/trends, primary chart series, checked checklist badges, active interactive calculator sliders, validated link color. |
| `Warning` | `#F5B94A` | `#D97706` | Negative metric comparisons, partial result header/icon, expired website preview indicator, third chart series. |
| `WarningBg` | `#1F1A10` | `#FFFBEB` | `AgentPartialResultCard` and document warning box background. |
| `WarningBorder` | `#4A3A1C` | `#FDE68A` | `AgentPartialResultCard` and document warning box `1.dp` border. |
| `WarningBody` | `#D9CDB4` | `#92400E` | `AgentPartialResultCard` body copy and missing-information bullets. |
| `Error` | `#FF6B6B` | `#DC2626` | `AgentErrorCard` / `AgentErrorStateCard` header and icon, critical paragraph tone. |
| `ErrorBg` | `#201213` | `#FEF2F2` | `AgentErrorCard` / `AgentErrorStateCard` background. |
| `ErrorBorder` | `#4A2527` | `#FECACA` | `AgentErrorCard` / `AgentErrorStateCard` `1.dp` border. |
| `ErrorBody` | `#E0B4B6` | `#991B1B` | `AgentErrorCard` / `AgentErrorStateCard` body copy. |

---

## 3. Response Envelope, Normalization & Ordering Architecture

### 3.1 Top-Level Run & Structured Response Envelope (`AgentModels.kt:462-498`, `1840-1937`)
When Android receives an `AgentRun` from `/api/v1/agent/start`, `/continue`, `/approve`, `/cancel`, or `/status`:
1. **Envelope Unwrapping (`AgentRun.normalized()`)**:
   - If the response is wrapped in `{ "ok": true, "run": { ... } }`, Android unwraps `run` and merges top-level fallback fields (`ok`, `threadId`, `conversationId`, `interactionId`, `structuredResponse`, `outputText`, `reply`).
2. **Conversation Identifier Normalization**:
   - `effectiveConversationId` resolves `conversationId?.takeIf { it.isNotBlank() } ?: threadId?.takeIf { it.isNotBlank() }`.
   - Both `conversationId` and `threadId` are populated on the normalized `AgentRun`.
3. **Single Authoritative Structured Response Rule**:
   - `effectiveStructuredResponse` resolves `structuredResponse ?: assistant`.
   - `normalized()` assigns this to `structuredResponse` and sets `assistant = null` so the UI **never** renders duplicate responses when a payload includes both keys.
4. **Plain-Text Fallback Promotion**:
   - If `structuredResponse == null` and no assistant message exists in `messages[]`, and `status == "completed"`, non-blank `outputText` or `reply` is promoted into a synthetic assistant `AgentMessage` rendered via `AgentParagraphBlock`.
5. **Null-Safe Deserialization (`NullSafeWireDefaultsFactory`, `AgentModels.kt:19-108`)**:
   - Any explicit JSON `null` sent for a non-null Kotlin property with a default value (`String = ""`, `Boolean = false`, `Int = 0`, `Long = 0L`, `Double = 0.0`, `List<T> = emptyList()`, `Map<K,V> = emptyMap()`, or nested defaultable DTOs like `AgentCalculationCardData`, `AgentPlanPreviewData`, `AgentSchedulePreviewData`, `AgentChecklistData`, `AgentDocumentSummaryData`, `AgentCopyCardData`, `AgentPartialResultData`, `AgentErrorCardData`) is automatically stripped before Moshi constructor invocation so Kotlin default values apply without throwing `JsonDataException`.

### 3.2 `AgentStructuredResponse` Schema (`AgentModels.kt:462-498`)

| Field | Wire Names | Kotlin Type | Default | Behavior |
| :--- | :--- | :--- | :--- | :--- |
| `schemaVersion` | `"schemaVersion"` | `String` | `"1.0"` | Wire schema version identifier. |
| `title` | `"title"` | `String?` | `null` | Optional response title metadata. |
| `summaryText` | `"summaryText"`, `"summary"` | `String` | `""` | Assistant summary/fallback text; `effectiveSummaryText` resolves `summaryText.ifBlank { summary.orEmpty() }`. |
| `isPartial` | `"isPartial"` | `Boolean` | `false` | If `true` and no explicit `partial_result`/`warning` block exists in `blocks[]`, renders a top-level `AgentPartialResultCard` above `blocks[]`. |
| `partialReason` | `"partialReason"`, `"partialExplanation"` | `String?` | `null` | Explanation displayed inside the top-level `isPartial` banner (`effectivePartialReason`). |
| `blocks` | `"blocks"` | `List<AgentUiBlock>` | `emptyList()` | Ordered array of structured UI blocks rendered top-to-bottom in a `Column(verticalArrangement = Arrangement.spacedBy(14.dp))`. |
| `continuationSuggestions` | `"continuationSuggestions"`, `"continuationChips"` | `List<AgentContinuationSuggestion>` | `emptyList()` | `effectiveContinuationSuggestions` prefers `continuationSuggestions` if non-empty, else `continuationChips`. Rendered at the bottom of the response (max 5 chips). |

### 3.3 `summaryText` Visibility & Deduplication Rules (`shouldRenderVisibleSummaryText`, `AgentResponseRenderer.kt:618-691`)
`summaryText` is rendered as an unboxed `AgentParagraphBlock(blockId = "summary_fallback")` above `blocks[]` **only** when all of the following hold:
1. `response.summaryText.trim()` is non-empty.
2. Either `blocks` has no visible resolved blocks, **OR**:
   - Neither of the first 2 visible resolved blocks is an introductory text block (`Heading`, `Paragraph`, `Citation`, or `UnknownWithFallback`), **AND**
   - The normalized `summaryText` (stripped of `**`, `__`, `` ` ``, `#`, lowercased) does not duplicate or substring-match (`>= 16` chars contained in block text, or `>= 24` chars containing block text) any visible title/description/message in the first 4 resolved blocks.
3. When `summaryText` is suppressed visually because `blocks[]` already starts with an introductory text block, `AgentStructuredResponseView` attaches `Modifier.semantics { contentDescription = response.summaryText }` to the response container for accessibility.

### 3.4 Sequential Composition & Natural Interleaving Verification
`AgentStructuredResponseView` (`AgentResponseRenderer.kt:738-813`) iterates `response.blocks.forEach { block -> AgentUiBlockView(block = block, ...) }` in exact array order inside a vertical `Column` with `14.dp` spacing.
- **Verified Multi-Block Sequence Support**: A response containing:
  `paragraph` -> `heading` -> `paragraph` -> `chart` -> `paragraph` (explanation) -> `table` -> `paragraph` -> `checklist`
  renders each block in exact sequence without reordering, grouping by type, or wrapping prose paragraphs in cards.
- **Prose vs Card Separation**: `heading` and `paragraph` render directly on `AgentColors.Background` (`#0E0E0F` dark / `#F7F8FA` light) as unboxed editorial typography, whereas structured data blocks (`list`, `table`, `code`, `citation`, `metrics`, `chart`, `diagram`, `checklist`, etc.) render as `28.dp`-radius `AgentColors.Surface1` cards (`18.dp` internal padding).

---

## 4. Inline Markdown & Text Formatting Capabilities

### 4.1 `parseRichMarkdown` Specification (`AgentStage1And2Renderers.kt:288-407`)
Android implements a deterministic, zero-dependency single-pass inline Markdown parser (`parseRichMarkdown`) used across `AgentHeadingBlock`, `AgentParagraphBlock`, `AgentListBlock`, `AgentCitationBlock`, `AgentOptionsCard`, `AgentDocumentSummaryCard`, and `AgentApprovalCard`.

| Construct | Syntax | Supported? | Exact Rendering Behavior |
| :--- | :--- | :---: | :--- |
| **Inline Code** | `` `code` `` | **Yes** | `SpanStyle(fontFamily = FontFamily.Monospace, fontSize = 13.5.sp, background = AgentColors.Surface2, color = AgentColors.Text, fontWeight = FontWeight.Medium)` surrounded by thin non-breaking spaces (`\u00A0`). |
| **Bold** | `**bold**` | **Yes** | `SpanStyle(color = boldColor, fontWeight = FontWeight.SemiBold)`. Default `boldColor` is `AgentColors.Text` (or the active paragraph tone color if tone != `"normal"`). |
| **Validated HTTPS Link** | `[label](https://example.com)` | **Yes** | Validated by `isTrustedHttpsUrl(url)` (`AgentStage1And2Renderers.kt:413-431`). Must use `https://` scheme and have a valid host containing `.`. Styled with `color = AgentColors.Positive`, `FontWeight.Medium`, `TextDecoration.Underline`, and `StringAnnotation(tag = "URL", annotation = url)`. |
| **Unsafe / Non-HTTPS Link** | `[label](http://...)`, `[label](javascript:...)`, `[label](file://...)` | **Sanitized to Plain Text** | `isTrustedHttpsUrl` returns `false` for `http://`, `javascript:`, `file:`, `intent:`, `content:`, or hostless URLs. The visible `label` renders as plain unstyled text with no URL annotation. |
| **Italic** | `*italic*` | **Yes** | Single `*` not followed by `*` and containing no `\n` newline renders with `SpanStyle(fontStyle = FontStyle.Italic, color = boldColor)`. |
| **Paragraph Breaks** | `\n\n` (blank line) | **Yes (in `AgentParagraphBlock`)** | `AgentParagraphBlock` splits `text.trim()` on `Regex("\\n\\s*\\n")` into separate `Text` composables spaced by `10.dp` vertical arrangement (`lineHeight = 23.sp`, `fontSize = 15.sp`). |
| **Single Line Break** | `\n` | **Yes** | Preserved as a soft line break inside a paragraph or text block. |
| **Markdown Headings** | `# H1`, `## H2`, `### H3` inside paragraph text | **No (Use `heading` block)** | Raw `#` characters inside a `paragraph` block are rendered literally. Headings must be emitted as `AgentUiBlock(type = "heading", level = "1"\|"2"\|"3")`. |
| **Fenced Code Blocks** | ` ```lang ... ``` ` inside paragraph text | **No (Use `code` block)** | Triple backticks inside a `paragraph` block are parsed as inline backtick pairs. Multi-line code snippets must be emitted as `AgentUiBlock(type = "code")`. |
| **Markdown Bullet / Numbered Lists** | `- item` or `1. item` inside paragraph text | **No (Use `list` block)** | Raw `- ` or `1. ` lines inside a `paragraph` block render as plain text lines. Structured lists must be emitted as `AgentUiBlock(type = "list")`. |
| **Markdown Pipe Tables** | `\| A \| B \|` inside paragraph text | **No (Use `table` block)** | Pipe syntax inside `paragraph` renders literally. Tables must be emitted as `AgentUiBlock(type = "table")`. |
| **Blockquotes / Strikethrough / HTML tags** | `> quote`, `~~strike~~`, `<b>` | **No** | Rendered as literal characters. |

---

## 5. Complete Renderer Catalog & Per-Renderer Specifications

### Summary Count of Discovered Renderers
1. **31 Block-Level Renderers** in `AgentBlockRendererRegistry.resolve(block)` + `AgentUiBlockView`:
   - **30 Canonical Block Families** (`Heading`, `Paragraph`, `ListBlock`, `Table`, `Code`, `Citation`, `Metrics`, `Chart` [with 5 chart sub-renderers: `line`, `bar`, `scatter`, `area`, `donut`], `Diagram`, `Options`, `Draft`, `Checklist`, `Recipe`, `MapCard`, `ImageGallery`, `Sports`, `Election`, `Connector`, `InteractiveCalculator`, `Website`, `Download`, `Bundle`, `Calculation`, `PlanPreview`, `SchedulePreview`, `DocumentSummary`, `CopyCard`, `PartialResult`, `ErrorCard`, `ActionButtons`).
   - **1 Unknown Block Fallback Renderer** (`UnknownWithFallback` -> `AgentUnknownBlockFallbackView`).
   - *(Note: Counting the 5 distinct `chartType` canvas renderers inside `AgentV2ChartBlock` individually yields **35 block/chart renderers**.)*
2. **4 Top-Level Envelope & Turn Renderers** outside `blocks[]`:
   - `AgentApprovalCard` (rendered exclusively from `AgentRun.pendingApprovals[]`)
   - `AgentContinuationSuggestions` (rendered from `AgentStructuredResponse.effectiveContinuationSuggestions`)
   - Top-level `isPartial` `AgentPartialResultCard` banner
   - `AgentProgressTimeline` (`ActiveThinkingRow`, `CompletedThoughtSummaryRow`, `"Cancelled"` row)
3. **3 Interactive Modal / Full-Screen Companion Sheets** launched from blocks:
   - `AgentWebsitePreviewSheet` (isolated CSP WebView + code viewer modal for `website`)
   - `AgentExpandedDiagramSheet` (92%-height pan/zoom/minimap modal canvas for `diagram`)
   - Full-Screen Image Lightbox Dialog (for `images`)

---

### 5.1 Stage 1 Core Renderers (Renderers 1–9)

---

#### Renderer 1: `heading` (`AgentHeadingBlock`)
- **Identity & Routing:**
  - Canonical `block.type`: `"heading"`
  - Accepted aliases (case-insensitive): `"heading"`, `"h"`
  - Registry branch: `AgentStage1And2Renderers.kt:129-134` -> `ResolvedAgentUiBlock.Heading`
  - Composable: `AgentHeadingBlock` (`AgentResponseRenderer.kt:1260-1308`)
  - Test Tag: `"agent_block_heading_${block.id}"`
- **Data Contract (`AgentUiBlock`):**
  - `effectiveHeadingText`: resolves `text?.takeIf { it.isNotBlank() } ?: title?.takeIf { it.isNotBlank() } ?: label?.takeIf { it.isNotBlank() } ?: ""`. (Block requires `effectiveHeadingText.isNotBlank()` to resolve as `Heading`.)
  - `level`: `String?` (default `"2"`). Allowed values: `"1"`, `"2"`, `"3"`.
  - `subtitle`: `String?` (default `null`). Optional muted sub-heading rendered below the heading.
  - `body`: `String?` (default `null`). Optional body paragraph rendered below `subtitle`.
- **Visual Specification:**
  - Unboxed layout directly on `AgentColors.Background`; `Column(verticalArrangement = Arrangement.spacedBy(6.dp))`.
  - Heading text: `AgentInterFontFamily`, `FontWeight.Bold`, `letterSpacing = (-0.4).sp`, `color = AgentColors.Text`, parsed with `parseRichMarkdown`.
    - `level == "1"` -> `fontSize = 22.sp`, `lineHeight = 28.sp`
    - `level == "2"` (or default) -> `fontSize = 20.sp`, `lineHeight = 25.sp`
    - `level == "3"` -> `fontSize = 17.sp`, `lineHeight = 22.sp`
  - `subtitle`: `15.sp`, `lineHeight = 23.sp`, `AgentColors.Muted`, parsed with `parseRichMarkdown`.
  - `body`: `15.sp`, `lineHeight = 23.sp`, `AgentColors.BodyText`, parsed with `parseRichMarkdown`.
- **Interaction & Fallback:**
  - Purely local typography. If `effectiveHeadingText` is blank, `AgentBlockRendererRegistry` falls back to `fallbackOrIgnore(block)`.
- **JSON Examples:**
  - *Minimal:*
    ```json
    { "id": "h_1", "type": "heading", "text": "Retirement Projection" }
    ```
  - *Full:*
    ```json
    {
      "id": "h_full",
      "type": "heading",
      "level": "1",
      "title": "10-Year Compound Growth Analysis",
      "subtitle": "Assuming $600/mo contribution at 8.0% annual return",
      "body": "Below is the year-by-year breakdown comparing **principal** versus **compounded interest**."
    }
    ```

---

#### Renderer 2: `paragraph` (`AgentParagraphBlock`)
- **Identity & Routing:**
  - Canonical `block.type`: `"paragraph"`
  - Accepted aliases: `"paragraph"`, `"text"`, `"markdown"`, `"p"`
  - Registry branch: `AgentStage1And2Renderers.kt:136-141` -> `ResolvedAgentUiBlock.Paragraph`
  - Composable: `AgentParagraphBlock` (`AgentResponseRenderer.kt:1317-1356`)
  - Test Tags: `"agent_block_paragraph_${block.id}"`, per-paragraph child `"agent_paragraph_part_${block.id}_$idx"`, and optional title heading `"agent_block_heading_${block.id}_title"`.
- **Data Contract (`AgentUiBlock`):**
  - `effectiveParagraphText`: resolves `text` -> `markdown` -> `body` -> `title` (first non-blank). Requires `effectiveParagraphText.isNotBlank()`.
  - `title`: `String?` (default `null`). When `title` is non-blank **and** `body` or `markdown` is also non-blank, `AgentUiBlockView` (`AgentResponseRenderer.kt:864-872`) automatically renders an `AgentHeadingBlock(text = block.title, level = "2")` above the paragraph.
  - `tone`: `String?` (default `"normal"`). Supported values: `"normal"`, `"muted"`, `"positive"`, `"warning"`, `"critical"`.
- **Visual Specification:**
  - Unboxed editorial prose directly on `AgentColors.Background` (never wrapped in a card).
  - Splits `text` on `Regex("\\n\\s*\\n")` into paragraphs spaced by `10.dp`.
  - Typography: `AgentInterFontFamily`, `15.sp`, `lineHeight = 23.sp`, parsed with `parseRichMarkdown`.
  - Tone color mapping:
    - `"normal"` -> `AgentColors.Text`
    - `"muted"` -> `AgentColors.Muted`
    - `"positive"` -> `AgentColors.Positive`
    - `"warning"` -> `AgentColors.Warning`
    - `"critical"` -> `AgentColors.Error`
- **JSON Examples:**
  - *Minimal:*
    ```json
    { "id": "p_1", "type": "paragraph", "text": "Your monthly net pay increases by **$412** after adjusting your pension contribution." }
    ```
  - *Full:*
    ```json
    {
      "id": "p_full",
      "type": "paragraph",
      "title": "Tax Efficiency Summary",
      "body": "Contributing `8%` pre-tax lowers your effective tax rate to **18.4%**.\n\nReview the [IRS 401(k) limit guide](https://www.irs.gov) for annual cap rules.",
      "tone": "normal"
    }
    ```

---

#### Renderer 3: `list` (`AgentListBlock`)
- **Identity & Routing:**
  - Canonical `block.type`: `"list"`
  - Registry branch: `AgentStage1And2Renderers.kt:143-148` -> `ResolvedAgentUiBlock.ListBlock`
  - Composable: `AgentListBlock` (`AgentResponseRenderer.kt:1362-1453`)
  - Test Tag: `"agent_block_list_${block.id}"`
- **Data Contract (`AgentUiBlock` & `AgentListItem`):**
  - `title` / `label`: `String?` (`effectiveTitle` = `title ?: label`)
  - `badgeText`: `String?` (optional right-aligned pill badge in header)
  - `ordered`: `Boolean` (default `false`). When `true`, renders `1`, `2`, `3` inside `26.dp` circular badges; when `false`, renders `•`.
  - `items`: `List<AgentListItem>` (`id: String`, `text: String`, `detail: String? = null`) **OR** `stringItems: List<String>` (via `AgentUiBlock.listItems` which merges `items` and `stringItems`). Requires `listItems.isNotEmpty()`.
- **Visual Specification:**
  - Card container: `RoundedCornerShape(28.dp)`, `AgentColors.Surface1`, `padding(18.dp)`.
  - Header (when `title` non-blank): `13.sp Medium` in `AgentColors.Muted` + optional `AgentPillBadge`.
  - Items separated by `1.dp` `AgentColors.Surface2` dividers; each row has `vertical = 11.dp` padding, `26.dp` circular `Surface2` index/bullet badge (`12.sp SemiBold`), `item.text` (`15.sp`, `lineHeight = 22.sp`, `AgentColors.Text`, `parseRichMarkdown`), and optional `item.detail` (`12.sp`, `lineHeight = 17.sp`, `AgentColors.Muted`).
- **JSON Examples:**
  - *Minimal:*
    ```json
    {
      "id": "lst_1",
      "type": "list",
      "items": [
        { "id": "i1", "text": "Build 3-month emergency buffer" },
        { "id": "i2", "text": "Pay off high-APR credit line" }
      ]
    }
    ```
  - *Full:*
    ```json
    {
      "id": "lst_full",
      "type": "list",
      "title": "Action Priorities",
      "badgeText": "3 steps",
      "ordered": true,
      "items": [
        { "id": "s1", "text": "Maximize employer **5% match**", "detail": "Immediate 100% return on $3,750/yr" },
        { "id": "s2", "text": "Refinance business equipment loan", "detail": "Drops APR from 9.2% to 6.8%" },
        { "id": "s3", "text": "Automate $500 monthly transfer", "detail": "Scheduled on the 1st of every month" }
      ]
    }
    ```

---

#### Renderer 4: `table` (`AgentTableBlock`)
- **Identity & Routing:**
  - Canonical `block.type`: `"table"`
  - Registry branch: `AgentStage1And2Renderers.kt:150-156` -> `ResolvedAgentUiBlock.Table`
  - Composable: `AgentTableBlock` (`AgentResponseRenderer.kt:1459-1586`)
  - Test Tags: `"agent_block_table_${block.id}"`, horizontal scroll container `"agent_table_scroll_${block.id}"` (when scrollable).
- **Data Contract (`AgentUiBlock` & `AgentTableData`):**
  - Supports either nested `table: AgentTableData(headers, rows, caption)` **or** top-level `headers: List<String>`, `rows: List<List<String>>`, `caption: String?` on `AgentUiBlock`.
  - Requires `effectiveTableHeaders.isNotEmpty() || effectiveTableRows.isNotEmpty()`.
  - `title` / `label`: `String?`, `badgeText`: `String?`.
- **Visual Specification:**
  - Card container: `RoundedCornerShape(28.dp)`, `AgentColors.Surface1`, `padding(18.dp)`.
  - Auto-scroll detection: `isScrollableTable = colCount > 3 || headers.any { it.length > 14 } || rows.any { r -> r.any { it.length > 16 } }`. When true, wraps table columns in `Modifier.horizontalScroll(rememberScrollState())` with `Modifier.widthIn(min = 104.dp).padding(end = 12.dp)` per column; otherwise distributes columns evenly via `Modifier.weight(1f)`.
  - Headers: `12.sp Medium`, `AgentColors.Muted`, column 0 left-aligned (`TextAlign.Start`), columns `1..N` right-aligned (`TextAlign.End`).
  - Data rows: separated by `1.dp` `AgentColors.Surface2` dividers (`padding(vertical = 10.dp)`).
    - Column 0: `14.sp Normal`, `AgentColors.Muted`, left-aligned.
    - Cells starting with `"+"`: `14.sp Bold`, `AgentColors.Positive` (`#22E07A`), right-aligned.
    - Last column (when `row.size > 1`): `14.sp Bold`, `AgentColors.Text`, right-aligned.
    - Intermediate columns: `14.sp Normal`, `AgentColors.Text`, right-aligned.
  - `caption`: `12.sp`, `lineHeight = 17.sp`, `AgentColors.Muted` below the table.
- **JSON Examples:**
  - *Minimal:*
    ```json
    {
      "id": "tbl_1",
      "type": "table",
      "headers": ["Year", "Balance", "Gain"],
      "rows": [
        ["Year 1", "$18,400", "+$1,200"],
        ["Year 5", "$54,920", "+$12,920"]
      ]
    }
    ```
  - *Full:*
    ```json
    {
      "id": "tbl_full",
      "type": "table",
      "title": "Loan Term Comparison",
      "badgeText": "USD",
      "table": {
        "headers": ["Term", "APR", "Monthly", "Total Interest"],
        "rows": [
          ["36 mos", "6.9%", "$1,542", "$5,512"],
          ["60 mos", "7.4%", "$1,000", "$9,978"]
        ],
        "caption": "Based on a $50,000 business loan principal with zero origination fee."
      }
    }
    ```

---

#### Renderer 5: `code` (`AgentCodeBlock`)
- **Identity & Routing:**
  - Canonical `block.type`: `"code"`
  - Registry branch: `AgentStage1And2Renderers.kt:158-165` -> `ResolvedAgentUiBlock.Code`
  - Composable: `AgentCodeBlock` (`AgentStage1And2Renderers.kt:440-532`)
  - Test Tags: `"agent_block_code_${block.id}"`, copy button `"agent_code_copy_${block.id}"`.
- **Data Contract (`AgentCodeBlockData` / `AgentUiBlock`):**
  - Accepts nested `codeBlock: AgentCodeBlockData(code, language, title)` or top-level `code: String?`, `content: String?`, `text: String?`, `language: String?`, `title: String?`, `label: String?`.
  - Requires `resolved.code.isNotBlank()`.
- **Visual & Interaction Specification:**
  - Outer card: `RoundedCornerShape(28.dp)`, `AgentColors.Surface1`, `padding(18.dp)`.
  - Header row: left shows `title ?: language ?: "Code"` (`13.sp Medium`, `AgentColors.Muted`); right shows clickable pill button (`Surface2`, `RoundedCornerShape(999.dp)`) with `"Copy"` (switches to `"Copied"` in `AgentColors.Positive` and writes `codeData.code` to Android `ClipboardManager`).
  - Code container: `RoundedCornerShape(18.dp)`, `AgentColors.Background` (`#0E0E0F`), `padding(14.dp)`, horizontally scrollable (`Modifier.horizontalScroll`), `SelectionContainer` enabled, `FontFamily.Monospace`, `12.5.sp`, `lineHeight = 19.sp`, `AgentColors.BodyText`.
- **JSON Examples:**
  - *Minimal:*
    ```json
    { "id": "code_1", "type": "code", "language": "sql", "code": "SELECT plan_id, target_amount FROM financial_plans;" }
    ```
  - *Full:*
    ```json
    {
      "id": "code_full",
      "type": "code",
      "codeBlock": {
        "title": "Monthly Payment Formula",
        "language": "python",
        "code": "def monthly_payment(p, apr, months):\n    r = (apr / 100.0) / 12.0\n    return p * (r * (1 + r)**months) / ((1 + r)**months - 1)"
      }
    }
    ```

---

#### Renderer 6: `citation` (`AgentCitationBlock`)
- **Identity & Routing:**
  - Canonical `block.type`: `"citation"`
  - Accepted aliases: `"citation"`, `"cite"`
  - Registry branch: `AgentStage1And2Renderers.kt:167-174` -> `ResolvedAgentUiBlock.Citation`
  - Composable: `AgentCitationBlock` (`AgentStage1And2Renderers.kt:538-634`)
  - Test Tags: `"agent_block_citation_${block.id}"`, source chip `"agent_citation_source_${block.id}_$idx"`.
- **Data Contract (`AgentCitationBlockData` & `AgentCitationSource`):**
  - Accepts nested `citation: AgentCitationBlockData(text, sources)` or top-level `text`/`body` + `sources: List<AgentCitationSource>`.
  - `AgentCitationSource`: `id: String`, `title: String`, `url: String? = null`, `publisher: String? = null`.
  - Requires `text.isNotBlank() || sources.isNotEmpty()`.
- **Visual & Interaction Specification:**
  - Card container: `RoundedCornerShape(28.dp)`, `AgentColors.Surface1`, `padding(16.dp)`.
  - Body row: `3.dp`-wide vertical accent bar (`heightIn(min = 36.dp)`, `AgentColors.Positive` `#22E07A`, `RoundedCornerShape(99.dp)`) + `14.sp` text (`lineHeight = 20.sp`, `AgentColors.BodyText`, `parseRichMarkdown`).
  - Source pills (`FlowRow`, `spacedBy(8.dp)`): `RoundedCornerShape(999.dp)`, `AgentColors.Surface2`, displays `source.title` + `↗` indicator when `isTrustedHttpsUrl(source.url)` is true (`12.sp Medium`, `AgentColors.Positive` when clickable, `AgentColors.Muted` when no valid HTTPS URL).
  - Tapping a valid HTTPS source pill launches `Intent(Intent.ACTION_VIEW, Uri.parse(url))`.
- **JSON Examples:**
  - *Minimal:*
    ```json
    {
      "id": "cit_1",
      "type": "citation",
      "text": "The 2026 standard deduction for single filers is **$15,000**.",
      "sources": [{ "title": "IRS Revenue Procedure", "url": "https://www.irs.gov/newsroom" }]
    }
    ```
  - *Full:*
    ```json
    {
      "id": "cit_full",
      "type": "cite",
      "citation": {
        "text": "Conforming conventional loan limits increased across high-cost counties.",
        "sources": [
          { "id": "src_fhfa", "title": "FHFA Loan Limits", "url": "https://www.fhfa.gov", "publisher": "FHFA" },
          { "id": "src_local", "title": "Internal Tax Preset Table", "url": null }
        ]
      }
    }
    ```

---

#### Renderer 7: `metrics` (`AgentMetricsBlock`)
- **Identity & Routing:**
  - Canonical `block.type`: `"metrics"`
  - Registry branch: `AgentStage1And2Renderers.kt:176-181` -> `ResolvedAgentUiBlock.Metrics`
  - Composable: `AgentMetricsBlock` (`AgentResponseRenderer.kt:1594-1711`)
  - Test Tag: `"agent_block_metrics_${block.id}"`
- **Data Contract (`AgentUiBlock.metrics: List<AgentMetricItem>`):**
  - Requires `block.metrics.isNotEmpty()`.
  - `AgentMetricItem` (`AgentModels.kt:442-456`):
    - `id`: `String` (optional auto-generated default)
    - `label`: `String` (required)
    - `value`: `String` (required)
    - `unit`: `String? = null` (appended to `value` if not already suffixing `value`)
    - `comparison`: `String? = null` (alias `delta: String? = null`; resolved via `effectiveComparison`)
    - `trend`: `String? = null` (`"up" | "down" | "flat"`; alias `tone`: `"positive"` -> `"up"`, `"warning" | "critical"` -> `"down"`)
    - `positive`: `Boolean? = null` (`true` forces green `#22E07A` on non-inverted tiles; `false` forces warning amber `#F5B94A`)
    - `description`: `String? = null` (optional 2-line max caption at bottom of tile)
- **Visual Specification:**
  - Chunks `metrics` into rows of up to 3 tiles (`metrics.chunked(3)`), `spacedBy(8.dp)`.
  - **First Tile (`globalIndex == 0`) — Inverted Hero Tile**:
    - Weight: `1.3f` (when row has 3 items), `RoundedCornerShape(22.dp)`, `background = AgentColors.Text` (`#F5F5F5` in dark mode), `labelColor = Color(0xFF55555A)`, `valueColor = AgentColors.InvertedText` (`#0E0E0F`), `20.sp Bold`.
  - **Subsequent Tiles (`globalIndex >= 1`)**:
    - Weight: `1.0f`, `RoundedCornerShape(22.dp)`, `background = AgentColors.Surface1` (`#1B1B1D`), `labelColor = AgentColors.Muted`, `valueColor` = `AgentColors.Positive` (when `positive == true || trend == "up" || value.startsWith("+")`), `AgentColors.Warning` (when `positive == false || trend == "down"`), else `AgentColors.Text`.
- **JSON Examples:**
  - *Minimal:*
    ```json
    {
      "id": "met_1",
      "type": "metrics",
      "metrics": [
        { "label": "Net Worth", "value": "$142,500" },
        { "label": "Monthly Save", "value": "+$1,250", "positive": true }
      ]
    }
    ```
  - *Full:*
    ```json
    {
      "id": "met_full",
      "type": "metrics",
      "title": "Portfolio Snapshot",
      "metrics": [
        { "id": "m1", "label": "Projected Total", "value": "$56,442", "comparison": "+110% vs principal", "trend": "up" },
        { "id": "m2", "label": "Total Contributed", "value": "$36,000", "description": "$300/mo over 10 yrs" },
        { "id": "m3", "label": "Interest Earned", "value": "+$20,442", "positive": true, "trend": "up" }
      ]
    }
    ```

---

#### Renderer 8: `chart` (`AgentChartBlock` -> `AgentV2ChartBlock` — 5 Chart Types: `line`, `bar`, `scatter`, `area`, `donut`)
- **Identity & Routing:**
  - Canonical `block.type`: `"chart"`
  - Registry branch: `AgentStage1And2Renderers.kt:183-190` -> `ResolvedAgentUiBlock.Chart`
  - Composable: `AgentChartBlock` (`AgentResponseRenderer.kt:1718-1732`) -> `AgentV2ChartBlock` (`AgentV2ChartAndDiagramRenderers.kt:200-1035`)
  - Test Tags:
    - Outer card: `"agent_block_chart_${block.id}"`
    - Headline value: `"agent_chart_headline_${block.id}"`
    - Delta pill: `"agent_chart_delta_badge_${block.id}"`
    - Takeaway text: `"agent_chart_takeaway_${block.id}"`
    - Legend row: `"agent_chart_legend_${block.id}"`
    - Canvas by type: `"agent_chart_canvas_line_${block.id}"` (for `"line"` and `"area"`), `"agent_chart_canvas_bar_${block.id}"`, `"agent_chart_canvas_scatter_${block.id}"`, `"agent_chart_canvas_donut_${block.id}"`
    - Date range pills: `"agent_chart_range_${block.id}_${rangeId}"`
    - Edit data toggle: `"agent_chart_edit_toggle_${block.id}"`
    - Local statistics row & tiles: `"agent_chart_stats_row_${block.id}"`, `"agent_chart_stat_high_${block.id}"`, `"agent_chart_stat_low_${block.id}"`, `"agent_chart_stat_average_${block.id}"`, `"agent_chart_stat_change_${block.id}"`
    - Inline data edit grid & cells: `"agent_chart_edit_grid_${block.id}"`, `"agent_chart_edit_cell_${block.id}_$pointIdx"`
- **Data Contract (`AgentChartSpec`, `AgentChartSeries`, `AgentChartPoint`, `AgentChartDateRange`, `AgentChartInteractionConfig` — `AgentModels.kt:499-665`):**
  - Accepts nested `chart: AgentChartSpec` or top-level `chartType`, `xLabels`, `series`, `headline`, `takeaway`, `isSample` on `AgentUiBlock`.
  - Requires `resolvedSpec.series.any { it.resolvedPoints(resolvedSpec.xLabels).isNotEmpty() }` with at least one finite numeric value.
  - `AgentChartSpec` fields:
    - `chartType` / `type`: `"line"` (default) | `"bar"` | `"scatter"` | `"area"` | `"donut"` (note: `"pie"` maps to `"donut"`).
    - `xLabels`: `List<String> = emptyList()` (paired with `series[].values: List<Double>` when `points` is omitted).
    - `series`: `List<AgentChartSeries>` where each series has `id: String?`, `label`/`name`: `String`, `values`: `List<Double>`, `points`: `List<AgentChartPoint>`, `lineStyle`: `"smooth" | "straight" | "stepped"`.
    - `AgentChartPoint`: `label: String`, `value: Double` (**must be numeric `Double`**, never a formatted string), `secondaryValue: Double? = null`, `xValue: Double? = null` (used by `"scatter"`).
    - `currencyCode`: `String? = null` (`"USD"` automatically sets `valuePrefix = "$"` unless overridden).
    - `valuePrefix`: `String? = null`, `valueSuffix`: `String? = null`.
    - `xAxisLabel`: `String? = null`, `yAxisLabel`: `String? = null`, `xUnit`: `String? = null`, `yUnit`: `String? = null`.
    - `legendVisible`: `Boolean = false` (multi-series legends automatically appear when `series.size > 1`).
    - `headline`: `String? = null`, `takeaway`: `String? = null`, `isSample`: `Boolean = false`.
    - `lineStyle`: `"smooth"` (default cubic Bezier) | `"straight"` | `"stepped"`.
    - `showAreaFill`: `Boolean? = null` (defaults to `true` when `chartType == "area"` or single-series `"line"`).
    - `showPoints`: `Boolean? = null`, `inspectable`: `Boolean = true`, `allowDataEditing`: `Boolean = false`.
    - `dateRanges`: `List<AgentChartDateRange>` (`id`, `label`, `pointCount`/`count`), `defaultDateRange`: `String? = null`. (When `allowDataEditing == true` or `points.size >= 6` on non-donut charts and `dateRanges` is empty, Android automatically synthesizes `3M` [3 pts], `6M` [6 pts], and `12M`/`All` range pills.)
- **Visual & Interactive Specification:**
  - Card container: `RoundedCornerShape(28.dp)`, `AgentColors.Surface1`, `padding(18.dp)`.
  - Header: title (`13.sp Medium`, `AgentColors.Muted`; appends `" · sample"` if `isSample == true`), `28.sp Bold` headline value (`letterSpacing = (-0.6).sp`) + `"+X% vs start"` pill badge (`Surface2`), and takeaway/inspection status line (`13.sp`, `AgentColors.Muted`).
  - Series color palette: `[AgentColors.Positive (#22E07A), Color(0xFF4DA3FF), AgentColors.Warning (#F5B94A), Color(0xFFA78BFA)]`.
  - **Local Deterministic Statistics (`computeLocalChartStatistics`)**: Whenever `points.size > 1`, Android deterministically computes and renders 4 `ChartStatTile` cards (`High`, `Low`, `Average`, `Change`) from the currently visible dataset (updating live when the user switches date ranges or edits data points in memory).
  - **Touch/Drag Inspection**: Tapping or dragging horizontally across `line`, `area`, `bar`, or `scatter` charts (or tapping legend rows in `donut`) inspects that data point, draws a vertical dashed cursor line + highlighted point on `line`/`area`, updates the `28.sp` headline to the inspected point's value, and updates the takeaway caption to `"${label} · inspecting (${formattedValue})"`.
  - **Temporary In-Memory Data Editing**: When `allowDataEditing == true`, an `"Edit data"` pill toggle opens a 3-column grid of `BasicTextField` numeric cells allowing the user to override primary series values in memory and watch the chart curve and `High`/`Low`/`Average`/`Change` statistics recompute live without mutating Room persistence.
- **JSON Examples:**
  - *Minimal (`values` + `xLabels` shorthand):*
    ```json
    {
      "id": "cht_1",
      "type": "chart",
      "title": "Revenue Trend",
      "chart": {
        "chartType": "line",
        "currencyCode": "USD",
        "xLabels": ["Jan", "Feb", "Mar", "Apr"],
        "series": [{ "label": "Revenue", "values": [12000.0, 14500.0, 13800.0, 17200.0] }]
      }
    }
    ```
  - *Full (Multi-feature interactive chart with explicit points, date ranges, and inline editing):*
    ```json
    {
      "id": "cht_full",
      "type": "chart",
      "title": "Monthly Cash Flow",
      "description": "Drag across the chart to inspect individual months",
      "chart": {
        "chartType": "area",
        "currencyCode": "USD",
        "headline": "$24,800",
        "takeaway": "Q2 cash flow grew +38% after cutting variable overhead",
        "lineStyle": "smooth",
        "showAreaFill": true,
        "showPoints": true,
        "inspectable": true,
        "allowDataEditing": true,
        "defaultDateRange": "6M",
        "dateRanges": [
          { "id": "3M", "label": "3M", "pointCount": 3 },
          { "id": "6M", "label": "6M", "pointCount": 6 }
        ],
        "series": [
          {
            "id": "net_cf",
            "label": "Net Cash Flow",
            "points": [
              { "label": "Jan", "value": 18000.0 },
              { "label": "Feb", "value": 19200.0 },
              { "label": "Mar", "value": 17500.0 },
              { "label": "Apr", "value": 21000.0 },
              { "label": "May", "value": 22900.0 },
              { "label": "Jun", "value": 24800.0 }
            ]
          }
        ]
      }
    }
    ```

---

#### Renderer 9: `diagram` (`AgentDiagramBlock` -> `AgentV2DiagramBlock` + `AgentExpandedDiagramSheet`)
- **Identity & Routing:**
  - Canonical `block.type`: `"diagram"`
  - Accepted aliases: `"diagram"`, `"flow"`, `"canvas"`, `"architecture_diagram"`
  - Registry branch: `AgentStage1And2Renderers.kt:192-199` -> `ResolvedAgentUiBlock.Diagram`
  - Composables: `AgentDiagramBlock` (`AgentStage1And2Renderers.kt:640-646`) -> `AgentV2DiagramBlock` (`AgentV2ChartAndDiagramRenderers.kt:1489-1729`) + `AgentExpandedDiagramSheet` (`AgentV2ChartAndDiagramRenderers.kt:1869-2293`).
  - Test Tags:
    - Outer card: `"agent_block_diagram_${block.id}"`
    - Node count pill: `"agent_diagram_node_count_${block.id}"`
    - Inline layered canvas (`> 5` nodes / grouped / `expandable == true`): `"agent_diagram_inline_canvas_${block.id}"`
    - Compact flow row (`<= 5` ungrouped nodes): `"agent_diagram_nodes_row_${block.id}"`
    - Individual inline node: `"agent_diagram_node_${block.id}_${node.id}"`
    - Expand button: `"agent_diagram_expand_button_${block.id}"`
    - Modal expanded sheet: `"agent_diagram_expanded_sheet_${block.id}"`, close button `"agent_diagram_sheet_close_${block.id}"`, interactive viewport `"agent_diagram_interactive_viewport_${block.id}"`, modal node `"agent_diagram_sheet_node_${block.id}_${node.id}"`, minimap `"agent_diagram_minimap_${block.id}"`, detail panel `"agent_diagram_detail_panel_${block.id}"`, controls `"agent_diagram_zoom_out_${block.id}"`, `"agent_diagram_zoom_in_${block.id}"`, `"agent_diagram_zoom_fit_${block.id}"`, `"agent_diagram_layout_toggle_${block.id}"`, `"agent_diagram_minimap_toggle_${block.id}"`.
- **Data Contract (`AgentDiagramData`, `AgentDiagramNode`, `AgentDiagramEdge`, `AgentDiagramGroup` — `AgentModels.kt:1304-1370`):**
  - Requires `diagram.nodes.isNotEmpty()`.
  - `AgentDiagramData`:
    - `title`: `String? = null`, `description`: `String? = null`
    - `layout` / `direction` / `orientation`: `"horizontal"` (default left-to-right layers) | `"vertical"` (top-to-bottom layers; also matches `"top_down"`, `"tb"`, `"td"`).
    - `nodes`: `List<AgentDiagramNode>` (`id: String`, `label`/`title`: `String`, `subtitle`/`role`/`description`: `String? = null`, `group`/`stage`/`layer`: `String? = null`, `type`/`kind`: `String? = null`, `x: Double? = null`, `y: Double? = null`, `column: Int? = null`, `row: Int? = null`).
    - `edges`: `List<AgentDiagramEdge>` (`from: String`, `to: String`, `label: String? = null`, `type`/`relation`: `String? = null` — `"optional" | "fallback" | "dashed" | "reference"` render with dashed strokes).
    - `groups`: `List<AgentDiagramGroup>` (`id: String`, `label`/`title`: `String`, `order: Int? = null`).
    - `highlight`: `String? = null` (initial selected `node.id`), `expandable`: `Boolean = true`, `isSample`: `Boolean = false`.
- **Visual & Interactive Specification:**
  - **Automatic Layered Graph Layout Engine (`computeLayeredDiagramLayout`)**:
    - If all nodes provide explicit `(x, y)` coordinates, scales and positions them directly.
    - If `x` or `y` is omitted, assigns topological layers from `column`, `group`/`groups`, or longest-path BFS over `edges[]`, then orders rows within each layer using barycenter heuristic to minimize edge crossings.
  - **2 Inline Display Modes**:
    - *Compact Flow Chain* (`nodes.size <= 5 && groups.isEmpty() && no explicit x/y && expandable != true`): horizontally scrollable pill row with connecting lines, edge labels, `From: ... · To: ...` caption, and `"Expand"` pill button.
    - *Scaled Multi-Layer Overview Canvas* (`nodes.size > 5 || groups.isNotEmpty() || explicit x/y || expandable == true`): `216.dp`-tall dark `#0E0E0F` canvas with uppercase monospace swimlane headers, cubic Bezier directed arrow edges, selectable nodes (selected node in `#F5F5F5`, connected 1-hop neighbors and edges highlighted in `#22E07A` green), and full-width `"Expand"` primary pill button.
  - **Expanded Interactive Canvas Sheet (`AgentExpandedDiagramSheet`)**:
    - 92%-height modal sheet with pinch-to-zoom (`0.35x..2.5x`), drag panning, `−` / `+` / `Fit` zoom pills, `Horizontal` / `Vertical` live layout orientation toggle, `Map On` / `Map Off` live minimap overlay, and bottom node inspection panel showing node title, group pill, description, and incoming/outgoing edge relationships.
- **JSON Examples:**
  - *Minimal:*
    ```json
    {
      "id": "diag_1",
      "type": "diagram",
      "title": "Paycheck Allocation Flow",
      "diagram": {
        "highlight": "n2",
        "nodes": [
          { "id": "n1", "label": "Gross Pay" },
          { "id": "n2", "label": "401(k) 8%" },
          { "id": "n3", "label": "Net Take-Home" }
        ],
        "edges": [
          { "from": "n1", "to": "n2", "label": "Pre-tax" },
          { "from": "n2", "to": "n3", "label": "After tax" }
        ]
      }
    }
    ```
  - *Full (Grouped multi-layer architecture diagram):*
    ```json
    {
      "id": "diag_full",
      "type": "diagram",
      "diagram": {
        "title": "Automated Wealth Pipeline",
        "description": "Tap any node to inspect upstream and downstream transfers",
        "layout": "horizontal",
        "highlight": "ira",
        "expandable": true,
        "groups": [
          { "id": "g_in", "label": "Income", "order": 0 },
          { "id": "g_tax", "label": "Tax Shelters", "order": 1 },
          { "id": "g_goal", "label": "Goals", "order": 2 }
        ],
        "nodes": [
          { "id": "sal", "label": "Base Salary", "group": "g_in", "description": "$9,500/mo gross" },
          { "id": "k401", "label": "401(k) Match", "group": "g_tax", "description": "$760/mo pre-tax" },
          { "id": "ira", "label": "Roth IRA", "group": "g_tax", "description": "$583/mo post-tax" },
          { "id": "house", "label": "Down Payment", "group": "g_goal", "description": "High-yield savings" },
          { "id": "ret", "label": "Retirement Fund", "group": "g_goal", "description": "Target $1.4M" }
        ],
        "edges": [
          { "from": "sal", "to": "k401", "label": "8%" },
          { "from": "sal", "to": "ira", "label": "6%" },
          { "from": "sal", "to": "house", "label": "15%", "type": "optional" },
          { "from": "k401", "to": "ret", "label": "Index ETF" },
          { "from": "ira", "to": "ret", "label": "Tax-free growth" }
        ]
      }
    }
    ```

---

### 5.2 Stage 2 Interactive & Rich Domain Cards (Renderers 10–18)

---

#### Renderer 10: `options` (`AgentOptionsCard`)
- **Identity & Routing:**
  - Canonical `block.type`: `"options"` (alias `"opts"`)
  - Registry branch: `AgentStage1And2Renderers.kt:202-205` -> `ResolvedAgentUiBlock.Options`
  - Composable: `AgentOptionsCard` (`AgentStage1And2Renderers.kt:671-843`)
  - Test Tags: `"agent_block_options_${block.id}"`, choice row `"agent_option_choice_${block.id}_${choice.id}"`, badge `"agent_option_badge_${block.id}_${choice.id}"`, multi-apply button `"agent_options_apply_${block.id}"`.
- **Data Contract (`AgentOptionsCardData` & `AgentOptionChoice` — `AgentModels.kt:1375-1396`):**
  - Requires `options != null && options.choices.isNotEmpty()`.
  - `question`: `String` (default `""`)
  - `select`: `"single"` (default) | `"multi"` | `"rank"`
  - `choices`: `List<AgentOptionChoice>` (`id: String`, `text: String`, `detail: String? = null`, `selected: Boolean = false`, `prompt: String? = null`)
- **Visual & Interactive Specification:**
  - Card container: `RoundedCornerShape(28.dp)`, `AgentColors.Surface1`, `padding(18.dp)`.
  - Header label: `"Decision widget · single-select"` / `"multi-select"` / `"rank in order"` (`13.sp Medium`, `AgentColors.Muted`), followed by `question` (`17.sp Bold`, `AgentColors.Text`).
  - **Single-select (`"single"`)**: Tapping a choice highlights its `26.dp` circular badge in `AgentColors.Text` with a checkmark and **populates the composer draft** (via `onSelectOptionPrompt(choice.prompt ?: choice.text)`) without auto-submitting.
  - **Multi-select (`"multi"`)**: Tapping toggles choices in a local `Set<String>` and reveals a `"Use selected (N)"` button (`Surface3`, `44.dp` height) that populates the composer draft with `"Selected options: ..."`.
  - **Rank (`"rank"`)**: Tapping choices assigns ordinal rank numbers (`1`, `2`, `3`...) inside the `26.dp` circular badge; once all choices are ranked, populates the composer draft with `"Ranked preference: 1. ... -> 2. ..."`.
- **JSON Examples:**
  - *Minimal:*
    ```json
    {
      "id": "opt_1",
      "type": "options",
      "options": {
        "question": "Which debt repayment strategy do you prefer?",
        "select": "single",
        "choices": [
          { "id": "c1", "text": "Avalanche (highest APR first)" },
          { "id": "c2", "text": "Snowball (smallest balance first)" }
        ]
      }
    }
    ```
  - *Full:*
    ```json
    {
      "id": "opt_full",
      "type": "opts",
      "options": {
        "question": "Select all savings buckets to include in your 2027 plan:",
        "select": "multi",
        "choices": [
          { "id": "b1", "text": "Emergency Reserve", "detail": "3 to 6 months of fixed expenses", "selected": true },
          { "id": "b2", "text": "Home Down Payment", "detail": "20% target on $420,000 property", "selected": false },
          { "id": "b3", "text": "Tax-Advantaged Retirement", "detail": "401(k) + Roth IRA maximum", "selected": true }
        ]
      }
    }
    ```

---

#### Renderer 11: `draft` (`AgentDraftCard`)
- **Identity & Routing:**
  - Canonical `block.type`: `"draft"`
  - Registry branch: `AgentStage1And2Renderers.kt:207-210` -> `ResolvedAgentUiBlock.Draft`
  - Composable: `AgentDraftCard` (`AgentStage1And2Renderers.kt:849-1211`)
  - Test Tags: `"agent_block_draft_${block.id}"`, variant chip `"agent_draft_variant_${block.id}_$idx"`, subject field `"agent_draft_subject_input_${block.id}"`, body field `"agent_draft_body_input_${block.id}"`, edit toggle `"agent_draft_edit_${block.id}"`, copy button `"agent_draft_copy_${block.id}"`, share/mail button `"agent_draft_share_${block.id}"`.
- **Data Contract (`AgentDraftCardData` & `AgentDraftVariant` — `AgentModels.kt:1398-1416`):**
  - Requires `draft != null && draft.variants.isNotEmpty()`.
  - `kind`: `"email"` (default) | `"text"` | `"social"` | `"other"`
  - `recipient`: `String? = null`, `contextNote`: `String? = null`
  - `variants`: `List<AgentDraftVariant>` (`id: String`, `label: String`, `subject: String? = null`, `body: String`)
- **Visual & Interactive Specification:**
  - Card container: `RoundedCornerShape(28.dp)`, `AgentColors.Surface1`, `padding(18.dp)`.
  - Variant switcher chips (`LazyRow`): `"Direct"`, `"Warm"`, `"Negotiation"`, etc.; switching variant preserves any per-variant user edits in memory.
  - Mode-specific inner surface (`RoundedCornerShape(18.dp)`, `AgentColors.Background` `#0E0E0F`):
    - `"email"`: displays `To: ...`, `Subject: ...` (editable when `isEditing == true`), `1.dp` divider, and email body.
    - `"text"` / `"message"` / `"sms"`: displays right-aligned message bubble inside `AgentColors.Surface2`.
    - `"social"` / `"post"`: displays post container with live character counter (`"${body.length} chars"`).
  - Action row (`44.dp`-tall pill buttons):
    1. `"Edit"` / `"Done"` (`Surface3`): toggles inline `BasicTextField` editing for subject and body.
    2. `"Copy"` / `"Copied"` (`Surface3`): copies formatted subject + body to Android `ClipboardManager`.
    3. `"Open mail"` (when `kind == "email"`, launches `Intent.ACTION_SENDTO` with `mailto:` + `EXTRA_SUBJECT` + `EXTRA_TEXT`, falling back to `Intent.ACTION_SEND`) or `"Share"` (launches Android share chooser `Intent.ACTION_SEND`).
- **JSON Examples:**
  - *Minimal:*
    ```json
    {
      "id": "drf_1",
      "type": "draft",
      "draft": {
        "kind": "email",
        "variants": [
          { "id": "v1", "label": "Standard", "subject": "APR Reduction Request", "body": "Hello team,\n\nI would like to review our current business line rate." }
        ]
      }
    }
    ```
  - *Full:*
    ```json
    {
      "id": "drf_full",
      "type": "draft",
      "title": "Lender Rate Negotiation",
      "draft": {
        "kind": "email",
        "recipient": "commercial-lending@bank.example.com",
        "contextNote": "Prepared using your 60-month loan calculation ($50,000 @ 6.8% target APR)",
        "variants": [
          {
            "id": "v_direct",
            "label": "Direct",
            "subject": "Rate Review — Commercial Loan #4821",
            "body": "Hi Lending Team,\n\nGiven our 24-month on-time payment history and competing 6.8% APR quotes, we request a rate adjustment on our $50,000 facility."
          },
          {
            "id": "v_warm",
            "label": "Relationship",
            "subject": "Expanding Our Banking Relationship & Term Review",
            "body": "Hello,\n\nWe appreciate your partnership over the past two years and would love to align our equipment loan rate with current market benchmarks (6.8% APR)."
          }
        ]
      }
    }
    ```

---

#### Renderer 12: `checklist` (`AgentChecklistBlock`)
- **Identity & Routing:**
  - Canonical `block.type`: `"checklist"` (alias `"check"`)
  - Registry branch: `AgentStage1And2Renderers.kt:212-215` -> `ResolvedAgentUiBlock.Checklist`
  - Composable: `AgentChecklistBlock` (`AgentResponseRenderer.kt:2241-2377`)
  - Test Tags: `"agent_block_checklist_${block.id}"`, item row `"agent_checklist_item_${item.id}"`, check badge `"agent_checklist_badge_${item.id}"`.
- **Data Contract (`AgentChecklistData` & `AgentChecklistItemData` — `AgentModels.kt:1690-1706`):**
  - Requires `checklist != null && checklist.items.isNotEmpty()`.
  - `checklistId`: `String = ""`, `planId`: `String? = null`, `title`: `String = ""`, `completedCount`: `Int = 0`, `totalCount`: `Int = 0`, `items`: `List<AgentChecklistItemData>` (`id: String`, `text: String`, `detail: String? = null`, `checked: Boolean = false`, `canToggle: Boolean = true`).
- **Visual & Interactive Specification (Requires Android Local Tool Execution):**
  - Card container: `RoundedCornerShape(28.dp)`, `AgentColors.Surface1`, `padding(18.dp)`.
  - Header: `checklist.title.ifBlank { title ?: "Checklist" }` + live progress pill `"$completedCount/$totalCount"`.
  - Item rows (`minHeight = 48.dp`): `26.dp` circular badge (`AgentColors.Positive` `#22E07A` with inverted checkmark when checked; `AgentColors.Surface2` when unchecked) + item text (`15.sp`, `AgentColors.Muted` when checked else `AgentColors.Text`) + optional `detail` (`12.sp`, `AgentColors.Muted`).
  - **Persistence-Gated Toggle Invariant**: Tapping a toggleable item dispatches `AgentToolRequest(toolId = "plan.toggle_checklist_item", arguments = mapOf("checklistItemId" to numericItemId, "planId" to numericPlanId, "checked" to targetChecked))` and updates `confirmedCheckedMap[item.id] = targetChecked` **only** after `result.isSuccess == true`.
- **JSON Examples:**
  - *Minimal:*
    ```json
    {
      "id": "chk_1",
      "type": "checklist",
      "checklist": {
        "title": "Tax Filing Checklist",
        "items": [
          { "id": "1", "text": "Download W-2 and 1099-INT forms", "checked": true },
          { "id": "2", "text": "Verify HSA contribution total", "checked": false }
        ]
      }
    }
    ```
  - *Full:*
    ```json
    {
      "id": "chk_full",
      "type": "checklist",
      "badgeText": "Q1 Goal",
      "checklist": {
        "checklistId": "chk_plan_12",
        "planId": "12",
        "title": "Emergency Fund Milestones",
        "completedCount": 1,
        "totalCount": 3,
        "items": [
          { "id": "101", "text": "Open high-yield savings sub-account", "detail": "4.65% APY verified", "checked": true, "canToggle": true },
          { "id": "102", "text": "Automate $600 monthly transfer", "detail": "Next transfer on 1st of month", "checked": false, "canToggle": true },
          { "id": "103", "text": "Reach first $5,000 milestone", "detail": "Target date: August", "checked": false, "canToggle": true }
        ]
      }
    }
    ```

---

#### Renderer 13: `recipe` (`AgentRecipeCard`)
- **Identity & Routing:**
  - Canonical `block.type`: `"recipe"`
  - Registry branch: `AgentStage1And2Renderers.kt:217-222` -> `ResolvedAgentUiBlock.Recipe`
  - Composable: `AgentRecipeCard` (`AgentStage1And2Renderers.kt:1217-1431`)
  - Test Tags: `"agent_block_recipe_${block.id}"`, decrease servings `"agent_recipe_decrease_${block.id}"`, servings label `"agent_recipe_servings_label_${block.id}"`, increase servings `"agent_recipe_increase_${block.id}"`, scaled ingredient qty `"agent_recipe_ing_qty_${block.id}_${ing.id}"`, step timer chip `"agent_recipe_timer_${block.id}_${step.id}"`, timer notice `"agent_recipe_timer_notice_${block.id}"`.
- **Data Contract (`AgentRecipeCardData`, `AgentRecipeIngredient`, `AgentRecipeStep` — `AgentModels.kt:1395-1417`):**
  - Requires `recipe != null && (recipe.ingredients.isNotEmpty() || recipe.steps.isNotEmpty())`.
  - `title`: `String`, `baseServings`: `Int = 2` (coerced to `1..12`), `ingredients`: `List<AgentRecipeIngredient>` (`id: String`, `name: String`, `amount: Double`, `unit: String? = null`), `steps`: `List<AgentRecipeStep>` (`id: String`, `title: String`, `text: String`, `timerSeconds: Int? = null`), `notes`: `String? = null`.
- **Visual & Interactive Specification:**
  - Interactive servings stepper `[−] N servings [+]` (`44.dp` circular `Surface2` buttons) scales every ingredient quantity live via `(ing.amount * currentServings) / baseServings` formatted cleanly via `formatScaledIngredientQuantity`.
  - Per-step timer chip (`"Start X min timer"`): launches Android system clock timer `Intent(AlarmClock.ACTION_SET_TIMER)` with `EXTRA_LENGTH = step.timerSeconds`. If no system Clock receiver is installed on the device, renders an honest inline feedback notice (`"No system timer app available on this device"`).
- **JSON Examples:**
  - *Minimal:*
    ```json
    {
      "id": "rec_1",
      "type": "recipe",
      "recipe": {
        "title": "Batch Meal-Prep Oats",
        "baseServings": 2,
        "ingredients": [{ "id": "i1", "name": "Rolled oats", "amount": 120.0, "unit": "g" }],
        "steps": [{ "id": "s1", "title": "Simmer", "text": "Cook on low heat.", "timerSeconds": 300 }]
      }
    }
    ```
  - *Full:*
    ```json
    {
      "id": "rec_full",
      "type": "recipe",
      "recipe": {
        "title": "Low-Cost Espresso Cold Brew Concentrate",
        "baseServings": 4,
        "ingredients": [
          { "id": "ing_1", "name": "Coarse ground coffee", "amount": 100.0, "unit": "g" },
          { "id": "ing_2", "name": "Filtered water", "amount": 800.0, "unit": "ml" }
        ],
        "steps": [
          { "id": "stp_1", "title": "1. Bloom", "text": "Stir grounds thoroughly so all coffee is saturated.", "timerSeconds": 60 },
          { "id": "stp_2", "title": "2. Steep & Strain", "text": "Steep covered, then filter through paper mesh.", "timerSeconds": null }
        ],
        "notes": "Saves ~$18/week compared to daily cafe purchases."
      }
    }
    ```

---

#### Renderer 14: `map` (`AgentMapCard`)
- **Identity & Routing:**
  - Canonical `block.type`: `"map"`
  - Registry branch: `AgentStage1And2Renderers.kt:224-229` -> `ResolvedAgentUiBlock.MapCard`
  - Composable: `AgentMapCard` (`AgentStage1And2Renderers.kt:1463-1715`)
  - Test Tags: `"agent_block_map_${block.id}"`, location row `"agent_map_location_${block.id}_${loc.id}"`, itinerary day header `"agent_map_day_${block.id}_${day.id}"`, open in maps button `"agent_map_open_external_${block.id}"`, status notice `"agent_map_notice_${block.id}"`.
- **Data Contract (`AgentMapCardData`, `AgentMapLocation`, `AgentMapDay` — `AgentModels.kt:1423-1453`):**
  - Requires `map != null && (map.locations.isNotEmpty() || map.days.isNotEmpty())`.
  - `mode`: `"markers"` (default) | `"itinerary"`
  - `title`: `String? = null`, `locations`: `List<AgentMapLocation>` (`id`, `name`, `lat: Double?`, `lng: Double?`, `placeId: String?`, `distanceLabel: String?`, `note: String?`), `days`: `List<AgentMapDay>` (`id`, `title`, `locations`), `travelMode`: `String? = null`, `providerConnected`: `Boolean = true`, `isSample`: `Boolean = false`.
- **Visual & Interactive Specification:**
  - Stylized dark vector map canvas (`128.dp` height, `#14181C` background) drawing road grid lines, route polyline, and numbered pins (`1`, `2`, `3`...), with active pin highlighted in `AgentColors.Positive` (`#22E07A`).
  - Supports collapsible itinerary day sections when `mode == "itinerary"` or `days.isNotEmpty()`.
  - Tapping `"Open in Maps"` launches `Intent(Intent.ACTION_VIEW, Uri.parse("geo:$lat,$lng?q=..."))` when the selected location has valid coordinates (`lat in -90..90`, `lng in -180..180`) or a non-blank name.
- **JSON Examples:**
  - *Minimal:*
    ```json
    {
      "id": "map_1",
      "type": "map",
      "map": {
        "title": "Regional Credit Union Branches",
        "locations": [
          { "id": "loc_1", "name": "Downtown Financial Center", "lat": 37.7897, "lng": -122.4014, "distanceLabel": "0.6 mi" }
        ]
      }
    }
    ```
  - *Full:*
    ```json
    {
      "id": "map_full",
      "type": "map",
      "map": {
        "mode": "itinerary",
        "title": "Property Inspection Route",
        "travelMode": "Driving",
        "providerConnected": true,
        "isSample": false,
        "days": [
          {
            "id": "day_1",
            "title": "Saturday Morning",
            "locations": [
              { "id": "l1", "name": "Oakridge Duplex", "lat": 30.2672, "lng": -97.7431, "distanceLabel": "Stop 1", "note": "Listed at $410,000" },
              { "id": "l2", "name": "Riverside Townhome", "lat": 30.2500, "lng": -97.7300, "distanceLabel": "3.2 mi", "note": "HOA $185/mo" }
            ]
          }
        ]
      }
    }
    ```

---

#### Renderer 15: `images` (`AgentImageGalleryCard`)
- **Identity & Routing:**
  - Canonical `block.type`: `"images"` (alias `"imgs"`)
  - Registry branch: `AgentStage1And2Renderers.kt:231-234` -> `ResolvedAgentUiBlock.ImageGallery`
  - Composable: `AgentImageGalleryCard` (`AgentStage1And2Renderers.kt:1750-1915`)
  - Test Tags: `"agent_block_images_${block.id}"`, tile `"agent_image_tile_${block.id}_${img.id}"`, modal `"agent_image_modal_${block.id}"`.
- **Data Contract (`AgentImagesCardData` & `AgentGalleryImageItem` — `AgentModels.kt:1459-1470`):**
  - Requires `images != null && images.images.isNotEmpty()`.
  - `query`: `String? = null`, `images`: `List<AgentGalleryImageItem>` (`id: String`, `url: String? = null`, `caption: String? = null`), `isSample`: `Boolean = false`.
- **Visual & Interactive Specification:**
  - Renders a 2x2 grid (`images.take(4).chunked(2)`) of `110.dp`-tall rounded tiles (`RoundedCornerShape(18.dp)`).
  - Loads remote images via Coil `SubcomposeAsyncImage` **only** when `isTrustedHttpsUrl(item.url)` is true; otherwise renders a clean dark gradient placeholder card with the caption.
  - Tapping any tile opens a full-screen lightbox `Dialog` showing the enlarged image and caption.
- **JSON Examples:**
  - *Minimal:*
    ```json
    {
      "id": "img_1",
      "type": "images",
      "images": {
        "query": "Receipt Scans",
        "images": [
          { "id": "p1", "caption": "Q1 Equipment Invoice", "url": "https://example.com/invoice1.png" },
          { "id": "p2", "caption": "Office Lease Addendum", "url": null }
        ]
      }
    }
    ```
  - *Full:*
    ```json
    {
      "id": "img_full",
      "type": "imgs",
      "images": {
        "query": "Uploaded Tax Documents",
        "isSample": false,
        "images": [
          { "id": "i1", "caption": "Form 1099-DIV", "url": "https://assets.example.com/1099div.jpg" },
          { "id": "i2", "caption": "Form 1098 Mortgage Interest", "url": "https://assets.example.com/1098.jpg" },
          { "id": "i3", "caption": "Property Tax Assessment", "url": "https://assets.example.com/proptax.jpg" },
          { "id": "i4", "caption": "Charitable Receipt Summary", "url": "https://assets.example.com/charity.jpg" }
        ]
      }
    }
    ```

---

#### Renderer 16: `sports` (`AgentSportsCard`)
- **Identity & Routing:**
  - Canonical `block.type`: `"sports"` (alias `"score"`)
  - Registry branch: `AgentStage1And2Renderers.kt:236-241` -> `ResolvedAgentUiBlock.Sports`
  - Composable: `AgentSportsCard` (`AgentStage1And2Renderers.kt:1921-2122`)
  - Test Tags: `"agent_block_sports_${block.id}"`, tab pills `"agent_sports_tab_scores_${block.id}"` and `"agent_sports_tab_standings_${block.id}"`, unavailable notice `"agent_sports_unavailable_${block.id}"`.
- **Data Contract (`AgentSportsCardData`, `AgentSportsGame`, `AgentSportsStandingRow` — `AgentModels.kt:1476-1501`):**
  - Requires `sports != null && (sports.games.isNotEmpty() || sports.standings.isNotEmpty() || !sports.providerConnected)`.
  - `league`: `String = ""`, `games`: `List<AgentSportsGame>` (`id`, `home`, `away`, `scoreHome: Int?`, `scoreAway: Int?`, `status: String = "Scheduled"`), `standings`: `List<AgentSportsStandingRow>` (`team`, `record`, `rank: Int?`), `asOf`: `String? = null`, `source`: `String? = null`, `providerConnected`: `Boolean = false`, `isSample`: `Boolean = false`.
- **Visual & Fallback Specification:**
  - If `!sports.providerConnected && !sports.isSample && sports.games.isEmpty() && sports.standings.isEmpty()`, renders an honest `"Live sports provider is not connected"` state without fake scores.
  - When both `games` and `standings` are provided, renders interactive `"Scores"` / `"Standings"` tab pills.
- **JSON Examples:**
  - *Minimal:*
    ```json
    {
      "id": "spt_1",
      "type": "sports",
      "sports": {
        "league": "NBA",
        "isSample": true,
        "games": [{ "id": "g1", "home": "BOS", "away": "NYK", "scoreHome": 108, "scoreAway": 104, "status": "Final" }]
      }
    }
    ```
  - *Full:*
    ```json
    {
      "id": "spt_full",
      "type": "score",
      "sports": {
        "league": "Premier League",
        "asOf": "Matchweek 14",
        "source": "Official Feed",
        "providerConnected": true,
        "isSample": false,
        "games": [
          { "id": "g1", "home": "ARS", "away": "LIV", "scoreHome": 2, "scoreAway": 2, "status": "FT" }
        ],
        "standings": [
          { "rank": 1, "team": "Liverpool", "record": "11-2-1 (35 pts)" },
          { "rank": 2, "team": "Arsenal", "record": "9-4-1 (31 pts)" }
        ]
      }
    }
    ```

---

#### Renderer 17: `election` (`AgentElectionCard`)
- **Identity & Routing:**
  - Canonical `block.type`: `"election"` (alias `"elect"`)
  - Registry branch: `AgentStage1And2Renderers.kt:243-248` -> `ResolvedAgentUiBlock.Election`
  - Composable: `AgentElectionCard` (`AgentStage1And2Renderers.kt:2128-2269`)
  - Test Tags: `"agent_block_election_${block.id}"`, unavailable notice `"agent_election_unavailable_${block.id}"`.
- **Data Contract (`AgentElectionCardData` & `AgentElectionRow` — `AgentModels.kt:1507-1522`):**
  - Requires `election != null && (election.rows.isNotEmpty() || !election.providerConnected)`.
  - `race`: `String = ""`, `asOf`: `String = ""`, `source`: `String = "Associated Press"`, `rows`: `List<AgentElectionRow>` (`label: String`, `value: Double`, `displayValue: String? = null`, `isLeading: Boolean = false`), `providerConnected`: `Boolean = false`, `isSample`: `Boolean = false`.
- **Visual Specification:**
  - Renders horizontal progress bars (`height = 8.dp`, `RoundedCornerShape(99.dp)`) for each candidate/measure row; leading row (`row.isLeading || idx == 0`) fills in `AgentColors.Positive` (`#22E07A`), others fill in `Color(0xFF8E8E93)`.
  - Footer displays `"Source: ${election.source} · As of ${election.asOf}"`.
- **JSON Examples:**
  - *Minimal:*
    ```json
    {
      "id": "el_1",
      "type": "election",
      "election": {
        "race": "Municipal Bond Measure A",
        "asOf": "92% reporting",
        "isSample": true,
        "rows": [
          { "label": "Yes (Approve Bond)", "value": 58.4, "displayValue": "58.4%", "isLeading": true },
          { "label": "No (Reject Bond)", "value": 41.6, "displayValue": "41.6%", "isLeading": false }
        ]
      }
    }
    ```
  - *Full:*
    ```json
    {
      "id": "el_full",
      "type": "elect",
      "election": {
        "race": "State Property Tax Cap Amendment",
        "asOf": "2026-11-05 23:15 EST · 99% precincts reporting",
        "source": "State Elections Board",
        "providerConnected": true,
        "isSample": false,
        "rows": [
          { "label": "For Amendment", "value": 61.2, "displayValue": "61.2% (1,420,110)", "isLeading": true },
          { "label": "Against Amendment", "value": 38.8, "displayValue": "38.8% (900,312)", "isLeading": false }
        ]
      }
    }
    ```

---

#### Renderer 18: `connector` (`AgentConnectorCard`)
- **Identity & Routing:**
  - Canonical `block.type`: `"connector"` (alias `"conn"`)
  - Registry branch: `AgentStage1And2Renderers.kt:250-253` -> `ResolvedAgentUiBlock.Connector`
  - Composable: `AgentConnectorCard` (`AgentStage1And2Renderers.kt:2275-2382`)
  - Test Tags: `"agent_block_connector_${block.id}"`, action pill `"agent_connector_action_${block.id}_${opt.id}"`, status notice `"agent_connector_notice_${block.id}"`.
- **Data Contract (`AgentConnectorCardData` & `AgentConnectorOption` — `AgentModels.kt:1528-1541`):**
  - Requires `connector != null && connector.options.isNotEmpty()`.
  - `title`: `String? = null`, `options`: `List<AgentConnectorOption>` (`id: String`, `name: String`, `reason: String`, `actionLabel: String? = null`, `isSupportedInApp: Boolean = false`, `isConnected: Boolean = false`).
- **Visual & Interactive Specification:**
  - Inspects `opt.isSupportedInApp` and matches `opt.id`/`opt.name` against real local DexCalc modules:
    - Contains `"calendar"` or `"schedule"` -> navigates to `NavRoutes.CALENDAR` (`"calendar"`).
    - Contains `"plan"` -> navigates to `NavRoutes.PLANS` (`"plans"`).
    - Contains `"history"` or `"calc"` -> navigates to `NavRoutes.HISTORY` (`"history"`).
  - For external third-party connectors where `isSupportedInApp == false` and no local route matches, renders `"Unavailable"` on a muted `Surface2` pill and displays an honest status notice `"${opt.name} integration is not connected in this build"` when tapped.
- **JSON Examples:**
  - *Minimal:*
    ```json
    {
      "id": "con_1",
      "type": "connector",
      "connector": {
        "options": [
          { "id": "dex_calendar", "name": "DexCalc Calendar", "reason": "Sync monthly payment reminders", "isSupportedInApp": true }
        ]
      }
    }
    ```
  - *Full:*
    ```json
    {
      "id": "con_full",
      "type": "conn",
      "connector": {
        "title": "Available Data Integrations",
        "options": [
          { "id": "local_plans", "name": "DexCalc Financial Plans", "reason": "Track milestones locally in Room DB", "actionLabel": "Open Plans", "isSupportedInApp": true, "isConnected": true },
          { "id": "plaid_bank", "name": "External Bank Feed", "reason": "Direct checking account sync", "actionLabel": "Unavailable", "isSupportedInApp": false, "isConnected": false }
        ]
      }
    }
    ```

---

### 5.3 V2 Expansion Interactive Calculator & Artifact Renderers (Renderers 19–22)

---

#### Renderer 19: `interactive_calculator` (`AgentInteractiveCalculatorBlock`)
- **Identity & Routing:**
  - Canonical `block.type`: `"interactive_calculator"`
  - Accepted aliases: `"interactive_calculator"`, `"interactivecalculatorblock"`, `"calc"`, `"calculator_widget"`, `"interactive_calc"`
  - Registry branch: `AgentStage1And2Renderers.kt:256-259` -> `ResolvedAgentUiBlock.InteractiveCalculator`
  - Composable: `AgentInteractiveCalculatorBlock` (`AgentV2CalculatorAndArtifactRenderers.kt:592-843`)
  - Deterministic Engine Bridge: `AgentLocalCalculatorBridge` (`AgentV2CalculatorAndArtifactRenderers.kt:133-543`)
  - Test Tags: `"agent_block_interactive_calc_${block.id}"`, input value label `"agent_calc_input_value_${block.id}_$key"`, inline numeric text field `"agent_calc_input_field_${block.id}_$key"`, slider `"agent_calc_slider_${block.id}_$key"`, live calculated result `"agent_calc_result_value_${block.id}"`, fallback notice `"agent_calc_fallback_${block.id}"`.
- **Data Contract (`AgentInteractiveCalculatorData` & `AgentCalculatorInputSpec` — `AgentModels.kt:287-363`):**
  - Accepts nested `interactiveCalculator` / `calculatorWidget` / `calc` (`AgentInteractiveCalculatorData`) or `block.inputs` + `block.calculatorId`.
  - `calculatorId`: `String` (required). Must resolve to one of the 11 supported DexCalc calculator IDs (case-insensitive, `-` and ` ` normalized to `_`):
    - `"COMPOUND"` (aliases: `"COMPOUND_INTEREST"`, `"COMPOUND_GROWTH"`, `"SAVINGS"`, `"INVESTMENT"`)
    - `"MORTGAGE"` (alias: `"HOME_LOAN"`)
    - `"LOAN"` (alias: `"BUSINESS_LOAN"`)
    - `"SALARY"` (alias: `"WAGE"`)
    - `"TAX"` (alias: `"INCOME_TAX"`)
    - `"MARGIN"` (aliases: `"PROFIT_MARGIN"`, `"MARKUP"`)
    - `"ROI"` (alias: `"RETURN_ON_INVESTMENT"`)
    - `"BREAKEVEN"` (alias: `"BREAK_EVEN"`)
    - `"DISCOUNT"` (alias: `"SALE_PRICE"`)
    - `"PERCENTAGE"` (alias: `"PERCENT"`)
    - `"CURRENCY"` (alias: `"FX"`)
  - **Allowlisted Input Keys per Calculator (`AgentLocalCalculatorBridge.ALLOWED_KEYS_BY_CALCULATOR`)**:
    - `COMPOUND`: `principal`, `initial`, `initialprincipal`, `startingbalance`, `starting`, `monthly`, `monthlycontribution`, `regularcontribution`, `contribution`, `pmt`, `rate`, `annualrate`, `annualratepercent`, `interestrate`, `apr`, `returnrate`, `years`, `duration`, `term`, `time`, `period`, `compoundingfrequency`
    - `MORTGAGE`: `homeprice`, `price`, `propertyprice`, `principal`, `loanamount`, `amount`, `downpayment`, `down`, `deposit`, `rate`, `annualrate`, `annualinterestratepercent`, `interestrate`, `apr`, `years`, `term`, `loantier`, `loanterm`, `loantermyears`, `propertytax`, `propertytaxannual`, `annualtax`, `tax`, `insurance`, `insuranceannual`, `homeinsurance`, `hoa`, `hoamonthly`, `extra`, `extramonthlypayment`
    - `LOAN`: `loanamount`, `amount`, `principal`, `rate`, `annualrate`, `annualinterestratepercent`, `interestrate`, `apr`, `years`, `term`, `loantermyears`, `months`, `duration`, `originationfee`, `fee`, `fees`
    - `SALARY`: `amount`, `salary`, `hourlyrate`, `rate`, `gross`, `grossamount`, `income`, `taxpercentage`, `tax`, `pensionpercentage`, `pension`, `bonus`, `bonusamount`, `hoursperweek`, `hours`, `daysperweek`, `days`, `vacationdays`, `holidays`, `unpaidtimeoff`
    - `TAX`: `grossincome`, `income`, `salary`, `gross`, `amount`, `deductions`, `deduction`, `manualdeduction`, `allowance`, `pensionpercent`, `retirementpercent`, `taxrate`, `manualtaxrate`, `rate`, `effectivepercent`
    - `MARGIN`: `cost`, `unitcost`, `cogs`, `revenue`, `price`, `sellingprice`, `saleprice`, `quantity`, `units`
    - `ROI`: `initialinvestment`, `invested`, `investment`, `cost`, `principal`, `finalvalue`, `finalreturn`, `returned`, `returnamount`, `revenue`, `endingvalue`, `years`, `holdingperiodyears`, `duration`, `time`
    - `BREAKEVEN`: `fixedcosts`, `fixedcost`, `overhead`, `unitprice`, `price`, `sellingprice`, `sellingpriceperunit`, `variablecost`, `unitcost`, `variablecostperunit`
    - `DISCOUNT`: `originalprice`, `price`, `listprice`, `amount`, `discount`, `discountpercent`, `percentoff`, `rate`, `extraoff`, `additionaldiscount`, `seconddiscount`, `tax`, `salestax`, `taxpercent`
    - `PERCENTAGE`: `percent`, `percentage`, `rate`, `x`, `valx`, `base`, `value`, `total`, `amount`, `of`, `y`, `valy`
    - `CURRENCY`: `amount`, `value`, `principal`, `rate`, `exchangerate`
  - `AgentCalculatorInputSpec`:
    - `key` / `id` / `name`: `String` (`effectiveKey`)
    - `label`: `String` (`effectiveLabel`)
    - `type`: `String = "slider"`
    - `initialValue` / `defaultValue` / `value`: `Double?` (`effectiveInitialValue`, coerced to `safeMin..safeMax`)
    - `min`: `Double = 0.0`, `max`: `Double = 100.0`, `step`: `Double = 1.0`
    - `unit`: `String? = null`, `format`: `String? = null` (`"currency" | "percent" | "number"`), `prefix`: `String? = null`, `suffix`: `String? = null`
- **Visual, Security & Fallback Specification:**
  - **Zero JS / Zero `eval` Invariant**: Never evaluates AI-supplied formula strings. Runs strictly through Kotlin engines (`CompoundInterestEngine`, `MortgageEngine`, `BusinessLoanEngine`, `SalaryEngine`, `TaxEngine`, `ProfitMarginEngine`, `RoiEngine`, `BreakEvenEngine`, `DiscountEngine`, `PercentageEngine`, `CurrencyRepository`).
  - If `calculatorId` or any input `key` is not in the allowlist above, renders a safe fallback card (`"Calculator unavailable"` + `fallbackText ?: evaluation.reason`).
  - Each input renders a label, right-aligned formatted value (tappable to open an inline `BasicTextField` decimal input with `"Done"` button), and a native M3 `Slider` with `AgentColors.Positive` (`#22E07A`) thumb and active track that snaps to `spec.safeStep`.
  - Purely in-memory: dragging sliders or typing values updates the `24.sp Bold` result and supporting breakdown rows at 60fps without creating Room history entries.
- **JSON Examples:**
  - *Minimal:*
    ```json
    {
      "id": "ic_1",
      "type": "interactive_calculator",
      "interactiveCalculator": {
        "calculatorId": "COMPOUND",
        "primaryLabel": "10-Year Balance",
        "inputs": [
          { "key": "monthly", "label": "Monthly contribution", "initialValue": 300.0, "min": 50.0, "max": 5000.0, "step": 50.0, "format": "currency" },
          { "key": "rate", "label": "Annual return", "initialValue": 8.5, "min": 1.0, "max": 15.0, "step": 0.5, "format": "percent" },
          { "key": "years", "label": "Duration (years)", "initialValue": 10.0, "min": 1.0, "max": 40.0, "step": 1.0 }
        ]
      }
    }
    ```
  - *Full:*
    ```json
    {
      "id": "ic_full",
      "type": "calc",
      "interactiveCalculator": {
        "calculatorId": "MORTGAGE",
        "title": "Interactive widget · Mortgage payment",
        "description": "Drag the sliders or tap any figure to type an exact value",
        "primaryLabel": "Estimated monthly payment",
        "currency": "USD",
        "currencySymbol": "$",
        "inputs": [
          { "key": "homePrice", "label": "Home price", "initialValue": 450000.0, "min": 100000.0, "max": 2000000.0, "step": 5000.0, "format": "currency" },
          { "key": "downPayment", "label": "Down payment", "initialValue": 90000.0, "min": 0.0, "max": 1000000.0, "step": 5000.0, "format": "currency" },
          { "key": "rate", "label": "Interest rate (APR)", "initialValue": 6.25, "min": 2.0, "max": 12.0, "step": 0.125, "format": "percent" },
          { "key": "years", "label": "Loan term (years)", "initialValue": 30.0, "min": 10.0, "max": 30.0, "step": 5.0 }
        ]
      }
    }
    ```

---

#### Renderer 20: `website` (`AgentWebsiteArtifactCard` + `AgentWebsitePreviewSheet`)
- **Identity & Routing:**
  - Canonical `block.type`: `"website"`
  - Accepted aliases: `"website"`, `"website_block"`, `"websiteblock"`, `"web_artifact"`, `"html_preview"`
  - Registry branch: `AgentStage1And2Renderers.kt:261-264` -> `ResolvedAgentUiBlock.Website`
  - Composables: `AgentWebsiteArtifactCard` (`AgentV2CalculatorAndArtifactRenderers.kt:930-1117`) in conversation feed + `AgentWebsitePreviewSheet` (`AgentWebsitePreviewSheet.kt:345-1040`) full-screen modal sheet.
  - Test Tags:
    - Feed card: `"agent_block_website_${block.id}"`, open preview button `"agent_website_open_preview_${block.id}"`, download button `"agent_website_download_${block.id}"`, status `"agent_website_download_status_${block.id}"`.
    - Preview Sheet: `"agent_website_preview_sheet"`, close `"agent_website_preview_close"`, filename `"agent_website_preview_filename"`, status `"agent_website_preview_status"`, overflow menu button `"agent_website_preview_overflow_button"`, device pills `"agent_website_device_phone"`, `"agent_website_device_tablet"`, `"agent_website_device_desktop"`, toolbar chips `"agent_website_control_refresh"`, `"agent_website_control_code"`, `"agent_website_control_copy"`, code viewer `"agent_website_code_viewer"`, `"agent_website_code_text"`, viewport container `"agent_website_viewport_container_${device.id}"`, WebView `"agent_website_isolated_webview"`, bottom buttons `"agent_website_bottom_download"`, `"agent_website_bottom_fullscreen"`, `"agent_website_bottom_share"`, overflow menu `"agent_website_overflow_menu"` (`"agent_website_menu_preview"`, `"agent_website_menu_code"`, `"agent_website_menu_publish"`, `"agent_website_menu_copy"`, `"agent_website_menu_download"`, `"agent_website_menu_share"`).
- **Data Contract (`AgentWebsiteBlockData` — `AgentModels.kt:369-410`):**
  - Requires `website != null && (website.title.isNotBlank() || !website.artifactId.isNullOrBlank() || !website.previewUrl.isNullOrBlank() || !website.html.isNullOrBlank())`.
  - `artifactId`: `String? = null`
  - `title`: `String = "Generated Website"`
  - `description`: `String? = null`
  - `previewUrl`: `String? = null` (short-lived signed preview URL; refreshed via `POST /api/v1/agent/artifacts/resolve` if expired)
  - `downloadUrl`: `String? = null` (short-lived signed download URL; refreshed via `POST /api/v1/agent/artifacts/resolve`)
  - `entryFile`: `String? = null` (`effectiveEntryFileName` defaults to `"index.html"` or slugified `title.html`)
  - `files`: `List<AgentArtifactFileEntry> = emptyList()`, `fileCount`: `Int? = null`, `byteSize` / `sizeBytes`: `Long? = null`
  - `devices`: `List<String> = listOf("phone", "tablet", "desktop")`
  - `html`: `String? = null` (optional inline HTML fallback; when omitted/cleared in persisted history, Android resolves HTML via `previewUrl`, `/api/v1/agent/artifacts/resolve`, and `/api/v1/agent/artifacts/resolve-file`).
- **Visual, Security & Online Requirements:**
  - **Isolated Sandboxed WebView (`configureIsolatedPreviewWebView` & `STRICT_PREVIEW_CSP`)**:
    - Base URL is always `"about:blank"`.
    - Injects `<meta http-equiv="Content-Security-Policy" content="default-src 'none'; style-src 'unsafe-inline'; script-src 'unsafe-inline'; img-src data: blob:; font-src data:; connect-src 'none'; frame-src 'none'; object-src 'none'; base-uri 'none'; form-action 'none';">`.
    - `IsolatedPreviewWebViewClient` intercepts and blocks (`HTTP 403`) all external `http://`, `https://`, `file://`, `content://`, `ws://`, `wss://`, and `javascript:` network requests.
    - No JavaScript bridge (`removeJavascriptInterface` called; `addJavascriptInterface` never called), cookies disabled, `domStorageEnabled = false`, `allowFileAccess = false`, `allowContentAccess = false`, popups/geolocation blocked.
  - **Device Viewport Switcher**: Rewrites `<meta name="viewport" content="width=...">` and resizes container for `Phone` (`390px` / `412.dp`), `Tablet` (`768px` / `768.dp`), and `Desktop` (`1280px` / full width).
  - **Online vs Offline Behavior**: If `html` is provided inline, preview/code/copy/download/share work completely offline. When `html` is `null` (persisted artifact), Android requires backend connectivity to `POST /api/v1/agent/artifacts/resolve` and `POST /api/v1/agent/artifacts/resolve-file`.
- **JSON Examples:**
  - *Minimal:*
    ```json
    {
      "id": "web_1",
      "type": "website",
      "website": {
        "artifactId": "art_9921",
        "title": "Retirement Calculator Landing Page",
        "entryFile": "retirement_dashboard.html",
        "previewUrl": "https://dexcalculator-backend.vercel.app/api/v1/agent/artifacts/preview/art_9921"
      }
    }
    ```
  - *Full:*
    ```json
    {
      "id": "web_full",
      "type": "website",
      "website": {
        "artifactId": "art_neuraflow_01",
        "title": "NeuraFlow Financial Dashboard",
        "description": "Responsive dark-theme interactive budget & runway dashboard",
        "entryFile": "neuraflow.html",
        "previewUrl": "https://dexcalculator-backend.vercel.app/api/v1/agent/artifacts/preview/art_neuraflow_01",
        "downloadUrl": "https://dexcalculator-backend.vercel.app/api/v1/agent/artifacts/download/art_neuraflow_01",
        "fileCount": 3,
        "byteSize": 28450,
        "devices": ["phone", "tablet", "desktop"],
        "html": "<!DOCTYPE html><html><head><title>NeuraFlow</title><style>body{background:#0e0e0f;color:#f5f5f5;font-family:sans-serif;padding:24px;}</style></head><body><h1>NeuraFlow Runway: 18.4 Months</h1></body></html>"
      }
    }
    ```

---

#### Renderer 21: `download` (`AgentDownloadCard`)
- **Identity & Routing:**
  - Canonical `block.type`: `"download"`
  - Accepted aliases: `"download"`, `"download_block"`, `"downloadblock"`, `"file_download"`, `"artifact_download"`
  - Registry branch: `AgentStage1And2Renderers.kt:266-269` -> `ResolvedAgentUiBlock.Download`
  - Composable: `AgentDownloadCard` (`AgentV2CalculatorAndArtifactRenderers.kt:1129-1298`)
  - Test Tags: `"agent_block_download_${block.id}"`, filename `"agent_download_filename_${block.id}"`, metadata `"agent_download_meta_${block.id}"`, status `"agent_download_status_${block.id}"`, download button `"agent_download_button_${block.id}"`.
- **Data Contract (`AgentDownloadBlockData` — `AgentModels.kt:412-437`):**
  - Requires `download != null && (download.effectiveFileName.isNotBlank() || !download.artifactId.isNullOrBlank() || !download.effectiveDownloadUrl.isNullOrBlank())`.
  - `artifactId`: `String? = null`, `fileName` / `name`: `String = ""`, `title`: `String? = null`, `description`: `String? = null`, `mimeType` / `contentType`: `String = "application/octet-stream"`, `byteSize` / `sizeBytes`: `Long? = null`, `downloadUrl` / `url`: `String? = null`, `content`: `String? = null` (optional inline file content fallback).
- **Visual & Interactive Specification:**
  - Card container: `RoundedCornerShape(28.dp)`, `AgentColors.Surface1`, `padding(18.dp)`.
  - Header: `42.dp` rounded file icon badge (`Surface2`), primary title/filename (`15.sp Bold`), MIME type + formatted byte size (`"14.2 KB"`), and uppercase file extension pill badge (`CSV`, `JSON`, `HTML`, `MD`, `SVG`, `PDF`, `ZIP`, or `FILE`).
  - Tapping `"Download"` fetches bytes via `artifactRepository.downloadArtifactBytes(artifactId, downloadUrl, fallbackHtml = content)` (auto-refreshing expired URLs via `POST /api/v1/agent/artifacts/resolve`) and writes the file to device `MediaStore.Downloads` (`Environment.DIRECTORY_DOWNLOADS`).
- **JSON Examples:**
  - *Minimal:*
    ```json
    {
      "id": "dl_1",
      "type": "download",
      "download": {
        "artifactId": "art_csv_01",
        "fileName": "amortization_schedule.csv",
        "mimeType": "text/csv",
        "byteSize": 4120
      }
    }
    ```
  - *Full:*
    ```json
    {
      "id": "dl_full",
      "type": "download",
      "download": {
        "artifactId": "art_csv_full",
        "title": "60-Month Loan Amortization Export",
        "fileName": "business_loan_60m_schedule.csv",
        "description": "Complete month-by-month principal, interest, and remaining balance table",
        "mimeType": "text/csv",
        "byteSize": 6840,
        "downloadUrl": "https://dexcalculator-backend.vercel.app/api/v1/agent/artifacts/download/art_csv_full",
        "content": "Month,Payment,Principal,Interest,Balance\n1,1000.00,691.67,308.33,49308.33"
      }
    }
    ```

---

#### Renderer 22: `bundle` (`AgentBundleCard`)
- **Identity & Routing:**
  - Canonical `block.type`: `"bundle"`
  - Accepted aliases: `"bundle"`, `"bundle_block"`, `"bundleblock"`, `"multi_file_bundle"`, `"project_bundle"`
  - Registry branch: `AgentStage1And2Renderers.kt:271-274` -> `ResolvedAgentUiBlock.Bundle`
  - Composable: `AgentBundleCard` (`AgentV2CalculatorAndArtifactRenderers.kt:1312-1580`)
  - Test Tags: `"agent_block_bundle_${block.id}"`, title `"agent_bundle_title_${block.id}"`, toggle tree pill `"agent_bundle_toggle_tree_${block.id}"`, file tree container `"agent_bundle_file_tree_${block.id}"`, file row `"agent_bundle_file_row_${block.id}_$idx"`, single file save pill `"agent_bundle_file_download_${block.id}_$idx"`, status `"agent_bundle_status_${block.id}"`, download all ZIP button `"agent_bundle_download_all_${block.id}"`.
- **Data Contract (`AgentBundleBlockData` & `AgentArtifactFileEntry` — `AgentModels.kt:439-504`):**
  - Requires `bundle != null && (bundle.files.isNotEmpty() || !bundle.artifactId.isNullOrBlank() || !bundle.downloadUrl.isNullOrBlank())`.
  - `artifactId`: `String? = null`, `title` / `projectName`: `String? = null` (`effectiveTitle` defaults to `"Project Bundle"`), `description`: `String? = null`, `entryFile`: `String? = null`, `downloadUrl`: `String? = null`, `previewUrl`: `String? = null`, `byteSize` / `sizeBytes`: `Long? = null`, `fileCount`: `Int? = null`, `files`: `List<AgentArtifactFileEntry>` (`path`/`filePath`: `String?`, `name`/`fileName`: `String?`, `mimeType`/`contentType`: `String?`, `byteSize`/`sizeBytes`: `Long?`, `isEntry`: `Boolean = false`, `downloadUrl`: `String?`, `content`: `String?`).
- **Visual, Security & Interactive Specification:**
  - **Path Sanitization (`AgentArtifactFileEntry.sanitizedRelativePath`)**: Strips leading `/`, `../`, and internal storage prefixes (`user_<id>/threads/<id>/artifacts/<id>/`) so raw Supabase bucket paths are never exposed in the UI.
  - Expandable dark file tree (`AgentColors.Background` `#0E0E0F`, `RoundedCornerShape(18.dp)`): indents nested files by `depth * 10.dp` (max `30.dp`), highlights entry HTML file in `AgentColors.Positive` (`#22E07A`) with an `"entry"` pill badge, shows file format + size, and provides a per-file `"Save"` pill that resolves single-file content via `POST /api/v1/agent/artifacts/resolve-file`.
  - `"Download all (ZIP)"` primary button downloads the bundle archive via `downloadUrl` / `POST /api/v1/agent/artifacts/resolve` and saves it to device Downloads.
- **JSON Examples:**
  - *Minimal:*
    ```json
    {
      "id": "bnd_1",
      "type": "bundle",
      "bundle": {
        "artifactId": "art_bundle_01",
        "projectName": "SaaS Financial Model Bundle",
        "entryFile": "index.html",
        "files": [
          { "path": "index.html", "mimeType": "text/html", "byteSize": 12400, "isEntry": true },
          { "path": "data/projections.csv", "mimeType": "text/csv", "byteSize": 3200 }
        ]
      }
    }
    ```
  - *Full:*
    ```json
    {
      "id": "bnd_full",
      "type": "bundle",
      "bundle": {
        "artifactId": "art_bundle_99",
        "title": "Q4 Board Financial Package",
        "description": "Multi-file interactive report with CSV datasets and printable summary",
        "entryFile": "index.html",
        "downloadUrl": "https://dexcalculator-backend.vercel.app/api/v1/agent/artifacts/download/art_bundle_99.zip",
        "byteSize": 45200,
        "fileCount": 3,
        "files": [
          { "path": "index.html", "mimeType": "text/html", "byteSize": 24000, "isEntry": true },
          { "path": "styles/report.css", "mimeType": "text/css", "byteSize": 8200, "isEntry": false },
          { "path": "exports/q4_cashflow.csv", "mimeType": "text/csv", "byteSize": 13000, "isEntry": false }
        ]
      }
    }
    ```

---

### 5.4 DexCalc v1.0 Domain, Utility & Status Renderers (Renderers 23–31)

---

#### Renderer 23: `calculation_card` (`AgentCalculationCard`)
- **Identity & Routing:**
  - Canonical `block.type`: `"calculation_card"` (alias `"calculation"`)
  - Registry branch: `AgentStage1And2Renderers.kt:277-280` -> `ResolvedAgentUiBlock.Calculation`
  - Composable: `AgentCalculationCard` (`AgentResponseRenderer.kt:1738-1935`)
  - Test Tag: `"agent_block_calculation_${block.id}"`
- **Data Contract (`AgentCalculationCardData` & `AgentBreakdownRow` — `AgentModels.kt:1556-1604`):**
  - Requires `block.calculation != null`.
  - `calculatorId`: `String = ""` (one of the 11 canonical calculator keys: `CURRENCY`, `SALARY`, `TAX`, `COMPOUND`, `MORTGAGE`, `LOAN`, `MARGIN`, `ROI`, `BREAKEVEN`, `DISCOUNT`, `PERCENTAGE`)
  - `calculatorTitle`: `String = ""`
  - `primaryLabel`: `String = ""`
  - `primaryValue`: `String = ""` (alias `primaryResult`: `String = ""`; resolved via `effectivePrimaryValue`)
  - `currencyCode`: `String? = null`
  - `inputsSummary`: `String = ""`
  - `savedCalculationId`: `String? = null` (numeric Room ID when the calculation was persisted locally)
  - `supportingMetrics`: `List<AgentMetricItem> = emptyList()`
  - `breakdown`: `List<AgentBreakdownRow> = emptyList()` (alias `breakdownRows: List<AgentMetricItem>`)
  - `actions` (on parent `AgentUiBlock`): `List<AgentBlockAction> = emptyList()`
- **Visual & Interactive Specification:**
  - Card container: `RoundedCornerShape(28.dp)`, `AgentColors.Surface1`, `padding(18.dp)`.
  - Header: `title ?: "Calculation"` + `AgentPillBadge` showing `calculatorTitle.ifBlank { calculatorId }`.
  - Inputs summary (`12.sp`, `AgentColors.Muted`), primary result hero row (`primaryLabel` on left, `22.sp Bold` `effectivePrimaryValue` on right), `1.dp` `Surface2` dividers separating `supportingMetrics` and `breakdown` rows.
  - **Action Buttons**:
    - If `block.actions` is non-empty, renders `AgentBlockActionsRow` (up to 3 allowlisted actions).
    - If `block.actions` is empty, renders 2 default `44.dp`-tall pill buttons:
      1. `"Open calculator"` (`Surface3`): dispatches local tool `app.open_calculator` with `calculatorId`.
      2. `"Save to Plans"` (`AgentColors.Text` primary button): navigates to `NavRoutes.createPlanRoute(savedIdLong)` (or `NavRoutes.CREATE_PLAN`).
- **JSON Examples:**
  - *Minimal:*
    ```json
    {
      "id": "calc_1",
      "type": "calculation_card",
      "calculation": {
        "calculatorId": "LOAN",
        "calculatorTitle": "Business Loan",
        "primaryLabel": "Monthly repayment",
        "primaryValue": "$1,000.00"
      }
    }
    ```
  - *Full:*
    ```json
    {
      "id": "calc_full",
      "type": "calculation_card",
      "title": "Saved Calculation",
      "calculation": {
        "calculatorId": "COMPOUND",
        "calculatorTitle": "Compound Interest",
        "primaryLabel": "Projected balance",
        "primaryValue": "$56,442.18",
        "currencyCode": "USD",
        "inputsSummary": "$0 initial · $300/mo · 8.5% APR · 10 years",
        "savedCalculationId": "42",
        "supportingMetrics": [
          { "label": "Total interest earned", "value": "+$20,442.18", "positive": true, "trend": "up" }
        ],
        "breakdown": [
          { "label": "Total contributions", "value": "$36,000.00" },
          { "label": "Compounding frequency", "value": "Monthly (12/yr)" }
        ]
      },
      "actions": [
        { "id": "act_open", "label": "Open Compound", "actionType": "open_calculator", "calculatorId": "COMPOUND" },
        { "id": "act_saved", "label": "View Saved #42", "actionType": "open_saved_calculation", "targetId": "42", "isPrimary": true }
      ]
    }
    ```

---

#### Renderer 24: `plan_preview` (`AgentPlanPreviewCard`)
- **Identity & Routing:**
  - Canonical `block.type`: `"plan_preview"` (alias `"plan_card"`)
  - Registry branch: `AgentStage1And2Renderers.kt:282-285` -> `ResolvedAgentUiBlock.PlanPreview`
  - Composable: `AgentPlanPreviewCard` (`AgentResponseRenderer.kt:1941-2085`)
  - Test Tag: `"agent_block_plan_${block.id}"`
- **Data Contract (`AgentPlanPreviewData` — `AgentModels.kt:1610-1665`):**
  - Requires `block.plan != null`.
  - `planId`: `String = ""` (numeric Room ID when tapping card to open `NavRoutes.planDetailRoute(planIdLong)`)
  - `title`: `String = ""`, `planType`: `String = ""`, `description`: `String? = null`
  - `targetAmountFormatted`: `String? = null`, `deadlineFormatted`: `String? = null` (legacy alias: `targetLabel: String? = null`)
  - `progressPercent`: `Double = 0.0` (clamped to `0..100` for label and `6%..100%` fill bar width)
  - `completedCount`: `Int = 0`, `totalCount`: `Int = 0`
  - `status`: `String = "active"` (`"active" | "archived" | "completed"`; legacy alias `statusBadge: String? = null`)
  - `highlights`: `List<String> = emptyList()` (numbered milestone rows with `26.dp` circular index badges)
  - `actions` (on parent `AgentUiBlock`): `List<AgentBlockAction> = emptyList()`
- **Visual & Interactive Specification:**
  - Tapping the card navigates to `plan_detail/{planId}` when `planId` parses to a positive `Long`.
  - Displays `6.dp`-tall rounded progress track (`Surface3`) with `AgentColors.Positive` (`#22E07A`) fill bar, percentage readout, numbered highlight steps, and optional `AgentBlockActionsRow`.
- **JSON Examples:**
  - *Minimal:*
    ```json
    {
      "id": "pln_1",
      "type": "plan_preview",
      "plan": {
        "planId": "7",
        "title": "Emergency Reserve",
        "planType": "SAVINGS_GOAL",
        "progressPercent": 45.0,
        "completedCount": 2,
        "totalCount": 5
      }
    }
    ```
  - *Full:*
    ```json
    {
      "id": "pln_full",
      "type": "plan_preview",
      "title": "Updated Financial Plan",
      "badgeText": "Active",
      "plan": {
        "planId": "15",
        "title": "2027 Home Down Payment",
        "planType": "SAVINGS_GOAL",
        "description": "20% down payment + closing cost reserve",
        "targetAmountFormatted": "$84,000",
        "deadlineFormatted": "Dec 2027",
        "progressPercent": 62.5,
        "completedCount": 5,
        "totalCount": 8,
        "status": "active",
        "highlights": [
          "Automate $1,800/mo into Treasury money market",
          "Reallocate annual bonus ($12,000) in March",
          "Lock rate 60 days prior to closing"
        ]
      },
      "actions": [
        { "id": "act_pln_15", "label": "Open Plan", "actionType": "open_plan", "targetId": "15", "isPrimary": true }
      ]
    }
    ```

---

#### Renderer 25: `schedule_preview` (`AgentSchedulePreviewCard`)
- **Identity & Routing:**
  - Canonical `block.type`: `"schedule_preview"` (alias `"schedule_card"`)
  - Registry branch: `AgentStage1And2Renderers.kt:287-291` -> `ResolvedAgentUiBlock.SchedulePreview`
  - Composable: `AgentSchedulePreviewCard` (`AgentResponseRenderer.kt:2091-2230`)
  - Test Tag: `"agent_block_schedule_${block.id}"`
- **Data Contract (`AgentSchedulePreviewData` — `AgentModels.kt:1671-1684`):**
  - Accepts single `schedule: AgentSchedulePreviewData?` or `schedules: List<AgentSchedulePreviewData>` (`effectiveScheduleItems` merges both). Requires `effectiveScheduleItems.isNotEmpty()`.
  - `scheduleId`: `String = ""` (compound Room schedule ID used by `NavRoutes.scheduleDetailRoute(scheduleId)`)
  - `title`: `String = ""`
  - `scheduleType`: `String = "reminder"` (`"task" | "reminder" | "event" | "financial_date"`)
  - `formattedDateTime`: `String = ""`
  - `timezone`: `String? = null`, `allDay`: `Boolean = false`, `recurrenceSummary`: `String? = null`, `reminderOffsetMinutes`: `Int? = null`
  - `amountFormatted`: `String? = null` (rendered in `14.sp SemiBold`, `AgentColors.Positive` on the right of the row)
  - `category`: `String? = null`, `status`: `String = "scheduled"` (`"scheduled" | "completed" | "cancelled"`), `startAtMillis`: `Long = 0L` (used with `formattedDateTime` to extract the 3-letter uppercase month and day number inside the `44.dp` calendar badge).
- **JSON Examples:**
  - *Minimal:*
    ```json
    {
      "id": "sch_1",
      "type": "schedule_preview",
      "schedule": {
        "scheduleId": "REMINDER_9",
        "title": "Quarterly Estimated Tax Payment",
        "formattedDateTime": "Apr 15, 2027 · 9:00 AM",
        "amountFormatted": "$3,450"
      }
    }
    ```
  - *Full:*
    ```json
    {
      "id": "sch_full",
      "type": "schedule_preview",
      "title": "Upcoming Financial Reminders",
      "badgeText": "Scheduled",
      "schedules": [
        {
          "scheduleId": "FINANCIAL_DATE_21",
          "title": "Business Loan Monthly Autodebit",
          "scheduleType": "financial_date",
          "formattedDateTime": "Dec 1, 2026 · 8:00 AM",
          "recurrenceSummary": "Monthly",
          "amountFormatted": "$1,000.00",
          "category": "Loan Repayment",
          "status": "scheduled",
          "startAtMillis": 1764576000000
        },
        {
          "scheduleId": "REMINDER_22",
          "title": "401(k) Contribution Rate Increase",
          "scheduleType": "reminder",
          "formattedDateTime": "Jan 2, 2027 · 10:00 AM",
          "recurrenceSummary": "Annual",
          "category": "Retirement",
          "status": "scheduled",
          "startAtMillis": 1767348000000
        }
      ],
      "actions": [
        { "id": "act_open_sched", "label": "View in Calendar", "actionType": "open_schedule", "targetId": "FINANCIAL_DATE_21", "isPrimary": true }
      ]
    }
    ```

---

#### Renderer 26: `document_summary` (`AgentDocumentSummaryCard`)
- **Identity & Routing:**
  - Canonical `block.type`: `"document_summary"`
  - Registry branch: `AgentStage1And2Renderers.kt:293-296` -> `ResolvedAgentUiBlock.DocumentSummary`
  - Composable: `AgentDocumentSummaryCard` (`AgentResponseRenderer.kt:2383-2548`)
  - Test Tag: `"agent_block_document_summary_${block.id}"`
- **Data Contract (`AgentDocumentSummaryData`, `AgentDocumentDateItem`, `AgentDocumentSourceRef` — `AgentModels.kt:1723-1744`):**
  - Requires `block.document != null`.
  - `fileName`: `String = ""`, `mimeType`: `String = "application/pdf"`, `pageCount`: `Int? = null`, `summary`: `String = ""` (parsed with `parseRichMarkdown`), `keyFigures`: `List<AgentMetricItem> = emptyList()`, `dates`: `List<AgentDocumentDateItem> = emptyList()` (`label`, `date`), `warnings`: `List<String> = emptyList()`, `sourceReferences`: `List<AgentDocumentSourceRef> = emptyList()` (`label`, `page: Int?`).
- **Visual Specification:**
  - Displays `36.dp` document glyph badge, filename + page count metadata, `"PDF"` / `"DOC"` pill badge, rich markdown summary prose, `Surface2` key-figures card (`16.dp` radius), label/date rows, amber warning box (`WarningBg` + `WarningBorder`), and horizontally scrollable source-reference pills (`"${ref.label} · p.${ref.page}"`).
- **JSON Examples:**
  - *Minimal:*
    ```json
    {
      "id": "doc_1",
      "type": "document_summary",
      "document": {
        "fileName": "Closing_Disclosure.pdf",
        "mimeType": "application/pdf",
        "pageCount": 5,
        "summary": "Final closing cash-to-close is **$94,210.00** at a **6.25% fixed APR**."
      }
    }
    ```
  - *Full:*
    ```json
    {
      "id": "doc_full",
      "type": "document_summary",
      "title": "Mortgage Closing Disclosure Breakdown",
      "document": {
        "fileName": "Loan_Estimate_Oakridge.pdf",
        "mimeType": "application/pdf",
        "pageCount": 3,
        "summary": "Verified 30-year conventional fixed mortgage with zero prepayment penalty.",
        "keyFigures": [
          { "label": "Loan Amount", "value": "$360,000" },
          { "label": "Monthly P&I", "value": "$2,216.58" },
          { "label": "Total Closing Costs", "value": "$8,420.00" }
        ],
        "dates": [
          { "label": "Rate Lock Expiration", "date": "2026-12-18" },
          { "label": "First Payment Due", "date": "2027-02-01" }
        ],
        "warnings": [
          "Escrow excludes optional HOA dues ($185/mo)."
        ],
        "sourceReferences": [
          { "label": "Loan Terms", "page": 1 },
          { "label": "Closing Cost Details", "page": 2 }
        ]
      }
    }
    ```

---

#### Renderer 27: `copy_card` (`AgentCopyCard`)
- **Identity & Routing:**
  - Canonical `block.type`: `"copy_card"` (alias `"copy"`)
  - Registry branch: `AgentStage1And2Renderers.kt:298-302` -> `ResolvedAgentUiBlock.CopyCard`
  - Composable: `AgentCopyCard` (`AgentResponseRenderer.kt:2554-2640`)
  - Test Tags: `"agent_block_copy_${block.id}"`, copy button `"agent_copy_summary_button"`.
- **Data Contract (`AgentCopyCardData` — `AgentModels.kt:1750-1755`):**
  - Accepts nested `copy: AgentCopyCardData` or fallback `block.copyText` (`effectiveCopyData`). Requires `effectiveCopyData.text.isNotBlank()`.
  - `label`: `String = "Copy"`, `text`: `String = ""`, `contentType`: `String = "plain_text"` (`"plain_text" | "markdown" | "csv"`), `message`: `String? = null`.
- **Visual & Interactive Specification:**
  - Displays header label + optional `message`, `"Copy"` pill button (`Surface3`, switches to `"Copied"` with green checkmark and copies `copy.text` to Android `ClipboardManager`), and inner `AgentColors.Background` (`#0E0E0F`, `16.dp` radius) monospace text box (`13.sp`, `lineHeight = 20.sp`).
- **JSON Examples:**
  - *Minimal:*
    ```json
    {
      "id": "cpy_1",
      "type": "copy_card",
      "copy": { "label": "Wire Memo", "text": "INV-2026-8841 · Principal Prepayment $5,000" }
    }
    ```
  - *Full:*
    ```json
    {
      "id": "cpy_full",
      "type": "copy_card",
      "title": "CPA Tax Summary Snippet",
      "copy": {
        "label": "2026 Estimated Tax Breakdown",
        "contentType": "markdown",
        "message": "Ready to paste into your accountant portal",
        "text": "Gross Income: $145,000\nPre-Tax 401(k): $11,600\nEstimated Federal Tax: $21,410"
      }
    }
    ```

---

#### Renderer 28: `partial_result` (`AgentPartialResultCard`)
- **Identity & Routing:**
  - Canonical `block.type`: `"partial_result"` (alias `"warning"`)
  - Registry branch: `AgentStage1And2Renderers.kt:304-316` -> `ResolvedAgentUiBlock.PartialResult`
  - Composable: `AgentPartialResultCard` (`AgentResponseRenderer.kt:2646-2729`)
  - Test Tag: `"agent_partial_warning_card"`
- **Data Contract (`AgentPartialResultData` — `AgentModels.kt:1761-1768`):**
  - Accepts nested `partial: AgentPartialResultData` or synthesizes one from `block.text ?: block.body` when `type == "partial_result" | "warning"`.
  - `message`: `String = ""`, `reason`: `String? = null`, `missingInformation`: `List<String> = emptyList()`, `canRetry`: `Boolean = false`, `retryLabel`: `String? = null`, `relatedOperationId`: `String? = null`.
- **Visual & Interactive Specification:**
  - Amber warning container: `RoundedCornerShape(28.dp)`, `AgentColors.WarningBg`, `1.dp` border in `AgentColors.WarningBorder`, `padding(18.dp)`.
  - Header row: `AgentGlyphType.ALERT` icon + `title` (`14.sp SemiBold`, `AgentColors.Warning`), `message` (`14.sp`, `AgentColors.WarningBody`), optional `reason`, bulleted `missingInformation`, and optional `"Retry"` pill button (`canRetry == true`, invokes `onRetry`).
- **JSON Examples:**
  - *Minimal:*
    ```json
    {
      "id": "prt_1",
      "type": "partial_result",
      "partial": { "message": "Calculated gross salary, but local city tax was omitted because zip code was not provided." }
    }
    ```
  - *Full:*
    ```json
    {
      "id": "prt_full",
      "type": "partial_result",
      "title": "Partial Portfolio Analysis",
      "partial": {
        "message": "Completed compound growth projection for 2 of 3 accounts.",
        "reason": "The uploaded PDF page 3 was password-protected.",
        "missingInformation": [
          "HSA current balance",
          "Employer annual match cap"
        ],
        "canRetry": true,
        "retryLabel": "Retry analysis",
        "relatedOperationId": "op_doc_parse_3"
      }
    }
    ```

---

#### Renderer 29: `error_card` (`AgentErrorCard` -> `AgentErrorStateCard`)
- **Identity & Routing:**
  - Canonical `block.type`: `"error_card"` (alias `"error"`)
  - Registry branch: `AgentStage1And2Renderers.kt:318-329` -> `ResolvedAgentUiBlock.ErrorCard`
  - Composables: `AgentErrorCard` (`AgentResponseRenderer.kt:2748-2768`) -> `AgentErrorStateCard` (`AgentResponseRenderer.kt:2996-3103`)
  - Test Tags: `"agent_block_error_${block.id}"`, inner banner `"agent_error_banner"`, retry button `"agent_retry_button"`, open settings button `"agent_open_settings_button"`.
- **Data Contract (`AgentErrorCardData` — `AgentModels.kt:1774-1780`):**
  - Accepts nested `error: AgentErrorCardData` or synthesizes one from `block.text ?: block.body` when `type == "error_card" | "error"`.
  - `code`: `String = "AGENT_ERROR"`, `message`: `String = ""`, `recoverable`: `Boolean = true`, `retryLabel`: `String? = null`, `relatedOperationId`: `String? = null`.
- **Visual & Interactive Specification:**
  - Crimson container: `RoundedCornerShape(28.dp)`, `AgentColors.ErrorBg`, `1.dp` `AgentColors.ErrorBorder`, `padding(18.dp)`.
  - If `error.code` contains `"AUTH"` or `"SESSION"` (case-insensitive), `isAuthRequired` is set to `true` and an `"Open Settings"` primary button (`NavRoutes.SETTINGS`) is rendered alongside the `"Retry"` button.
- **JSON Examples:**
  - *Minimal:*
    ```json
    {
      "id": "err_1",
      "type": "error_card",
      "error": { "code": "TOOL_TIMEOUT", "message": "Could not save reminder before the step timed out.", "recoverable": true }
    }
    ```
  - *Full:*
    ```json
    {
      "id": "err_full",
      "type": "error_card",
      "title": "Authentication Required",
      "error": {
        "code": "AUTH_SESSION_EXPIRED",
        "message": "Your cloud session expired while syncing your financial plan.",
        "recoverable": true,
        "retryLabel": "Retry Sync",
        "relatedOperationId": "run_8841"
      }
    }
    ```

---

#### Renderer 30: `action_buttons` (`AgentBlockActionsRow` & Finite Action Dispatcher)
- **Identity & Routing:**
  - Canonical `block.type`: `"action_buttons"` (also rendered inline inside `calculation_card`, `plan_preview`, and `schedule_preview` when `block.actions` is non-empty).
  - Registry branch: `AgentStage1And2Renderers.kt:331-334` -> `ResolvedAgentUiBlock.ActionButtons`
  - Composable: `AgentBlockActionsRow` (`AgentResponseRenderer.kt:2771-2809`) + `dispatchFiniteBlockAction` (`AgentResponseRenderer.kt:1180-1250`).
  - Test Tag: `"agent_block_action_${action.id}"`
- **Data Contract (`AgentBlockAction` — `AgentModels.kt:1794-1817`):**
  - Renders up to 3 valid actions (`validActions.take(3)`).
  - **Finite Allowlist (`AgentBlockAction.FINITE_ALLOWED_ACTION_TYPES`)**:
    1. `"open_plan"` -> requires `targetId` (parses `Long > 0L` -> navigates to `plan_detail/{planId}`).
    2. `"open_schedule"` -> requires `targetId` (non-blank compound ID -> navigates to `schedule_detail/{compoundId}`).
    3. `"open_calculator"` -> requires `calculatorId` (or `targetId`; resolves route in `CalculatorRegistry` or dispatches local tool `app.open_calculator`).
    4. `"open_saved_calculation"` -> requires `targetId` (parses `Long > 0L` -> navigates to `saved_calculation_detail/{calculationId}`).
    5. `"copy_text"` -> requires `copyText` (writes to Android `ClipboardManager`).
    6. `"continue_prompt"` -> requires `prompt` (populates composer draft without auto-submitting).
  - Any unknown `actionType` not in `FINITE_ALLOWED_ACTION_TYPES` is filtered out and ignored safely.
- **JSON Examples:**
  - *Minimal:*
    ```json
    {
      "id": "act_blk_1",
      "type": "action_buttons",
      "actions": [
        { "id": "a1", "label": "Open Mortgage Calculator", "actionType": "open_calculator", "calculatorId": "MORTGAGE", "isPrimary": true }
      ]
    }
    ```
  - *Full:*
    ```json
    {
      "id": "act_blk_full",
      "type": "action_buttons",
      "actions": [
        { "id": "a1", "label": "Copy Figures", "actionType": "copy_text", "copyText": "$2,216.58/mo @ 6.25% APR" },
        { "id": "a2", "label": "Compare 15-Year Term", "actionType": "continue_prompt", "prompt": "Compare this against a 15-year mortgage at 5.75% APR.", "isPrimary": true }
      ]
    }
    ```

---

#### Renderer 31: Unknown Block Fallback (`AgentUnknownBlockFallbackView`)
- **Identity & Routing:**
  - Triggered for any unrecognized `block.type` that supplies a non-blank `fallbackText` or `fallback_text` (`block.effectiveFallbackText`).
  - Registry branch: `AgentStage1And2Renderers.kt:338-347` -> `ResolvedAgentUiBlock.UnknownWithFallback`
  - Composable: `AgentUnknownBlockFallbackView` (`AgentStage1And2Renderers.kt:652-665`)
  - Test Tag: `"agent_block_unknown_fallback_${block.id}"`
- **Behavior:**
  - Renders `fallbackText` as unboxed muted prose (`14.sp`, `lineHeight = 20.sp`, `AgentColors.Muted`) so future backend block types degrade gracefully without crashing or aborting sibling blocks.
  - If an unknown block has no `fallbackText` (or is a disallowed inline `"approval"` / `"approval_card"` / `"appr"` block), it resolves to `ResolvedAgentUiBlock.Ignored` and renders zero UI.
- **JSON Example:**
  ```json
  {
    "id": "future_blk_1",
    "type": "future_tax_heatmap_v3",
    "fallbackText": "Effective tax heatmap: Federal 18.2% · State 5.1% · FICA 7.65%"
  }
  ```

---

### 5.5 Top-Level Response Envelope & Turn Lifecycle Renderers (Renderers 32–35)

---

#### Renderer 32: `pendingApprovals[]` -> `AgentApprovalCard`
- **Identity & Routing:**
  - Source field: `AgentRun.pendingApprovals: List<AgentApprovalRequest>` (rendered in `AgentStructuredResponseView`, `AgentResponseRenderer.kt:795-803`).
  - **Security Invariant**: Inline `"approval"`, `"approval_card"`, or `"appr"` blocks inside `structuredResponse.blocks[]` are **blocked** (`ResolvedAgentUiBlock.Ignored`). Approval cards render **exclusively** from `AgentRun.pendingApprovals[]`.
  - Composable: `AgentApprovalCard` (`AgentResponseRenderer.kt:2886-2990`)
  - Test Tags: `"agent_approval_card_${approval.approvalId}"`, decline button `"agent_approval_decline_${approval.approvalId}"`, approve button `"agent_approval_confirm_${approval.approvalId}"`.
- **Data Contract (`AgentApprovalRequest` — `AgentModels.kt:190-200`):**
  - `approvalId`: `String` (required)
  - `toolId`: `String` (must match one of the 13 `DESTRUCTIVE_OR_SENSITIVE` local tools in `AgentLocalToolRegistry`)
  - `title`: `String`, `description`: `String`, `impactSummary`: `String = ""`
  - `arguments`: `Map<String, Any?> = emptyMap()`
  - `riskClassification`: `String = ToolRiskClassification.DESTRUCTIVE_OR_SENSITIVE.name`
- **Interaction (Requires Android Online + Local Tool Execution):**
  - Tapping `"Approve"` executes the local tool via `AgentToolExecutor` and submits `POST /api/v1/agent/approve` with `approved = true` and `toolResult`.
  - Tapping `"Decline"` submits `POST /api/v1/agent/approve` with `approved = false` without executing the local tool.
- **JSON Example (inside `AgentRun.pendingApprovals`):**
  ```json
  {
    "approvalId": "appr_del_plan_12",
    "toolId": "plan.delete",
    "title": "Delete Old Vacation Plan",
    "description": "Permanently deletes plan #12 and its 4 checklist milestones.",
    "impactSummary": "This will remove **Vacation 2025 (#12)** from your local device database.",
    "arguments": { "planId": 12 },
    "riskClassification": "DESTRUCTIVE_OR_SENSITIVE"
  }
  ```

---

#### Renderer 33: `continuationSuggestions[]` -> `AgentContinuationSuggestions`
- **Identity & Routing:**
  - Source field: `AgentStructuredResponse.continuationSuggestions` (alias `continuationChips`)
  - Composable: `AgentContinuationSuggestions` (`AgentResponseRenderer.kt:2816-2861`)
  - Test Tags: `"agent_continuation_suggestions"`, individual chip `"agent_continuation_chip_${chip.id}"`.
- **Data Contract (`AgentContinuationSuggestion` — `AgentModels.kt:1826-1831`):**
  - `id`: `String = "sug_..."`, `label`: `String`, `prompt`: `String`, `iconType`: `String? = null` (`"sparkle"` renders `AgentSparkleGlyph`; `"calendar"` renders `AgentGlyphType.TARGET`).
- **Interaction:**
  - Renders up to 5 horizontally scrollable rounded chips (`suggestions.take(5)`, `minHeight = 44.dp`, `RoundedCornerShape(22.dp)`, `Surface1` with `1.dp` `Surface3` border).
  - Tapping a chip populates the floating composer draft with `chip.prompt` and requests keyboard focus **without auto-submitting**.
- **JSON Example:**
  ```json
  "continuationSuggestions": [
    { "id": "sug_1", "label": "Save as a financial plan", "prompt": "Create a 12-month savings plan from this calculation.", "iconType": "sparkle" },
    { "id": "sug_2", "label": "Schedule monthly reminder", "prompt": "Add a recurring reminder on the 1st of every month for $600.", "iconType": "calendar" }
  ]
  ```

---

#### Renderer 34: Top-Level `isPartial` Banner (`AgentPartialResultCard`)
- **Identity & Routing:**
  - Triggered in `AgentStructuredResponseView` (`AgentResponseRenderer.kt:763-776`) when `response.isPartial == true` and `response.blocks` does not already contain an explicit `partial_result` or `warning` block.
  - Renders `AgentPartialResultCard` with `title = "Partial result"`, `message = response.effectivePartialReason ?: "Partial result shown — some steps could not be completed."`, `canRetry = true`, `retryLabel = "Retry"`.

---

#### Renderer 35: `AgentProgressTimeline` (`ActiveThinkingRow` & `CompletedThoughtSummaryRow`)
- **Identity & Routing:**
  - Source fields: `AgentRun.events: List<AgentEvent>`, `AgentRun.status`, `AgentMessage.completedSteps`, `AgentMessage.elapsedSeconds`.
  - Composable: `AgentProgressTimeline` (`AgentProgressTimeline.kt:74-143`)
  - Test Tags: `"agent_progress_timeline"`, `"agent_thinking_sparkle"`, `"agent_active_activity_label"`, `"agent_thought_summary_toggle"`, `"agent_thought_summary_label"`, `"agent_expanded_steps_list"`, `"agent_cancelled_status"`.
- **Behavior:**
  - While a run is active (`queued`, `running`, `in_progress`, `awaiting_tool_results`), displays a pulsing 4-point sparkle icon and horizontal shimmer sweep over the contextual step title formatted by `AgentActivityFormatter` (plus live streaming text delta via `AgentParagraphBlock(blockId = "streaming_delta")`).
  - Once completed, collapses into `"Thought for Ns ›"` (`14.sp Medium`, `AgentColors.Muted`); tapping expands the vertical list of completed step titles with green checkmarks (`AgentColors.Positive`).

---

## 6. Backend Compatibility Matrix & Gap Analysis

Because the backend repository lives in its own deployment (`https://dexcalculator-backend.vercel.app/`), this section compares the **actual Android source code** against the backend contract models, uploaded expansion specifications (`docs/agent_expansion/*`), and Batch 1 integration tests (`AgentBatch1SyncTest.kt`, `AgentIntegrationUnitTest.kt`, `AgentOutputExpansionStage1And2Test.kt`, `AgentRendererExpansionV2Test.kt`, `AgentStructuredRendererV1Test.kt`).

### 6.1 Block & Envelope Compatibility Matrix

| Renderer / Feature | Canonical Wire Type & Aliases Accepted by Android | Android Status | Offline / Online Requirement | Compatibility Notes & Backend Emit Rules |
| :--- | :--- | :---: | :---: | :--- |
| **Response Envelope (`AgentRun`)** | Flat `AgentRun` or `{ "ok": true, "run": { ... } }`; `structuredResponse` or `assistant`; `conversationId` or `threadId` | **Fully Implemented** | Online (or cached snapshot) | Android prefers `structuredResponse` over `assistant` and never renders both (`AgentRun.normalized()`). |
| **1. Heading** | `"heading"`, `"h"` | **Fully Implemented** | Works Offline | Accepts `text`, `title`, or `label` + `level` (`"1"\|"2"\|"3"`), `subtitle`, `body`. |
| **2. Paragraph** | `"paragraph"`, `"text"`, `"markdown"`, `"p"` | **Fully Implemented** | Works Offline | Accepts `text`, `markdown`, `body`, or `title` + `tone`. Supports inline `**bold**`, `*italic*`, `` `code` ``, `[label](https://...)`, and `\n\n` paragraph splitting. |
| **3. List** | `"list"` | **Fully Implemented** | Works Offline | Accepts `items: List<AgentListItem>` or `stringItems: List<String>` + `ordered: Boolean`. |
| **4. Table** | `"table"` | **Fully Implemented** | Works Offline | Accepts nested `table: { headers, rows, caption }` or top-level `headers`, `rows`, `caption`. |
| **5. Code** | `"code"` | **Fully Implemented** | Works Offline | Accepts nested `codeBlock: { code, language, title }` or top-level `code`/`content`/`text` + `language`. |
| **6. Citation** | `"citation"`, `"cite"` | **Fully Implemented** | Local render; browser intent for `https://` links | Non-HTTPS URLs are automatically downgraded to non-clickable plain labels. |
| **7. Metrics** | `"metrics"` | **Fully Implemented** | Works Offline | First item renders as inverted hero tile (`#F5F5F5` bg / `#0E0E0F` text). |
| **8. Chart (`line`, `bar`, `scatter`, `area`, `donut`)** | `"chart"` (`chartType`: `"line"`, `"bar"`, `"scatter"`, `"area"`, `"donut"`, `"pie"`) | **Fully Implemented** | Works Offline | **CRITICAL:** `points[].value` and `series[].values[]` **must** be numeric `Double` values, never formatted strings like `"$1,200"`. Android computes `High`, `Low`, `Average`, and `Change` locally. |
| **9. Diagram** | `"diagram"`, `"flow"`, `"canvas"`, `"architecture_diagram"` | **Fully Implemented** | Works Offline | Coordinates `(x, y)` are optional; Android runs automatic layered graph layout when `x` or `y` is `null`. |
| **10. Options** | `"options"`, `"opts"` | **Fully Implemented** | Local composer draft | Supports `select`: `"single"`, `"multi"`, `"rank"`. Tapping populates composer draft without auto-submitting. |
| **11. Draft** | `"draft"` | **Fully Implemented** | Local edit/copy/share | Supports `kind`: `"email"`, `"text"`, `"social"`, `"other"` with multiple `variants`. |
| **12. Checklist** | `"checklist"`, `"check"` | **Fully Implemented** | **Requires Local Tool** (`plan.toggle_checklist_item`) | Toggling an item executes `plan.toggle_checklist_item` against Room DB and updates UI state only on `result.isSuccess`. |
| **13. Recipe** | `"recipe"` | **Fully Implemented** | Local scaling + Android Clock Timer Intent | Scales `1..12` servings locally; per-step timer launches `AlarmClock.ACTION_SET_TIMER`. |
| **14. Map** | `"map"` | **Fully Implemented** | Local canvas + Google Maps `geo:` Intent | Supports `"markers"` and `"itinerary"` (`days[]`). |
| **15. Images** | `"images"`, `"imgs"` | **Fully Implemented** | Online `https://` fetch via Coil | Only loads `https://` URLs passing `isTrustedHttpsUrl`; non-HTTPS or null URLs render dark placeholder tiles. |
| **16. Sports** | `"sports"`, `"score"` | **Fully Implemented** | Works Offline | Shows honest provider-disconnected notice if `!providerConnected && !isSample && games.isEmpty()`. |
| **17. Election** | `"election"`, `"elect"` | **Fully Implemented** | Works Offline | Shows candidate progress bars + `source` and `asOf`. |
| **18. Connector** | `"connector"`, `"conn"` | **Fully Implemented** | Local navigation | Navigates to `calendar`, `plans`, or `history` for in-app connectors; marks external 3P connectors `"Unavailable"`. |
| **19. Interactive Calculator** | `"interactive_calculator"`, `"calc"`, `"calculator_widget"`, `"interactive_calc"` | **Fully Implemented** | Works Offline (11 local engines) | **CRITICAL:** Backend must emit one of the 11 allowlisted `calculatorId` values and allowlisted input `key` names (Section 5.3, Renderer 19). Unknown IDs or keys trigger the safe fallback notice. |
| **20. Website Artifact** | `"website"`, `"website_block"`, `"web_artifact"`, `"html_preview"` | **Fully Implemented** | Offline if `html` inline; **Online** if resolved via `artifactId` | Sandboxed WebView blocks all external network fetches (`STRICT_PREVIEW_CSP`). All styles/scripts/assets in generated HTML must be self-contained (`unsafe-inline` / `data:`). |
| **21. Download Artifact** | `"download"`, `"download_block"`, `"file_download"`, `"artifact_download"` | **Fully Implemented** | Offline if `content` inline; **Online** via `downloadUrl` / `/artifacts/resolve` | Saves to device `MediaStore.Downloads`. |
| **22. Bundle Artifact** | `"bundle"`, `"bundle_block"`, `"multi_file_bundle"`, `"project_bundle"` | **Fully Implemented** | **Online** via `/artifacts/resolve` & `/artifacts/resolve-file` | Sanitizes relative paths in file tree; supports per-file save and full ZIP download. |
| **23. Calculation Card** | `"calculation_card"`, `"calculation"` | **Fully Implemented** | Local tool / navigation on action tap | Accepts both `primaryValue` and `primaryResult`; accepts both `breakdown` and `breakdownRows`. |
| **24. Plan Preview Card** | `"plan_preview"`, `"plan_card"` | **Fully Implemented** | Local navigation (`plan_detail/{planId}`) | Accepts `planId` as `String` or numeric ID; `progressPercent` as `Double` (`0..100`). |
| **25. Schedule Preview Card** | `"schedule_preview"`, `"schedule_card"` | **Fully Implemented** | Local navigation (`schedule_detail/{compoundId}`) | Accepts single `schedule` object or `schedules` list. |
| **26. Document Summary** | `"document_summary"` | **Fully Implemented** | Works Offline | Renders `summary`, `keyFigures`, `dates`, `warnings`, `sourceReferences`. |
| **27. Copy Card** | `"copy_card"`, `"copy"` | **Fully Implemented** | Works Offline (Clipboard) | Accepts nested `copy: { label, text, contentType, message }` or `copyText`. |
| **28. Partial Result Card** | `"partial_result"`, `"warning"` | **Fully Implemented** | Online on `"Retry"` tap | Also rendered automatically at top-level when `response.isPartial == true`. |
| **29. Error Card** | `"error_card"`, `"error"` | **Fully Implemented** | Online on `"Retry"` tap / Local `"Open Settings"` | Codes containing `"AUTH"` or `"SESSION"` automatically surface `"Open Settings"`. |
| **30. Action Buttons** | `"action_buttons"` (or `block.actions[]`) | **Fully Implemented** | Local navigation / tool / clipboard / draft | Enforces finite 6-action allowlist (`open_plan`, `open_schedule`, `open_calculator`, `open_saved_calculation`, `copy_text`, `continue_prompt`). |
| **31. Unknown Block Fallback** | Any unknown `type` with `fallbackText` / `fallback_text` | **Fully Implemented** | Works Offline | Renders muted plain text; unknown blocks without `fallbackText` are silently skipped. |
| **32. Pending Approval Card** | Top-level `AgentRun.pendingApprovals[]` **ONLY** | **Fully Implemented** | **Requires Android Online + Local Tool Execution** | **CRITICAL:** Backend must emit approvals in `AgentRun.pendingApprovals[]`, **never** as `{ "type": "approval" }` inside `blocks[]` (Android explicitly ignores inline approval blocks). |
| **33. Continuation Suggestions** | Top-level `continuationSuggestions[]` or `continuationChips[]` | **Fully Implemented** | Local composer draft | Max 5 chips rendered; populates composer without auto-submitting. |

### 6.2 Identified Compatibility Gaps, Route & Skill Registrations, and Online Dependencies

1. **Inline Approval Block Prohibition (`AgentStage1And2Renderers.kt:124-127`)**:
   - Any block inside `structuredResponse.blocks[]` with `type` equal to `"approval"`, `"approval_card"`, or `"appr"` is intentionally dropped (`ResolvedAgentUiBlock.Ignored`). The backend **must** place approval requests in top-level `AgentRun.pendingApprovals[]`.
2. **Block-Level Markdown Must Use Structured Blocks (`AgentStage1And2Renderers.kt:288-407`)**:
   - `parseRichMarkdown` only parses inline constructs (`` `code` ``, `**bold**`, `*italic*`, `[label](https://...)`). If the backend emits raw Markdown tables (`| col |`), fenced code blocks (` ``` `), or `#` headings inside a `paragraph` block's `text`, those symbols will render literally. The backend prompt/normalizer must emit `heading`, `code`, `list`, and `table` blocks instead.
3. **Interactive Calculator Input Key Allowlist (`AgentV2CalculatorAndArtifactRenderers.kt:164-225`)**:
   - `AgentLocalCalculatorBridge` validates every input key against `ALLOWED_KEYS_BY_CALCULATOR[canonicalId]`. If the backend invents an arbitrary input key (e.g., `"monthlySavingsAmount"` instead of `"monthly"` or `"monthlyContribution"`), Android rejects the widget and renders the safe fallback card (`"Unsupported input key(s) ..."`). Backend skills for `interactive_calculator` must constrain emitted input keys to the exact allowlist documented in Renderer 19.
4. **Sandboxed Website Artifact Self-Containment (`AgentWebsitePreviewSheet.kt:126-127, 174-182`)**:
   - Because `IsolatedPreviewWebViewClient` and `STRICT_PREVIEW_CSP` block all external network requests (`https://cdn.jsdelivr.net`, Google Fonts CDN, external images/scripts/stylesheets), backend-generated `website` HTML artifacts must inline all CSS (`<style>`), JavaScript (`<script>`), and SVG/`data:` assets. External `<script src="https://...">` or `<link rel="stylesheet" href="https://...">` requests are blocked with HTTP 403 inside the preview WebView.
5. **Route & Calculator ID Registrations (`AgentLocalToolRegistry.kt:82-111`)**:
   - **Registered Calculators (11)**: `CURRENCY`, `SALARY`, `TAX`, `COMPOUND`, `MORTGAGE`, `LOAN`, `MARGIN`, `ROI`, `BREAKEVEN`, `DISCOUNT`, `PERCENTAGE`.
   - **Registered Navigation Routes (26)**: `home`, `calculate`, `plans`, `create_plan`, `calendar`, `my_calculations`, `history`, `more`, `learn`, `settings`, `widget_manager`, `help_center`, `feedback`, `calculator_request`, `calc_currency`, `calc_salary`, `calc_tax`, `calc_compound`, `calc_mortgage`, `calc_loan`, `calc_margin`, `calc_roi`, `calc_breakeven`, `calc_discount`, `calc_percentage`, `ai_agent` (plus parameterized detail routes `plan_detail/{planId}`, `schedule_detail/{compoundId}`, `saved_calculation_detail/{calculationId}`, `create_plan?calcId={calcId}`).
   - **Connector Route Mapping (`AgentStage1And2Renderers.kt:2324-2329`)**: `AgentConnectorCard` only maps in-app connectors matching `"calendar"`/`"schedule"` -> `calendar`, `"plan"` -> `plans`, and `"history"`/`"calc"` -> `history`.
6. **Features Requiring Android Online vs Local Execution**:
   - **Requires Backend Online Connectivity**:
     - Artifact URL refresh (`POST /api/v1/agent/artifacts/resolve`) and per-file source resolution (`POST /api/v1/agent/artifacts/resolve-file`) for `website`, `download`, and `bundle` blocks when inline `html`/`content` is omitted.
     - Remote image thumbnail loading (`https://` URLs via Coil) in `images` (`AgentImageGalleryCard`).
     - Submitting approval decisions (`POST /api/v1/agent/approve`), tool continuations (`POST /api/v1/agent/continue`), and run retries (`POST /api/v1/agent/start`).
   - **Requires Local Android Device Tool Execution / Intents**:
     - `checklist` item toggling (`plan.toggle_checklist_item` against Room DB).
     - `pendingApprovals[]` confirmation (executes allowlisted local tool via `AgentToolExecutor` before calling `/api/v1/agent/approve`).
     - `calculation_card`, `plan_preview`, `schedule_preview`, `action_buttons` navigation and local calculator opening (`app.open_calculator`, `NavRoutes.*`).
     - `recipe` timer chips (`AlarmClock.ACTION_SET_TIMER`), `map` external launch (`geo:` URI intent), `draft` email/share (`Intent.ACTION_SENDTO` / `Intent.ACTION_SEND`), `citation` source links (`Intent.ACTION_VIEW`), and `download`/`bundle`/`website` saving to `MediaStore.Downloads`.
