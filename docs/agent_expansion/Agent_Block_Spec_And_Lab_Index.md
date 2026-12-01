# Agent Block Spec & Agent Lab Reference Index

## Saved Uploaded Reference Files
All 5 uploaded documents are permanently stored in the workspace for Stages 1, 2, 3, and 4:
1. `/public/assets/aistudio/DexCalc_Four_Stage_Implementation_Plan_0e70fb8c.md` (and `/docs/agent_expansion/DexCalc_Four_Stage_Implementation_Plan.md`)
2. `/public/assets/aistudio/DexCalc_Stages_1_and_2_Implementation_8a9e2624.md` (and `/docs/agent_expansion/DexCalc_Stages_1_and_2_Implementation.md`)
3. `/public/assets/aistudio/Agent_Block_Spec_8aaeda83.md`
4. `/public/assets/aistudio/Agent_Lab_453447f6.html`
5. `/public/assets/aistudio/DexCalc_AI_Output_Expansion_Stages_a3befa07.md`

## Block Catalog Mapping (DexCalc v1.0 + Stage 1 & Stage 2 Expansion)
### Stage 1 Core Renderers
- `heading` (`h`): `title`/`text`, `subtitle`, `level`
- `paragraph` / `text`: `text` / `markdown` / `body`, `tone` (multi-paragraph `\n\n` splitting, `**bold**`, `*italic*`, `` `inline code` ``, validated links)
- `list`: `title`, `ordered`, `items` (`AgentListItem` or string items)
- `table`: `title`/`label`, `headers`, `rows`, `caption` (horizontal scrolling on narrow screens)
- `code`: `title`/`label`, `language`, `code` (`AgentCodeBlockData` or `content`), working clipboard `Copy` button
- `citation` (`cite`): `text`, `sources` (`List<AgentCitationSource>` with `title`, `url`), validated `https://` URL opening
- `metrics`: `title`, `metrics` (`List<AgentMetricItem>`, first tile inverted hero `#F5F5F5` bg / `#0E0E0F` text, `positive: true` in `#22E07A`)
- `chart`: `title`/`label`, `description`/`takeaway`, `chart` (`AgentChartSpec` supporting `line`, `bar`, `scatter`, `area`, `donut`, `headline`, `xLabels`, and numeric `values: List<Double>` or `points: List<AgentChartPoint>`)
- `diagram` (`flow`): `title`/`label`, `diagram` (`AgentDiagramData` with `nodes`, `edges`, `highlight`)
- Unknown block fallback: renders `fallbackText` / `fallback_text` as muted plain text when provided; otherwise skips only the unknown block without crashing.

### Stage 2 Interactive & Rich Native Cards
- `options` (`opts`): `options` (`AgentOptionsCardData` with `question`, `select` = `"single"` | `"multi"` | `"rank"`, `choices`)
- `draft`: `draft` (`AgentDraftCardData` with `kind` = `"email"` | `"text"` | `"social"` | `"other"`, `variants` with `label`, `subject`, `body`, inline edit, copy, share/mail)
- `checklist` (`check`): `checklist` (`AgentChecklistData`, persistence-gated toggle via `plan.toggle_checklist_item`)
- `recipe`: `recipe` (`AgentRecipeCardData` with `title`, `baseServings`, `ingredients`, `steps` with `timerSeconds`, scalable 1..12 servings, real Android timer intent or honest unavailable notice)
- `map`: `map` (`AgentMapCardData` with `mode` = `"markers"` | `"itinerary"`, `locations`, `days`, `travelMode`, `isSample`, `providerConnected`)
- `images` (`imgs`): `images` (`AgentImagesCardData` with `query`, `images` 2x2 grid with loading/error states)
- `sports` (`score`): `sports` (`AgentSportsCardData` with `league`, `games`, `standings`, `asOf`, `providerConnected`, `isSample`)
- `election` (`elect`): `election` (`AgentElectionCardData` with `race`, `asOf`, `source`, `rows`, `providerConnected`, `isSample`)
- `connector` (`conn`): `connector` (`AgentConnectorCardData` with `options` reflecting real app integration status)
- Existing DexCalc v1.0 cards refined to Agent Lab tokens & Inter typography: `calculation_card`, `plan_preview`, `schedule_preview`, `document_summary`, `copy_card`, `partial_result`, `error_card`, and top-level `pendingApprovals[]` -> `AgentApprovalCard`.
