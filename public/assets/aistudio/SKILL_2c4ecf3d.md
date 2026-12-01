---
name: dex-design-language
description: Build mobile app prototypes in the DexCalc design language (dark, soft rounded surfaces, white pill primary actions, one green accent, Inter) and its proven flows (home, AI agent chat with shimmer thinking line, rich response blocks, sign up/sign in/forgot password/OTP/onboarding). Use whenever the user asks for an app screen, flow, mockup or prototype for their apps, says "same design language", "like DexCalc", "our UI pattern", or hands over this file.
---

# Dex Design Language

A reusable system for producing app prototypes that look and behave like the DexCalc redesign. Inspiration: the ElevenLabs mobile app (dark, calm, pill-shaped, minimal chrome), adapted for finance and productivity tools.

## 1. How to deliver

- Output ONE self-contained `.html` file. Mobile-first. No frameworks needed; vanilla JS.
- Publish it as an artifact (hosted page) so the user can open it on their phone. If the user asks for a file, present the file instead.
- Fonts: Inter from Google Fonts (400/500/600/700) with `system-ui, sans-serif` fallback. No other external assets. Icons are an inline SVG `<symbol>` sprite, stroke 1.9, round caps and joins, 20px.
- No localStorage/sessionStorage. Keep state in JS variables.
- Dark only. `color-scheme: dark`. Page background outside the app is `#050506`.
- Add `<meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover">` and respect `env(safe-area-inset-top/bottom)`.
- Use typographic apostrophes in all visible text (’ not ').
- Inputs use `font-size:16px` minimum so iOS does not zoom.

### Two presentation modes (pick one, say which in one line)
1. **Full app mockup** (default when flows are interactive): `.app` is `max-width:430px; height:100dvh`, fills the phone. On screens ≥500px wide it becomes a centered 36px-radius frame, `height:min(900px,100dvh)`. This is how the AI agent screen and onboarding were delivered.
2. **Board of states**: several 390px frames side by side in a horizontally scrolling row, each captioned ("1 · Agent home"). Use only when the user wants to compare states at a glance.

### Build discipline
- Plan in a few lines, then build once. Confirm assumptions in one sentence, not a questionnaire.
- Make it interactive with scripted demo behavior (typing, tapping, validation, loading), not static pictures.
- Sample numbers must be plausible but labeled as sample in the reply. Keep the DexCalc sample data consistent: Salary Oct 4 net $4,828.33 (gross $6,000/mo); Compound Oct 4 $59,365.38 ($1,000, 10 yrs @ 8.5%).
- After building, reply with: link, what changed, what to tap to try it. Short, plain, no jargon.

## 2. Tokens

```css
:root{
  --bg:#0E0E0F;   /* app background */
  --s1:#1B1B1D;   /* cards, inputs, icon buttons */
  --s2:#262628;   /* raised: user bubble, focused input, inner tiles */
  --s3:#2E2E31;   /* borders, secondary buttons, tracks */
  --tx:#F5F5F5;   /* text, primary button fill */
  --mu:#8E8E93;   /* muted text, icons */
  --g:#22E07A;    /* the ONLY accent: progress, success, positive values */
  --am:#F5B94A;   /* warning / partial */
  --rd:#FF6B6B;   /* error */
  color-scheme:dark;
}
```
- Warning card: bg `#1f1a10`, border `1px solid #4a3a1c`, text `#d9cdb4`.
- Error card: bg `#201213`, border `1px solid #4a2527`, text `#e2c4c5`.
- Glass panel (floating composer, menus): `rgba(32,32,35,.78)` + `backdrop-filter: blur(24px) saturate(1.4)` + `1px solid rgba(255,255,255,.07)` + `box-shadow:0 12px 40px rgba(0,0,0,.55)`.

### Shape
| Element | Radius |
|---|---|
| Phone frame | 36 |
| Cards | 28 |
| Metric tiles, sub-cards, suggestion rows | 22 to 26 |
| Buttons, inputs, composer, pills, chips | fully round (height / 2) |
| Icon buttons | 44px circle |
| OTP boxes | 20 |
| Date tile | 14 |
| Code / copy block | 18 |
| User bubble | `24px 24px 8px 24px` |

### Type (Inter)
- Screen title (auth, hero): 32/1.1, 700, `-0.03em`. In chat: 28.
- Card heading `h3`: 20, 700, `-0.02em`.
- Body: 15/1.55. Subcopy under titles: 16/1.5 in `--mu`.
- Label: 13, 500, `--mu`. Caption/hint: 12.
- Metric numbers: 20 (tiles) to 26 (hero cards), 700, `-0.02em`. Money always with `$` and thousands separators.
- Wordmark: 22, 700, `-0.03em`.

### Spacing
- Screen side padding 20 to 22. Vertical gap between blocks 12 to 14. Card padding 18. Tile padding 14.
- Sizes: primary auth button 60h; card action buttons 44h; inputs 60h; icon buttons 44; chips 40 (inline) or 48 (selectable); composer buttons 44.

## 3. Components

**Buttons**
- Primary: `--tx` fill, `--bg` text, 600. Secondary: `--s2` or `--s3` fill. Outline: `1.5px solid --s3`, transparent.
- Pressed: `transform:scale(.96)`. Disabled: `opacity:.35; pointer-events:none`.
- Loading: label replaced by a 20px spinner (2.5px ring, top segment solid), ~1s demo delay.

**Top bar**: back / action icon buttons only, no title text unless needed. When content scrolls under it, use `background:linear-gradient(var(--bg) 55%, transparent)`.

**Inputs**: pill, `--s1`, leading icon in `--mu`, `1.5px` transparent border. Focus: `--s2` fill + `--s3` border. Error: `--rd` border, 0.35s horizontal shake, red helper text under it (13px, 18px left inset). Password fields get an eye toggle.

**Cards**: `--s1`, radius 28, padding 18, small `--mu` label on top, content below. Nested items separated by `1px solid --s2` rows, no heavy dividers.

**Metric tiles**: grid `1.3fr 1fr 1fr`. The hero tile is inverted (`--tx` bg, `--bg` text, label `#55555a`). Positive deltas in `--g`.

**List row**: 11 to 13px vertical padding, top hairline, leading icon or number badge (26px circle `--s2`) or date tile (44px, month caption + day number), trailing value/chevron.

**Chips**: pills, `--s1`. Selectable chips invert to white (`--tx` bg, `--bg` text) with a checkmark when on. Continuation chips scroll horizontally, bleed to screen edge (`margin:0 -20px; padding:0 20px`), one may carry a ✦ sparkle icon.

**Table**: 14px, right-aligned numbers, first column `--mu`, header 12px `--mu`, row hairlines `--s2`, key figure bold.

**Chart**: inline SVG, 2.5px green line with round joins, soft vertical gradient fill (`--g` at .28 to 0), a white 4.5px end dot, line draws in via `stroke-dasharray:1; stroke-dashoffset:1` on `pathLength="1"`, 1.4s. No gridlines, no axis clutter.

**Progress**: 6px bar, track `--s2`/`--s3`, fill `--g` or `--tx`. Ring progress: 8px stroke, round cap, green on `--s3`, starts at 12 o'clock.

**Meter and rules (passwords)**: 3 segments (red, amber, green as rules pass) + checklist where each rule's circle fills green with a check.

**OTP**: six 64px boxes, auto-advance, backspace goes back, paste fills all, auto-submit on the 6th digit, error = red border + shake + message.

**Success moment**: 112px circle, green ring draws (0.9s), then a 56px green disc with check pops in (`cubic-bezier(.3,1.6,.5,1)`, 0.5s delay). Title + one sentence + one button.

**Toast**: white pill, dark text, drops from top, 1.8s. Use it for navigation that is out of scope ("Returns to Home").

**Popover menu** (attachments): glass panel above the composer, 230px wide, 48px rows with icon + label.

**Approval card**: shield icon, "Approval needed", plain-language list of what will change, `Decline` (secondary) + `Approve` (primary). On approve, the card turns into a green-check "Done" summary with a follow-up button. On decline: "Declined. Nothing was changed."

**Copy card**: label + small Copy button (turns to "Copied"), monospace block on `--bg`.

**Bottom nav (Home screens)**: 5 items (Home, Calculate, Plans, Calendar, More), active item gets a `--s2` pill behind icon + label.

## 4. Motion
- Screen transitions: slide, `0.38s cubic-bezier(.3,.8,.3,1)`; leaving screen drifts left 30% and fades, entering comes from right 60%. Back reverses.
- Content blocks appear sequentially: `0.5s`, fade + `translateY(10px)`, 380ms apart.
- Press feedback `scale(.96 to .97)`. Shake 0.35s on invalid. Sparkle icon pulses (opacity .35, scale .8) while thinking.
- Nothing bounces except the success checkmark. No parallax, no confetti.

## 5. Flow: AI Agent screen
The ✦ button on Home opens this. It is a **full-screen** page, never a half sheet.

- **Top bar**: back/cancel (to Home) on the left; History and New chat on the right.
- **Empty state**: a 64px circle with ✦, "What should we work on?", then 3 plain suggestion rows (icon + text, no cards) sitting above the composer. Keep it quiet. No tag clouds.
- **Floating composer**: a glass panel hovering at the bottom, content scrolls underneath it (bottom padding ≈170px). Contents: `+` button, text input, mic (becomes white send arrow when there is text or an attachment). Attachment chips sit inside the panel above the input, each removable.
- **`+` menu**: Photos, Camera, Files. This is a finance app, so the AI also explains documents (invoices, receipts, statements), not only runs actions.
- **User message**: right-aligned bubble `--s2`; attachments shown as small chips inside it.
- **Thinking = ONE line, never a card.** A small pulsing ✦ and a single line of text with a left-to-right shimmer (grey `#6b6b70` with a white highlight sweeping, `background-clip:text`, 1.5s linear infinite). The text changes every ~1.2s with a quick fade, written as what the agent is doing now ("Reading your Salary result…", "Running 120 monthly periods…"). When done it collapses to a muted "Thought for 5s ›"; tapping reveals the steps with green checks.
- **History**: full-page slide-in from the right, "Today" / "Earlier" groups, each chat a `--s1` row with title + one-line subtitle.

### Response blocks (build each as an independent component, easy to extend)
Text, headings, lists, tables, metrics, charts, calculation cards, plan previews, schedule previews, checklists, copy cards, action buttons, continuation chips, approval cards, errors and partial results.
- Lead with a heading + a 1 to 2 sentence plain-language takeaway, then metrics, then the visual, then detail (table/calculation), then actions, then chips.
- Calculation card: label, input rows, hairline, result row (22px bold), then `Open calculator` + `Save to Plans`.
- Plan preview: "Plan preview" label + `Draft` pill, title, progress bar, numbered steps.
- Schedule preview: date tiles + title + recurrence + amount.
- Partial result: amber card, says what was done, what was skipped, why, with a button to continue.
- Error: red card, says what failed, confirms nothing changed, `Retry` + `Skip step`.
- Anything that changes user data requires an approval card first.

## 6. Flow: Auth and onboarding
Screens and order:
1. **Welcome**: wordmark + "Sign in" top-right; 3 auto-rotating slides (3.8s, tappable dots) each with a mini UI preview, one headline and one sentence (Know your numbers / Plan what’s next / Just ask the AI). Buttons: `Create account` (primary), `I already have an account`. Tiny terms line.
2. **Sign up**: name, email, password (strength meter + 3 live rules), `Create account`, `or`, `Continue with Google` (outline, colored G), "Already have an account? Sign in".
3. **Verify email (OTP)**: mail icon, "Check your inbox", masked email (`e•••••@mail.com`), 30s resend countdown, auto-verify.
4. **Setup**: "What will you use [App] for?" multi-select chips, `Continue` disabled until one is picked, `Skip` top-right.
5. **Ready**: success ring, "You’re all set, {first name}", 3 green-check lines of what is waiting, `Open [App]`.
6. **Sign in**: email, password, "Forgot password?" right-aligned, Google, "New here? Create account".
7. **Forgot password**: email, `Send reset code`.
8. **Reset OTP** (same component as verify, different copy) then **New password** (rules + confirm, match check) then **Password updated** success, `Back to sign in`.
- Router: keep a nav stack; back pops it. Google button shows a spinner then proceeds (sign up goes to Setup).
- Include one muted demo hint line per screen where behavior is faked (e.g., "000000 shows the error state").

## 7. Voice (copy that speaks)
- Warm, short, plain. Second person. Contractions on. One idea per sentence.
- Titles are friendly statements or questions: "Let’s get you set up", "Welcome back", "What should we work on?", "Check your inbox".
- Subcopy reassures and states the next step: "Free to start. Takes under a minute." "No worries. Enter your email and we’ll send you a 6-digit code."
- Errors say what happened and what to do, never blame: "That code didn’t work. Check it and try again."
- Success names the result: "Password updated", "Done · 1 goal, 1 reminder, 10 check-ins created".
- No exclamation marks, no emojis, no jargon, no "Oops".

## 8. Never do this
- No light theme, no gradients as decoration, no drop shadows on cards (only on floating glass), no outlines on cards.
- No second accent color. Green means progress, success or positive money.
- No cards for the thinking state. No half-height sheets for full screens.
- No tiny tap targets (<44px). No placeholder lorem ipsum.
- No full-width bullet walls in chat copy; use blocks.
- Do not invent real financial advice; sample figures are illustrative.

## 9. Starter skeleton

```html
<!DOCTYPE html><html lang="en"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover">
<title>App</title>
<link href="https://fonts.googleapis.com/css2?family=Inter:wght@400;500;600;700&display=swap" rel="stylesheet">
<style>
:root{--bg:#0E0E0F;--s1:#1B1B1D;--s2:#262628;--s3:#2E2E31;--tx:#F5F5F5;--mu:#8E8E93;--g:#22E07A;--am:#F5B94A;--rd:#FF6B6B;color-scheme:dark}
*{box-sizing:border-box;-webkit-tap-highlight-color:transparent}
html,body{height:100%;margin:0;background:#050506}
body{font-family:Inter,system-ui,sans-serif;color:var(--tx);display:flex;justify-content:center}
button{font-family:inherit;cursor:pointer;border:0;color:inherit;background:none}
.app{position:relative;width:100%;max-width:430px;height:100dvh;background:var(--bg);overflow:hidden}
@media(min-width:500px){.app{height:min(900px,100dvh);margin:auto;border-radius:36px;border:1px solid #1d1d20}}
.i{width:20px;height:20px;fill:none;stroke:currentColor;stroke-width:1.9;stroke-linecap:round;stroke-linejoin:round}
.ib{width:44px;height:44px;border-radius:22px;background:var(--s1);display:flex;align-items:center;justify-content:center}
.btn{height:60px;width:100%;border-radius:30px;font-size:16px;font-weight:600;display:flex;align-items:center;justify-content:center;gap:10px;background:var(--s2)}
.btn.p{background:var(--tx);color:var(--bg)}
.card{background:var(--s1);border-radius:28px;padding:18px}
.lbl{font-size:13px;font-weight:500;color:var(--mu)}
.shim{background:linear-gradient(100deg,#6b6b70 35%,#fff 50%,#6b6b70 65%);background-size:260% 100%;-webkit-background-clip:text;background-clip:text;color:transparent;animation:sh 1.5s linear infinite}
@keyframes sh{from{background-position:120% 0}to{background-position:-120% 0}}
.blk{animation:in .5s both}@keyframes in{from{opacity:0;transform:translateY(10px)}}
.panel{background:rgba(32,32,35,.78);-webkit-backdrop-filter:blur(24px) saturate(1.4);backdrop-filter:blur(24px) saturate(1.4);border:1px solid rgba(255,255,255,.07);border-radius:32px;box-shadow:0 12px 40px rgba(0,0,0,.55);padding:8px}
</style></head><body><div class="app"><!-- screens --></div>
<script>
const $=s=>document.querySelector(s),sleep=ms=>new Promise(r=>setTimeout(r,ms));
// screen router: .scr (absolute, translateX(60%) when .r, -30% when .l, none when .on) + nav stack
// load(btn): swap label for spinner ~1s. toast(msg). Scripted demo: sleep() between steps.
</script></body></html>
```

## 10. Compose handoff (when the user asks for Kotlin later)
- Colors map 1:1 to the tokens above as `val Bg = Color(0xFF0E0E0F)` etc. Use a single `DexColors` object; green is `Accent`.
- Shapes: `RoundedCornerShape(28.dp)` cards, `CircleShape`/`RoundedCornerShape(50)` for pills and buttons, 44.dp icon buttons, 60.dp primary buttons.
- Each response block is its own `@Composable` taking a typed model (`MetricsBlock`, `TableBlock`, `ChartBlock`, `PlanBlock`, `ApprovalBlock`, `ErrorBlock`...) rendered by a `when` over a sealed `AgentBlock` class, so new block types are added without touching existing ones.
- Thinking line: a single `Text` with a shimmer `Brush` animated via `rememberInfiniteTransition`.
- Floating composer: overlay at the bottom of a `Box`, `imePadding()`, blurred translucent surface, content gets bottom `contentPadding`.
- Do not generate Compose unless asked; the prototype comes first.
