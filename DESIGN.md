---
name: ExpressAi
description: The back office for a business that runs on WhatsApp — flat, fast, one green signal.
colors:
  signal-green: "#25D366"
  signal-green-press: "#1ebe5d"
  signal-green-ink: "#052e16"
  signal-green-text: "#008236"
  signal-green-tint: "#f0fdf4"
  paper: "#ffffff"
  surface-dim: "#fafafa"
  ink: "#18181b"
  ink-muted: "#71717a"
  ink-faint: "#a1a1aa"
  hairline: "#f4f4f5"
  hairline-strong: "#e4e4e7"
  night: "#09090b"
  night-surface: "#18181b"
  night-hairline: "#27272a"
  night-ink: "#f4f4f5"
  night-ink-muted: "#a1a1aa"
  danger: "#ef4444"
  warning: "#f59e0b"
typography:
  headline:
    fontFamily: "Geist, Arial, Helvetica, sans-serif"
    fontSize: "24px"
    fontWeight: 700
    lineHeight: 1.25
  title:
    fontFamily: "Geist, Arial, Helvetica, sans-serif"
    fontSize: "18px"
    fontWeight: 600
    lineHeight: 1.35
  body:
    fontFamily: "Geist, Arial, Helvetica, sans-serif"
    fontSize: "14px"
    fontWeight: 400
    lineHeight: 1.5
  label:
    fontFamily: "Geist, Arial, Helvetica, sans-serif"
    fontSize: "12px"
    fontWeight: 500
    lineHeight: 1.4
  mono:
    fontFamily: "Geist Mono, monospace"
    fontSize: "13px"
    fontWeight: 400
    lineHeight: 1.5
rounded:
  sm: "6px"
  md: "8px"
  lg: "12px"
  full: "9999px"
spacing:
  xs: "4px"
  sm: "8px"
  md: "16px"
  lg: "24px"
components:
  button-primary:
    backgroundColor: "{colors.signal-green}"
    textColor: "{colors.signal-green-ink}"
    rounded: "{rounded.md}"
    padding: "8px 16px"
    typography: "{typography.body}"
  button-primary-hover:
    backgroundColor: "{colors.signal-green-press}"
  button-outline:
    backgroundColor: "{colors.paper}"
    textColor: "{colors.ink}"
    rounded: "{rounded.md}"
    padding: "6px 12px"
  card:
    backgroundColor: "{colors.paper}"
    rounded: "{rounded.lg}"
    padding: "24px"
  input:
    backgroundColor: "{colors.paper}"
    textColor: "{colors.ink}"
    rounded: "{rounded.md}"
    padding: "8px 12px"
  nav-item-active:
    backgroundColor: "{colors.signal-green-tint}"
    textColor: "{colors.signal-green-text}"
    rounded: "{rounded.md}"
    padding: "10px 12px"
---

# Design System: ExpressAi

## 1. Overview

**Creative North Star: "The Back Office"**

ExpressAi's dashboard is the quiet room behind the shop after hours: dark, fast, organized. The customer-facing storefront is WhatsApp itself; this interface is where a non-technical owner steps in, checks that the bot is working, adjusts something, and gets back to their day — usually from a phone. **The dark room is the dashboard's default**; the light room remains one toggle away and fully specified. The system is built from zinc: flat neutral surfaces (Night `#09090b` page, Night Surface `#18181b` panels) drawn with 1px hairline borders, switched by an app-level `.dark` class, never by OS preference. Against that calm, exactly one color speaks: **Signal Green** (`#25D366`), the WhatsApp green, glowing against the dark and marking the live and the actionable — primary buttons, focus rings, the active nav item, icon-led sidebar rows. Where money and messages move, the green is there; everywhere else, zinc.

The register is product ("sharp, fast, pro" per PRODUCT.md): density is welcome, ceremony is not. Controls are quick and unceremonious — small targets, tight padding, instant color transitions, no choreography. The system explicitly rejects the **Enterprise SaaS** look: no settings mazes, no dense multi-pane admin chrome, no jargon-heavy panels that intimidate a solo owner. It equally refuses AI-startup theatrics; the marketing landings may use gradients, but the dashboard never does.

**Key Characteristics:**
- Flat, border-drawn zinc surfaces in a light and a dark room
- One accent: Signal Green, reserved for actions and live state
- 14px UI baseline, dense but never cramped
- Mobile-first for real: every surface genuinely usable on a phone
- Instant, unceremonious interactions (150–200ms color transitions only)

## 2. Colors

A restrained zinc-neutral system with a single functional accent and a small semantic vocabulary.

### Primary
- **Signal Green** (#25D366): The one voice. Primary button fills, focus rings (`ring-2`), live/connected indicators — and in the dark room, green text and icons (8.9:1 on Night Surface). It means "this is the thing that acts" — never decoration.
- **Signal Green Press** (#1ebe5d): Hover/press shade of Signal Green on buttons. This is the canonical hover value; retire the stray `#1ebd5a` variant on sight.
- **Signal Green Ink** (#052e16): Button text on Signal Green fills (7.5:1). The fill stays the exact brand green; the label carries the contrast.
- **Signal Green Text** (#008236, Tailwind `green-700`): Green text and links on light surfaces (4.9:1 on Paper). Raw #25D366 as text is dark-room-only; pair as `text-green-700 dark:text-[#25D366]`.
- **Signal Green Tint** (#f0fdf4): Whisper-quiet green wash behind the active nav item in the light room; the dark room uses `#25D366` at 10% opacity instead.

### Neutral
- **Paper** (#ffffff): Light-room page and card background.
- **Surface Dim** (#fafafa): Light-room hover states and recessed panels (zinc-50).
- **Ink** (#18181b): Light-room primary text (zinc-900).
- **Ink Muted** (#71717a): Secondary text and descriptions (zinc-500). Floor for body-size text on Paper — anything lighter is decoration-only.
- **Ink Faint** (#a1a1aa): Placeholder and disabled text (zinc-400); dark-room secondary text.
- **Hairline** (#f4f4f5): Light-room card borders (zinc-100); also dark-room primary text.
- **Hairline Strong** (#e4e4e7): Light-room input and control borders (zinc-200).
- **Night** (#09090b): Dark-room page background (zinc-950).
- **Night Surface** (#18181b): Dark-room cards and inputs (zinc-900).
- **Night Hairline** (#27272a): Dark-room card borders (zinc-800); input borders step up to zinc-700 (#3f3f46).

### Semantic
- **Danger** (#ef4444): Errors and destructive actions, with red-50/red-900-30 washes for alert surfaces.
- **Warning** (#f59e0b): Cautions, with amber-50/amber-900-20 washes.

### Named Rules
**The One Signal Rule.** Signal Green appears on at most ~10% of any screen and only where something acts or is live: primary button, focus ring, active nav, connection state. A second accent color is forbidden; a decorative use of green is forbidden.

**The Two Rooms Rule.** Dark mode is a scoped class (`.dark`), toggled by the app — never by `prefers-color-scheme`. The dashboard (app.* origin) defaults to the dark room; marketing pages default to light; the user's stored toggle always wins. Every surface must be specified for both rooms; a component missing its `dark:` counterpart is unfinished.

## 3. Typography

**UI Font:** Geist (with Arial, Helvetica fallback)
**Mono Font:** Geist Mono (codes, tokens, technical values)

**Character:** One family, tuned tight. Geist carries everything — headings, buttons, labels, data — at a compact product scale. No display font, no pairing, no fluid clamp sizes; this is a tool, not a poster.

### Hierarchy
- **Headline** (700, 24px, 1.25): Page titles. One per screen.
- **Title** (600, 18px, 1.35): Section and card headings; 16px/600 for compact panel headers.
- **Body** (400, 14px, 1.5): The workhorse. Forms, tables, descriptions, buttons. Prose blocks cap at 65–75ch.
- **Label** (500, 12px, 1.4): Field labels, badges, table headers, metadata.
- **Mono** (400, 13px): API keys, phone IDs, template names — anything the owner copies.

### Named Rules
**The Fourteen Rule.** UI text is 14px by default. 12px is for labels and metadata only. Sizes above 24px belong to marketing pages, not the back office.

## 4. Elevation

Flat by doctrine. Depth is drawn, not cast: 1px hairline borders separate surfaces, and surface tone (Paper vs Surface Dim; Night vs Night Surface) does the layering. Cards are `border` + `rounded-lg`, never shadowed. The only permitted shadows are on true overlays — modals, dropdowns, popovers — where a soft ambient shadow plus a scrim (`bg-black/30`) signals "above the page."

### Named Rules
**The Drawn Depth Rule.** If a resting element needs to look separate, give it a border or a different surface tone. A `box-shadow` on anything that isn't an overlay is a bug.

## 5. Components

Quick and unceremonious: small targets, tight padding, `transition-colors` and nothing slower. Every interactive component specifies default, hover, focus-visible, and disabled in both rooms.

### Buttons
- **Shape:** Gently rounded (8px), text 14px medium, padding 8px 16px.
- **Primary:** Signal Green fill, Signal Green Ink text (#052e16 — never white, 2:1); hover deepens to Signal Green Press (#1ebe5d); disabled at 50% opacity. Reserved for the screen's main action.
- **Outline:** Paper/Night Surface fill, hairline-strong border, Ink text; hover to Surface Dim. The default for secondary actions.
- **Destructive:** Danger red, same geometry. Never adjacent-twin styling with primary.
- **Focus:** `focus:ring-2` in Signal Green (Danger red on destructive).

### Cards / Containers
- **Corner Style:** 12px (`rounded-xl`).
- **Background:** Paper / Night Surface.
- **Border:** 1px Hairline (light) / Night Hairline (dark).
- **Shadow Strategy:** None (see Elevation).
- **Internal Padding:** 24px desktop, stepping to 12–20px on mobile (`p-3 md:p-5` patterns).

### Inputs / Fields
- **Style:** 1px Hairline Strong border (zinc-700 in dark), 8px radius, 8px 12px padding, 14px text, Paper/Night Surface background, Ink Faint placeholders.
- **Focus:** 2px Signal Green ring, border stays put; instant transition.
- **Error:** Danger border + 12px Danger caption below.

### Navigation
- **Sidebar:** 224px fixed, Paper/near-Night background, hairline right border. Links are icon-led rows (18px stroke icon + 14px medium label, 8px radius); idle Ink Muted with faint icons, hover Surface Dim; active gets Signal Green Text on Signal Green Tint (raw green on 10% green in the dark room). On mobile it slides over content with a `bg-black/30` scrim.
- **Top bar:** 64px, hairline bottom border, houses the mobile menu trigger.

### Status Badges
- **Style:** 12px medium text on `rounded-full` pills; semantic washes (green-100/green-900-40 for live, amber for pending, red for failed) with matching dark-room variants.

## 6. Do's and Don'ts

### Do:
- **Do** keep Signal Green under ~10% of any screen, on actions and live state only (The One Signal Rule).
- **Do** specify every new surface in both rooms — light and `dark:` — before calling it done (The Two Rooms Rule).
- **Do** build phone-first: test every dashboard surface at 375px; owners run their business from a phone (PRODUCT.md: "The phone is the desk").
- **Do** hold body text at ≥4.5:1 — Ink or Ink Muted on Paper, Night Ink or Ink Faint on Night; nothing lighter carries information.
- **Do** put Signal Green Ink (#052e16) text on every Signal Green fill — buttons, avatars, active toggles. White on #25D366 is 2:1 and prohibited.
- **Do** use `#1ebe5d` as the only hover shade of Signal Green.
- **Do** give every screen one clear primary action — a single green button (PRODUCT.md: "One clear next action").

### Don't:
- **Don't** build the **Enterprise SaaS** look PRODUCT.md forbids: no multi-level settings trees, no dense toolbar stacks, no ten-tab admin panels. If a screen needs a manual, it's wrong.
- **Don't** cast shadows on resting elements — borders and surface tone only (The Drawn Depth Rule).
- **Don't** set raw #25D366 text on light surfaces (~1.9:1). Green text in the light room is always Signal Green Text (#008236 / `green-700`); the wordmark logo is the sole exemption.
- **Don't** add a second accent hue to the dashboard. Semantic red and amber are states, not accents.
- **Do** show each assistant as its pet (the landing's `AssistantMascot`) in the colour its owner chose from `lib/assistant-pets.ts`, or as its photo; an assistant with neither is the green pet. The pet's colour is the assistant's identity, not an accent: it lives on the pet's body only and never tints buttons, focus rings, chips, nav or text, so the One Signal Rule holds whatever colour is chosen. Lists draw the pet still; only the pet in an assistant's page header, and the one offered beside the phone below it, floats and blinks (`.pet-live`), and never under `prefers-reduced-motion`.
- **Do** treat dragging the pet onto a channel card as an extra, never the only path: everything that accepts a drop keeps its own button (tap and keyboard), the pet is not a focusable control, and drop zones highlight in Signal Green, never in the pet's colour. Nothing animates back after a drop.
- **Do** let the pet beside the phone be pressed: it walks to the phone and jumps in while the request runs, walks back if the request fails, and does not move under reduced motion. A button with a text label does the same.
- **Don't** use gradients, `background-clip: text`, glassmorphism, or colored side-stripe borders anywhere in the dashboard; gradient language belongs to the marketing landings alone.
- **Don't** animate anything but colors and position on interaction; no entrance choreography — the back office loads into work, instantly.

## 7. The Marketing Landing (www)

Redesigned 2026-12-06 from the owner's sketch: one character, one promise. The landing is **not** a feature catalog; it is the wordmark, the assistant and "Your 24/7 assistant for your business", then three lines and a WhatsApp close.

- **The Assistant mascot** (`components/landing/AssistantMascot.tsx`): a Signal Green blob that is also a chat bubble (tail at its lower left), white eyes with Signal Green Ink pupils, a nose dot and a smile. It is the brand's one illustration; reuse the component, never redraw it. Its eyes follow a fine pointer; it floats and blinks, and stops under `prefers-reduced-motion`.
- **The greeting** is the page's one authored moment: typing dots, then the assistant states the visitor's real local time. No other entrance animation on the page.
- **Type** is Geist at poster scale: 800 weight, -0.035em tracking, up to `text-7xl` for the hero only. "24/7" is the one green word (Signal Green Text on Paper).
- **Structure**: a light hero, a hairline-ruled "day" list stamped with times in Geist Mono (the times carry information), and a Night close + footer. No cards, no icon tiles, no gradients, no pricing table, no eyebrow labels.
- **One action**: every CTA opens WhatsApp with the assistant (`waMeHref`). The header is the wordmark plus a single "Menu" disclosure (anchors, WhatsApp, guide, sign-in, language).
- **The simulator** (`components/landing/BotSimulator.tsx`, `#simulator`): the visitor picks the mascot's colour (seven palettes, each with its own legible ink), describes the business and watches a scripted booking. It runs entirely in the browser (keyword-detected business type, no model call), is labelled "Simulación", and shows only real product behaviour: calendar check, booking mirrored to Google Calendar, day-before reminder, then the advice to connect the calendar. The chosen colour may tint the assistant's bubbles; product chrome stays zinc + Signal Green.
