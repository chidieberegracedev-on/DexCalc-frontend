# DexCalc AI — Android Agent Screen Reproduction Specification
**Design reference:** `DexCalc AI – Full App Mockup (1).html`  
**Interaction reference:** `screen-20261117-150003.mp4`  
**Current Android screen to replace:** `screenshot_1 (22).png`  
**Purpose:** Give Google AI Studio a precise implementation brief for reproducing the supplied agent experience in the existing DexCalc Android application.

---

## 1. Non-negotiable design direction

The uploaded HTML and its screen recording are the visual and interaction source of truth for the DexCalc AI screen.

Rebuild the experience in native Android UI using the app's existing Jetpack Compose architecture. Do not build a WebView, do not embed the HTML, and do not create a second independent agent implementation.

The current Android implementation shown in `screenshot_1 (22).png` is rejected as a design. In particular:

- Remove the email/password sign-in form from the AI screen.
- Remove the Create Account and Use JWT Token controls from the AI screen.
- Remove the large “Connected” status pill and oversized “DexCalc AI” title from the top area.
- Remove the large explanatory marketing heading and stacked chunky suggestion cards.
- Do not present authentication, account creation, or backend configuration as part of the assistant conversation UI.
- Do not turn the agent into a chatbot made only of plain text bubbles.

The desired experience is a **dedicated full-screen AI workspace**. It should feel quiet, focused, spacious and intelligent. The home/empty state is intentionally minimal. Rich UI appears only when the assistant has useful information or an action to show.

This is a UI and UX implementation task. Preserve the already-built production API integration, Supabase session provider, OpenAI backend, local Android tool registry, agent coordinator, approval flow, Room repositories, calculator engines, calendar, reminders, notifications and widgets.

Do not rewrite or replace those systems.

## 2. Design source values — lock these tokens

The uploaded HTML defines the following dark palette. Match these values as closely as Android rendering permits.

| Token | Exact reference value | Usage |
|---|---:|---|
| `agentBackground` | `#0E0E0F` | Full-screen screen background |
| `agentSurface1` | `#1B1B1D` | Cards, user messages, history rows |
| `agentSurface2` | `#262628` | Secondary surfaces, inner panels, message attachments |
| `agentSurface3` | `#2E2E31` | Composer controls, chips, neutral buttons |
| `agentText` | `#F5F5F5` | Main text and high-emphasis values |
| `agentMuted` | `#8E8E93` | Secondary labels, hints, subdued icons |
| `agentPositive` | `#22E07A` | Positive values, completed tasks, confirmation |
| `agentWarning` | `#F5B94A` | Partial-result and caution states |
| `agentError` | `#FF6B6B` | Errors and failed operations |

Do not reintroduce the old purple-heavy agent UI. Purple is not the dominant accent in this reference. Use the green, amber and red semantic colors above only when their meanings apply.

### Typography

The HTML reference uses **Inter**, weights 400, 500, 600 and 700.

Use the existing Inter font resources if they are already part of the Android project. Otherwise use the established DexCalc sans-serif font family or add a properly licensed Inter font resource. Do not introduce a decorative typeface.

Reference hierarchy:

- Empty-state title: 28sp, weight 700, slightly tight letter spacing.
- Block headings: 20sp, weight 700.
- Body: 15sp, regular, approximately 1.55 line height.
- Composer text: 16sp.
- Card labels: 13sp, weight 500, muted.
- Table text: 14sp.
- Small metadata: 12–13sp.
- Metric values: 20sp, weight 700.
- Primary calculation result: use strong emphasis, generally 22sp or larger where the block requires it.

Use normal Android text scaling and avoid truncating important financial values. Support accessibility font scaling without horizontal overflow.

### Shape, spacing and effects

Use these reference dimensions as the starting point. Convert to density-independent Android dimensions rather than copying CSS pixels blindly.

| Element | Reference |
|---|---:|
| Main content horizontal inset | 20dp |
| Top icon-button size | 44dp |
| Top icon-button corner radius | 22dp |
| General card radius | 28dp |
| Metric card radius | 22dp |
| User message padding | 12dp vertical / 18dp horizontal |
| User message radius | 24dp, with 8dp lower-leading corner |
| Standard pill radius | 20dp |
| Small attachment chip height | 34dp |
| Composer control diameter | 44dp |
| Composer panel radius | 32dp |
| Main vertical content gap | 12–14dp |

Use filled tonal surfaces instead of visible borders. The only exceptions are restrained semantic warnings/errors and the very subtle translucent border around the floating composer.

### Motion

Keep animation quiet and purposeful:

- New content block: fade in with a small upward movement (about 10dp, around 300–500ms).
- Thinking sparkle: gentle pulse, approximately 1.4 seconds.
- Thinking text: subtle shimmer, approximately 1.5 seconds.
- Chart line: draw in once when the chart becomes visible, approximately 1.4 seconds.
- History: slide in from the right and slide out to the right, around 250–350ms.
- Buttons/chips: subtle press feedback, never exaggerated bounce.
- Respect Android's reduced-motion/animator-duration accessibility settings.

Do not animate every card continuously. Do not use a loading skeleton if an unobtrusive activity line is sufficient.

---

## 3. Screen structure

### 3.1 Full-screen destination, not a modal sheet

Open the agent as a full-screen destination that occupies the available app window. It must not be a half-height ModalBottomSheet or a small card floating over Home.

The agent has its own scrollable conversation surface. The floating composer stays pinned at the bottom. Conversation content scrolls behind/under the composer, with enough bottom inset so the last result is not obscured.

Respect Android status-bar and navigation-bar insets. The browser toolbar visible in the screen recording belongs to the browser used to view the HTML and must **not** be reproduced in the Android app.

There is no DexCalc bottom navigation bar inside the agent screen.

### 3.2 Top bar

A quiet, fixed top row:

- Left: circular back button, 44dp, filled `agentSurface1`, containing a left-chevron icon.
- Right: two circular buttons:
  - History: history/clock-arrow icon.
  - New chat: compose/new-message icon.
- Each button is 44dp and uses the same quiet filled surface.
- No large title.
- No DexCalc logo.
- No Connected/Offline pill in the top bar.
- No account/sign-in controls.

Actions:
- Back returns to the previous DexCalc destination.
- History opens the full-screen History page.
- New chat starts a new conversation after preserving the current conversation in history. If a run is active, ask before discarding/cancelling it; never silently erase a pending action.

### 3.3 Conversation scroll surface

The scroll surface fills the screen between the top controls and the bottom composer.

- Main horizontal inset: 20dp.
- Top content inset: approximately 92dp plus status-bar safe inset.
- Bottom content inset: sufficient for the full composer and suggestions (approximately 170dp plus system navigation inset; calculate dynamically for keyboard and attachment rows).
- Vertical gap between major blocks: approximately 12–14dp.
- Hide the scroll bar.
- Automatically scroll to newly appended content only when the user is already near the bottom. If the user scrolls upward to read earlier content, do not keep dragging them to the bottom.

Use a `LazyColumn` or equivalent Compose-native scroll structure. Keep stable IDs for messages and response blocks.

---

## 4. Empty state — initial agent screen

The empty state is intentionally sparse and centered.

### Visual content

1. A 64dp circular mark on `agentSurface1`.
2. A small, solid, four-point sparkle glyph centered inside it. It is the same simple sparkle concept shown in the HTML, not a multicolored logo.
3. Main heading, centered:
   - `What should we`
   - `work on?`
4. Heading style: 28sp, bold, `agentText`, tight line spacing.
5. No subtitle, marketing paragraph, connection badge, login form or oversized explanatory card.

The empty-state group should sit around the vertical center of the free conversation area, with the visual breathing room shown in the recording.

### Three suggestion rows

Place exactly three simple text-first suggestion rows immediately above the composer:

1. Trend/line icon — **Project my savings**
2. Target icon — **Set up a savings goal**
3. Document icon — **Break down a document**

Each row:
- Approximately 50dp high.
- Icon is small (about 16dp), muted.
- Text is about 16sp, medium weight, light grey.
- No enclosing card, no border, no colored badge, no separate arrow button.
- Rows are vertically stacked with only a small gap.
- On tap, submit the corresponding prompt as a real new agent request.

The suggestions disappear once the first user message is sent. They return when the user starts a genuinely new conversation with no messages.

Do not hard-code the suggestions as fake response data. They are prompt starters only.

---

## 5. Floating composer — primary interaction component

The composer is fixed to the bottom of the screen and floats above the conversation.

### Outer panel

- Horizontal margin: approximately 14dp.
- Bottom margin: system navigation inset + approximately 14dp.
- Background: translucent `agentSurface2` (reference CSS: `rgba(32,32,35,.78)`).
- Apply a tasteful background blur (reference: 24px) and slight saturation if supported.
- Very subtle white border (around 7% opacity).
- Radius: 32dp.
- Shadow: broad and soft, not a hard outline.
- Padding: 8dp.

On Android versions where real blur is not supported or performant, use a solid/translucent surface fallback. Do not make the composer unreadable or depend on blur for contrast.

### Composer row

Left to right:

1. **Add button** — 44dp circle, `agentSurface3`, plus icon.
2. Single-line/expanding text input — placeholder `Ask DexCalc AI`, transparent background, no outline, 16sp.
3. **Voice/send button** — 44dp circle.
   - When there is no text and no attachment, show the microphone icon on `agentSurface3`.
   - When text or attachment is present, show an upward/send arrow in an `agentText` background with dark foreground.
   - Pressing send submits the user's message.
   - Pressing microphone must invoke a real Android voice-input capability if one exists; do not leave the button inert. If voice capture is not yet supported, provide a clear non-disruptive unavailable message rather than pretending to record.

Keyboard behavior:
- Enter/IME Send submits.
- Multiline typing must remain possible if the current composer design supports it.
- Keep the composer above the keyboard and resize/scroll content correctly.
- Clear the text only after the send request has been accepted by the UI layer. Do not lose draft text on network failure.

### Attachment strip

If files are selected, show attachment chips inside the top part of the composer panel, above the text row.

Each chip:
- Height approximately 34dp.
- `agentSurface3` fill.
- Rounded pill.
- File-type icon, filename (ellipsize only if necessary), and a small remove `X`.
- Multiple attachments can wrap or horizontally scroll without pushing the composer beyond the screen.

When the message is sent, show the same attachment chips in the user's message bubble.

### Add menu

The plus button opens a compact popup menu immediately above/near the composer:

- Width approximately 230dp.
- Background: translucent `agentSurface2` with blur if supported.
- Radius: 26dp.
- Padding: 8dp.
- Three rows, each about 48dp high:
  - Photos
  - Camera
  - Files
- Icons are muted and approximately 20dp.
- Press feedback uses `agentSurface3`.

Implement actual Android pickers:
- Photos: Android Photo Picker or the app's existing image picker.
- Camera: existing camera/FileProvider flow, with correct URI permissions.
- Files: Storage Access Framework / `OpenDocument`.
- Retain URI permissions where needed.
- Track MIME type, filename, size and URI safely.
- Allow removing attachments before sending.

The HTML uses illustrative filenames such as `receipt_oct.jpg` and `invoice_oct.pdf`. Never hard-code those examples as actual attachments.

**Attachment processing is a real capability requirement:** inspect the current Vercel API and Android upload implementation. If the existing backend does not yet accept file bytes or a secure file reference, do not pretend that the model has read the document. Implement the correct authenticated upload/reference path or show a precise unsupported/failed-attachment state. Never send a fake filename as proof that a document was analyzed.

---

## 6. User message bubble

User messages appear aligned to the right.

Reference:
- Maximum width approximately 84% of the available content width.
- Background `agentSurface2` (`#262628`).
- Padding: 12dp vertical, 18dp horizontal.
- Corners: approximately 24dp, with the lower-leading corner reduced to 8dp.
- Text 15sp, line height about 1.45.
- No avatar.
- No timestamp clutter inside every bubble.
- Attachments appear as compact chips beneath the user's text, within the same bubble.

Use the actual user-entered message and actual selected attachments.

---

## 7. Live activity / thinking indicator

The reference uses one quiet line, not a large progress card.

### While working

Display a single line:
- Small sparkle glyph (about 16dp) with gentle pulse.
- One line of grey text with a shimmer highlight.
- Example statuses from the design:
  - `Reading your latest Salary result…`
  - `Choosing Compound Interest…`
  - `Running 120 monthly periods…`
  - `Building the projection…`
  - `Reading invoice_oct.pdf…`
  - `Extracting line items…`
  - `Checking the totals…`

**Important implementation rule:** these are examples of the visual treatment, not strings to cycle through as fake progress. Populate the line from actual backend events, known tool execution phases and genuine local execution state. If there is no detailed event, use an honest generic status such as `Working on that…`.

Do not expose hidden chain-of-thought or private model reasoning. Show only user-safe operational events: skill/tool started, local action, tool completed, waiting for approval, and completion.

### After completion

Replace the animated line with a quiet row:

`Thought for 5s  ›`

- 14sp, muted.
- Small chevron.
- Tapping expands/collapses a concise activity summary.
- The expanded list shows only actual user-safe steps, for example:
  - Reading selected invoice
  - Extracting line items
  - Checking totals
- Completed steps use small green checkmarks.
- Do not invent steps or reveal hidden reasoning.

Use the actual elapsed duration, not a scripted duration.

---

## 8. Assistant response blocks — native rich UI system

The central value of this design is that the agent can compose an answer from multiple native components rather than one long text bubble.

Render the structured response blocks returned by the real backend. Do not hard-code example amounts or scripted responses from the HTML.

Use a vertical sequence of compact, animated blocks. Preserve stable block IDs. Match the HTML's visual appearance and component density.

### 8.1 Heading and narrative text

- Heading: 20sp bold.
- Supporting text: 15sp, `agentText`, line height approximately 1.55.
- Bold selected key figures within body text where the response data explicitly supports it.
- Keep paragraphs readable and avoid dense walls of text.

### 8.2 Metrics row

Use a horizontally arranged metric group with three columns when space allows.

- Grid ratio reference: `1.3fr 1fr 1fr`.
- Each tile has `agentSurface1`, radius 22dp, padding 14dp.
- First/primary metric may use an inverted light tile (`agentText` background, `agentBackground` foreground).
- Label: 13sp, muted.
- Value: 20sp bold.
- Positive values use `agentPositive`.
- Support smaller screens by allowing horizontal scrolling or a responsive two-row arrangement; never clip a value.

Example metric labels: Final balance, Saved, Interest; or Total due, Tax, Items.

Use values from actual calculation/document analysis output only.

### 8.3 Chart card

- Background `agentSurface1`.
- Radius 28dp.
- Padding 18dp.
- Header row: muted label and optional duration pill.
- Chart uses a thin green (`#22E07A`) line and a very subtle green gradient/area fade beneath it.
- Draw line with a one-time entrance animation.
- Use a native Compose Canvas/chart implementation, not a WebView.
- Include accessible chart description and text summary.
- The chart must represent actual result series from the backend/local calculation engine. Never fabricate points.

### 8.4 Data table card

- Background `agentSurface1`.
- Radius 28dp.
- Padding 18dp.
- Header labels 12sp muted, right-aligned except first column.
- Cells 14sp.
- Row dividers are subtle `agentSurface2`, not full card borders.
- First column is muted; numerical result columns right aligned.
- Important final values bold.
- If the table is wider than the phone, allow horizontal scroll inside the card rather than shrinking text to unreadable sizes.

### 8.5 Calculation detail card

A compact card headed by a muted `Calculation` label.

Show label/value rows, for example:
- Monthly deposit — amount
- Rate · term — rate and number of periods
- Result — prominent final value

At the bottom show two real action buttons:
- `Open calculator`
- `Save to Plans`

Button styling:
- Height about 44dp.
- Radius 22dp.
- Secondary surface is `agentSurface3`.
- Primary button uses the inverted `agentText` fill with dark text.
- Buttons must invoke real navigation/actions:
  - Open calculator opens the matching existing calculator with parameters restored where supported.
  - Save to Plans opens the existing plan-selection/attachment flow or creates a user-approved plan. It must not silently create a plan.

### 8.6 Follow-up suggestion chips

Show compact horizontal chips below the response:
- Background `agentSurface1`.
- Height around 40dp.
- Horizontal padding 16dp.
- Radius 20dp.
- 14sp medium text.
- Optional muted icon at 16dp.

Examples from the reference:
- Make this a goal
- Try a different monthly amount
- Add inflation

These should be generated from the actual context or supplied by the backend as continuation chips. Tapping one sends a new turn in the same conversation. Do not render inert chips.

### 8.7 Plan preview card

Use a single card with:
- Header: `Plan preview` and a small `Draft` pill.
- Plan title (20sp bold).
- Target and current progress row.
- Slim progress bar using `agentPositive`.
- A numbered list of planned actions.
- Rows separated by subtle dividers.

Example content from HTML:
- Create goal with a monthly deposit.
- Add yearly check-ins to Calendar.
- Set a monthly reminder.

Treat the example text as illustrative. Bind to actual structured plan preview data from the agent.

A preview is not yet a saved Plan. Clearly label it Draft/Preview until the user confirms and the Android tool execution succeeds.

### 8.8 Schedule preview card

Show a muted `Schedule preview` label and one or more schedule rows.

Each row:
- Date tile: 44dp square-ish, radius 14dp, `agentSurface2`.
- Month: 10sp, uppercase, muted.
- Day: 16sp bold.
- Schedule title: 15sp bold.
- Recurrence/description: 12–13sp muted.
- Amount, when relevant, aligned to the right.
- Calendar icon for date-only/review rows.

Only show real dates and amounts supplied by the agent's structured action preview. Use the device timezone and the app's date formatting conventions.

### 8.9 Checklist block

Show checkboxes with text and actual check state:
- Completed checkbox uses green fill and dark check mark.
- Incomplete checkbox uses subtle `agentSurface3` outline/fill.
- Text 15sp.
- Completed state may use a subdued/struck-through label if consistent with DexCalc's existing checklist component.
- Toggling a checklist item must call the real local tool and update the plan repository. Do not change only the visual state.

### 8.10 Approval card

Approval is a distinct, important component.

Appearance:
- Standard `agentSurface1` card.
- Very subtle `agentSurface3` outline only for this special approval card.
- Header row: small shield icon inside a 36dp circular surface; title `Approval needed`; subtitle `The agent will change your data`.
- Body copy summarizing exactly what will change.
- Two equal-width buttons:
  - Decline (neutral surface).
  - Approve (inverted bright surface).

Behavior:
- Use the existing `AgentApprovalCard` and `AgentRunCoordinator` flow.
- Show exact tool/action and meaningful impact summary.
- Approve only after explicit tap.
- Decline must not execute the action.
- Disable buttons while approval is being submitted.
- Show confirmed result only after Android local execution and backend continuation report success.
- Do not mark something Done merely because the user tapped Approve.
- Destructive actions must retain mandatory approval. Never weaken the risk classifications.

### 8.11 Partial result / warning card

For incomplete document parsing or uncertain source data:
- Background: very dark amber/brown (`#1F1A10` reference).
- Border: restrained amber/brown (`#4A3A1C`).
- Radius: 28dp.
- Amber warning icon and heading `Partial result`.
- Body in readable warm grey.
- Explain exactly what could not be verified and why.
- Offer a next step such as uploading a clearer image.

Do not show a partial-result warning unless the parser/backend actually reports partial or uncertain extraction. Never fabricate unreadable pages.

### 8.12 Copy-ready summary card

- Standard `agentSurface1` card, radius 28dp.
- Header row: `Copy-ready summary` and compact `Copy` pill button.
- Content area uses `agentBackground`, radius 18dp, padding 14dp.
- Monospace 13sp, readable line spacing.
- Copy button invokes Android ClipboardManager and updates its label to `Copied` only after a successful copy operation.

### 8.13 Error state

Use a restrained red semantic surface based on `#201213` with subtle border `#4A2527`.
Display:
- Clear short title.
- Human-readable explanation.
- Retry action when retry is safe.
- Optional details only when useful.

Do not display raw stack traces, API keys, bearer tokens, Supabase errors containing secrets, or developer diagnostics to the user.

---

## 9. History page

History is a separate full-screen page that slides in from the right, not a dialog and not a small bottom sheet.

Reference layout:
- Background `agentBackground`.
- Horizontal padding 20dp.
- Header row: circular back button and `History` heading (20sp bold).
- Group labels such as `Today` and `Earlier`, 13sp muted.
- Chat rows:
  - Background `agentSurface1`.
  - Radius 24dp.
  - Padding approximately 14dp vertical / 18dp horizontal.
  - Title 15sp bold.
  - Preview/subtitle 13sp muted.
  - Around 10dp vertical gap.

HTML demo examples such as “10-year savings projection”, “October invoice breakdown”, “Quarterly tax estimate” and “Loan repayment schedule” are illustrative only. Populate this page from actual persisted DexCalc agent conversations.

Behavior:
- Tapping a history item restores the correct thread and message sequence.
- Preserve conversation ID and OpenAI response/interaction continuity IDs.
- New Chat creates a new conversation but does not delete the prior thread.
- Empty history state should be clean, text-led and use the same design language.
- Support process recreation and network retry through the existing run snapshot logic.

---

## 10. Real application integration — do not fake the mock

The HTML includes scripted demonstration data and simulated interactions. It is a visual/interaction reference, not a source of production logic.

**Never copy the following as real behavior or data:**
- The hard-coded savings projection of `$225,840`.
- The sample monthly deposit, percentages, balances or chart points.
- The sample Northwind Studio invoice and its line items.
- The fake “Thought for 5s/4s” timings.
- The fixed Today/Earlier history items.
- The fake file names or mock attachment bytes.
- The scripted `Approve` callback that simply changes HTML text to “Done”.

Connect actual backend/Android values.

### Use existing architecture

Inspect and reuse the currently implemented components:
- `AgentViewModel`
- `AgentRepository`
- `AgentRunCoordinator`
- `AgentApiClient` / `AgentApiService`
- `AgentSessionTokenProvider`
- `AgentToolExecutor`
- `AgentLocalToolRegistry`
- `AgentResponseRenderer`
- `AgentProgressTimeline`
- Existing agent models and structured-response DTOs
- Existing Room repositories and 11 calculator engines

Do not create duplicate components just because the reference uses different names.

The assistant UI should be a renderer/orchestrator of real application state. Android remains the execution authority for local actions.

### Backend and tool execution

Keep the production base URL already configured in the Android project:

`https://dexcalculator-backend.vercel.app/`

Preserve:
- Supabase user JWT authentication.
- OpenAI Responses API through Vercel only.
- The 36 allowlisted Android tools currently reported by AI Studio.
- All six capability groups.
- Tool schema and argument validation.
- Idempotency.
- Destructive approval.
- Local Room persistence.
- Conversation continuity.
- Run recovery and status polling.

Do not put OpenAI or Supabase secret keys in Android.

### Authentication is outside the AI screen

The screen in the supplied HTML has no sign-in form.

Use the already-established DexCalc account/authentication surface outside the assistant screen. If an authenticated session is missing or expired:
- Do not embed email/password fields or account creation in the conversation page.
- Show a small, contextual authentication/connection state only when needed.
- Offer a clear action to open the existing DexCalc authentication/settings route.
- Return to the agent after successful authentication.
- Preserve the user's unsent draft and current thread.

The AI screen must not become unusable just because the user has not authenticated. The app's calculators and local features remain available. AI requests that need backend authentication should show a clear sign-in requirement.

---

## 11. Structured response contract and renderer audit

Before implementing the rich cards, inspect the actual Android `AgentStructuredResponse`, `AgentResponseBlock` and related DTO definitions and compare them against every component in this specification.

If any visual component cannot currently be represented:
1. Identify the exact missing typed fields.
2. Extend the Kotlin DTOs safely with nullable/optional fields and defaults, preserving backwards compatibility.
3. Update Moshi adapters/serialization as required.
4. Update the backend Structured Outputs JSON schema and API documentation to match.
5. Add serialization/deserialization tests for each block kind.
6. Keep server-supplied content as untrusted data. Render it as text/native Compose components; never execute HTML, JavaScript or arbitrary commands.

Required semantic block coverage:
- heading
- text
- list
- table
- metrics
- chart
- calculation_card
- plan_preview
- schedule_preview
- checklist
- copy_card
- action_buttons / continuation chips
- approval_card
- error / partial-result state

If a block type has no data, omit that block rather than drawing empty placeholder cards.

---

## 12. Accessibility and responsive behavior

Must work on the actual target phone and common Android sizes.

- Test at 360dp, 393dp and 430dp widths.
- No horizontal overflow from metrics, chips, tables or long filenames.
- Tables may scroll horizontally within their card.
- Chips may scroll horizontally.
- Large text scaling must remain usable.
- All icon buttons have meaningful content descriptions.
- Touch targets should be at least 44dp.
- Ensure focus order and keyboard navigation are sensible.
- Respect status and navigation insets.
- Composer remains visible above IME.
- Back gesture closes History first, then exits the agent destination.
- Avoid focus stealing when response blocks arrive.
- Add scroll-to-bottom affordance only if necessary; do not permanently cover content.

---

## 13. Required acceptance tests

Do not mark the task complete based on visual inspection or compilation alone.

### Visual acceptance
1. Open agent from Home and verify full-screen destination.
2. No embedded sign-in panel, account-creation controls or Connected badge.
3. Empty state shows only sparkle, `What should we work on?`, three plain suggestion rows and composer.
4. Top bar has back, history and new-chat icons only.
5. Composer floats at bottom and conversation content scrolls underneath it.
6. Colors, card shapes, type hierarchy and whitespace match the uploaded HTML.
7. No purple-heavy styling or dense stacks of generic cards.

### Interaction acceptance
8. Send a typed prompt and confirm a right-aligned user bubble.
9. Tap each suggestion row and confirm it starts the intended real prompt.
10. Confirm activity line updates from actual backend/local events and expands into a truthful operation summary.
11. Confirm result blocks render in the correct sequence and correct density.
12. Confirm chart, metric, table, calculation, plan, schedule, checklist and copy-card renderers use actual data.
13. Confirm continuation chips send a real follow-up in the same conversation.
14. Open History, select a real thread, and restore its messages.
15. Start a new chat and confirm prior history is preserved.
16. Open Add menu and test Photos, Camera and Files with real attachments.
17. Remove an attachment before sending.
18. Test keyboard/IME and composer layout.
19. Test Approve and Decline against a real approval-required tool. Confirm there is no execution on decline.
20. Test session expiry, missing authentication, backend failure and retry without losing the draft or conversation.
21. Confirm all 11 calculators, plans, calendar, reminders, notifications and widgets remain unaffected.

### Build and regression
22. Run all existing Android unit/Robolectric tests.
23. Run debug build and release build.
24. Confirm no server secrets in APK/source.
25. Report any feature that cannot yet be verified on a physical device.

---

## 14. Scope boundaries

**In scope**
- Full-screen agent page.
- Empty state.
- Conversation layout.
- User message bubbles.
- Activity/thinking line and expandable safe operation history.
- Native rich response blocks.
- Floating composer.
- Attachments menu and chips.
- History page.
- New chat.
- Real data/state binding and existing agent flow integration.
- Accessibility, responsive behavior and tests.

**Out of scope**
- Redesigning DexCalc Home, Calculate, Plans, Calendar or More screens.
- Rewriting authentication.
- Rewriting the OpenAI backend or Supabase architecture.
- Rewriting any calculator engine.
- Rewriting notification/alarm or widget features.
- Replacing the existing agent tool registry.
- Building a WebView version of the mockup.
- Adding unrelated new agent capabilities.

If the current backend lacks an API needed for a visual component, report the exact gap and propose the smallest compatible contract update. Do not simulate successful execution.

---

# 15. Copy-paste implementation instruction for Google AI Studio

You are working inside the existing DexCalc Android project. Implement the DexCalc AI full-screen interface exactly as specified in this document, using the uploaded HTML, PNG and MP4 as the visual references.

The uploaded HTML is the source of truth for design tokens, layout, card geometry, empty state, floating composer, attachments menu, history page, progress line and rich response block appearance. The MP4 is the source of truth for how the interface behaves and transitions. The existing Android screenshot shows the design to replace, not a design to preserve.

First inspect the existing project and identify the current agent entry point, Compose screen/modal, navigation route, ViewModel, renderer and DTOs. Then make the smallest safe set of changes necessary to replace the current cluttered agent UI with the reference experience.

**Critical rules:**
1. This is a full-screen destination, not a bottom sheet.
2. Never show sign-in, create-account or JWT-entry forms inside the agent conversation page.
3. Remove the large `DexCalc AI` title and `Connected` badge from the reference top area. The top row is back on the left; history and new-chat on the right.
4. Match the HTML's dark palette exactly: background `#0E0E0F`, surfaces `#1B1B1D`, `#262628`, `#2E2E31`, text `#F5F5F5`, muted `#8E8E93`, positive `#22E07A`, warning `#F5B94A`, error `#FF6B6B`.
5. Empty state: small centered sparkle mark, heading `What should we work on?`, and three unboxed suggestion rows above the floating composer.
6. The composer is a translucent/frosted rounded panel pinned to the bottom, with plus, text input and mic/send control. It supports removable attachment chips and a real Photos/Camera/Files menu.
7. Conversation scrolls behind the composer. Keep appropriate bottom content inset.
8. Display one-line live activity from actual agent/tool events. After completion, show `Thought for Ns` as an expandable list of user-safe operation events. Do not reveal hidden reasoning or invent progress.
9. Render native Compose blocks for headings, text, lists, tables, metrics, charts, calculations, plans, schedules, checklists, approval cards, copy cards, partial-result warnings and errors.
10. The HTML's sample amounts, charts, invoice, history and scripted interactions are demonstrations only. Never present them as real data or mark an action complete without actual local execution and backend confirmation.
11. Connect all buttons to real app actions. No inert controls.
12. Preserve the existing production API, Supabase JWT flow, OpenAI Responses API backend, local 36-tool registry, Room repositories, calculator engines, approval gates, conversation persistence and process-recovery implementation.
13. Do not use a WebView. Use Jetpack Compose and the existing app architecture.
14. Do not redesign other DexCalc screens or modify calculator/notification/widget logic in this task.

Implement in this order:
A. Full-screen navigation and top bar.
B. Empty state and suggestion rows.
C. Floating composer, keyboard behavior and attachment menu.
D. User messages and live activity line.
E. Expandable operation summary.
F. Native structured response block renderers.
G. History and new-chat flows.
H. Real data binding, approvals and error/recovery states.
I. Accessibility, responsive checks and tests.

Before changing DTOs, compare the current Kotlin structured-response models with the block types specified here. If fields are missing, add typed backwards-compatible fields and coordinate any required backend schema update. Do not silently omit a component or fake its contents.

After implementation, provide:
- Exact files changed.
- Screens and components implemented.
- Which controls are connected to real application actions.
- Any backend/API contract changes.
- Build and test results.
- Physical-device tests still required.
- A clear statement confirming that the authentication form has been removed from the agent screen and that the screen is full-screen rather than a bottom sheet.

Do not start unrelated feature work. Complete this agent-screen reproduction and integration cleanly.
