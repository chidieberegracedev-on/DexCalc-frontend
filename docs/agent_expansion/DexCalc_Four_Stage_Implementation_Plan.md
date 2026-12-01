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
- Background `#0E0E0F`
- Card surface `#1B1B1D`
- Inner surface `#262628`
- Elevated surface `#2E2E31`
- Primary text `#F5F5F5`
- Muted text `#8E8E93`
- Green accent `#22E07A`
- Warning `#F5B94A`
- Error `#FF6B6B`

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

## Reference Files Located in Workspace
- `/public/assets/aistudio/DexCalc_Four_Stage_Implementation_Plan_0e70fb8c.md` -> `/docs/agent_expansion/DexCalc_Four_Stage_Implementation_Plan.md`
- `/public/assets/aistudio/DexCalc_Stages_1_and_2_Implementation_8a9e2624.md` -> `/docs/agent_expansion/DexCalc_Stages_1_and_2_Implementation.md`
- `/public/assets/aistudio/Agent_Block_Spec_8aaeda83.md` -> `/docs/agent_expansion/Agent_Block_Spec.md`
- `/public/assets/aistudio/Agent_Lab_453447f6.html` -> `/docs/agent_expansion/Agent_Lab.html`
- `/public/assets/aistudio/DexCalc_AI_Output_Expansion_Stages_a3befa07.md` -> `/docs/agent_expansion/DexCalc_AI_Output_Expansion_Stages.md`

## Recorded Protected Baseline UI Locations
- **Composer / Typing Bar & Attachment Menu**: `DexCalcAgentScreen` in `/app/src/main/java/com/example/agent/ui/AgentResponseRenderer.kt` (`agent_floating_composer`, `agent_attachment_menu`, `agent_attach_button`, `agent_prompt_input`, `agent_send_button`, `agent_stop_button`, `agent_mic_button`).
- **Sync / Star (Sparkle) Icon & Thinking Timeline**: `AgentSparkleGlyph` in `/app/src/main/java/com/example/agent/ui/AgentResponseRenderer.kt` and `ActiveThinkingRow` / `AgentProgressTimeline` in `/app/src/main/java/com/example/agent/ui/AgentProgressTimeline.kt` (`agent_thinking_sparkle`, `agent_active_activity_label`, `agent_thought_summary_toggle`).
- **Top Bar & History Navigation**: `DexCalcAgentScreen` (`agent_close_button`, `agent_history_button`, `agent_new_chat_button`) and `AgentHistoryPage` (`agent_history_page`).
