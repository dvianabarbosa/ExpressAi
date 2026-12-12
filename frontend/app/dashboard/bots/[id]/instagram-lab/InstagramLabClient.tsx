"use client";

import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import Link from "next/link";
import { useLanguage } from "@/lib/language-context";
import { translations, type TranslationKey } from "@/lib/translations";

// ── Wire types ───────────────────────────────────────────────────────────────
// Field-for-field with com.expressai.web.instagram.InstagramLabDtos. Instants arrive as ISO-8601
// strings; every Optional on the Java side arrives as null.

interface TemplateField {
  name: string;
  maxChars: number;
  required: boolean;
}

interface LabTemplate {
  key: string;
  displayName: string;
  fields: TemplateField[];
  palettes: string[];
  /** True for an artboard a fresh generation no longer offers but an already-saved post may
   *  still be drawn on — the photo templates. It rides the contract only so such a post can
   *  resolve its field limits, so it is never offered as a *choice*: the pickers filter it out
   *  while {@link templateByKey} keeps resolving it. */
  retired?: boolean;
}

/** One image of a post: the artboard that drew it, the copy on it, and whether the owner
 *  replaced it with a retouched upload. A single post is a deck of one. */
interface LabSlide {
  templateKey: string;
  fields: Record<string, string>;
  customImage: boolean;
  /** Whether a picture is already stored under this slide's photo slot. Only ever true on a
   *  photo artboard, and false on one whose photo has not been drawn yet — which is why the
   *  photo controls key off the template rather than off this. */
  hasPhoto: boolean;
}

interface LabPost {
  id: string;
  /** GENERATING | DRAFT | SCHEDULED | PUBLISHING | PUBLISHED | FAILED. A row that is still
   *  GENERATING — and one whose generation FAILED before it produced anything — carries an
   *  *empty* `slides` list, so every read of a slide below tolerates one. */
  status: string;
  palette: string;
  slides: LabSlide[];
  caption: string;
  hashtags: string[];
  ownerNote: string | null;
  scheduledAt: string | null;
  scheduledTimezone: string | null;
  igMediaId: string | null;
  publishedAt: string | null;
  failureReason: string | null;
  createdAt: string;
  /** TEMPLATE | AI — how this post's images were made, fixed at generation and never changed by
   *  an edit. An AI post has no artboard: each slide is a whole poster the image model composed,
   *  which is why the composer hides the template and palette pickers on one. */
  designMode: string;
}

interface GridCell {
  imageUrl: string;
  takenAt: string | null;
}

interface BotSummary {
  name: string;
  instagramConnected?: boolean;
  brandBackground?: string | null;
  instagramUsername?: string | null;
  dailyReminderTimezone?: string | null;
}

/** One slide of the working copy. `sourceIndex` is the position this slide holds in the *stored*
 *  deck: the backend reads it to keep an image it already drew instead of redrawing it, and null
 *  means "this one is new, draw it". A deleted slide is simply absent from the list. */
interface DraftSlide {
  templateKey: string;
  fields: Record<string, string>;
  sourceIndex: number | null;
}

/** The composer's working copy of a post. Hashtags are held as the one text line the owner edits
 *  and split on save, so typing a space mid-tag does not fragment the list under the cursor. The
 *  palette is deck-wide — every slide of a carousel is drawn in the same one. */
interface Draft {
  palette: string;
  slides: DraftSlide[];
  caption: string;
  hashtags: string;
}

type Busy =
  | "generate"
  | "save"
  | "publish"
  | "schedule"
  | "cancel"
  | "delete"
  | "upload"
  | "retry"
  | "photoRegenerate"
  | "photoUpload"
  | "designRegenerate"
  | null;

// ── Presentation constants ───────────────────────────────────────────────────

const CARD =
  "bg-white dark:bg-zinc-900 rounded-xl border border-zinc-100 dark:border-zinc-800 p-6";
const INPUT =
  "w-full border border-zinc-200 dark:border-zinc-700 rounded-lg px-3 py-2 text-sm outline-none " +
  "focus:ring-2 focus:ring-[#25D366] transition-colors dark:bg-zinc-900 dark:text-zinc-100 " +
  "dark:placeholder-zinc-500 disabled:opacity-50";
const LABEL = "block text-xs font-medium text-zinc-500 dark:text-zinc-400 mb-1.5";
const PRIMARY_BUTTON =
  "bg-[#25D366] text-[#052e16] text-sm font-medium px-4 py-2 rounded-lg hover:bg-[#1ebe5d] " +
  "transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] " +
  "focus-visible:ring-offset-2 dark:focus-visible:ring-offset-zinc-950 " +
  "disabled:opacity-40 disabled:cursor-not-allowed";
const SECONDARY_BUTTON =
  "text-sm border border-zinc-200 dark:border-zinc-700 px-4 py-2 rounded-lg " +
  "hover:bg-zinc-50 dark:hover:bg-zinc-800 transition-colors focus-visible:outline-none " +
  "focus-visible:ring-2 focus-visible:ring-[#25D366] disabled:opacity-40 " +
  "disabled:cursor-not-allowed";
const DANGER_BUTTON =
  "text-sm text-red-600 dark:text-red-400 border border-red-200 dark:border-red-900 px-4 py-2 " +
  "rounded-lg hover:bg-red-50 dark:hover:bg-red-900/30 transition-colors " +
  "focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-red-500 " +
  "disabled:opacity-40 disabled:cursor-not-allowed";

// The composer's two segmented controls — what shape to generate, and what draws it. One border
// around the pair, the chosen option filled with ink rather than the accent: DESIGN.md keeps
// Signal Green for the one signal per screen, and a toggle is not it.
const SEGMENTED_GROUP =
  "flex gap-1 rounded-lg border border-zinc-200 dark:border-zinc-700 p-1";
const segmentedOption = (chosen: boolean) =>
  "flex-1 rounded-md px-3 py-1.5 text-sm transition-colors focus-visible:outline-none "
  + "focus-visible:ring-2 focus-visible:ring-[#25D366] disabled:opacity-40 "
  + (chosen
    ? "bg-zinc-900 text-white font-medium dark:bg-zinc-100 dark:text-zinc-900"
    : "text-zinc-500 dark:text-zinc-400 hover:bg-zinc-50 dark:hover:bg-zinc-800");

// The preview pane's slide arrows: quick, unceremonious navigation. (The filmstrip reorders by
// drag, not arrows — see the slide-drag handlers below.)
const PREVIEW_ARROW =
  "absolute top-1/2 -translate-y-1/2 h-8 w-8 rounded-full border border-zinc-200 " +
  "dark:border-zinc-700 bg-white/90 dark:bg-zinc-900/90 text-sm text-zinc-700 dark:text-zinc-200 " +
  "hover:bg-white dark:hover:bg-zinc-900 transition-colors focus-visible:outline-none " +
  "focus-visible:ring-2 focus-visible:ring-[#25D366] disabled:opacity-30 " +
  "disabled:cursor-not-allowed";

// Signal Green marks the published state, amber (#f59e0b) the pending one and danger (#ef4444)
// the failure — DESIGN.md's semantic vocabulary. Each pairs a tint with ink dark enough to clear
// AA on it; raw #25D366 as text is dark-room-only, hence green-700 in the light room.
const STATUS_CHIP: Record<string, string> = {
  GENERATING: "bg-amber-100 text-amber-800 dark:bg-amber-500/15 dark:text-amber-400",
  DRAFT: "bg-zinc-100 text-zinc-600 dark:bg-zinc-800 dark:text-zinc-300",
  SCHEDULED: "bg-amber-100 text-amber-800 dark:bg-amber-500/15 dark:text-amber-400",
  PUBLISHING: "bg-amber-100 text-amber-800 dark:bg-amber-500/15 dark:text-amber-400",
  PUBLISHED: "bg-green-100 text-green-700 dark:bg-[#25D366]/15 dark:text-[#25D366]",
  FAILED: "bg-red-100 text-red-700 dark:bg-red-500/15 dark:text-red-400",
};

const STATUS_LABEL: Record<string, TranslationKey> = {
  GENERATING: "instagramLabStatusGenerating",
  DRAFT: "instagramLabStatusDraft",
  SCHEDULED: "instagramLabStatusScheduled",
  PUBLISHING: "instagramLabStatusPublishing",
  PUBLISHED: "instagramLabStatusPublished",
  FAILED: "instagramLabStatusFailed",
};

// Palette and field names arrive from the backend as stable slugs. These map them onto translated
// labels and fall back to the slug itself, so a template added backend-side still renders rather
// than showing a blank label.
const PALETTE_LABEL: Record<string, TranslationKey> = {
  "signal-green": "instagramLabPaletteSignalGreen",
  "zinc-dark": "instagramLabPaletteZincDark",
  "paper-light": "instagramLabPalettePaperLight",
  "terracotta": "instagramLabPaletteTerracotta",
  "cream": "instagramLabPaletteCream",
  "deep-blue": "instagramLabPaletteDeepBlue",
  "brand": "instagramLabPaletteBrand",
};

const FIELD_LABEL: Record<string, TranslationKey> = {
  headline: "instagramLabFieldHeadline",
  body: "instagramLabFieldBody",
  price: "instagramLabFieldPrice",
  // Photo artboards only: what the image model was told to draw. Editing it and regenerating the
  // photo is how an owner steers the picture, so it is a field like any other.
  image_brief: "instagramLabFieldImageBrief",
  // design_brief has no entry on purpose: it is never rendered as a field — the owner steers it
  // in the compose card, before generating — it only rides the draft for the save contract.
};

/** The artboard key an AI-designed slide carries — `InstagramTemplates.AI_DESIGN.key()`. */
const AI_TEMPLATE_KEY = "ai-design";

/** The AI slide's field set, hardcoded rather than read off GET /templates.
 *
 *  <p>`ai-design` is deliberately absent from both contract lists — it is not an artboard anyone
 *  can pick, so no picker may offer it — and the contract is the only channel a template's limits
 *  travel on. So this is a third copy of a dual-maintenance constant: it must move in step with
 *  `InstagramTemplates.AI_DESIGN` (backend, authoritative — it is what the edit endpoint
 *  validates against) exactly the way `frontend/lib/ig-templates` moves with the rest of
 *  `InstagramTemplates`. design_brief is carried for the save contract but never rendered as an
 *  editable field — the owner steers the design in the compose card, before generating. */
const AI_TEMPLATE: LabTemplate = {
  key: AI_TEMPLATE_KEY,
  displayName: "AI design",
  fields: [
    { name: "design_brief", maxChars: 300, required: true },
    { name: "headline", maxChars: 60, required: true },
    { name: "body", maxChars: 140, required: false },
    { name: "price", maxChars: 12, required: false },
    // Newline-joined vignette micro-copy. Hidden like design_brief, but it must be named here
    // or trimmedFields would drop it from every save — losing the vignette text on the first
    // caption edit.
    { name: "scene_text", maxChars: 300, required: false },
  ],
  // Never offered: an AI post's palette steered the composition once, at generation, and the
  // backend refuses to change it afterwards — so the composer shows no palette picker at all.
  palettes: [],
};

/** The artboard size every template renders at (mirrors `InstagramTemplates.RENDER_WIDTH/HEIGHT`
 *  backend-side — same dual-maintenance contract as the field limits). An uploaded retouch must
 *  match it exactly so the grid framing survives the round-trip. */
const RENDER_WIDTH = 1080;
const RENDER_HEIGHT = 1350;

/** Instagram's own ceiling for an image, and the backend's for both upload endpoints. */
const MAX_UPLOAD_BYTES = 8 * 1024 * 1024;

/** The shortest side an owner-supplied *photo* may have (mirrors
 *  `ReplaceSlidePhotoService.MIN_SHORT_SIDE`). The artboard crops the picture to fill its photo
 *  slot, so anything smaller is upscaled into a blur. Deliberately not the exact
 *  {@link RENDER_WIDTH}x{@link RENDER_HEIGHT} a retouched *composite* must match: a photo is
 *  cropped into the design, a composite replaces it whole. */
const MIN_PHOTO_SHORT_SIDE = 1080;

/** Reads the pixel size of a picked file, or null when the browser cannot decode it. */
function imageDimensions(file: File): Promise<{ width: number; height: number } | null> {
  return new Promise((resolve) => {
    const url = URL.createObjectURL(file);
    const image = new Image();
    image.onload = () => {
      URL.revokeObjectURL(url);
      resolve({ width: image.naturalWidth, height: image.naturalHeight });
    };
    image.onerror = () => {
      URL.revokeObjectURL(url);
      resolve(null);
    };
    image.src = url;
  });
}

/** Instagram's profile grid eats ~40px off each side of a 1080x1350 creative, so a thumbnail shows roughly 1000/1080 of the artboard.
 *  Scaling the cell's image by 1080/1000 inside a clipped 4:5 box reproduces that crop, which is
 *  the whole point of the grid preview: text that sits near an edge is gone in the thumbnail
 *  even though the opened post still shows it. */
const THUMBNAIL_CROP_SCALE = 1.08;

const EDITABLE_STATUSES = ["DRAFT", "SCHEDULED", "FAILED"];

/** A post whose *generation* failed, as opposed to one Instagram refused at publish. Both wear
 *  FAILED and only the empty deck tells them apart: a generation that never produced a creative
 *  leaves no slides behind, and that is exactly the row `retry-generate` accepts. */
function isGenerationFailure(post: LabPost): boolean {
  return post.status === "FAILED" && (post.slides?.length ?? 0) === 0;
}

/** How the Lab waits on work it cannot hold a request open for. Recovery is short — the backend
 *  either saved the row moments after the pipe dropped or it never will. Following a generation
 *  is long: the model call plus a carousel's renders run on a backend worker and the row sits in
 *  GENERATING for up to ten minutes, matching the backend's own stuck-row sweeper (which fails a
 *  stuck row out at ten minutes) — so polling covers the full window and a stuck skeleton always
 *  resolves on its own, without needing a reload. */
const POLL_INTERVAL_MS = 3000;
const RECOVERY_POLL_ATTEMPTS = 8;
const GENERATION_POLL_ATTEMPTS = 200;

/** The carousel artboards are position-sensitive: a deck opens on a cover, an optional closing
 *  slide is only ever last, and everything between is an item. Mirrors
 *  CreativeBriefValidator.carouselViolations — the composer disables the moves the backend would
 *  refuse rather than letting the owner discover them as a 400. */
const CAROUSEL_COVER = "carousel-cover";
const CAROUSEL_ITEM = "carousel-item";
const CAROUSEL_PHOTO_ITEM = "carousel-photo-item";
const CAROUSEL_CTA = "carousel-cta";
/** InstagramPost.MAX_SLIDES and CreativeBriefValidator.MIN_EDIT_SLIDES. */
const MAX_SLIDES = 10;
const MIN_CAROUSEL_SLIDES = 2;

/** Whether a template key belongs to the carousel family. Read off the key rather than off the
 *  fetched contract so it still answers before /templates has landed. */
function isCarouselKey(key: string): boolean {
  return key.startsWith("carousel-");
}

/** Whether a template draws over a photograph — the client-side mirror of
 *  `InstagramTemplates.isPhotoTemplate`. Read off the key for the same reason as
 *  {@link isCarouselKey}: it has to answer before /templates has landed. */
function isPhotoTemplate(key: string): boolean {
  return key.startsWith("photo-") || key === CAROUSEL_PHOTO_ITEM;
}

/** Whether the renderer draws an "n/of" marker on this artboard — the client-side mirror of
 *  `InstagramSlideRenderSupport.declaresPageNumber`. Both numbered item artboards carry one; a
 *  cover and a closing CTA are not "2 of 6" of anything. Missing the photo variant here would
 *  have the composer predict "no redraw" for a reordered illustrated slide the backend does
 *  redraw. */
function declaresPageNumber(key: string): boolean {
  return key === CAROUSEL_ITEM || key === CAROUSEL_PHOTO_ITEM;
}

/** Above this many characters a template field gets a textarea; at or below it, a one-line
 *  input — a headline is drawn onto the artboard as a single line, so a newline in it is
 *  never what the owner meant. */
const SINGLE_LINE_MAX_CHARS = 60;

// ── Helpers ──────────────────────────────────────────────────────────────────

type Locale = (typeof translations)[keyof typeof translations];

/** Reads a translation looked up by a computed key. A handful of entries in translations.ts are
 *  nested objects rather than strings, so a computed lookup is `string | object` to the type
 *  checker; every key resolved this way here is a plain string, and an unexpected object falls
 *  back to the key rather than crashing the render. */
function text(t: Locale, key: TranslationKey): string {
  const value = t[key];
  return typeof value === "string" ? value : key;
}

/** The proxy routes answer failures as {error}, carrying the backend's own message — an expired
 *  token and a caption over the limit are different problems, so the message is surfaced as-is.
 *
 *  <p>Unwrapped one level deeper than that, because not every route the Lab calls flattens the
 *  backend's body: `/api/bots/[id]` puts the raw response text into `error`, so a plain read of
 *  `error` would put `{"message":"Bot not found: …"}` on screen verbatim, braces and all. That
 *  route is shared with the rest of the dashboard and is not this feature's to reshape. */
async function readError(res: Response, fallback: string): Promise<string> {
  try {
    const body = await res.json();
    const outer = typeof body?.error === "string" ? body.error.trim() : "";
    if (outer) {
      try {
        const inner = JSON.parse(outer);
        const nested = inner?.message || inner?.error;
        if (typeof nested === "string" && nested.trim()) return nested;
      } catch {
        // `error` was already a plain message, which is the usual case.
      }
      return outer;
    }
  } catch {
    // not JSON; fall through
  }
  return fallback;
}

/** Splits the hashtag line into tokens, prefixing the "#" the owner may not have typed. Nothing
 *  else is normalised: the tokens are published verbatim, appended to the caption. */
/** The named fields, trimmed, with the blank ones dropped — the same shape `save` PATCHes, so
 *  comparing two of these answers "would saving change anything?" rather than "are these two
 *  objects identical?". */
function trimmedFields(fields: Record<string, string>, names: string[]): Record<string, string> {
  const out: Record<string, string> = {};
  for (const name of names) {
    const value = (fields[name] ?? "").trim();
    if (value) out[name] = value;
  }
  return out;
}

/** Same names, same values — "would saving change this slide's copy?" rather than "are these two
 *  objects identical?". Both sides come through {@link trimmedFields} first. */
function sameFields(a: Record<string, string>, b: Record<string, string>): boolean {
  const names = Object.keys(a);
  return names.length === Object.keys(b).length && names.every((name) => a[name] === b[name]);
}

/** Order-sensitive equality for two hashtag lists — reordering them is a real edit. */
function sameList(a: string[], b: string[]): boolean {
  return a.length === b.length && a.every((value, i) => value === b[i]);
}

function parseHashtags(line: string): string[] {
  return line
    .split(/\s+/)
    .map((tag) => tag.trim().replace(/^#+/, ""))
    .filter((tag) => tag.length > 0)
    .map((tag) => `#${tag}`);
}

/** Reads an instant back as the wall-clock date and time of the given IANA zone, for the date and
 *  time inputs. Returns null on a zone the browser rejects — the owner can type a timezone. */
function instantToLocalParts(iso: string, timeZone: string): { date: string; time: string } | null {
  try {
    const parts = new Intl.DateTimeFormat("en-CA", {
      timeZone,
      year: "numeric",
      month: "2-digit",
      day: "2-digit",
      hour: "2-digit",
      minute: "2-digit",
      hour12: false,
    }).formatToParts(new Date(iso));
    const get = (type: string) => parts.find((p) => p.type === type)?.value ?? "";
    // hour12:false renders midnight as "24" in some engines; the <input type="time"> will not.
    const hour = get("hour") === "24" ? "00" : get("hour");
    if (!get("year") || !hour) return null;
    return { date: `${get("year")}-${get("month")}-${get("day")}`, time: `${hour}:${get("minute")}` };
  } catch {
    return null;
  }
}

/** `va` is a well-formed BCP-47 tag but an unassigned one, so Intl matches nothing and falls all
 *  the way through to English — a Valencian owner would read "Sep 15, 2026, 11:45 AM". Valencian
 *  is a shipped locale in this product, so map it onto the Catalan (Valencia) variant Intl does
 *  know; anything else passes through untouched. */
const INTL_LOCALE: Record<string, string> = { va: "ca-ES-valencia" };

/** Formats an instant in the zone it was scheduled against, so the owner reads back the same
 *  wall clock they typed rather than the browser's idea of it. */
function formatInstant(iso: string, timeZone: string | null, locale: string): string {
  try {
    return new Date(iso).toLocaleString(locale, {
      timeZone: timeZone || undefined,
      dateStyle: "medium",
      timeStyle: "short",
    });
  } catch {
    // An unusable timezone (or locale) must not blank the row; fall back to the browser's own.
    return new Date(iso).toLocaleString(undefined, { dateStyle: "medium", timeStyle: "short" });
  }
}

/** Mints a short-lived presigned GET for one slide's rendered JPEG. `slide` indexes the *stored*
 *  deck (null for a slide that has never been drawn — a freshly added one, which has no image to
 *  show yet), and `nonce` is bumped after every edit: the URL in hand is for the pre-edit object
 *  and would show the old image, or 403 once it expires, so it is never reused across an edit. */
function usePreviewUrl(botId: string, postId: string | null, slide: number | null, nonce: number) {
  // One request is identified by everything that can change what the bytes are. Holding the
  // answer *with* the key it answers, and reading it back only on a match, is what keeps a
  // pre-edit image (or the previous slide's) off the screen while the next URL is in flight —
  // without resetting state from inside the effect on every change.
  const key = postId && slide != null ? `${botId}|${postId}|${slide}|${nonce}` : null;
  const [resolved, setResolved] = useState<{ key: string; url: string | null } | null>(null);

  useEffect(() => {
    if (!key || !postId || slide == null) return;
    let cancelled = false;
    fetch(`/api/bots/${botId}/instagram-lab/posts/${postId}/preview-url?slide=${slide}`)
      .then((res) => (res.ok ? res.json() : null))
      .then((json) => {
        if (!cancelled) {
          setResolved({ key, url: typeof json?.url === "string" ? json.url : null });
        }
      })
      .catch(() => {
        if (!cancelled) setResolved({ key, url: null });
      });
    return () => {
      cancelled = true;
    };
  }, [botId, key, postId, slide]);

  const answered = resolved != null && resolved.key === key;
  return { url: answered ? resolved.url : null, loading: key != null && !answered };
}

/** One filmstrip thumbnail. A slide the owner just added has no `slide` index into the stored
 *  deck and therefore no image yet: it shows an empty frame until the next save draws it. */
function SlideThumb({
  botId,
  postId,
  slide,
  nonce,
  alt,
}: {
  botId: string;
  postId: string | null;
  slide: number | null;
  nonce: number;
  alt: string;
}) {
  const { url } = usePreviewUrl(botId, postId, slide, nonce);
  if (!url) {
    return <span className="block h-full w-full bg-zinc-100 dark:bg-zinc-800" aria-hidden="true" />;
  }
  // eslint-disable-next-line @next/next/no-img-element
  return <img src={url} alt={alt} className="h-full w-full object-cover" />;
}

/** How often the generating pane's status line moves on. Honest pacing, not progress theatre:
 *  the lines describe the pipeline's real stages, and the last one simply holds. */
const LOADING_MESSAGE_INTERVAL_MS = 3500;

/** The generating pane: a mosaic of flat squares lighting up in a staggered diagonal wave —
 *  DESIGN.md's flat, border-free language, with the single Signal Green accent on one square —
 *  over a rotating status line. Stands in the artboard's 4:5 box so nothing jumps when the
 *  image lands. The wave is plain animate-pulse offset per square; motion-reduce stills it and
 *  the status line still tells the story. */
function GeneratingMosaic({ messages }: { messages: string[] }) {
  const [messageIndex, setMessageIndex] = useState(0);
  useEffect(() => {
    const timer = setInterval(
      () => setMessageIndex((i) => Math.min(i + 1, messages.length - 1)),
      LOADING_MESSAGE_INTERVAL_MS,
    );
    return () => clearInterval(timer);
  }, [messages.length]);
  const COLS = 4;
  const ROWS = 5;
  return (
    <div className="flex h-full w-full flex-col items-center justify-center gap-6 p-8">
      <div className="grid w-full max-w-[160px] grid-cols-4 gap-1.5" aria-hidden="true">
        {Array.from({ length: COLS * ROWS }).map((_, i) => {
          const wave = (Math.floor(i / COLS) + (i % COLS)) * 120;
          return (
            <span
              key={i}
              className={`aspect-square rounded-sm animate-pulse motion-reduce:animate-none ${
                i === 6 ? "bg-[#25D366]" : "bg-zinc-200 dark:bg-zinc-700"
              }`}
              style={{ animationDelay: `${wave}ms`, animationDuration: "1.6s" }}
            />
          );
        })}
      </div>
      <p aria-live="polite" className="text-xs text-zinc-500 dark:text-zinc-400 text-center">
        {messages[Math.min(messageIndex, messages.length - 1)]}
      </p>
    </div>
  );
}

// ── Component ────────────────────────────────────────────────────────────────

export default function InstagramLabClient({ botId }: { botId: string }) {
  const { lang } = useLanguage();
  const t = translations[lang];
  const intlLocale = INTL_LOCALE[lang] ?? lang;

  const [bot, setBot] = useState<BotSummary | null>(null);
  const [templates, setTemplates] = useState<LabTemplate[]>([]);
  // The three deck-only artboards, kept apart from the six single-post ones: neither family is
  // ever valid where the other belongs, so the two lists are never merged into one dropdown.
  const [carouselTemplates, setCarouselTemplates] = useState<LabTemplate[]>([]);
  // Whether the backend will actually draw an image right now. Off by default in production: the
  // renderer launches Chromium, which the node has no headroom for. Everything else in the Lab —
  // publishing, scheduling, caption edits — keeps working while it is off.
  const [renderingEnabled, setRenderingEnabled] = useState(true);
  // The owner's plan-derived monthly generation allowance and what this UTC month has spent of
  // it. Both ride the template contract; null quota is the unlimited plan. The count is bumped
  // locally after each generate so the line stays honest without re-fetching the contract.
  const [monthlyQuota, setMonthlyQuota] = useState<number | null>(null);
  const [generationsUsed, setGenerationsUsed] = useState(0);
  const [posts, setPosts] = useState<LabPost[]>([]);
  const [grid, setGrid] = useState<GridCell[]>([]);
  const [selectedId, setSelectedId] = useState<string | null>(null);

  const [loading, setLoading] = useState(true);
  // The backend's own message when it had one, "" when it did not (rendered as the translated
  // fallback), null while nothing has failed.
  const [loadError, setLoadError] = useState<string | null>(null);
  // Backend messages are shown verbatim and are not translatable, so this holds a raw string.
  const [actionError, setActionError] = useState<string | null>(null);

  const [ownerNote, setOwnerNote] = useState("");
  // The owner's visual steer for the next AI-designed generation ("minimal, black background").
  // Asked before generating — steering the design after the fact is what Try-another-look and
  // the editor are for — and only sent in AI mode: an artboard has no composition to direct.
  const [designNote, setDesignNote] = useState("");
  const [draft, setDraft] = useState<Draft | null>(null);
  // What the *next* Generate should make. Deliberately not synced to the post on screen: an
  // existing post's shape is read off the post itself, and flipping this must not look like it
  // is about to turn the deck in the composer into a single image.
  const [mode, setMode] = useState<"single" | "carousel">("single");
  // How the *next* Generate should make its images: on one of our artboards, or by handing the
  // whole card to the image model. Not synced to the post on screen for the same reason `mode`
  // is not — an existing post's mode is read off `post.designMode`, and flipping this must not
  // look like it is about to redesign what is already in the composer.
  const [designMode, setDesignMode] = useState<"TEMPLATE" | "AI">("TEMPLATE");
  // Which slide of the deck the composer, the preview and the upload are pointed at.
  const [selectedSlide, setSelectedSlide] = useState(0);
  const [addSlideOpen, setAddSlideOpen] = useState(false);

  // Bumped after every successful edit: the presigned URL in hand is for the pre-edit object and
  // would show the old image (or 403 once it expires), so it is never reused across an edit.
  const [previewNonce, setPreviewNonce] = useState(0);
  const [gridNonce, setGridNonce] = useState(0);

  const [scheduleDate, setScheduleDate] = useState("");
  const [scheduleTime, setScheduleTime] = useState("");
  const [timezone, setTimezone] = useState("");

  const [busy, setBusy] = useState<Busy>(null);
  // A dropped generate/publish connection where the backend may still be finishing: while true,
  // the UI says it is checking for the result instead of claiming failure.
  const [recovering, setRecovering] = useState(false);
  const uploadInputRef = useRef<HTMLInputElement | null>(null);
  const uploadAllInputRef = useRef<HTMLInputElement | null>(null);
  const photoInputRef = useRef<HTMLInputElement | null>(null);
  // "Uploading 3/9…" on the batch button; null outside a batch upload.
  const [batchProgress, setBatchProgress] = useState<string | null>(null);

  const selected = useMemo(
    () => posts.find((p) => p.id === selectedId) ?? null,
    [posts, selectedId],
  );
  // Slide indexes are held loosely: deleting a slide or picking another post can leave the stored
  // index past the end of the deck for a render, so everything downstream reads the clamped one.
  const slideCount = draft?.slides.length ?? 0;
  const slideIndex = slideCount === 0 ? 0 : Math.min(Math.max(selectedSlide, 0), slideCount - 1);
  const draftSlide = draft?.slides[slideIndex] ?? null;

  /** Every artboard the Lab knows, so a slide resolves its limits whichever family it came from —
   *  plus the AI pseudo-template, which travels on no contract list and so answers from the local
   *  {@link AI_TEMPLATE} instead. Resolving it here rather than at each call site is what lets the
   *  fields panel, the save normalisation and the would-this-redraw check treat an AI slide
   *  exactly like any other. */
  const templateByKey = useCallback(
    (key: string) =>
      key === AI_TEMPLATE_KEY
        ? AI_TEMPLATE
        : templates.find((tpl) => tpl.key === key)
          ?? carouselTemplates.find((tpl) => tpl.key === key)
          ?? null,
    [carouselTemplates, templates],
  );
  const template = useMemo(
    () => (draftSlide ? templateByKey(draftSlide.templateKey) : null),
    [draftSlide, templateByKey],
  );
  // A deck rather than a single post — more than one slide, or a lone slide drawn by a carousel
  // artboard. Read off the post, never off the mode toggle, which only steers the next generate.
  const isCarousel = draft != null
    && (draft.slides.length > 1 || isCarouselKey(draft.slides[0]?.templateKey ?? ""));
  const editable = selected != null && EDITABLE_STATUSES.includes(selected.status);
  // Whether the post in the composer was designed by the image model rather than drawn on one of
  // our artboards. Read off the stored post — never off the toggle above, which steers the next
  // generation only — and it decides which of the composer's controls even exist: an AI post
  // refuses a template change, a palette change and an added slide server-side, so none of the
  // three is on offer here.
  const isAiPost = selected?.designMode === "AI";
  // Neither of these has a creative to show: one has not been drawn yet, the other never will
  // be. Both take the composer's place with a placeholder rather than an empty editor.
  const generating = selected?.status === "GENERATING";
  const generationFailed = selected != null && isGenerationFailure(selected);
  // A null quota is the unlimited plan and shows no counter at all. The remainder floors at zero
  // because a comped grant can leave usage above the plan's own ceiling.
  const quotaLeft = monthlyQuota == null ? null : Math.max(monthlyQuota - generationsUsed, 0);
  const quotaExhausted = quotaLeft === 0;

  // Has the composer drifted from what is stored? /publish and /schedule read the *stored* post,
  // never this local draft, so an owner who fixes a typo and goes straight to Publish would ship
  // the pre-edit caption. Normalised exactly the way `save` normalises before sending — trimmed
  // field values, only each template's own fields, hashtags parsed — so a draft that would PATCH
  // to a no-op does not sit here reading as unsaved. Caption and hashtags are not drawn on any
  // artboard, which is why a caption-only edit still works while the render switch is off.
  /** Would saving redraw this draft slide? Mirrors EditInstagramPostService's own decision: a
   *  stored image survives only when the slide still points at it and neither the palette, the
   *  template nor the copy moved — and, for a carousel item, only when the page number the
   *  renderer draws on it (its position in the deck, and the deck's size) is unchanged too. */
  const slideWouldRender = useCallback(
    (slide: DraftSlide, index: number): boolean => {
      if (!selected || !draft) return false;
      if (slide.sourceIndex == null) return true;
      const source = selected.slides?.[slide.sourceIndex];
      if (!source) return true;
      if (draft.palette !== selected.palette) return true;
      if (source.templateKey !== slide.templateKey) return true;
      const names =
        templateByKey(slide.templateKey)?.fields.map((f) => f.name) ?? Object.keys(slide.fields);
      // Both sides through the same normalisation: the stored fields are whatever the model
      // emitted — a blank optional field, a padded value — and comparing those raw against a
      // trimmed draft would leave a freshly generated post reading as unsaved forever.
      if (!sameFields(
        trimmedFields(slide.fields, names),
        trimmedFields(source.fields ?? {}, names),
      )) {
        return true;
      }
      return declaresPageNumber(slide.templateKey)
        && (slide.sourceIndex !== index
          || (selected.slides?.length ?? 0) !== draft.slides.length);
    },
    [draft, selected, templateByKey],
  );

  const imageWouldChange = useMemo(() => {
    if (!selected || !draft) return false;
    if (draft.palette !== selected.palette) return true;
    // A shorter or longer deck is a change in itself: a deleted slide has no draft counterpart to
    // compare, and an added one renumbers every item after it.
    if (draft.slides.length !== (selected.slides?.length ?? 0)) return true;
    return draft.slides.some((slide, index) => slideWouldRender(slide, index));
  }, [draft, selected, slideWouldRender]);

  /** Saving redraws slides, and a redraw destroys an image the owner retouched by hand. True when
   *  any stored slide carrying an upload would be redrawn — or dropped — by this save. */
  const customImageAtRisk = useMemo(() => {
    if (!selected || !draft) return false;
    const stored = selected.slides ?? [];
    if (!stored.some((slide) => slide.customImage)) return false;
    const survives = new Set<number>();
    draft.slides.forEach((slide, index) => {
      if (slide.sourceIndex != null && !slideWouldRender(slide, index)) survives.add(slide.sourceIndex);
    });
    return stored.some((slide, index) => slide.customImage && !survives.has(index));
  }, [draft, selected, slideWouldRender]);

  const dirty = useMemo(() => {
    if (!selected || !draft) return false;
    if (imageWouldChange) return true;
    // A reorder that redraws nothing is still an unsaved edit. On a template deck every legal
    // move renumbers a page and so already shows up above — but an AI poster carries no page
    // number, so rearranging one changes no pixels at all, and /publish reads the *stored* deck:
    // without this, a rearranged AI carousel reads as saved and would go out in the old order.
    if (draft.slides.some((slide, index) => slide.sourceIndex !== index)) return true;
    if (draft.caption !== (selected.caption ?? "")) return true;
    // Both sides through parseHashtags: the model can hand back a tag without its "#", and the
    // composer holds the list as the one line the owner edits. Comparing the raw stored list
    // against the parsed draft would then read as unsaved from the moment a post is generated.
    return !sameList(
      parseHashtags(draft.hashtags),
      parseHashtags((selected.hashtags ?? []).join(" ")),
    );
  }, [draft, selected, imageWouldChange]);
  // Read out as primitives so the schedule effect below compares values, not object identity.
  const scheduledAt = selected?.scheduledAt ?? null;
  const scheduledTimezone = selected?.scheduledTimezone ?? null;

  // Initial load: the bot (for its name, handle and default timezone), the template contract, and
  // the post list.
  useEffect(() => {
    let cancelled = false;
    (async () => {
      try {
        const [botRes, templatesRes, postsRes] = await Promise.all([
          fetch(`/api/bots/${botId}`),
          fetch(`/api/bots/${botId}/instagram-lab/templates`),
          fetch(`/api/bots/${botId}/instagram-lab/posts`),
        ]);
        const failing = [botRes, templatesRes, postsRes].find((res) => !res.ok);
        if (failing) {
          // Surfaced the same way every other call in this file surfaces one: a 403 on a bot
          // without the capability and a 503 with no backend are different problems.
          const message = await readError(failing, "");
          if (!cancelled) setLoadError(message);
          return;
        }
        const [botJson, templatesJson, postsJson] = await Promise.all([
          botRes.json(),
          templatesRes.json(),
          postsRes.json(),
        ]);
        if (cancelled) return;
        setBot(botJson);
        setTemplates(Array.isArray(templatesJson?.templates) ? templatesJson.templates : []);
        setCarouselTemplates(
          Array.isArray(templatesJson?.carouselTemplates) ? templatesJson.carouselTemplates : [],
        );
        setRenderingEnabled(templatesJson?.renderingEnabled !== false);
        setMonthlyQuota(
          typeof templatesJson?.monthlyQuota === "number" ? templatesJson.monthlyQuota : null,
        );
        setGenerationsUsed(
          typeof templatesJson?.generationsUsedThisMonth === "number"
            ? templatesJson.generationsUsedThisMonth
            : 0,
        );
        const list: LabPost[] = Array.isArray(postsJson) ? postsJson : [];
        setPosts(list);
        // Nothing is auto-selected: the Lab opens on the compose card, and the editor appears
        // when the owner generates a post or picks one from the list below. Landing straight in
        // an old draft's editor read as "the tool wants me to edit this" rather than "make a
        // new post".
      } catch {
        if (!cancelled) setLoadError("");
      } finally {
        if (!cancelled) setLoading(false);
      }
    })();
    return () => {
      cancelled = true;
    };
  }, [botId]);

  // The zone the schedule form falls back to: the bot's own reminder timezone when it has one,
  // otherwise the browser's. Shown, never inferred silently — and the owner can overwrite it.
  const browserTimezone = useMemo(() => {
    try {
      return Intl.DateTimeFormat().resolvedOptions().timeZone || "UTC";
    } catch {
      return "UTC";
    }
  }, []);
  const defaultTimezone = bot?.dailyReminderTimezone || browserTimezone;

  // The selected post is the source of truth for the composer: every mutation answers with the
  // saved post, so re-deriving here keeps the form from drifting away from what is stored.
  useEffect(() => {
    if (!selected) {
      setDraft(null);
      return;
    }
    setDraft({
      palette: selected.palette,
      // Every slide starts out pointing at the stored slide it came from, so a save that touches
      // nothing keeps every image exactly as it is.
      slides: (selected.slides ?? []).map((slide, index) => ({
        templateKey: slide.templateKey,
        fields: { ...slide.fields },
        sourceIndex: index,
      })),
      caption: selected.caption ?? "",
      hashtags: (selected.hashtags ?? []).join(" "),
    });
  }, [selected]);

  // A different post opens on its cover. Keyed on the id rather than on `selected`, which gets a
  // new identity after every save: staying on slide 4 through a save is the point, but carrying
  // slide 4 over to another post would open the composer on a slide it may not have.
  useEffect(() => {
    setSelectedSlide(0);
    setAddSlideOpen(false);
  }, [selectedId]);

  // The schedule form. Deliberately keyed on the primitive values that should drive it rather than
  // on `selected`, which gets a new identity after every save: a caption-only edit leaves all four
  // unchanged, so this does not re-run and cannot discard a zone the owner typed by hand. Picking
  // a different post always changes selectedId, so it always re-runs — and the else branch clears
  // the form rather than leaving the previous post's date and zone sitting under an enabled
  // Schedule button, which would post a draft at a time and in a zone nobody chose for it.
  useEffect(() => {
    if (scheduledAt) {
      const zone = scheduledTimezone || defaultTimezone;
      setTimezone(zone);
      const parts = instantToLocalParts(scheduledAt, zone);
      setScheduleDate(parts?.date ?? "");
      setScheduleTime(parts?.time ?? "");
      return;
    }
    setTimezone(defaultTimezone);
    setScheduleDate("");
    setScheduleTime("");
  }, [selectedId, scheduledAt, scheduledTimezone, defaultTimezone]);

  // Which *stored* slide the preview pane shows. Not the draft position: a reordered slide's
  // image still lives where it was saved, and a slide the owner just added has no image at all.
  const previewSlide = draftSlide?.sourceIndex ?? null;
  const { url: previewUrl, loading: previewLoading } =
    usePreviewUrl(botId, selectedId, previewSlide, previewNonce);
  // The profile grid always shows the deck's first image, whichever slide the composer is on.
  // When they are the same slide this hook is handed null and stays idle rather than minting a
  // second URL for the object the preview already has.
  const coverSlide = draft?.slides[0]?.sourceIndex ?? null;
  const { url: coverOnlyUrl } = usePreviewUrl(
    botId,
    selectedId,
    previewSlide === coverSlide ? null : coverSlide,
    previewNonce,
  );
  const coverUrl = previewSlide === coverSlide ? previewUrl : coverOnlyUrl;

  // The account's real recent media. Best-effort: the backend already falls back to the bot's own
  // published posts, and a failure here must not take the composer down with it.
  useEffect(() => {
    let cancelled = false;
    fetch(`/api/bots/${botId}/instagram-lab/grid`)
      .then((res) => (res.ok ? res.json() : []))
      .then((json) => {
        if (!cancelled) setGrid(Array.isArray(json) ? json : []);
      })
      .catch(() => {});
    return () => {
      cancelled = true;
    };
  }, [botId, gridNonce]);

  const setField = useCallback(
    (name: string, value: string) => {
      setDraft((d) =>
        d
          ? {
            ...d,
            slides: d.slides.map((slide, index) =>
              index === slideIndex
                ? { ...slide, fields: { ...slide.fields, [name]: value } }
                : slide),
          }
          : d,
      );
    },
    [slideIndex],
  );

  const setSlideTemplate = useCallback(
    (templateKey: string) => {
      setDraft((d) =>
        d
          ? {
            ...d,
            slides: d.slides.map((slide, index) =>
              index === slideIndex ? { ...slide, templateKey } : slide),
          }
          : d,
      );
    },
    [slideIndex],
  );

  // No slide is pinned: cover-first and CTA-last are the generation contract, but the owner
  // reordering their own deck is not the model — every slide is theirs to place, and each
  // artboard renders the same wherever it sits (EditInstagramPostService validates with
  // enforceSlotPositions=false to match).
  const slideDragBounds = useCallback(
    () => (draft ? { lo: 0, hi: draft.slides.length - 1 } : null),
    [draft],
  );

  const canDragSlide = useCallback(
    (index: number) => {
      if (!draft || !editable) return false;
      if (!draft.slides[index]) return false;
      const bounds = slideDragBounds();
      return bounds !== null && bounds.lo < bounds.hi;
    },
    [draft, editable, slideDragBounds],
  );

  /** Splice-insert, not adjacent swap: a drag (or a repeated Shift+arrow) can land a slide any
   *  number of positions away. The target is clamped inside the deck. */
  const moveSlideTo = useCallback(
    (from: number, to: number) => {
      if (!draft || !canDragSlide(from)) return;
      const bounds = slideDragBounds();
      if (!bounds) return;
      const target = Math.min(Math.max(to, bounds.lo), bounds.hi);
      if (target === from) return;
      const slides = [...draft.slides];
      const [moved] = slides.splice(from, 1);
      slides.splice(target, 0, moved);
      setDraft({ ...draft, slides });
      // Follow the slide the owner just moved rather than staying on the position.
      setSelectedSlide(target);
    },
    [canDragSlide, draft, slideDragBounds],
  );

  // ── Filmstrip drag state ─────────────────────────────────────────────────────
  // Pointer-based, not HTML5 drag events: those never fire on mobile browsers, and this strip
  // is touched more than it is moused. A mouse lifts a slide after ~6px of travel; a finger
  // lifts it after a ~250ms hold, so a quick horizontal swipe still scrolls the strip.
  // `to` is where the slide would land after the splice — the same coordinates moveSlideTo
  // takes — recomputed from the thumbnails' live midpoints on every move.
  const [slideDrag, setSlideDrag] = useState<
    { pointerId: number; from: number; to: number; lifted: boolean;
      startX: number; startY: number } | null>(null);
  const stripRef = useRef<HTMLDivElement | null>(null);
  const slideHoldTimer = useRef<number | null>(null);
  // Set when a lift actually happened, so the click that follows pointerup selects nothing.
  const slideDragHappened = useRef(false);
  // The tile a drag started on — where the touch hold timer attaches pointer capture, since
  // by the time it fires there is no event carrying the element.
  const dragTileRef = useRef<HTMLElement | null>(null);

  const clearSlideHoldTimer = () => {
    if (slideHoldTimer.current !== null) {
      window.clearTimeout(slideHoldTimer.current);
      slideHoldTimer.current = null;
    }
  };

  /** The index the lifted slide would land at, from the midpoints of every other thumbnail:
   *  counting midpoints left of the pointer in the strip-without-the-lifted-slide IS the final
   *  splice index. Rects are viewport-based, so the strip's own scroll needs no correction. */
  const slideDropIndex = useCallback((clientX: number, from: number) => {
    const thumbs = stripRef.current?.querySelectorAll("[data-slide-thumb]");
    if (!thumbs) return from;
    let target = 0;
    thumbs.forEach((el, i) => {
      if (i === from) return;
      const rect = el.getBoundingClientRect();
      if (rect.left + rect.width / 2 < clientX) target += 1;
    });
    return target;
  }, []);

  const beginSlideDrag = useCallback(
    (e: React.PointerEvent<HTMLElement>, index: number) => {
      if (busy !== null || !canDragSlide(index)) return;
      if (e.pointerType === "mouse" && e.button !== 0) return;
      slideDragHappened.current = false;
      // NO pointer capture here. Capturing on pointerdown retargets the following pointerup
      // AND the click to this tile, so the select button underneath never receives its click
      // and tapping a thumbnail stops showing the slide. Capture starts at lift time — the
      // moment the gesture stops being a potential click.
      dragTileRef.current = e.currentTarget;
      const base = {
        pointerId: e.pointerId, from: index, to: index,
        startX: e.clientX, startY: e.clientY,
      };
      if (e.pointerType === "touch") {
        clearSlideHoldTimer();
        slideHoldTimer.current = window.setTimeout(() => {
          try {
            dragTileRef.current?.setPointerCapture(base.pointerId);
          } catch {
            // The pointer may already be gone (finger lifted as the hold matured).
          }
          setSlideDrag((d) => (d && d.pointerId === base.pointerId ? { ...d, lifted: true } : d));
        }, 250);
      }
      setSlideDrag({ ...base, lifted: false });
    },
    [busy, canDragSlide],
  );

  const onSlideDragMove = useCallback(
    (e: React.PointerEvent<HTMLElement>) => {
      if (!slideDrag || slideDrag.pointerId !== e.pointerId) return;
      if (!slideDrag.lifted) {
        if (Math.hypot(e.clientX - slideDrag.startX, e.clientY - slideDrag.startY) < 6) return;
        if (e.pointerType === "touch") {
          // Moved before the hold matured: this gesture is a scroll, not a drag.
          clearSlideHoldTimer();
          setSlideDrag(null);
          return;
        }
        // The mouse gesture just became a drag: capture from here on (see beginSlideDrag).
        try {
          e.currentTarget.setPointerCapture(e.pointerId);
        } catch {
          // Capture can be refused mid-gesture; the drag still works while over the strip.
        }
        setSlideDrag({ ...slideDrag, lifted: true, to: slideDropIndex(e.clientX, slideDrag.from) });
        return;
      }
      // A long deck overflows the strip; nudge the scroll when the pointer rides an edge so an
      // off-screen slot is reachable. Midpoints are re-read from the DOM below, so the drop
      // target stays correct as the strip moves under the pointer.
      const strip = stripRef.current;
      if (strip && strip.scrollWidth > strip.clientWidth) {
        const rect = strip.getBoundingClientRect();
        if (e.clientX < rect.left + 28) strip.scrollLeft -= 24;
        else if (e.clientX > rect.right - 28) strip.scrollLeft += 24;
      }
      const to = slideDropIndex(e.clientX, slideDrag.from);
      if (to !== slideDrag.to) setSlideDrag({ ...slideDrag, to });
    },
    [slideDrag, slideDropIndex],
  );

  const endSlideDrag = useCallback(
    (e: React.PointerEvent<HTMLElement>, cancelled: boolean) => {
      clearSlideHoldTimer();
      if (!slideDrag || slideDrag.pointerId !== e.pointerId) return;
      if (slideDrag.lifted) {
        slideDragHappened.current = true;
        if (!cancelled && slideDrag.to !== slideDrag.from) {
          moveSlideTo(slideDrag.from, slideDrag.to);
        }
      }
      setSlideDrag(null);
    },
    [moveSlideTo, slideDrag],
  );

  // While a slide is lifted under a finger, the strip must not also scroll with it. CSS
  // touch-action cannot express "scroll until the hold matures", so scrolling is suppressed
  // for the lifted stretch only, via a non-passive listener.
  useEffect(() => {
    if (!slideDrag?.lifted) return;
    const prevent = (ev: TouchEvent) => ev.preventDefault();
    document.addEventListener("touchmove", prevent, { passive: false });
    return () => document.removeEventListener("touchmove", prevent);
  }, [slideDrag?.lifted]);

  // Before the lift there is deliberately no pointer capture (see beginSlideDrag), so a press
  // that leaves the tile and releases elsewhere would strand a pending drag. The tile's own
  // pointerup (endSlideDrag) runs first when it does fire; this fallback only sweeps up the
  // stragglers.
  useEffect(() => {
    if (!slideDrag) return;
    const sweep = (ev: PointerEvent) => {
      if (ev.pointerId !== slideDrag.pointerId) return;
      clearSlideHoldTimer();
      setSlideDrag((d) => (d && d.pointerId === ev.pointerId ? null : d));
    };
    window.addEventListener("pointerup", sweep);
    window.addEventListener("pointercancel", sweep);
    return () => {
      window.removeEventListener("pointerup", sweep);
      window.removeEventListener("pointercancel", sweep);
    };
  }, [slideDrag]);

  /** Where the drop indicator bar renders, in whole-strip coordinates: before this thumbnail
   *  index (slides.length means after the last). Null when nothing useful to show — no lift,
   *  or the slide would land back where it started. */
  const slideDropBarBefore = slideDrag?.lifted && slideDrag.to !== slideDrag.from
    ? (slideDrag.to < slideDrag.from ? slideDrag.to : slideDrag.to + 1)
    : null;

  /** A deck never drops below two slides and never loses the cover it opens on. */
  const canRemoveSlide = useCallback(
    (index: number) => {
      if (!draft || !editable) return false;
      if (draft.slides.length <= MIN_CAROUSEL_SLIDES) return false;
      return draft.slides[index]?.templateKey !== CAROUSEL_COVER;
    },
    [draft, editable],
  );

  const removeSlide = useCallback(
    (index: number) => {
      if (!draft || !canRemoveSlide(index)) return;
      const slides = draft.slides.filter((_, i) => i !== index);
      setDraft({ ...draft, slides });
      setSelectedSlide((current) =>
        Math.min(current > index ? current - 1 : current, slides.length - 1));
    },
    [canRemoveSlide, draft],
  );

  /** A new slide lands before the closing slide when there is one — a carousel-cta is only ever
   *  valid last — and at the end otherwise. It carries no sourceIndex, so the next save draws it. */
  const addSlide = useCallback(
    (templateKey: string) => {
      if (!draft || !editable || draft.slides.length >= MAX_SLIDES) return;
      const slides = [...draft.slides];
      const closesWithCta = slides[slides.length - 1]?.templateKey === CAROUSEL_CTA;
      const at = templateKey === CAROUSEL_CTA || !closesWithCta ? slides.length : slides.length - 1;
      slides.splice(at, 0, { templateKey, fields: {}, sourceIndex: null });
      setDraft({ ...draft, slides });
      setSelectedSlide(at);
      setAddSlideOpen(false);
    },
    [draft, editable],
  );

  // A cover is only valid first and a deck takes at most one closing slide, so neither is on
  // offer here: this menu only ever inserts into the middle or at the end.
  const addableTemplates = useMemo(
    () =>
      carouselTemplates.filter(
        (tpl) =>
          !tpl.retired
          && tpl.key !== CAROUSEL_COVER
          && (tpl.key !== CAROUSEL_CTA
            || !(draft?.slides ?? []).some((slide) => slide.templateKey === CAROUSEL_CTA)),
      ),
    [carouselTemplates, draft],
  );

  /** The artboards this slide's position accepts. A single post picks from the single-post
   *  templates; inside a deck the cover is pinned to the first slide and the closing slide to the
   *  last. Whatever the slide is currently set to always stays in the list, so an unexpected key
   *  reads back instead of silently showing the first option — which is what keeps a post drawn
   *  on a retired photo artboard reading back its own template rather than being switched off it
   *  by the first change event. */
  const slideTemplateOptions = useMemo(() => {
    // A retired artboard is never a choice: it rides the contract so a post already drawn on one
    // can resolve its limits, not so another post can be moved onto it.
    const offered = (list: LabTemplate[]) => list.filter((tpl) => !tpl.retired);
    let allowed: LabTemplate[];
    if (!draft || !draftSlide || !isCarousel) {
      allowed = offered(templates);
    } else {
      const last = draft.slides.length - 1;
      allowed = slideIndex === 0
        ? offered(carouselTemplates).filter((tpl) => tpl.key === CAROUSEL_COVER)
        : offered(carouselTemplates).filter(
          (tpl) =>
            tpl.key !== CAROUSEL_COVER && (tpl.key !== CAROUSEL_CTA || slideIndex === last),
        );
    }
    if (!draftSlide || allowed.some((tpl) => tpl.key === draftSlide.templateKey) || !template) {
      return allowed;
    }
    return [...allowed, template];
  }, [carouselTemplates, draft, draftSlide, isCarousel, slideIndex, template, templates]);

  // The add-slide menu is an overlay: a click anywhere else, or Escape, closes it.
  const addSlideRef = useRef<HTMLDivElement | null>(null);
  useEffect(() => {
    if (!addSlideOpen) return;
    const onClick = (event: MouseEvent) => {
      if (!addSlideRef.current?.contains(event.target as Node)) setAddSlideOpen(false);
    };
    const onKey = (event: KeyboardEvent) => {
      if (event.key === "Escape") setAddSlideOpen(false);
    };
    document.addEventListener("mousedown", onClick);
    document.addEventListener("keydown", onKey);
    return () => {
      document.removeEventListener("mousedown", onClick);
      document.removeEventListener("keydown", onKey);
    };
  }, [addSlideOpen]);

  const replacePost = useCallback((post: LabPost) => {
    setPosts((prev) => prev.map((p) => (p.id === post.id ? post : p)));
  }, []);

  // A poll outlives the render that started it, so it checks this before every read and before
  // handing an answer back: leaving the Lab stops the polling rather than carrying it on against
  // a tree that is gone.
  const mounted = useRef(true);
  useEffect(() => {
    mounted.current = true;
    return () => {
      mounted.current = false;
    };
  }, []);

  /** Re-reads the post list looking for a post the given predicate accepts, once every
   *  {@link POLL_INTERVAL_MS} for at most `attempts` tries. Two callers with two very different
   *  waits — a dropped request whose work the backend finished anyway (the proxy chain cuts at
   *  ~60s), and a GENERATING row being followed to its verdict — hence the count is the
   *  caller's. */
  const findFreshPost = useCallback(
    async (
      accept: (post: LabPost) => boolean,
      attempts: number = RECOVERY_POLL_ATTEMPTS,
    ): Promise<LabPost | null> => {
      for (let attempt = 0; attempt < attempts; attempt++) {
        await new Promise((resolve) => setTimeout(resolve, POLL_INTERVAL_MS));
        if (!mounted.current) return null;
        try {
          const res = await fetch(`/api/bots/${botId}/instagram-lab/posts`);
          if (!res.ok) continue;
          const list: LabPost[] = await res.json();
          const fresh = Array.isArray(list) ? list.find(accept) : undefined;
          if (fresh) return mounted.current ? fresh : null;
        } catch {
          // Keep polling — the same flaky connection that dropped the request may drop this too.
        }
      }
      return null;
    },
    [botId],
  );

  // Every GENERATING row in the list is followed to its verdict. Generation answers the instant
  // the row exists — the model call and the renders happen on a backend worker — so the finished
  // post has to be fetched rather than awaited. Driven off the list rather than off the generate
  // call, so a reload part-way through picks the row back up; keyed on the ids rather than on the
  // posts, so replacing some *other* post does not restart a poll already in flight.
  const generatingIds = useMemo(
    () => posts.filter((p) => p.status === "GENERATING").map((p) => p.id).join(","),
    [posts],
  );
  const following = useRef<Set<string>>(new Set());
  useEffect(() => {
    if (!generatingIds) return;
    for (const id of generatingIds.split(",")) {
      if (following.current.has(id)) continue;
      following.current.add(id);
      void (async () => {
        try {
          const fresh = await findFreshPost(
            (p) => p.id === id && p.status !== "GENERATING",
            GENERATION_POLL_ATTEMPTS,
          );
          // Nothing on a timeout: the row is genuinely still generating, and the backend's
          // stuck-row sweeper — not the composer — is what eventually calls it failed.
          if (fresh) replacePost(fresh);
        } finally {
          following.current.delete(id);
        }
      })();
    }
  }, [findFreshPost, generatingIds, replacePost]);

  const generate = useCallback(
    async (note: string) => {
      if (busy) return;
      setBusy("generate");
      setActionError(null);
      const knownIds = new Set(posts.map((p) => p.id));
      const adopt = (post: LabPost) => {
        setPosts((prev) => [post, ...prev.filter((p) => p.id !== post.id)]);
        setSelectedId(post.id);
        // The generation was charged the moment the backend accepted the row — whether this is
        // the POST's own answer or the one the recovery poll went looking for, and whatever the
        // worker later makes of it. A retry never comes through here: it re-runs the generation
        // the post already paid for.
        setGenerationsUsed((used) => used + 1);
      };
      // A gateway cut is not a real failure: the backend usually completes and saves the draft
      // seconds after the pipe drops. Look for it before surfacing an error the owner would
      // answer by generating (and paying for) the same post again.
      const recover = async (): Promise<boolean> => {
        setRecovering(true);
        try {
          const fresh = await findFreshPost((p) => !knownIds.has(p.id));
          if (fresh) {
            adopt(fresh);
            return true;
          }
          return false;
        } finally {
          setRecovering(false);
        }
      };
      try {
        // Answers as soon as the row exists, in GENERATING: the model call and the renders run
        // on a backend worker afterwards. The follower above takes it from there, which is why
        // this frees the Generate button the moment the POST returns.
        const res = await fetch(`/api/bots/${botId}/instagram-lab/generate`, {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          // The toggles, not the post on screen: this is what the owner asked for next.
          body: JSON.stringify({
            ownerNote: note.trim() || null,
            // Only meaningful in AI mode — the backend ignores it on a template post anyway,
            // but sending it would suggest otherwise to anyone reading the wire.
            designNote: designMode === "AI" ? designNote.trim() || null : null,
            carousel: mode === "carousel",
            designMode,
          }),
        });
        if (!res.ok) {
          // 4xx answers (validation, the daily cap) are real and final; only a gateway-level
          // failure warrants the recovery poll.
          if (res.status >= 502 && (await recover())) return;
          setActionError(await readError(res, t.somethingWentWrong));
          return;
        }
        adopt(await res.json());
      } catch {
        if (await recover()) return;
        setActionError(t.somethingWentWrong);
      } finally {
        setBusy(null);
      }
    },
    [botId, busy, designMode, designNote, findFreshPost, mode, posts, t],
  );

  const save = useCallback(async () => {
    if (busy || !selected || !draft) return;
    // A creative-field save re-renders the artboard, which would overwrite an image the owner
    // uploaded by hand — never silently.
    if (customImageAtRisk && !window.confirm(t.instagramLabReRenderConfirm)) {
      return;
    }
    setBusy("save");
    setActionError(null);
    try {
      // Only each template's own fields travel: the backend rejects a field the template does not
      // declare, which is exactly what would happen after switching template if the previous
      // one's fields tagged along. sourceIndex rides along so an untouched slide keeps the image
      // it already has instead of being redrawn — and a deleted slide is simply not in this list.
      const slides = draft.slides.map((slide) => {
        const names =
          templateByKey(slide.templateKey)?.fields.map((f) => f.name) ?? Object.keys(slide.fields);
        return {
          templateKey: slide.templateKey,
          fields: trimmedFields(slide.fields, names),
          sourceIndex: slide.sourceIndex,
        };
      });
      const res = await fetch(`/api/bots/${botId}/instagram-lab/posts/${selected.id}`, {
        method: "PATCH",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          palette: draft.palette,
          slides,
          caption: draft.caption,
          hashtags: parseHashtags(draft.hashtags),
        }),
      });
      if (!res.ok) {
        setActionError(await readError(res, t.somethingWentWrong));
        return;
      }
      const saved: LabPost = await res.json();
      replacePost(saved);
      // A save that deleted the slide the composer was on must not leave it past the end.
      setSelectedSlide((current) => Math.min(current, Math.max((saved.slides?.length ?? 1) - 1, 0)));
      setPreviewNonce((n) => n + 1);
    } catch {
      setActionError(t.somethingWentWrong);
    } finally {
      setBusy(null);
    }
  }, [botId, busy, customImageAtRisk, draft, replacePost, selected, t, templateByKey]);

  const runOnPost = useCallback(
    async (action: Busy, suffix: string, body?: unknown) => {
      if (busy || !selected) return;
      setBusy(action);
      setActionError(null);
      try {
        const res = await fetch(
          `/api/bots/${botId}/instagram-lab/posts/${selected.id}${suffix}`,
          {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: body === undefined ? undefined : JSON.stringify(body),
          },
        );
        if (!res.ok) {
          if (suffix === "/publish" && res.status >= 502 && (await recoverPublish())) return;
          setActionError(await readError(res, t.somethingWentWrong));
          return;
        }
        replacePost(await res.json());
        if (suffix === "/publish") setGridNonce((n) => n + 1);
      } catch {
        if (suffix === "/publish" && (await recoverPublish())) return;
        setActionError(t.somethingWentWrong);
      } finally {
        setBusy(null);
      }

      // A 10-slide publish polls Meta long enough to blow the same ~60s proxy ceiling that cuts
      // big generates. The row was claimed (PUBLISHING) before the pipe dropped, so the list
      // tells the truth: adopt it instead of reporting a failure that is not one.
      async function recoverPublish(): Promise<boolean> {
        const targetId = selected!.id;
        setRecovering(true);
        try {
          const fresh = await findFreshPost(
            (p) => p.id === targetId && (p.status === "PUBLISHING" || p.status === "PUBLISHED"),
          );
          if (fresh) {
            replacePost(fresh);
            if (fresh.status === "PUBLISHED") setGridNonce((n) => n + 1);
            return true;
          }
          return false;
        } finally {
          setRecovering(false);
        }
      }
    },
    [botId, busy, findFreshPost, replacePost, selected, t],
  );

  /** The client-side mirror of the backend's upload guards, shared by the single and batch
   *  uploaders. The backend is authoritative on all of it; checking here too keeps the messages
   *  translated and saves the round-trip. The 3-byte sniff catches a PNG renamed .jpg, which the
   *  browser would happily decode. Returns a translated problem, or null when uploadable. */
  const uploadProblem = useCallback(
    async (file: File): Promise<string | null> => {
      if (!file.type.includes("jpeg") && !/\.jpe?g$/i.test(file.name)) {
        return t.instagramLabUploadNotJpeg;
      }
      if (file.size > MAX_UPLOAD_BYTES) {
        return t.instagramLabUploadTooLarge;
      }
      const head = new Uint8Array(await file.slice(0, 3).arrayBuffer());
      if (head.length < 3 || head[0] !== 0xff || head[1] !== 0xd8 || head[2] !== 0xff) {
        return t.instagramLabUploadNotJpeg;
      }
      const dimensions = await imageDimensions(file);
      if (!dimensions) {
        return t.instagramLabUploadNotJpeg;
      }
      if (dimensions.width !== RENDER_WIDTH || dimensions.height !== RENDER_HEIGHT) {
        return t.instagramLabUploadWrongSize;
      }
      return null;
    },
    [t],
  );

  /** Batch retouch: each file names its slide (the ZIP ships slide-01.jpg…), any subset allowed.
   *  The whole batch is validated before anything uploads; uploads then run through the same
   *  per-slide endpoint sequentially, stopping at the first failure with the slide named — the
   *  slides before it were already replaced, and the message says so. */
  const uploadAll = useCallback(
    async (files: File[]) => {
      if (busy || !selected || dirty || files.length === 0) return;
      setBusy("upload");
      setActionError(null);
      try {
        const count = selected.slides?.length ?? 0;
        const entries: { file: File; index: number }[] = [];
        const seen = new Set<number>();
        for (const file of files) {
          const match = file.name.match(/\d+/);
          const n = match ? parseInt(match[0], 10) : NaN;
          if (!match || Number.isNaN(n)) {
            setActionError(t.instagramLabUploadAllNoNumber.replace("{file}", file.name));
            return;
          }
          if (n < 1 || n > count) {
            setActionError(
              t.instagramLabUploadAllBadNumber
                .replace("{file}", file.name)
                .replace("{max}", String(count)),
            );
            return;
          }
          if (seen.has(n)) {
            setActionError(t.instagramLabUploadAllDuplicate.replace("{n}", String(n)));
            return;
          }
          seen.add(n);
          entries.push({ file, index: n - 1 });
        }
        entries.sort((a, b) => a.index - b.index);
        for (const entry of entries) {
          const problem = await uploadProblem(entry.file);
          if (problem) {
            setActionError(`${entry.file.name}: ${problem}`);
            return;
          }
        }
        let latest: LabPost | null = null;
        for (let i = 0; i < entries.length; i++) {
          setBatchProgress(
            t.instagramLabUploadAllProgress
              .replace("{i}", String(i + 1))
              .replace("{total}", String(entries.length)),
          );
          const body = new FormData();
          body.append("file", entries[i].file);
          const res = await fetch(
            `/api/bots/${botId}/instagram-lab/posts/${selected.id}/image?slide=${entries[i].index}`,
            { method: "POST", body },
          );
          if (!res.ok) {
            // The slides before this one are already replaced server-side: show that state
            // rather than pretending the whole batch rolled back.
            if (latest) {
              replacePost(latest);
              setPreviewNonce((nonce) => nonce + 1);
            }
            setActionError(
              t.instagramLabUploadAllFailedAt.replace("{n}", String(entries[i].index + 1)),
            );
            return;
          }
          latest = await res.json();
        }
        if (latest) {
          replacePost(latest);
          setPreviewNonce((nonce) => nonce + 1);
        }
      } catch {
        setActionError(t.somethingWentWrong);
      } finally {
        setBatchProgress(null);
        setBusy(null);
      }
    },
    [botId, busy, dirty, replacePost, selected, t, uploadProblem],
  );

  // Replaces the stored image with a retouched JPEG the owner exported and edited elsewhere.
  // Client-side checks mirror the backend's (JPEG only, 8 MB cap) so the common mistakes fail
  // with a translated message instead of a proxied backend string.
  const uploadImage = useCallback(
    async (file: File) => {
      // A slide the owner added but has not saved has no stored image to replace yet.
      if (busy || !selected || previewSlide == null) return;
      // Busy is claimed before the async pre-checks, not after: decoding a near-8MB image takes
      // long enough for a second action to slip in between the guard and the fetch otherwise.
      setBusy("upload");
      setActionError(null);
      try {
        const problem = await uploadProblem(file);
        if (problem) {
          setActionError(problem);
          return;
        }
        const body = new FormData();
        body.append("file", file);
        // The slide the preview is showing — the one the owner downloaded and retouched — not
        // the draft position, which a pending reorder may have moved.
        const res = await fetch(
          `/api/bots/${botId}/instagram-lab/posts/${selected.id}/image?slide=${previewSlide}`,
          { method: "POST", body },
        );
        if (!res.ok) {
          setActionError(await readError(res, t.somethingWentWrong));
          return;
        }
        replacePost(await res.json());
        setPreviewNonce((n) => n + 1);
      } catch {
        setActionError(t.somethingWentWrong);
      } finally {
        setBusy(null);
      }
    },
    [botId, busy, previewSlide, replacePost, selected, t, uploadProblem],
  );

  /** Which *stored* slide the photo controls act on, and whether it has a photo slot at all.
   *  Read off the stored deck rather than the draft because that is what the endpoints address —
   *  and a draft whose template moved is `dirty`, which disables both controls anyway. */
  const photoTemplateSlide =
    previewSlide != null ? (selected?.slides?.[previewSlide] ?? null) : null;
  const isPhotoSlide =
    photoTemplateSlide != null && isPhotoTemplate(photoTemplateSlide.templateKey);

  /** The client-side mirror of `ReplaceSlidePhotoService`'s guards on an owner-supplied photo:
   *  JPEG or PNG, 8 MB, and at least {@link MIN_PHOTO_SHORT_SIDE} on the short side. A sibling of
   *  {@link uploadProblem} rather than a flag on it, because the two guard different things: that
   *  one takes a retouched *composite* and demands the artboard's exact pixels, this one takes a
   *  photograph the artboard will crop and only cares that there is enough of it. The backend is
   *  authoritative on all of it; checking here keeps the message translated and saves the trip. */
  const photoProblem = useCallback(
    async (file: File): Promise<string | null> => {
      const jpeg = file.type.includes("jpeg") || /\.jpe?g$/i.test(file.name);
      const png = file.type.includes("png") || /\.png$/i.test(file.name);
      if (!jpeg && !png) {
        return t.instagramLabPhotoNotImage;
      }
      if (file.size > MAX_UPLOAD_BYTES) {
        return t.instagramLabUploadTooLarge;
      }
      // Decoding it is the format check that matters: a .png that no browser can read is not a
      // PNG, whatever it is called, and the dimensions are needed anyway.
      const dimensions = await imageDimensions(file);
      if (!dimensions) {
        return t.instagramLabPhotoNotImage;
      }
      if (Math.min(dimensions.width, dimensions.height) < MIN_PHOTO_SHORT_SIDE) {
        return t.instagramLabPhotoTooSmall;
      }
      return null;
    },
    [t],
  );

  /** Draws this slide's photograph again from its stored `image_brief` and re-renders the slide
   *  over it. Charges no quota — it is priced as part of the generation the post already spent. */
  const regeneratePhoto = useCallback(async () => {
    if (busy || !selected || previewSlide == null || dirty) return;
    setBusy("photoRegenerate");
    setActionError(null);
    try {
      const res = await fetch(
        `/api/bots/${botId}/instagram-lab/posts/${selected.id}/photo/regenerate`
          + `?slide=${previewSlide}`,
        { method: "POST" },
      );
      if (!res.ok) {
        setActionError(await readError(res, t.somethingWentWrong));
        return;
      }
      replacePost(await res.json());
      setPreviewNonce((n) => n + 1);
    } catch {
      setActionError(t.somethingWentWrong);
    } finally {
      setBusy(null);
    }
  }, [botId, busy, dirty, previewSlide, replacePost, selected, t]);

  /** Puts the owner's own photograph under this slide's design and re-renders it. Distinct from
   *  {@link uploadImage}, which replaces the rendered composite instead of the picture in it. */
  const uploadPhoto = useCallback(
    async (file: File) => {
      if (busy || !selected || previewSlide == null || dirty) return;
      // Busy is claimed before the async pre-checks, not after: decoding a near-8MB image takes
      // long enough for a second action to slip in between the guard and the fetch otherwise.
      setBusy("photoUpload");
      setActionError(null);
      try {
        const problem = await photoProblem(file);
        if (problem) {
          setActionError(problem);
          return;
        }
        const body = new FormData();
        body.append("file", file);
        const res = await fetch(
          `/api/bots/${botId}/instagram-lab/posts/${selected.id}/photo?slide=${previewSlide}`,
          { method: "POST", body },
        );
        if (!res.ok) {
          setActionError(await readError(res, t.somethingWentWrong));
          return;
        }
        replacePost(await res.json());
        setPreviewNonce((n) => n + 1);
      } catch {
        setActionError(t.somethingWentWrong);
      } finally {
        setBusy(null);
      }
    },
    [botId, busy, dirty, photoProblem, previewSlide, replacePost, selected, t],
  );

  /** Composes this AI slide's poster again from scratch, from its stored `design_brief` and copy —
   *  a different take on the same words. The AI sibling of {@link regeneratePhoto}, and priced the
   *  same way: part of the generation the post already spent, so no quota moves.
   *
   *  <p>Gated on a clean draft for the same reason every other action that answers with the stored
   *  post is: adopting the answer reloads the composer from it and would silently drop unsaved
   *  edits — and the brief this regenerates from is the *stored* one, not the one on screen. */
  const regenerateDesign = useCallback(async () => {
    if (busy || !selected || previewSlide == null || dirty) return;
    setBusy("designRegenerate");
    setActionError(null);
    try {
      const res = await fetch(
        `/api/bots/${botId}/instagram-lab/posts/${selected.id}/design/regenerate`
          + `?slide=${previewSlide}`,
        { method: "POST" },
      );
      if (!res.ok) {
        setActionError(await readError(res, t.somethingWentWrong));
        return;
      }
      replacePost(await res.json());
      setPreviewNonce((n) => n + 1);
    } catch {
      setActionError(t.somethingWentWrong);
    } finally {
      setBusy(null);
    }
  }, [botId, busy, dirty, previewSlide, replacePost, selected, t]);

  const remove = useCallback(async () => {
    if (busy || !selected) return;
    if (!window.confirm(t.instagramLabDeleteConfirm)) return;
    const removedId = selected.id;
    setBusy("delete");
    setActionError(null);
    try {
      const res = await fetch(`/api/bots/${botId}/instagram-lab/posts/${removedId}`, {
        method: "DELETE",
      });
      if (!res.ok) {
        setActionError(await readError(res, t.somethingWentWrong));
        return;
      }
      setPosts((prev) => {
        const next = prev.filter((p) => p.id !== removedId);
        setSelectedId(next[0]?.id ?? null);
        return next;
      });
    } catch {
      setActionError(t.somethingWentWrong);
    } finally {
      setBusy(null);
    }
  }, [botId, busy, selected, t]);

  if (loading) {
    return <p className="text-zinc-500 dark:text-zinc-400">{t.loading}</p>;
  }

  const statusChip = (post: LabPost) => (
    <span
      className={`text-xs font-medium px-2 py-1 rounded-full ${
        STATUS_CHIP[post.status] ?? STATUS_CHIP.DRAFT
      }`}
    >
      {STATUS_LABEL[post.status] ? text(t, STATUS_LABEL[post.status]) : post.status}
    </span>
  );

  /** The mark of a post the image model designed end to end, rather than one drawn on an
   *  artboard. Border-drawn rather than filled: it is a fact about the row, not a status, and
   *  DESIGN.md keeps the filled chips for the lifecycle. */
  const aiChip = () => (
    <span className="text-xs font-medium px-2 py-1 rounded-full border border-zinc-200 text-zinc-600 dark:border-zinc-700 dark:text-zinc-300">
      {t.instagramLabAiChip}
    </span>
  );

  /** "{n} slides" — the one thing that tells a deck apart from a single post at a glance. */
  const slidesChip = (count: number) => (
    <span className="text-xs font-medium px-2 py-1 rounded-full bg-zinc-100 text-zinc-600 dark:bg-zinc-800 dark:text-zinc-300">
      {t.instagramLabSlides.replace("{n}", String(count))}
    </span>
  );

  const gridCells = grid.slice(0, 8);
  const gridFillers = Math.max(0, 8 - gridCells.length);

  return (
    <div>
      <div className="flex flex-wrap items-center gap-3 mb-2">
        <h1 className="text-2xl font-bold">{t.instagramLab}</h1>
        {bot?.instagramUsername && (
          <span className="text-sm text-zinc-500 dark:text-zinc-400">
            @{bot.instagramUsername}
          </span>
        )}
        <Link
          href={`/bots/${botId}`}
          className={`ml-auto ${SECONDARY_BUTTON} inline-block`}
        >
          {t.instagramLabBackToBot}
        </Link>
      </div>
      <p className="text-sm text-zinc-500 dark:text-zinc-400 mb-6 max-w-2xl">
        {t.instagramLabIntro}
      </p>

      {loadError !== null && (
        <p
          role="alert"
          className="mb-6 text-sm text-red-700 dark:text-red-400 border border-red-200 dark:border-red-900 bg-red-50 dark:bg-red-900/20 rounded-lg px-4 py-3 whitespace-pre-wrap"
        >
          {loadError || t.instagramLabLoadFailed}
        </p>
      )}
      {/* The bot page only links here when an account is connected, but the URL is reachable
          directly — and without one, publishing and the grid preview have nothing to talk to. */}
      {bot != null && bot.instagramConnected === false && (
        <p
          role="alert"
          className="mb-6 text-sm text-amber-800 dark:text-amber-400 border border-amber-200 dark:border-amber-900 bg-amber-50 dark:bg-amber-900/20 rounded-lg px-4 py-3"
        >
          {t.instagramLabNoAccount}
        </p>
      )}
      {actionError && (
        <p
          role="alert"
          className="mb-6 text-sm text-red-700 dark:text-red-400 border border-red-200 dark:border-red-900 bg-red-50 dark:bg-red-900/20 rounded-lg px-4 py-3 whitespace-pre-wrap"
        >
          {actionError}
        </p>
      )}

      <div className="grid md:grid-cols-2 gap-6 items-start">
        {/* ── Composer column ───────────────────────────────────────────── */}
        <div className="space-y-6">
          <section className={CARD}>
            <h2 className="font-semibold mb-4">{t.instagramLabComposeTitle}</h2>
            {/* Both toggles steer the next Generate only. The post already in the composer keeps
                the shape *and* the design mode it was generated in — its own slides and its
                designMode say what it is. */}
            <div className="mb-4 grid sm:grid-cols-2 gap-3">
              <div>
                <span className={LABEL}>{t.instagramLabModeLabel}</span>
                <div
                  role="group"
                  aria-label={t.instagramLabModeLabel}
                  className={SEGMENTED_GROUP}
                >
                  {(["single", "carousel"] as const).map((option) => (
                    <button
                      key={option}
                      type="button"
                      aria-pressed={mode === option}
                      disabled={busy !== null}
                      onClick={() => setMode(option)}
                      className={segmentedOption(mode === option)}
                    >
                      {option === "single" ? t.instagramLabModeSingle : t.instagramLabModeCarousel}
                    </button>
                  ))}
                </div>
              </div>
              {/* Which pipeline draws it: our artboards, or the image model composing the whole
                  poster. Deliberately a peer of the shape toggle rather than a mode buried in the
                  steer — the two combine freely, an AI carousel is a normal thing to ask for. */}
              <div>
                <span className={LABEL}>{t.instagramLabDesignModeLabel}</span>
                <div
                  role="group"
                  aria-label={t.instagramLabDesignModeLabel}
                  className={SEGMENTED_GROUP}
                >
                  {(["TEMPLATE", "AI"] as const).map((option) => (
                    <button
                      key={option}
                      type="button"
                      aria-pressed={designMode === option}
                      disabled={busy !== null}
                      onClick={() => setDesignMode(option)}
                      // Hover-only, for the desktop reader who wants the other option's story
                      // without flipping to it; the visible line below carries the chosen one.
                      title={option === "TEMPLATE"
                        ? t.instagramLabModeTemplateHint
                        : t.instagramLabModeAiHint}
                      className={segmentedOption(designMode === option)}
                    >
                      {option === "TEMPLATE" ? t.instagramLabModeTemplate : t.instagramLabModeAi}
                    </button>
                  ))}
                </div>
                {/* What the chosen pipeline actually means — cost included, since the two price
                    their edits differently. A visible line, not a hover tooltip: this choice is
                    made on phones too. */}
                <p className="mt-1.5 text-xs text-zinc-500 dark:text-zinc-400">
                  {designMode === "TEMPLATE"
                    ? t.instagramLabModeTemplateHint
                    : t.instagramLabModeAiHint}
                </p>
              </div>
            </div>
            <label htmlFor="ig-lab-steer" className={LABEL}>
              {t.instagramLabSteerLabel}
            </label>
            <textarea
              id="ig-lab-steer"
              rows={3}
              value={ownerNote}
              onChange={(e) => setOwnerNote(e.target.value)}
              placeholder={t.instagramLabSteerPlaceholder}
              className={`${INPUT} resize-y`}
            />
            <p className="text-xs text-zinc-500 dark:text-zinc-400 mt-1.5">
              {t.instagramLabSteerHint}
            </p>
            {/* The visual steer, asked BEFORE generating — it shapes what the model composes,
                so asking for it in the draft afterwards was backwards. AI mode only: a template
                post's look is its artboard and palette. */}
            {designMode === "AI" && (
              <div className="mt-4">
                <label htmlFor="ig-lab-design-note" className={LABEL}>
                  {t.instagramLabDesignNoteLabel}
                </label>
                <textarea
                  id="ig-lab-design-note"
                  rows={2}
                  value={designNote}
                  onChange={(e) => setDesignNote(e.target.value)}
                  placeholder={t.instagramLabDesignNotePlaceholder}
                  className={`${INPUT} resize-y`}
                />
              </div>
            )}
            {!renderingEnabled && (
              <p className="mt-4 text-sm text-amber-800 dark:text-amber-300 bg-amber-50 dark:bg-amber-900/20 rounded-md px-3 py-2">
                {t.instagramLabRenderingOff}
              </p>
            )}
            <button
              type="button"
              onClick={() => generate(ownerNote)}
              disabled={busy !== null || !renderingEnabled || quotaExhausted}
              className={`${PRIMARY_BUTTON} mt-4 w-full sm:w-auto`}
            >
              {busy === "generate"
                ? (recovering
                    ? t.instagramLabRecovering
                    : mode === "carousel" ? t.instagramLabRenderingSlides : t.instagramLabGenerating)
                : t.instagramLabGenerate}
            </button>
            <p className="text-sm text-zinc-500 dark:text-zinc-400 mt-2">
              {t.instagramLabGenerateCost}
            </p>
            {/* Metered plans only: the unlimited one has no number to report, and a counter that
                never moves would read as a limit the owner does not actually have. */}
            {quotaLeft !== null && (
              <p
                className={`text-xs mt-1.5 ${
                  quotaExhausted
                    ? "text-amber-700 dark:text-amber-400"
                    : "text-zinc-500 dark:text-zinc-400"
                }`}
              >
                {quotaExhausted
                  ? t.instagramLabQuotaExhausted
                  : t.instagramLabQuotaLeft
                    .replace("{n}", String(quotaLeft))
                    .replace("{m}", String(monthlyQuota))}
              </p>
            )}
          </section>

          {/* While a post is GENERATING the composer column deliberately shows nothing extra:
              the editor appears only once there is a creative to edit, and the preview pane
              across the way carries the "on its way" animation. A skeleton editor here read as
              a broken form. */}

          {/* The generation itself failed, so there is no creative to edit and nothing to
              publish — only what went wrong and the two things worth doing about it. Retry runs
              the generation this post already paid for, so the counter above does not move. */}
          {selected && generationFailed && (
            <section className={CARD}>
              <div className="flex items-center gap-3 mb-4">
                <h2 className="font-semibold">{t.instagramLabEditorTitle}</h2>
                {statusChip(selected)}
              </div>
              <p className="text-sm text-red-700 dark:text-red-400 whitespace-pre-wrap">
                <span className="font-medium">{t.instagramLabGenerationFailed}</span>{" "}
                {selected.failureReason ?? ""}
              </p>
              <div className="mt-5 flex flex-col sm:flex-row gap-2">
                <button
                  type="button"
                  onClick={() => runOnPost("retry", "/retry-generate")}
                  disabled={busy !== null || !renderingEnabled}
                  className={PRIMARY_BUTTON}
                >
                  {busy === "retry" ? t.instagramLabGenerating : t.instagramLabRetryGenerate}
                </button>
                <button
                  type="button"
                  onClick={remove}
                  disabled={busy !== null}
                  className={`${DANGER_BUTTON} sm:ml-auto`}
                >
                  {busy === "delete" ? t.instagramLabDeleting : t.instagramLabDelete}
                </button>
              </div>
            </section>
          )}

          {selected && draft && !generating && !generationFailed && (
            <section className={CARD}>
              <div className="flex items-center gap-3 mb-4">
                <h2 className="font-semibold">{t.instagramLabEditorTitle}</h2>
                {statusChip(selected)}
                {isCarousel && slidesChip(draft.slides.length)}
              </div>

              {!editable && (
                <p className="text-xs text-zinc-500 dark:text-zinc-400 mb-4">
                  {t.instagramLabLocked}
                </p>
              )}

              {/* Which slide everything below edits. The filmstrip under the preview is where it
                  is chosen; this says out loud which one is on screen. */}
              {isCarousel && (
                <p className="text-xs font-medium text-zinc-500 dark:text-zinc-400 mb-3">
                  {t.instagramLabSlideOf
                    .replace("{n}", String(slideIndex + 1))
                    .replace("{total}", String(draft.slides.length))}
                </p>
              )}

              {/* An AI post has neither: its slides are posters the model composed, so there is
                  no artboard to move the copy onto — and its palette steered that composition
                  once, at generation, and cannot be re-applied to a finished image. The backend
                  refuses both edits outright, so neither control is offered rather than sitting
                  there waiting to 400. */}
              {!isAiPost && (
                <div className="grid sm:grid-cols-2 gap-4">
                  <div>
                    <label htmlFor="ig-lab-template" className={LABEL}>
                      {t.instagramLabTemplate}
                    </label>
                    <select
                      id="ig-lab-template"
                      value={draftSlide?.templateKey ?? ""}
                      disabled={!editable || busy !== null}
                      onChange={(e) => setSlideTemplate(e.target.value)}
                      className={INPUT}
                    >
                      {slideTemplateOptions.map((tpl) => (
                        <option key={tpl.key} value={tpl.key}>
                          {tpl.displayName}
                        </option>
                      ))}
                    </select>
                  </div>
                  <div>
                    <label htmlFor="ig-lab-palette" className={LABEL}>
                      {t.instagramLabPalette}
                    </label>
                    <select
                      id="ig-lab-palette"
                      value={draft.palette}
                      disabled={!editable || busy !== null}
                      onChange={(e) =>
                        setDraft((d) => (d ? { ...d, palette: e.target.value } : d))
                      }
                      className={INPUT}
                    >
                      {(template?.palettes ?? [draft.palette])
                        // "brand" is contract-legal on every template but only usable when this
                        // bot has colours configured — the backend refuses it otherwise, so the
                        // dropdown must not offer a choice that can only 400.
                        .filter((palette) => palette !== "brand" || Boolean(bot?.brandBackground))
                        .map((palette) => (
                        <option key={palette} value={palette}>
                          {PALETTE_LABEL[palette] ? text(t, PALETTE_LABEL[palette]) : palette}
                        </option>
                      ))}
                    </select>
                  </div>
                </div>
              )}

              {/* Limits come from GET /templates — the same contract the renderer and the schema
                  read — so there is no second copy here to drift from InstagramTemplates.java.
                  The one exception is the AI slide, whose limits come from {@link AI_TEMPLATE}:
                  `ai-design` rides no contract list, by design. */}
              {(template?.fields ?? []).map((field) => {
                // The design brief is asked in the compose card, before generating, and per-slide
                // regeneration reuses the stored one — so neither it nor the vignette micro-copy
                // is edited here. Both still ride the draft's fields untouched, because the save
                // contract requires them.
                if (field.name === "design_brief" || field.name === "scene_text") return null;
                const value = draftSlide?.fields[field.name] ?? "";
                const atLimit = value.length >= field.maxChars;
                return (
                  <div className="mt-4" key={field.name}>
                    <div className="flex items-baseline justify-between gap-2">
                      <label htmlFor={`ig-lab-field-${field.name}`} className={LABEL}>
                        {FIELD_LABEL[field.name] ? text(t, FIELD_LABEL[field.name]) : field.name}
                        {!field.required && (
                          <span className="font-normal text-zinc-500 dark:text-zinc-400">
                            {" "}
                            ({t.instagramLabFieldOptional})
                          </span>
                        )}
                      </label>
                      <span
                        className={`text-xs tabular-nums mb-1.5 ${
                          atLimit
                            ? "text-amber-700 dark:text-amber-400 font-medium"
                            : "text-zinc-500 dark:text-zinc-400"
                        }`}
                      >
                        {value.length}/{field.maxChars}
                      </span>
                    </div>
                    {field.maxChars > SINGLE_LINE_MAX_CHARS ? (
                      <textarea
                        id={`ig-lab-field-${field.name}`}
                        rows={3}
                        maxLength={field.maxChars}
                        value={value}
                        disabled={!editable || busy !== null}
                        onChange={(e) => setField(field.name, e.target.value)}
                        className={`${INPUT} resize-y`}
                      />
                    ) : (
                      <input
                        id={`ig-lab-field-${field.name}`}
                        type="text"
                        maxLength={field.maxChars}
                        value={value}
                        disabled={!editable || busy !== null}
                        onChange={(e) => setField(field.name, e.target.value)}
                        className={INPUT}
                      />
                    )}
                  </div>
                );
              })}

              <div className="mt-4">
                <div className="flex items-baseline justify-between gap-2">
                  <label htmlFor="ig-lab-caption" className={LABEL}>
                    {t.instagramLabCaption}
                  </label>
                  <span className="text-xs tabular-nums mb-1.5 text-zinc-500 dark:text-zinc-400">
                    {draft.caption.length}
                  </span>
                </div>
                <textarea
                  id="ig-lab-caption"
                  rows={4}
                  value={draft.caption}
                  disabled={!editable || busy !== null}
                  placeholder={t.instagramLabCaptionPlaceholder}
                  onChange={(e) => setDraft((d) => (d ? { ...d, caption: e.target.value } : d))}
                  className={`${INPUT} resize-y`}
                />
              </div>

              <div className="mt-4">
                <label htmlFor="ig-lab-hashtags" className={LABEL}>
                  {t.instagramLabHashtags}
                </label>
                <input
                  id="ig-lab-hashtags"
                  type="text"
                  value={draft.hashtags}
                  disabled={!editable || busy !== null}
                  onChange={(e) => setDraft((d) => (d ? { ...d, hashtags: e.target.value } : d))}
                  className={INPUT}
                />
                <p className="text-xs text-zinc-500 dark:text-zinc-400 mt-1.5">
                  {t.instagramLabHashtagsHint}
                </p>
              </div>

              {/* One constructive action: apply what is written to the image — a Chromium
                  re-render on a TEMPLATE post (cheap, no AI), an in-place model edit per changed
                  slide on an AI one. Starting over is the Generate button above; another take on
                  the slide on screen is the try-another-look button beside the preview. The only
                  other thing to do with a draft is to let it go, which is what Discard is for —
                  it is this card's counterpart to the publish card's Delete, which drafts do not
                  show. */}
              <div className="mt-5 flex flex-col sm:flex-row gap-2">
                <button
                  type="button"
                  onClick={save}
                  disabled={!editable || busy !== null || (!renderingEnabled && imageWouldChange)}
                  className={PRIMARY_BUTTON}
                >
                  {busy === "save"
                    ? t.instagramLabRerendering
                    : isAiPost ? t.instagramLabApplyChanges : t.instagramLabRerender}
                </button>
                {selected.status === "DRAFT" && (
                  <button
                    type="button"
                    onClick={remove}
                    disabled={busy !== null}
                    className={`${DANGER_BUTTON} sm:ml-auto`}
                  >
                    {busy === "delete" ? t.instagramLabDeleting : t.instagramLabDiscardDraft}
                  </button>
                )}
              </div>
              <p className="mt-2 text-sm text-zinc-500 dark:text-zinc-400">
                {isAiPost ? t.instagramLabAiEditCost : t.instagramLabRerenderCost}
              </p>
            </section>
          )}

          {selected && !generating && !generationFailed && (
            <section className={CARD}>
              <h2 className="font-semibold mb-4">{t.instagramLabPublishTitle}</h2>

              {selected.publishedAt && (
                <p className="text-sm text-zinc-600 dark:text-zinc-300 mb-4">
                  {t.instagramLabPublishedOn}{" "}
                  {formatInstant(selected.publishedAt, null, intlLocale)}
                </p>
              )}
              {selected.scheduledAt && (
                <p className="text-sm text-zinc-600 dark:text-zinc-300 mb-4">
                  {t.instagramLabScheduledFor}{" "}
                  {formatInstant(selected.scheduledAt, selected.scheduledTimezone, intlLocale)}
                  {selected.scheduledTimezone && (
                    <span className="text-zinc-500 dark:text-zinc-400">
                      {" "}
                      ({selected.scheduledTimezone})
                    </span>
                  )}
                </p>
              )}

              <div className="grid sm:grid-cols-2 gap-4">
                <div>
                  <label htmlFor="ig-lab-date" className={LABEL}>
                    {t.instagramLabScheduleDate}
                  </label>
                  <input
                    id="ig-lab-date"
                    type="date"
                    value={scheduleDate}
                    disabled={!editable || busy !== null}
                    onChange={(e) => setScheduleDate(e.target.value)}
                    className={INPUT}
                  />
                </div>
                <div>
                  <label htmlFor="ig-lab-time" className={LABEL}>
                    {t.instagramLabScheduleTime}
                  </label>
                  <input
                    id="ig-lab-time"
                    type="time"
                    value={scheduleTime}
                    disabled={!editable || busy !== null}
                    onChange={(e) => setScheduleTime(e.target.value)}
                    className={INPUT}
                  />
                </div>
              </div>

              {/* The zone is on screen and editable. dailyReminderTimezone is empty on plenty of
                  bots, and a silently-guessed zone posts at the wrong hour. */}
              <div className="mt-4">
                <label htmlFor="ig-lab-timezone" className={LABEL}>
                  {t.instagramLabTimezone}
                </label>
                <input
                  id="ig-lab-timezone"
                  type="text"
                  value={timezone}
                  disabled={!editable || busy !== null}
                  onChange={(e) => setTimezone(e.target.value)}
                  className={INPUT}
                />
                <p className="text-xs text-zinc-500 dark:text-zinc-400 mt-1.5">
                  {t.instagramLabTimezoneHint}
                </p>
              </div>

              {/* Both actions read the stored post, not the composer above, so unsaved edits must
                  not be publishable — they would go out as the pre-edit copy with no warning. */}
              {dirty && (
                <p className="mt-5 text-sm text-amber-700 dark:text-amber-400">
                  {t.instagramLabUnsavedHint}
                </p>
              )}

              <div className="mt-5 flex flex-col sm:flex-row sm:flex-wrap gap-2">
                <button
                  type="button"
                  onClick={() => runOnPost("publish", "/publish")}
                  disabled={!editable || dirty || busy !== null}
                  className={PRIMARY_BUTTON}
                >
                  {busy === "publish" ? t.instagramLabPublishingAction : t.instagramLabPublishNow}
                </button>
                <button
                  type="button"
                  onClick={() =>
                    runOnPost("schedule", "/schedule", {
                      localDateTime: `${scheduleDate}T${scheduleTime}`,
                      timezone,
                    })
                  }
                  disabled={
                    !editable
                    || dirty
                    || busy !== null
                    || !scheduleDate
                    || !scheduleTime
                    || !timezone
                  }
                  className={SECONDARY_BUTTON}
                >
                  {busy === "schedule" ? t.instagramLabSchedulingAction : t.instagramLabSchedule}
                </button>
                {selected.status === "SCHEDULED" && (
                  <button
                    type="button"
                    onClick={() => runOnPost("cancel", "/cancel")}
                    disabled={busy !== null}
                    className={SECONDARY_BUTTON}
                  >
                    {busy === "cancel" ? t.instagramLabCancelling : t.instagramLabCancelSchedule}
                  </button>
                )}
                {/* A draft is discarded from the edit card above; two delete buttons for the
                    same row would make each look like it did something different. */}
                {selected.status !== "DRAFT" && (
                  <button
                    type="button"
                    onClick={remove}
                    disabled={busy !== null}
                    className={`${DANGER_BUTTON} sm:ml-auto`}
                  >
                    {busy === "delete" ? t.instagramLabDeleting : t.instagramLabDelete}
                  </button>
                )}
              </div>
            </section>
          )}
        </div>

        {/* ── Preview column ────────────────────────────────────────────── */}
        <div className="space-y-6">
          <section className={CARD}>
            <div className="flex items-center gap-3 mb-4">
              <h2 className="font-semibold">{t.instagramLabPreviewTitle}</h2>
              {selected && statusChip(selected)}
            </div>
            {/* Two very different failures wear FAILED — a generation that produced nothing and
                a publish Instagram refused — and they need different words. */}
            {selected?.failureReason && (
              <p className="text-xs text-red-700 dark:text-red-400 mb-4 whitespace-pre-wrap">
                <span className="font-medium">
                  {generationFailed ? t.instagramLabGenerationFailed : t.instagramLabFailureLabel}
                </span>{" "}
                {selected.failureReason}
              </p>
            )}
            <div className="relative mx-auto w-full max-w-[320px]">
              <div className="aspect-[4/5] rounded-lg overflow-hidden border border-zinc-100 dark:border-zinc-800 bg-zinc-50 dark:bg-zinc-800/50 flex items-center justify-center">
                {generating ? (
                  // The artboard is being drawn right now: hold its shape rather than collapse
                  // the pane, and say what stage the pipeline is at while it happens.
                  <GeneratingMosaic
                    messages={[
                      t.instagramLabLoadingWriting,
                      t.instagramLabLoadingDesigning,
                      t.instagramLabLoadingRendering,
                      t.instagramLabLoadingFinishing,
                    ]}
                  />
                ) : previewUrl ? (
                  // eslint-disable-next-line @next/next/no-img-element
                  <img
                    src={previewUrl}
                    alt={t.instagramLabPreviewAlt}
                    className="w-full h-full object-cover"
                  />
                ) : (
                  <p className="text-xs text-zinc-500 dark:text-zinc-400 px-6 text-center">
                    {previewLoading
                      ? t.instagramLabPreviewLoading
                      : draftSlide && previewSlide == null
                        ? t.instagramLabSlideNotDrawn
                        : t.instagramLabPreviewEmpty}
                  </p>
                )}
              </div>
              {/* Swiping the deck the way the reader will. Both arrows and the filmstrip below
                  drive the same selection, which is also what the fields panel edits. */}
              {slideCount > 1 && (
                <>
                  <button
                    type="button"
                    onClick={() => setSelectedSlide(Math.max(slideIndex - 1, 0))}
                    disabled={slideIndex === 0}
                    aria-label={t.instagramLabPrevSlide}
                    className={`${PREVIEW_ARROW} left-2`}
                  >
                    ‹
                  </button>
                  <button
                    type="button"
                    onClick={() => setSelectedSlide(Math.min(slideIndex + 1, slideCount - 1))}
                    disabled={slideIndex === slideCount - 1}
                    aria-label={t.instagramLabNextSlide}
                    className={`${PREVIEW_ARROW} right-2`}
                  >
                    ›
                  </button>
                  <span className="absolute right-2 top-2 rounded-full bg-black/60 px-2 py-0.5 text-[11px] font-medium text-white tabular-nums">
                    {slideIndex + 1}/{slideCount}
                  </span>
                </>
              )}
            </div>

            {/* The deck itself: pick a slide to edit, reorder, drop one, add one. Only ever shown
                for a carousel — a single post has nothing to arrange, and a single-post artboard
                is never valid inside a deck, so growing one into a carousel is not on offer. */}
            {isCarousel && draft && selected && (
              <div ref={stripRef} className="mt-4 flex gap-2 overflow-x-auto py-1">
                {draft.slides.map((slide, index) => {
                  const draggable = busy === null && canDragSlide(index);
                  const lifted = slideDrag?.lifted === true && slideDrag.from === index;
                  return (
                  <div
                    key={`${slide.sourceIndex ?? "new"}-${index}`}
                    className="contents"
                  >
                    {slideDropBarBefore === index && (
                      <div aria-hidden="true"
                        className="w-0.5 shrink-0 self-stretch rounded bg-zinc-900 dark:bg-zinc-100" />
                    )}
                    <div
                      data-slide-thumb
                      onPointerDown={draggable ? (e) => beginSlideDrag(e, index) : undefined}
                      onPointerMove={onSlideDragMove}
                      onPointerUp={(e) => endSlideDrag(e, false)}
                      onPointerCancel={(e) => endSlideDrag(e, true)}
                      onDragStart={(e) => e.preventDefault()}
                      onClickCapture={(e) => {
                        // The click that follows a completed drag must not re-select a slide.
                        if (slideDragHappened.current) {
                          slideDragHappened.current = false;
                          e.preventDefault();
                          e.stopPropagation();
                        }
                      }}
                      className={`w-16 shrink-0 select-none ${
                        draggable ? (lifted ? "cursor-grabbing" : "cursor-grab") : ""
                      } ${lifted ? "opacity-60" : ""}`}
                    >
                    <div
                      className={`relative rounded-md border ${
                        index === slideIndex
                          ? "border-[#25D366] ring-1 ring-[#25D366]"
                          : "border-zinc-200 dark:border-zinc-700"
                      }`}
                    >
                      <button
                        type="button"
                        onClick={() => setSelectedSlide(index)}
                        onKeyDown={(e) => {
                          // The non-drag path (WCAG 2.5.7): Shift+arrows walk the slide through
                          // the deck one position at a time, under the same pinning rules.
                          if (!e.shiftKey || busy !== null) return;
                          if (e.key !== "ArrowLeft" && e.key !== "ArrowRight") return;
                          e.preventDefault();
                          moveSlideTo(index, index + (e.key === "ArrowLeft" ? -1 : 1));
                        }}
                        aria-current={index === slideIndex ? "true" : undefined}
                        title={draggable ? t.instagramLabDragToReorder : undefined}
                        className="block aspect-[4/5] w-full overflow-hidden rounded-md focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366]"
                      >
                        <SlideThumb
                          botId={botId}
                          postId={selected.id}
                          slide={slide.sourceIndex}
                          nonce={previewNonce}
                          alt={t.instagramLabSlideNumber.replace("{n}", String(index + 1))}
                        />
                      </button>
                      <span className="absolute left-1 top-1 rounded bg-black/60 px-1 text-[10px] font-medium text-white tabular-nums">
                        {index + 1}
                      </span>
                      {canRemoveSlide(index) && (
                        <button
                          type="button"
                          onClick={() => removeSlide(index)}
                          disabled={busy !== null}
                          aria-label={t.instagramLabRemoveSlide}
                          title={t.instagramLabRemoveSlide}
                          className="absolute -right-1.5 -top-1.5 h-4 w-4 rounded-full bg-zinc-900 text-white text-[10px] leading-4 dark:bg-zinc-100 dark:text-zinc-900 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] disabled:opacity-40"
                        >
                          ×
                        </button>
                      )}
                    </div>
                    </div>
                  </div>
                  );
                })}
                {slideDropBarBefore === draft.slides.length && (
                  <div aria-hidden="true"
                    className="w-0.5 shrink-0 self-stretch rounded bg-zinc-900 dark:bg-zinc-100" />
                )}
                {/* Never on an AI deck: the backend refuses an added slide there — it has no
                    artboard to draw a blank one on, and nothing to compose it from. Regenerating
                    the design is what makes another poster. */}
                {editable && !isAiPost && draft.slides.length < MAX_SLIDES
                  && addableTemplates.length > 0 && (
                  <div className="relative shrink-0" ref={addSlideRef}>
                    <button
                      type="button"
                      onClick={() => setAddSlideOpen((open) => !open)}
                      disabled={busy !== null}
                      aria-expanded={addSlideOpen}
                      className="flex aspect-[4/5] w-16 flex-col items-center justify-center gap-1 rounded-md border border-dashed border-zinc-300 dark:border-zinc-700 text-zinc-500 dark:text-zinc-400 hover:bg-zinc-50 dark:hover:bg-zinc-800 transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] disabled:opacity-40"
                    >
                      <span aria-hidden="true" className="text-base leading-none">
                        +
                      </span>
                      <span className="px-1 text-center text-[10px] leading-tight">
                        {t.instagramLabAddSlide}
                      </span>
                    </button>
                    {/* An overlay, so it may cast the one shadow DESIGN.md allows. */}
                    {addSlideOpen && (
                      <div className="absolute left-0 top-full z-10 mt-1 w-44 rounded-lg border border-zinc-200 dark:border-zinc-700 bg-white dark:bg-zinc-900 p-1 shadow-lg">
                        {addableTemplates.map((tpl) => (
                          <button
                            key={tpl.key}
                            type="button"
                            onClick={() => addSlide(tpl.key)}
                            className="block w-full rounded-md px-2 py-1.5 text-left text-sm text-zinc-700 dark:text-zinc-200 hover:bg-zinc-50 dark:hover:bg-zinc-800 transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366]"
                          >
                            {tpl.displayName}
                          </button>
                        ))}
                      </div>
                    )}
                  </div>
                )}
              </div>
            )}
            {/* A row with no creative — still generating, or a generation that failed — has
                nothing to download, retouch or re-photograph. */}
            {selected && (selected.slides?.length ?? 0) > 0 && (
              <div className="mt-4 space-y-3">
                {previewSlide != null && selected.slides?.[previewSlide]?.customImage && (
                  <p className="text-xs text-zinc-500 dark:text-zinc-400">
                    {t.instagramLabCustomImageNote}
                  </p>
                )}
                {/* Both act on the image on screen: download it, retouch it, put it back on the
                    same slide. A slide that has never been drawn has neither. */}
                <div className="flex flex-wrap gap-2">
                  {previewSlide != null && (
                    <a
                      href={`/api/bots/${botId}/instagram-lab/posts/${selected.id}/download?slide=${previewSlide}`}
                      className={SECONDARY_BUTTON}
                    >
                      {t.instagramLabDownloadImage}
                    </a>
                  )}
                  {/* Another take on the poster on screen, composed again from its stored
                      brief. Lives beside the preview because that is what it acts on — and
                      "free" is the honest contrast with Generate, which spends a monthly
                      generation. AI posts only: a template slide re-renders, it is never
                      recomposed. */}
                  {editable && isAiPost && (
                    <button
                      type="button"
                      onClick={regenerateDesign}
                      disabled={
                        busy !== null || dirty || previewSlide == null || !renderingEnabled
                      }
                      className={SECONDARY_BUTTON}
                    >
                      {busy === "designRegenerate"
                        ? t.instagramLabGenerating
                        : t.instagramLabTryAnotherLook}
                    </button>
                  )}
                  {editable && (
                    <button
                      type="button"
                      onClick={() => uploadInputRef.current?.click()}
                      disabled={busy !== null || previewSlide == null || dirty}
                      className={SECONDARY_BUTTON}
                    >
                      {busy === "upload" ? t.instagramLabUploading : t.instagramLabUploadImage}
                    </button>
                  )}
                  <input
                    ref={uploadInputRef}
                    type="file"
                    accept="image/jpeg,.jpg,.jpeg"
                    className="hidden"
                    onChange={(e) => {
                      const file = e.target.files?.[0];
                      // Reset so picking the same file again still fires onChange.
                      e.target.value = "";
                      if (file) void uploadImage(file);
                    }}
                  />
                  {/* The photograph the artboard draws over, not the rendered composite above:
                      one comes back from the image model, the other from the owner's camera
                      roll. Only a photo artboard has one. Both re-render the slide, so both are
                      off while rendering is — and both answer with the stored post, which is the
                      same reason the retouch upload is gated on a clean draft. */}
                  {editable && isPhotoSlide && (
                    <>
                      <button
                        type="button"
                        onClick={regeneratePhoto}
                        disabled={busy !== null || dirty || !renderingEnabled}
                        className={SECONDARY_BUTTON}
                      >
                        {busy === "photoRegenerate"
                          ? t.instagramLabGenerating
                          : t.instagramLabRegenerateImage}
                      </button>
                      <button
                        type="button"
                        onClick={() => photoInputRef.current?.click()}
                        disabled={busy !== null || dirty || !renderingEnabled}
                        className={SECONDARY_BUTTON}
                      >
                        {busy === "photoUpload"
                          ? t.instagramLabUploading
                          : t.instagramLabUsePhoto}
                      </button>
                    </>
                  )}
                  <input
                    ref={photoInputRef}
                    type="file"
                    accept="image/jpeg,image/png,.jpg,.jpeg,.png"
                    className="hidden"
                    onChange={(e) => {
                      const file = e.target.files?.[0];
                      // Reset so picking the same file again still fires onChange.
                      e.target.value = "";
                      if (file) void uploadPhoto(file);
                    }}
                  />
                  {/* Whole-deck round-trip: one ZIP down, any retouched subset back up. */}
                  {(selected.slides?.length ?? 0) > 1 && (
                    <a
                      href={`/api/bots/${botId}/instagram-lab/posts/${selected.id}/download?all=1&count=${selected.slides.length}`}
                      className={SECONDARY_BUTTON}
                    >
                      {t.instagramLabDownloadAll}
                    </a>
                  )}
                  {editable && (selected.slides?.length ?? 0) > 1 && (
                    <button
                      type="button"
                      onClick={() => uploadAllInputRef.current?.click()}
                      disabled={busy !== null || dirty}
                      className={SECONDARY_BUTTON}
                    >
                      {busy === "upload" && batchProgress
                        ? batchProgress
                        : t.instagramLabUploadAll}
                    </button>
                  )}
                  <input
                    ref={uploadAllInputRef}
                    type="file"
                    multiple
                    accept="image/jpeg,.jpg,.jpeg"
                    className="hidden"
                    onChange={(e) => {
                      const files = Array.from(e.target.files ?? []);
                      e.target.value = "";
                      if (files.length > 0) void uploadAll(files);
                    }}
                  />
                </div>
                {/* Uploading answers with the stored post, which reloads the composer from it and
                    would take unsaved slide edits with it — the same reason Publish and Schedule
                    are gated on a clean draft. */}
                {editable && dirty && (
                  <p className="text-xs text-amber-700 dark:text-amber-400">
                    {t.instagramLabUploadUnsavedHint}
                  </p>
                )}
              </div>
            )}
          </section>

          <section className={CARD}>
            <h2 className="font-semibold mb-2">{t.instagramLabGridTitle}</h2>
            <p className="text-xs text-zinc-500 dark:text-zinc-400 mb-4">
              {t.instagramLabGridHint}
            </p>
            <div className="grid grid-cols-3 gap-1">
              {/* Instagram puts the newest post first, so the pending one is the top-left cell. */}
              <div className="relative aspect-[4/5] overflow-hidden bg-zinc-100 dark:bg-zinc-800 ring-2 ring-[#25D366] ring-inset">
                {coverUrl && (
                  // eslint-disable-next-line @next/next/no-img-element
                  <img
                    src={coverUrl}
                    alt=""
                    className="w-full h-full object-cover"
                    style={{ transform: `scale(${THUMBNAIL_CROP_SCALE})` }}
                  />
                )}
                {slideCount > 1 && (
                  <svg
                    className="absolute right-1 top-1 h-4 w-4 text-white drop-shadow"
                    viewBox="0 0 24 24"
                    fill="currentColor"
                    aria-hidden="true"
                  >
                    <path d="M8 4h12a2 2 0 0 1 2 2v12h-2V6H8V4zm-4 4h12a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V10a2 2 0 0 1 2-2z" />
                  </svg>
                )}
                <span className="absolute bottom-0 inset-x-0 bg-[#25D366] text-[#052e16] text-xs font-medium text-center py-0.5 px-1 truncate">
                  {t.instagramLabGridPending}
                </span>
              </div>
              {gridCells.map((cell, index) => (
                <div
                  key={`${cell.imageUrl}-${index}`}
                  className="aspect-[4/5] overflow-hidden bg-zinc-100 dark:bg-zinc-800"
                >
                  {/* eslint-disable-next-line @next/next/no-img-element */}
                  <img
                    src={cell.imageUrl}
                    alt=""
                    className="w-full h-full object-cover"
                    style={{ transform: `scale(${THUMBNAIL_CROP_SCALE})` }}
                  />
                </div>
              ))}
              {Array.from({ length: gridFillers }).map((_, index) => (
                <div
                  key={`filler-${index}`}
                  className="aspect-[4/5] bg-zinc-50 dark:bg-zinc-800/50 border border-dashed border-zinc-200 dark:border-zinc-700"
                />
              ))}
            </div>
            {gridCells.length === 0 && (
              <p className="text-xs text-zinc-500 dark:text-zinc-400 mt-3">
                {t.instagramLabGridEmpty}
              </p>
            )}
          </section>
        </div>
      </div>

      {/* ── The post list ──────────────────────────────────────────────── */}
      <section className={`${CARD} mt-6`}>
        <h2 className="font-semibold mb-4">{t.instagramLabPostsTitle}</h2>
        {posts.length === 0 ? (
          <p className="text-sm text-zinc-500 dark:text-zinc-400">{t.instagramLabPostsEmpty}</p>
        ) : (
          <ul className="divide-y divide-zinc-100 dark:divide-zinc-800">
            {posts.map((post) => (
              <li key={post.id}>
                <button
                  type="button"
                  onClick={() => setSelectedId(post.id)}
                  aria-current={post.id === selectedId ? "true" : undefined}
                  className={`w-full text-left py-3 px-2 -mx-2 rounded-lg flex flex-wrap items-center gap-3 transition-colors hover:bg-zinc-50 dark:hover:bg-zinc-800/60 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] ${
                    post.id === selectedId ? "bg-zinc-50 dark:bg-zinc-800/60" : ""
                  }`}
                >
                  {statusChip(post)}
                  {post.designMode === "AI" && aiChip()}
                  {(post.slides?.length ?? 0) > 1 && slidesChip(post.slides.length)}
                  <span className="text-sm text-zinc-700 dark:text-zinc-200 min-w-0 flex-1 truncate">
                    {/* A row still generating — or one whose generation failed — has no slide and
                        no caption to name it by; the steer the owner typed is what they will
                        recognise it as. */}
                    {post.slides?.[0]?.fields?.headline
                      || post.caption
                      || post.slides?.[0]?.templateKey
                      || post.ownerNote
                      || ""}
                  </span>
                  <span className="text-xs text-zinc-500 dark:text-zinc-400 tabular-nums">
                    {formatInstant(post.createdAt, null, intlLocale)}
                  </span>
                </button>
                {post.status === "FAILED" && post.failureReason && (
                  <p className="text-xs text-red-700 dark:text-red-400 pb-3 px-2 whitespace-pre-wrap">
                    <span className="font-medium">
                      {isGenerationFailure(post)
                        ? t.instagramLabGenerationFailed
                        : t.instagramLabFailureLabel}
                    </span>{" "}
                    {post.failureReason}
                  </p>
                )}
              </li>
            ))}
          </ul>
        )}
      </section>
    </div>
  );
}
