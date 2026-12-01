# DexCalc AI Output Expansion — Implementation Plan

### **Four-Stage Implementation Plan**

**Purpose:** Expand DexCalc from a text/calculation assistant into a natural, multi-output assistant that can explain, visualise, interact, generate code, create files and preview websites.

**Implementation approach:** Send one stage prompt to AI Studio at a time. Do not submit all stages in one huge request. Finish and verify each stage before moving to the next.

## Product decisions

### 1. Conversation first, components when useful

DexCalc should feel like a capable general-purpose AI assistant. Normal conversation is the default. Most replies should be prose. A response may contain headings, paragraphs, lists and a useful card together, but cards are not mandatory. Do not force a fixed block sequence, canned opening, repeated summary, checklist, plan or follow-up chips into ordinary conversation. Use a rich component when it adds real clarity, visual value or interaction.

### 2. Locked production UI

The composer/typing bar, attachment controls, exact existing sync/star icon, its artwork, position, size, colour, animation and timing, and surrounding navigation are protected. This project extends the assistant response-content layer. It does not redesign the chat shell.

### 3. Inter typography

The Agent Lab HTML uses **Inter** at weights 400, 500, 600 and 700. Use that exact family for assistant response text, headings, labels, values, cards, tables and response controls. Prefer bundled local font resources. Do not depend on a runtime network font fetch. Keep code samples monospace. The locked composer is not to be restyled in the foundation stage.

### 4. Agent Lab visual direction

Apply the prototype's content-area language without replacing the app shell: deep charcoal surfaces, clear off-white text, muted secondary text, restrained separators, large rounded cards and a restrained green success/accent. Prototype reference tokens:

- Background #0E0E0F

- Card surface #1B1B1D

- Inner surface #262628

- Elevated surface #2E2E31

- Primary text #F5F5F5

- Muted text #8E8E93

- Green accent #22E07A

- Warning #F5B94A

- Error #FF6B6B

These are response-renderer reference tokens, not permission to recolour unrelated app screens or the locked composer.

### 5. Preserve existing backend compatibility

The current DexCalc backend branch uses response schema v1.0 and strict JSON Structured Outputs. Android must keep v1.0 compatibility until the backend's expanded schema and model instructions are updated together. The current backend's supported list does not yet include the new HTML preview and file artifact types. Do not fake those capabilities on the Android side.

### 6. Flexible output, not arbitrary execution

The assistant should be free to explain, draft and generate code including HTML/CSS/JavaScript when asked. Generated code may be displayed, copied, saved and previewed. The restriction is on execution: generated HTML must run only in a dedicated isolated preview, never in the native chat view or with unrestricted access to Android.

## Suggested delivery sequence

| Stage | Scope | Why it is grouped this way |
| --- | --- | --- |
| 1 | Protected foundation, Inter, natural conversation, rich text, code and core data visualisations | These are the shared response-rendering primitives and should be built and tested together |
| 2 | Interactive and rich native cards | These build on the renderer foundation and add state, selection and trusted actions |
| 3 | HTML, widgets, files and website preview | This is a separate higher-risk feature requiring backend artifacts and an isolated WebView |
| 4 | Integration and regression verification | Verifies the completed system without adding new scope |

## Stage 1 — Foundation, natural conversation and core rich-content rendering

**Goal:** Establish the protected response-rendering foundation and implement the core non-executable rich-content renderers in one pass. The assistant should feel natural first, while being able to present structured content, code and visual explanations when useful.

You are working on the existing DexCalc Android app built with Kotlin and Jetpack Compose. Implement ONLY Stage 1 of the DexCalc AI Output Expansion: the protected response foundation, Inter typography, natural conversation behaviour, and core rich-content renderers.

### Primary Goal

Improve the assistant response-content layer while preserving the existing production chat shell exactly. This is not a redesign of the AI screen.

### Locked Ui — Do Not Change

- The existing typing/composer bar: its position, dimensions, shape, padding, controls, attachment menu, input behaviour, send behaviour, keyboard handling and animations.

- The exact existing sync/star icon: do not replace its artwork, redraw it, change its position, size, colour, animation, timing, visibility rules or surrounding layout.

- Existing conversation navigation, top-level screen structure, history/new-chat controls and surrounding app navigation.

- Do not create a second chat screen or duplicate composer.

Before editing, locate these exact elements in the current source and record their files/components. Capture a baseline screenshot if the build tooling supports it.

### Typography — Required

The Agent Lab reference HTML uses the Inter font family, weights 400, 500, 600 and 700. Use Inter as the exact typeface for assistant response content:

- assistant body text and paragraphs;

- headings and subtitles;

- list text, table text and captions;

- card titles, labels, values and descriptive text;

- option labels and other response-content controls.

Use the same Inter family throughout the response content, with a consistent hierarchy of weights and sizes. Do not substitute Roboto or a visually similar font.

Prefer a bundled/local font resource so response typography does not depend on a network request at runtime. Reuse existing Inter resources if present; otherwise add the needed Inter font resources to the project through its normal asset process. Do not alter the locked composer typography or its dimensions.

Code blocks may use a monospace typeface because code readability requires it; all surrounding interface text remains Inter.

### Conversation Style — Important

The assistant must feel like a capable general-purpose AI assistant, not a form generator.

- Natural prose is the default.

- Short greetings and simple questions should usually render as one normal text response.

- Explanations may flow through multiple paragraphs, with headings or lists only when they genuinely help.

- Do not force a heading, summary card, metrics card, checklist, plan, table or continuation chips into every answer.

- Do not force a fixed order such as heading → metrics → chart → list → actions.

- A card should clarify, organise or make an actual object interactive. It must add value beyond repeating the surrounding prose.

- It is fine to mix paragraphs with one or two useful cards in a longer answer. The prose should introduce, explain or conclude around those cards naturally.

- Do not repeat the same content in a paragraph and in a card.

- Follow-up suggestions are optional. Show none when they are not useful; otherwise show a small number of relevant suggestions.

- Do not make replies artificially short. Give useful detail when the question deserves it, but avoid repetitive introductions and filler.

### Core Renderers In Scope

Implement and verify the core response-content renderers:

1. Rich text / Markdown, including safe emphasis and inline code.

2. Headings and paragraphs with distinct paragraph spacing and readable line height.

3. Ordered and unordered lists.

4. Tables, including narrow-screen handling (horizontal scrolling within the table container when needed).

5. Code blocks with language labels and a working Copy action.

6. Citation/source lines with source labels and a validated open action where the app already has a trusted URL/action contract.

7. Metrics / key-value data presentations.

8. Charts: line, bar and scatter at minimum, reusing existing chart libraries/components where practical.

9. Diagrams / process flows where structured diagram data is available.

### Rendering Guidance

- Use Inter for all text, labels, captions and values. Use monospace only inside code blocks.

- Match the Agent Lab content style: dark neutral surfaces, clear contrast, rounded cards, restrained separators, compact labels and a restrained green success/highlight accent. Keep these tokens scoped to response content; do not recolour or redesign the locked chat shell.

- Use cards for metrics, charts or diagrams when the visual itself adds value. Do not place every paragraph inside a card.

- The model may interleave prose and visuals in whatever order best explains the answer. Do not impose one universal sequence.

- Add a short natural-language chart takeaway only when it improves interpretation and is not already explained in nearby prose.

- Tables must remain readable on narrow phones. Keep sensible column sizing and permit horizontal scrolling inside the table container when necessary.

- Code must be displayed as safely escaped text and never executed by the code-block renderer.

- Copy must copy the exact visible code/content and show genuine success/failure feedback.

- Citations must preserve their source title/label and use only a validated open action. Never turn an arbitrary model string into an unrestricted navigation command.

- Diagrams must be rendered from structured, validated diagram data. Do not execute arbitrary scripts or treat untrusted SVG/HTML as native UI.

### Data Integrity And Compatibility

- Do not invent chart values, metrics, source URLs or citation claims.

- Distinguish illustrative/sample values from real values wherever fixtures are used.

- Preserve numeric chart data as numbers in the model layer; format display labels only in the UI.

- The current DexCalc backend response contract is v1.0. Preserve its existing behaviour and field naming (camelCase). Do not change the backend endpoint or require a new schema version in this stage.

- Implement renderers against fields and block types that the current v1.0 contract actually supplies. For types not currently emitted by v1.0 (for example, dedicated code, citation or diagram blocks), keep the renderer/model extensible and use clearly labelled local test fixtures only; do not invent live API fields or claim the backend emits them.

- If a requested renderer cannot yet be connected to a real v1.0 payload, record the exact backend contract dependency in the completion report.

- For missing or malformed optional fields, degrade gracefully rather than crashing.

### Implementation

1. Inspect the existing message model, API adapter and Compose response renderer before changing code.

2. Keep all existing schema v1.0 responses working.

3. Establish a clear renderer registry or sealed-type mapping so a block type maps to one renderer. Keep message ordering and stable block IDs.

4. Render normal assistant prose naturally with Inter, distinct paragraphs and sensible line spacing. Do not wrap every paragraph in a card.

5. Add graceful unknown-block handling: use its fallback text if present; otherwise skip only that unknown block without crashing or breaking the rest of the message.

6. Make tables, charts, diagrams and code blocks handle long content, empty values and narrow phone widths.

7. Preserve accessibility: selectable text where appropriate, content descriptions for controls, and touch targets appropriate for mobile.

8. Avoid broad refactors. Make the smallest targeted changes in the existing architecture.

### Do Not

- Do not build HTML preview, downloadable artifact or website functionality in this stage.

- Do not change the backend endpoint or schema contract.

- Do not fabricate actions, citations, chart values or sample production data.

- Do not execute generated JavaScript, HTML or other code in the native response renderer.

- Do not rewrite unrelated app screens.

### Acceptance Checks

- Existing v1.0 assistant responses render correctly and remain backward compatible.

- Simple conversational answers appear as natural prose, not a stack of cards.

- Multi-paragraph answers preserve paragraph spacing and readable hierarchy.

- Inter is used throughout response text; code uses monospace.

- Lists, tables, code display/copy, citations where supported, metrics, charts and diagrams render and handle malformed/empty data gracefully.

- Copy performs the real clipboard action.

- The composer, attachment controls and exact sync/star indicator match the baseline screenshot and behaviour.

- The app compiles and relevant tests pass.

At the end, report the exact files changed, the tests/build commands run and their results, which renderer types are connected to real v1.0 payloads versus local fixtures, and anything you could not verify. Do not claim success for checks that were not run.

## Stage 2 — Interactive and rich native cards

**Goal:** Add useful native interactions and content cards while ensuring the user experience remains conversational and real actions are not simulated.

Implement ONLY Stage 2 of the DexCalc AI Output Expansion. Build on the completed Stage 1 foundation and core renderer conventions.

### Renderers In Scope

- Options card: single-select, multi-select and ranking modes.

- Draft card: email, message and social-post drafts, with copy and edit affordances.

- Checklist card.

- Recipe card with scalable servings and per-step timers.

- Map/place card and itinerary presentation.

- Image gallery.

- Sports/results card.

- Election/results card, where a verified data source exists.

- Connector recommendation card.

- Existing DexCalc plan, schedule, approval, partial-result and error renderers: refine their presentation only where needed to match the Agent Lab content style.

### General Experience

- Keep natural conversation as the default. A card supplements a response; it should not replace every explanation with a card.

- An options card should ask one clear question, offer useful choices and allow the user to change a selection before submitting.

- A draft card should display the draft once. Copy/edit actions must operate on the actual draft text.

- Checklist state must reflect the persisted or returned state. Do not locally claim an item was saved before the action succeeds.

- Recipe serving adjustments must update ingredient quantities consistently. Timer actions must use a real Android timer capability if one exists; otherwise clearly state that the timer action is not available rather than faking success.

- Map/place content must use actual coordinates/place identifiers from a trusted source. Do not display fabricated nearby businesses or routes.

- Sports and election results must come from a real, current data source. If no provider is connected, explain that the live result is unavailable; do not display sample figures as live.

- Image galleries must load actual image assets and handle loading/failure states.

- Connector cards must reflect integrations the app can actually connect to. Do not show a fake Connect/Use success.

- Approval cards must be built from the trusted top-level pending approval/run state. Never accept an approval ID invented inside model-generated block JSON. Preserve the existing approval endpoint and risk flow.

- Partial-result and error cards must report what genuinely happened, what succeeded, what failed and what can be retried. Never claim a failed operation succeeded.

### Design

Use the response-content Inter typography and Agent Lab card language. Make controls comfortable to tap. Keep the card hierarchy restrained; not every output needs a hero container.

Keep existing API compatibility. If a capability needs a backend provider or API field that does not exist, document the dependency instead of building a fake production implementation.

### Protected Areas

Do not modify the composer/typing bar, plus attachment control, sync/star indicator, its animation or the surrounding chat navigation.

### Acceptance

Each interaction works end-to-end or is honestly marked unavailable. Add tests for selection changes, copy, persisted checklist state, error/retry states and trusted approval handling. Confirm no sample map/sports/election data appears as real user data. Report files changed and exact test/build results.

## Stage 3 — HTML, CSS, JavaScript, interactive widgets and downloadable artifacts

**Goal:** Unlock website/code generation and preview while keeping generated web content isolated from native app privileges.

Implement ONLY Stage 3 of the DexCalc AI Output Expansion: generated code, HTML previews, interactive widgets and downloadable files.

### Product Requirement

The assistant must be allowed to create HTML, CSS and JavaScript when the user asks for a website, landing page, web component, custom widget or code artifact. Do not refuse those requests merely because they require HTML. The previous blanket prohibition must be removed from the model/backend instructions as part of the coordinated backend contract update.

### Output Types

- Code block: displays code as text with language, filename where appropriate, Copy and Download.

- File card: represents an actual generated file, with filename, format/MIME type, size when known and a working download action.

- HTML preview: represents an actual generated HTML artifact or project bundle.

- Interactive widget: represents a deliberately interactive, self-contained HTML widget rendered in an isolated environment.

- Hosted page card: only when the page has genuinely been deployed and a real hosted URL is available. A local preview is not a published website.

### Website Generation Behaviour

When a user asks for a business landing page or website:

1. Generate a complete responsive website, not just a short decorative snippet.

2. Include the required HTML, CSS and JavaScript, with sensible responsive behaviour and functional page navigation/interactions appropriate to the brief.

3. For a simple self-contained page, create an HTML artifact.

4. For a multi-file site, create a project bundle containing index.html, CSS, JavaScript and required assets, then provide a ZIP download.

5. Show an artifact card in the conversation with Preview and Download actions.

6. Do not claim a website is published unless a real deployment has completed and a real URL is returned.

### In-App Preview Experience

- Open the preview in a dedicated pull-up/bottom sheet occupying approximately 90% of the available screen height.

- Preserve the existing chat screen and composer underneath; the preview is a separate temporary surface.

- Provide Close and Refresh controls, and Download HTML or Download ZIP where applicable.

- Render the actual generated page, not a screenshot or a static mockup.

- Support normal scrolling and interactions inside the generated page.

- Handle loading, preview failure, expired artifact and download failure states.

### Security Architecture

Generated web content must never execute in the native chat message tree.

Use an isolated WebView or equivalent web runtime dedicated to generated content.

- Do not expose an Android JavaScript interface/bridge to generated pages.

- Do not grant access to local files, contacts, camera, microphone, location or other device data.

- Block external network requests by default unless the product explicitly supports a controlled allowlist for a specific use case.

- Validate navigation and open approved external links outside the preview.

- Do not use arbitrary file:// access. Use a safe local asset-loading mechanism supported by the app's Android version.

- Keep cookies/storage isolated or disabled for generated previews. Do not share authenticated app session data with generated HTML.

- Treat artifact contents as untrusted even when generated by the model.

- Native actions must remain outside the WebView and use existing Android/backend permission and approval paths.

### Backend Dependency — Do Not Fake

The current DexCalc backend response schema is v1.0 and does not yet define HTML preview, file artifact or interactive-widget blocks. Coordinate the required schema/system-prompt/API changes with the backend owner before enabling live emission.

Do not invent undocumented production endpoints, hard-code fake artifact IDs, or show download buttons that only display a toast. Define a typed repository/service interface and wire it only to verified backend routes. Document any API routes or response fields that still need to be implemented server-side.

Artifact records must have real ownership, an actual stored file/bundle, a real size/MIME type and a valid download/preview path. Preview and download must resolve by a trusted artifact identifier, not an arbitrary URL supplied by the model.

### Protected Areas

Do not change the composer, attachment controls, exact sync/star icon, its animation/timing, or the surrounding chat layout. Do not open the preview by replacing the conversation screen.

### Acceptance

- A user can ask for a business landing page without the assistant refusing because it contains HTML.

- The generated page can be previewed interactively in the dedicated ~90% sheet.

- The user can download the actual HTML or ZIP bundle and inspect the files.

- The preview cannot access Android app privileges or private user data.

- Expired/missing artifacts fail gracefully.

- No false claim of deployment or download success.

- Existing chat screen and protected controls remain unchanged.

Report exact files changed, security decisions, backend dependencies, tests and build results.

## Stage 4 — Integration, regression and release verification

**Goal:** Verify the complete experience, with special attention to locked UI fidelity and real—not simulated—capabilities.

Perform ONLY Stage 4: integration and regression verification of the completed DexCalc AI Output Expansion. Do not use this stage as an excuse for a broad redesign or refactor.

### Protected-Ui Regression

Compare the current app against the pre-implementation baseline:

- Composer/typing bar geometry, position, shape, padding and controls.

- Plus/attachment menu and behaviour.

- Exact sync/star icon artwork, location, size, colour, animation and timing.

- Keyboard opening, focus, send and input transitions.

Any difference in these protected areas is a regression and must be corrected without redesigning them.

### Typography

Verify Inter is used for assistant response text, headings, labels, cards, tables and controls. Verify weights 400/500/600/700 are available. Confirm code blocks use monospace. Do not rely on a network font download at runtime.

### Conversation Quality

Test:

- Simple greeting: one natural text response, no forced card.

- Short factual question: concise prose, no unnecessary headings.

- Explanation: natural paragraphs, optional useful list.

- Detailed comparison: prose plus a table where useful.

- Calculation: explanation plus a result/metric/chart only where valuable.

- Informal conversation: no templated heading/summary/card structure.

- Complex deliverable: natural introduction and conclusion with appropriate artifact/cards.

Verify the response does not duplicate the same content in both prose and cards.

### Renderer Coverage

Test every block type, mixed block ordering, empty/malformed optional fields, unknown block fallback, long content, narrow phones, scrolling, dark surfaces, accessibility and touch targets.

### Html And Artifacts

Test simple HTML page, multi-file ZIP site, CSS/JavaScript assets, preview open/close/refresh, internal links, file downloads, expired/missing artifact, failure states and network-denial behaviour. Confirm the generated page cannot access Android bridges, files, tokens or app data.

### Trust And Real-World Data

Confirm approval cards only originate from trusted backend run state. Confirm live maps, sports, election results and images are backed by actual providers. Mark unavailable capabilities honestly. Search for placeholder handlers, hard-coded sample data and buttons that only show success toasts.

### Build And Tests

Run the project's available unit tests, UI tests, lint and debug build. Do not claim tests passed unless they were run. Fix regressions introduced by this work and rerun the affected checks.

### Final Report

Provide:

1. Files changed.

2. Build/test commands and real results.

3. Screenshot comparison results for protected UI.

4. Renderer coverage and any remaining limitations.

5. Backend/API work still outstanding.

6. Confirmation that the existing composer and exact sync/star indicator were not changed.

## Important implementation notes

- The Agent Block Spec is a behaviour and block-catalogue reference. Preserve its useful ideas: ordered typed blocks, per-block fallback text, mobile-first rendering, real source data, and approvals before real data/device changes.

- Do not copy its snake_case field names blindly into DexCalc. Keep the current API's camelCase convention unless the shared v1.1 contract explicitly says otherwise.

- Do not expose private model reasoning. A progress/status line may describe observable work such as reading a file, generating a website or preparing a download.

- Do not show sample maps, scores, election data, connectors, files or device actions as if they were real.

- Every stage must report exact files changed and tests actually run. No false claims about successful builds, downloads, previews or deployments.

## Source references

- User-provided Agent Lab.html: visual prototype and example renderer interactions.

- User-provided Agent Block Spec.docx: block catalogue, field guidance, response ordering suggestions, fallback behaviour and renderer checklist.

- Existing DexCalc backend branch: backend/agent-reliability-response-contract-v1, response contract v1.0. The current supported block types and strict schema must be expanded server-side before the new live block types can be emitted.
