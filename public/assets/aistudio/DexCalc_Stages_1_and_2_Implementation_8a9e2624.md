# DexCalc AI Output Expansion — AI Studio Scope

**Implementation scope: Stages 1 and 2 only. Do not implement Stages 3 or 4 in this task.**

Use the Agent Block Spec as a block-catalogue and behaviour reference, while following DexCalc-specific compatibility and UI-protection rules in this document.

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

## Scope boundary

- Implement Stage 1 first and verify it before beginning Stage 2.
- Implement Stage 2 only after Stage 1 is stable.
- Do not implement HTML preview, website preview, downloadable artifacts, or other Stage 3 work.
- Do not perform Stage 4 release/regression work as a separate feature batch; run the tests and checks required by Stages 1 and 2 only.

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
