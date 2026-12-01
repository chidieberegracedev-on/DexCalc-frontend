# DexCalc AI Output Expansion — Stages 1 & 2 Specification

**Implementation scope: Stages 1 and 2 only. Do not implement Stages 3 or 4 in this task.**

## Stage 1 — Foundation, natural conversation and core rich-content rendering
- Bundled local Inter typography (`R.font.inter_regular` 400, `R.font.inter_medium` 500, `R.font.inter_semibold` 600, `R.font.inter_bold` 700) for all assistant response content; `FontFamily.Monospace` for code blocks.
- Agent Lab tokens (`#0E0E0F` background, `#1B1B1D` surface1, `#262628` surface2, `#2E2E31` surface3, `#F5F5F5` text, `#8E8E93` muted, `#22E07A` green accent, `#F5B94A` warning, `#FF6B6B` error).
- Locked UI untouched: composer/typing bar, attachment menu, `AgentSparkleGlyph` sync/star icon and animation, top bar and history navigation.
- Core Stage 1 renderers:
  1. Rich text / Markdown (`paragraph` / `text`): multi-paragraph split on `\n\n`, `**bold**`, `*italic*`, `` `inline code` ``, validated `https://` links, unboxed prose.
  2. Headings (`heading`): title + optional subtitle takeaway.
  3. Lists (`list`): ordered (`26.dp` circular badges) and unordered lists.
  4. Tables (`table`): horizontal scrolling within container on narrow phones, right-aligned numbers, bold key column.
  5. Code blocks (`code`): language label, working clipboard `Copy` action with `"Copied"` state feedback, monospace container, never executed.
  6. Citations (`citation` / `cite`): claim text + source pills with validated `https://` URL opening.
  7. Metrics (`metrics`): 2–3 key numbers with inverted hero first tile (`#F5F5F5` bg, `#0E0E0F` text) and green `#22E07A` positive values.
  8. Charts (`chart`): `line`, `bar`, `scatter`, `area`, `donut`, preserving numeric `Double` values in the model layer.
  9. Diagrams (`diagram` / `flow`): structured nodes and edges with optional highlighted node, horizontally scrollable on narrow widths.
  10. Unknown block fallback: renders `fallbackText` / `fallback_text` as muted plain text if present, otherwise skips only the unknown block without crashing.

## Stage 2 — Interactive and rich native cards
- Options card (`options` / `opts`): `single`, `multi`, and `rank` selection modes, allowing selection changes before tapping `Continue`.
- Draft card (`draft`): `email`, `text`/`message`, and `social`/`other` drafts with variant tabs, single body display, working `Copy`, inline `Edit`, and mail/share action.
- Checklist card (`checklist`): persistence-gated toggle via `plan.toggle_checklist_item` (`AgentToolExecutor`).
- Recipe card (`recipe`): scalable servings (`1..12`) recalculating ingredient quantities accurately + per-step timer action using real Android `AlarmClock.ACTION_SET_TIMER` intent when available or honest unavailable notice.
- Map / place & itinerary card (`map`): `markers` and `itinerary` (`days`) modes from real coordinates/place IDs; labels sample/unconnected data honestly and never fabricates live places.
- Image gallery (`images` / `imgs`): 2x2 grid loading actual image assets with loading/failure states.
- Sports card (`sports` / `score`): displays real provided scores/standings or honest `"Live result unavailable — no live sports provider connected"` / `"Sample"` notice.
- Election card (`election` / `elect`): displays race, `"As of ..."` timestamp, source (e.g. Associated Press), and candidate/party bars; marks unconnected/sample feeds honestly.
- Connector recommendation card (`connector` / `conn`): reflects actual app integrations honestly without fake Connect/Use success toasts.
- Refined existing DexCalc cards (`plan_preview`, `schedule_preview`, `approval` strictly from top-level `pendingApprovals[]`, `partial_result`, `error_card`).

Full source files are also preserved at `/public/assets/aistudio/`:
- `/public/assets/aistudio/DexCalc_Four_Stage_Implementation_Plan_0e70fb8c.md`
- `/public/assets/aistudio/DexCalc_Stages_1_and_2_Implementation_8a9e2624.md`
- `/public/assets/aistudio/Agent_Block_Spec_8aaeda83.md`
- `/public/assets/aistudio/Agent_Lab_453447f6.html`
- `/public/assets/aistudio/DexCalc_AI_Output_Expansion_Stages_a3befa07.md`
