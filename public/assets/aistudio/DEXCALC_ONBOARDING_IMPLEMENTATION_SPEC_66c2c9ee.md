# DexCalc — Onboarding, Supabase Authentication & Profile Setup

**Implementation source of truth:** `dexcalc_onboarding.html` (uploaded HTML).  
**Interaction reference:** `screen-20261117-164609.mp4` (uploaded screen recording).  
**Supabase project:** `DexCalc` (`acazxzptrsqavutyhwlc`, `eu-west-1`).  
**Status:** Profile table and user-owned RLS policies have been created in the live Supabase project. Android onboarding/auth UI and wiring remain to be implemented and physically tested.

## 1. Authority and implementation rules

1. Reproduce the uploaded HTML as closely as Android allows. The HTML is the visual and copy source of truth; the recording clarifies interaction and screen order.
2. Do not redesign, simplify, recolor, rename, reorder, or add new onboarding steps without an explicit requirement.
3. Build native Jetpack Compose screens. Do not embed the HTML in a WebView.
4. Use the existing DexCalc Supabase client, auth/session provider, navigation, repositories and dependency versions. Inspect them before editing. Do not create a second Supabase client or a parallel auth system.
5. Real Supabase operations must replace every scripted success in the HTML. Never accept a fake OTP, fake password reset, fake Google sign-in, or pretend profile save.
6. Keep API/server secrets out of the APK. The Android client may use the Supabase project URL and publishable key only. Never put `SUPABASE_SECRET_KEY`, `service_role`, or `OPENAI_API_KEY` in Android.
7. Preserve existing calculator, plan, calendar, notification, widget and AI-agent functionality. Do not redesign those screens as part of onboarding.
8. Do not gate local calculations or existing local data behind a network call. Auth/profile failures must be recoverable and must not erase or block local-first app data.

## 2. Locked visual specification

### 2.1 Exact palette from the HTML

| Token | Hex | Usage |
|---|---|---|
| `bg` | `#0E0E0F` | Main app background |
| `surface1` | `#1B1B1D` | Input fields, cards, icon circles, OTP boxes |
| `surface2` | `#262628` | Secondary buttons, pressed/selected surfaces, visual hierarchy |
| `surface3` | `#2E2E31` | Hairline borders, dividers, inactive progress meter, chart backgrounds |
| `textPrimary` | `#F5F5F5` | Main text and primary CTA surface |
| `textMuted` | `#8E8E93` | Supporting text, placeholder, inactive labels |
| `success` | `#22E07A` | Valid password rules, success states, checkmarks, progress accents |
| `warning` | `#F5B94A` | Password strength meter's middle state |
| `error` | `#FF6B6B` | Validation errors and invalid input states |

**Do not use DexCalc purple as an onboarding accent.** The supplied HTML uses neutral charcoal/white surfaces with green as the success accent. The screen should visually match this file, not the earlier purple-heavy login card.

### 2.2 Typography

- Typeface: **Inter**. Use the existing bundled/system fallback if Inter is not already available; do not introduce an unpinned remote font dependency.
- Wordmark: 22sp, weight 700, letter spacing `-0.03em`.
- Main page heading: 32sp, line height about 1.1, weight 700, letter spacing `-0.03em`.
- Supporting copy: 16sp, line height 1.5, muted; bold inline emphasis uses primary text and weight 600.
- Standard body/control text: 15–16sp.
- Small labels / helper text: 13sp.
- Password rule labels: 14sp.
- Button labels: 16sp, weight 600.
- Avoid unnecessarily heavy or oversized copy beyond these specified hierarchy levels.

### 2.3 Dimensions, shapes and layout

- Full-screen mobile app. Reference viewport is a narrow phone layout, max content width 430dp on wider screens.
- Respect Android status/navigation bars and display cutouts using safe insets.
- Screen padding: approximately 22dp horizontal; top 14dp plus top inset; bottom 18dp plus bottom inset.
- Main page header top spacing: 28dp; header bottom spacing: 26dp.
- Circular icon buttons: 44dp diameter, 22dp radius, `surface1` fill.
- Main buttons: 60dp height, 30dp radius, full available width.
- Primary button: `#F5F5F5` fill with `#0E0E0F` text.
- Secondary button: `#262628` fill with primary text.
- Outlined secondary buttons: transparent fill, 1.5dp `#2E2E31` stroke.
- Text inputs: 60dp height, 30dp radius, `#1B1B1D` fill, 18dp horizontal padding, 1.5dp transparent default stroke; focused state uses `#2E2E31` stroke and `#262628` fill.
- OTP cells: six equal-width cells, 64dp height, 20dp radius, `#1B1B1D` fill; focused cell gets a 1.5dp `#F5F5F5` stroke.
- Selection chips: 48dp height, 24dp radius, 20dp horizontal padding, 10dp gaps. Selected chip is white with dark text and a visible check.
- Password meter: three equal segments, 5dp height, 3dp radius, 6dp gap.
- Bottom action region sits at the bottom of the screen when space permits. On small screens/keyboard visible, the screen must scroll instead of clipping fields or buttons.
- No decorative card borders around every section. Use the surfaces and spacing in the source.

### 2.4 Motion and interaction timing

- Screen transition: 380ms with a cubic-bezier close to `(0.3, 0.8, 0.3, 1)`; previous/next screens translate horizontally and fade as in the HTML.
- Screen opacity transition: approximately 300ms.
- Button/chip press scale: 0.97.
- Invalid input: subtle horizontal shake, approximately 350ms, with red stroke.
- Welcome carousel: auto-advance every 3.8 seconds; three tappable pagination indicators, inactive 8dp circles and active 26dp capsule.
- Success ring: green circular stroke draws over approximately 900ms; inner check scales in with a short spring/pop.
- Loading button: small inline spinner; disable repeat submission until the operation completes.
- Do not add gratuitous parallax, gradients, glowing effects or confetti.

## 3. Screen-by-screen implementation

### Screen A — Welcome

Top row:
- Left: text wordmark `DexCalc`, 22sp bold.
- Right: `Sign in`, 15sp semibold, muted/white as in HTML.

Middle:
- A three-slide visual carousel showing compact DexCalc examples, not marketing illustrations. Reproduce the three visual compositions in the HTML:
  1. Salary result card and compound-interest result card.
  2. Emergency-fund circular progress and a dated quarterly tax-payment row.
  3. A user question, one shimmer/AI activity row, and an estimated-tax result card.
- Carousel captions, exact copy:
  - **Know your numbers** — `Salary, tax, loans and interest. Every result is saved so you never redo the maths.`
  - **Plan what’s next** — `Set goals, track what’s due and get reminded before it matters.`
  - **Just ask DexCalc AI** — `Type what you need. It runs the calculators, builds the plan and explains the details.`
- Three pagination indicators; auto-advance every 3.8 seconds; users can tap dots to select a slide.

Bottom actions:
- Primary: `Create account`.
- Secondary: `I already have an account`.
- Footer: `By continuing you agree to our Terms and Privacy Policy`.
- The footer must link to real in-app Terms and Privacy destinations or configured official URLs. Do not invent external policy URLs.

### Screen B — Create account

Top: 44dp circular back button.

Heading:
- `Let’s get you` / `set up`
- Supporting copy: `Free to start. Takes under a minute.`

Fields in this order:
1. `Your name`
2. `Email address`
3. `Create a password` with show/hide icon.

Password guidance directly below the password field:
- `At least 8 characters`
- `One number`
- `One uppercase letter`

Password meter: three segments. Update rules live as the user types. Use red for one requirement met, amber for two, green for all three; inactive segments use `surface2`.

Bottom:
- Primary `Create account`.
- Divider label `or`.
- Outlined `Continue with Google` with Google mark.
- `Already have an account? Sign in`.

Validation:
- Name required; trim leading/trailing whitespace; enforce max 80 characters to match profile schema.
- Email required and valid-looking; final validation belongs to Supabase.
- Password must satisfy all three visible rules.
- Display field-level messages and red border/shake. Do not submit invalid forms.

### Screen C — Email verification OTP

Heading:
- Mail icon in 96dp circular `surface1` container.
- Title: `Check your inbox`.
- Supporting copy: `We sent a 6-digit code to [masked email]. It expires in 10 minutes.`

Controls:
- Six 64dp OTP cells.
- Numeric keyboard.
- Auto-advance focus on digit entry; backspace moves to previous cell; paste a full six-digit code; auto-submit when all six digits are present (with duplicate-submit protection).
- Resend label starts at `Resend code in 0:30`; after the countdown, show `Didn’t get it? Resend code`.
- Primary action: `Verify email` (signup) or `Verify code` (recovery).
- Inline error: `That code didn’t work. Check it and try again.`
- Preserve email and pending flow state through rotation/process recreation where safe. Never persist the OTP itself.

### Screen D — Sign in

Top: 44dp circular back button.

Heading:
- `Welcome back`
- `Pick up right where you left off.`

Fields:
1. `Email address`
2. `Password` with show/hide control.

`Forgot password?` aligned to the right below password.

Bottom:
- Primary `Sign in`.
- Divider `or`.
- Outlined `Continue with Google`.
- `New here? Create account`.

Sign-in must use Supabase email/password authentication, not an OTP-only flow. Do not display or embed sign-up form on the agent screen or in settings as a substitute for this onboarding.

### Screen E — Forgot password

Top: back button.

Heading:
- `Forgot your` / `password?`
- `No worries. Enter your email and we’ll send you a 6-digit code to reset it.`

One email field, primary `Send reset code`, and `Remembered it? Sign in`.

### Screen F — New password

Top: back button.

Heading:
- `Create a new` / `password`
- `Make it something you haven’t used before.`

Fields:
1. `New password` with visibility toggle.
2. `Confirm new password` with visibility toggle.

Repeat the same three live password rules and meter from Create account. Confirm both fields match. Primary `Update password`.

### Screen G — Password updated

Centered success illustration matching HTML:
- 112dp ring; green 4dp stroke animates around it.
- 56dp green center disc with dark check icon.
- Title `Password updated`.
- Supporting copy `You’re all set. Sign in with your new password to get back to your numbers.`
- Primary `Back to sign in`.

### Screen H — Use-case setup

Top row: no left title; `Skip` action at top-right.

Heading:
- `What will you use` / `DexCalc for?`
- `Pick any that fit. We’ll put them front and center.`
- Label: `Choose all that apply`.

Multi-select chips, exact display labels and stable keys:
- `Salary & tax` → `salary_tax`
- `Savings goals` → `savings_goals`
- `Loans & repayments` → `loans_repayments`
- `Invoices` → `invoices`
- `Business costs` → `business_costs`
- `Investments` → `investments`
- `Understanding documents` → `document_understanding`

Selected chips use white fill, dark text and check icon. Unselected chips use `surface1` and primary text.

- `Continue` is disabled until one or more categories are selected.
- `Skip` remains available; skipping saves an empty categories array and still marks onboarding complete.
- Preserve choices on back navigation.

### Screen I — Ready

Centered success illustration identical to the password-updated visual.

Title: `You’re all set` or `You’re all set, [first name]`.

Supporting copy: `Your account is ready. Here’s what’s waiting inside.`

Summary rows with green checks:
- `Calculators for salary, tax and more`
- `Plans and reminders for what’s due`
- `DexCalc AI to run it all for you`

Primary: `Open DexCalc`.

After tapping, navigate to the existing Home route. Do not create a second home screen or alter bottom navigation.

## 4. Supabase Auth — exact operational flow

### 4.1 Project and client boundaries

- Use the existing DexCalc Supabase project: `acazxzptrsqavutyhwlc` (`eu-west-1`).
- Use the existing configured Supabase URL and **publishable key** in the Android client.
- Use the existing `supabase-kt` dependency and auth/session storage implementation. Inspect the currently pinned library version before calling methods; do not upgrade dependencies or copy signatures from a different version without checking compilation.
- Email/password operations happen directly through Supabase Auth over HTTPS. No Vercel endpoint is required for basic sign-up/sign-in/profile CRUD.
- Vercel remains the AI agent backend. After a user session exists, attach the current Supabase access JWT as `Authorization: Bearer <access_token>` on protected Vercel requests.

### 4.2 Email/password sign-up + six-digit verification

1. Validate name, email and password locally.
2. Call the Kotlin Supabase Auth `signUpWith(Email)` operation with email, password and user metadata containing the display name (for example `full_name`). Use the installed SDK's actual supported argument syntax.
3. Keep Supabase email confirmation enabled. With hosted confirmation enabled, sign-up generally creates the Auth user but does not provide an authenticated session until confirmation succeeds. Do not assume a session exists immediately after sign-up.
4. Configure the Supabase **Confirm sign up** email template to include the one-time code variable `{{ .Token }}` (not only `{{ .ConfirmationURL }}`) so the app's six-digit OTP screen is real.
5. Set the email OTP expiry to **600 seconds** so the UI's `10 minutes` statement is truthful.
6. Call the installed Kotlin SDK's email OTP verification method with the correct **signup** OTP type, email and entered token. Inspect the installed SDK enum/constants; do not guess between `SIGNUP`, `EMAIL` or other values. On success, Supabase returns/establishes the real session.
7. Only after successful verification, load the authenticated user ID and create/upsert their `public.profiles` row.
8. Then navigate to use-case setup.

### 4.3 Email/password sign-in

- Call Supabase Kotlin `loginWith(Email)` (or the equivalent method in the installed version) with email and password.
- Supabase validates the password and email-confirmed state and returns a session on success.
- Do not send a fresh OTP during normal password sign-in. Signup confirmation and password-reset OTP are separate flows.
- After success, restore/persist the session using the existing Supabase Auth plugin. Read the user's profile row:
  - `onboarding_completed = true` → open Home.
  - no profile row or `onboarding_completed = false` → open use-case setup.
- If the email is not confirmed, display a useful unverified-email message and offer resend confirmation using the installed SDK's supported resend method. Do not label this as an incorrect password.

### 4.4 Forgot password + recovery OTP

1. User submits email on Forgot password.
2. Call the installed Kotlin SDK's `sendRecoveryEmail(email)` method.
3. Configure the Supabase **Reset password** email template to contain `{{ .Token }}` so the app receives a six-digit recovery OTP.
4. Set email OTP expiry to 600 seconds, matching the screen copy.
5. Verify the entered token using the correct recovery OTP type supported by the installed Kotlin SDK. Confirm the type from the pinned dependency/API; do not reuse the signup type.
6. After a valid recovery session is established, call the authenticated `modifyUser`/`updateUser` operation to set the new password.
7. Validate password rules and confirm-match locally before calling Supabase.
8. On success, sign out the recovery session if matching the HTML's “sign in with your new password” behavior, then show Password updated and return to Sign in.
9. Handle expired/invalid token, resend cooldown, network failure and rate limits distinctly. Never reveal whether an email is registered beyond safe Supabase behavior.

### 4.5 Session lifecycle

- On app start, restore the existing Supabase session before choosing the initial route.
- Subscribe to auth state changes using the existing Supabase auth flow.
- Allow the SDK to refresh access tokens with its refresh-token mechanism; do not manually manufacture JWTs.
- On token refresh, the Vercel agent client must use the current access token, not a token cached at app startup.
- On sign-out, clear the account session but do not delete local Room data.
- If offline, do not destroy the user's local calculations/plans. Present a recoverable sign-in/onboarding connection state and retry when online.

### 4.6 Google sign-in button

The HTML contains `Continue with Google` on both Create account and Sign in.
- Wire it to the existing Supabase Google OAuth configuration, using the app's current deep-link callback and PKCE configuration.
- Confirm the Google provider is enabled in the DexCalc Supabase Auth settings and its OAuth client credentials are configured there.
- Add the app's exact redirect URI to Supabase's Auth URL allow-list. Reuse the scheme already declared in AndroidManifest; do not invent a new scheme.
- Process callbacks through the existing MainActivity/deep-link handling and import the resulting session with the current Supabase SDK.
- If Google provider configuration is not ready, do not simulate success. Keep the CTA disabled/hidden with a clear reason until configured, and report the required dashboard setup.

## 5. Profile persistence — current live schema

A production migration has already been applied to the DexCalc Supabase project:

`20261117155525_create_profiles_for_onboarding`

Table: `public.profiles`

| Column | Type | Purpose |
|---|---|---|
| `id` | uuid PK → `auth.users.id` ON DELETE CASCADE | Authenticated owner |
| `display_name` | text nullable, max 80 chars | Name collected during signup |
| `onboarding_categories` | text[]; default empty; allow-listed keys only | Selected use cases |
| `onboarding_completed` | boolean; default false | Route decision after sign-in |
| `created_at` | timestamptz | Created timestamp |
| `updated_at` | timestamptz | Last profile update |

RLS is enabled. `authenticated` has SELECT/INSERT/UPDATE grants; `anon` has no grants. Policies permit only `auth.uid() = id` for SELECT, INSERT and UPDATE. There is intentionally no client DELETE policy. No Auth trigger was added, so a profile-table failure cannot block a new Supabase Auth signup.

### Required Android repository behavior

- After signup OTP verification, use `auth.currentUserOrNull()` (or equivalent current SDK method) to obtain the authenticated user ID.
- Upsert `profiles` on `id` with `display_name`, chosen category keys and `onboarding_completed`.
- On category Continue: save selected keys and set `onboarding_completed = true` before showing Ready.
- On category Skip: save `onboarding_categories = []` and `onboarding_completed = true`.
- On Google OAuth: use Auth metadata for an initial display name if available, create/load the profile, then route to setup if not completed.
- On existing email/password sign-in: load profile and route as described above.
- Use the authenticated Supabase client so the user's JWT and RLS apply. Never use service-role credentials from the app.
- If an existing authenticated user has no profile row, create it lazily from safe Auth metadata, then show setup. Do not crash or strand the user.
- If profile save fails due to a temporary network issue, preserve selected choices in local state/DataStore and show Retry. Do not silently mark completion unless the profile write succeeded.

## 6. Supabase dashboard configuration still required

The table and RLS policies are live, but these Auth dashboard items still need inspection/configuration:

1. **Authentication → Providers → Email:** ensure email/password is enabled and email confirmation is enabled.
2. **Authentication → Email Templates → Confirm signup:** include `{{ .Token }}` so the signup verification screen receives a 6-digit code.
3. **Authentication → Email Templates → Reset password:** include `{{ .Token }}` so the forgot-password screen receives a 6-digit recovery code.
4. **Authentication → Providers → Email:** set OTP expiry to 600 seconds to match the mock's 10-minute message.
5. **Authentication → URL Configuration:** allow the exact Android app callback URI already configured in the app, especially for Google OAuth or link-based flows.
6. **Authentication → Providers → Google:** configure the Google OAuth provider if keeping the Google button enabled.
7. **Authentication → Security / Password:** enforce an 8-character minimum and enable leaked-password protection if available for the project's plan/settings. The project advisor currently reports leaked-password protection disabled.
8. **Production email delivery:** Supabase's built-in email sender is for limited testing and has strict rate limits. Configure a custom SMTP provider before broad production onboarding; test signup, resend and recovery emails from real inboxes.

Do not change these settings blindly. Inspect the current values first, then report which ones are already correct and which need manual dashboard configuration.

## 7. Routing and state matrix

| Entry condition | Route |
|---|---|
| Fresh install, no valid session | Welcome |
| Tap Create account | Sign up |
| Successful sign-up request, email confirmation pending | Verify signup OTP |
| Signup OTP verified | Use-case setup |
| Tap Sign in | Sign in |
| Successful sign-in, profile complete | Existing Home |
| Successful sign-in, profile missing/incomplete | Use-case setup |
| Forgot password requested | Verify recovery OTP |
| Recovery OTP verified | New password |
| Password update successful | Password updated → Sign in |
| Setup Continue or Skip successfully saved | Ready |
| Ready → Open DexCalc | Existing Home |
| Existing signed-in user reopens app | Restore session → profile route decision |
| Authenticated user signs out | Return to Welcome/sign-in entry, preserve local data |

Prevent duplicate navigation when auth-state callbacks and explicit UI callbacks fire for the same operation. Model the flow as explicit states (idle/loading/awaiting-email-verification/authenticated/saving-profile/error) rather than several unrelated booleans.

## 8. Error and accessibility requirements

- Wrong password: explain credentials do not match without logging password/token.
- Unverified account: offer resend confirmation.
- Existing email registration: display safe account-exists guidance.
- Invalid/expired OTP: show inline error; keep email visible; allow resend after cooldown.
- Network unavailable: preserve form state and offer retry.
- Rate limited: show a wait message; do not loop resend attempts.
- Duplicate taps: one in-flight request per action.
- Passwords and OTPs must never be logged, put into analytics, written to Room, or stored in profile metadata.
- Use password input semantics, content descriptions for icon-only buttons, appropriate IME actions, and readable contrast.
- OTP cells must support autofill/paste and TalkBack without forcing six separate inaccessible focus targets.

## 9. Acceptance tests

### Visual/interaction parity
- Welcome carousel shows all three exact slides and rotates at the correct interval; dot taps select the slide.
- Welcome CTA order, typography, margins, button shape, fields, chips, success illustration and error animations match the HTML.
- Screen transitions, keyboard appearance, small-height scrolling and safe-area layout work on the target phone.
- Sign-in does not show a sign-up form; auth is not embedded inside DexCalc AI.

### Auth integration
- Create a real test account, receive a real Supabase confirmation email, enter a real OTP and verify successfully.
- Confirm an unverified user cannot sign in when confirmation is enabled.
- Sign in with the new email/password and confirm session is restored after force-stop/reopen.
- Wrong password gives an error, not fake success.
- Forgot password sends a real recovery OTP; valid OTP permits password change; the new password signs in; old password no longer signs in.
- Resend is throttled; expired/wrong OTP is handled correctly.
- Google sign-in is tested end-to-end if the provider is configured; otherwise report exact missing setup.

### Profile and RLS
- Signup creates one profile row only after verified session exists.
- Save multiple categories and verify exact stable keys persist.
- Skip writes empty array and `onboarding_completed=true`.
- Sign out/in restores the same profile and route state.
- User A cannot SELECT/UPDATE User B's profile. Anonymous users cannot access profiles.
- A profile-write failure can be retried without creating duplicate rows or losing category selection.

### Regression/security
- AI protected endpoints receive the current Bearer JWT after sign-in and after token refresh.
- No secret key is present in APK, Gradle BuildConfig, resources, source files or logs.
- Existing local calculator, saved calculation, plans, calendar, reminder, notifications and widgets still work.
- Run `:app:testDebugUnitTest`, build debug/release, and perform physical-device auth tests.

## 10. Explicit out-of-scope items

- Do not change the DexCalc AI screen, agent conversation renderer, agent tool registry, Vercel provider, calculators, plans, scheduling, notification system, widgets, app navigation or themes.
- Do not replace existing settings screens.
- Do not create a second Supabase project or a new Vercel backend.
- Do not store financial values in onboarding preferences.
- Do not add extra onboarding categories or marketing permissions not present in the reference.

## 11. Delivery report required from AI Studio

Return:
1. Exact files changed and why.
2. Supabase Kotlin SDK version and exact Auth method/OTP type constants used.
3. Confirmation of signup, password sign-in, OTP verification, password recovery and session persistence tests.
4. Proof that profile data is stored in `public.profiles` using the authenticated user ID and RLS.
5. Which Supabase dashboard settings were inspected and which still require manual action.
6. Google OAuth state: working or missing configuration.
7. Unit test, debug build and release build results.
8. Any physical-device verification still outstanding.

**Do not report “complete” just because the Compose screens render. The real email, real OTP, session, profile write, RLS and returning-user routing must all be tested.**
