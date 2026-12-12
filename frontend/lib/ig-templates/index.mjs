/** @typedef {{ name: string, maxChars: number }} TemplateField */
/** @typedef {{ file: string, fields: TemplateField[], palettes: string[] }} TemplateDef */

/** The presets: each has a CSS block baked into every artboard, and each is AA-checked
 *  (fg/bg >= 4.5, text-on-accent >= 4.5) before it ships. */
export const PRESET_PALETTES = [
  "signal-green", "zinc-dark", "paper-light", "terracotta", "cream", "deep-blue",
];
/** "brand" renders the bot's own colours, injected as inline CSS variables by ig-render.mjs —
 *  there is deliberately no baked CSS block for it. */
const EVERY_PALETTE = [...PRESET_PALETTES, "brand"];

/** Mirrors com.expressai.domain.instagram.InstagramTemplates. The two are kept in step by
 *  render.test.mjs, which renders every field at its declared maximum and fails on overflow —
 *  so a maxChars that drifts from the artboard is caught here, not on someone's feed.
 *  @type {Record<string, TemplateDef>} */
export const TEMPLATES = {
  "offer-card": {
    file: "offer-card.dc.html",
    fields: [{ name: "headline", maxChars: 42 }, { name: "body", maxChars: 90 }],
    palettes: EVERY_PALETTE,
  },
  "menu-of-the-day": {
    file: "menu-of-the-day.dc.html",
    fields: [
      { name: "headline", maxChars: 34 },
      { name: "body", maxChars: 110 },
      { name: "price", maxChars: 12 },
    ],
    palettes: EVERY_PALETTE,
  },
  "quote-card": {
    file: "quote-card.dc.html",
    fields: [{ name: "headline", maxChars: 120 }, { name: "body", maxChars: 40 }],
    palettes: EVERY_PALETTE,
  },
  "announcement": {
    file: "announcement.dc.html",
    fields: [{ name: "headline", maxChars: 48 }, { name: "body", maxChars: 120 }],
    palettes: EVERY_PALETTE,
  },
  "hours-notice": {
    file: "hours-notice.dc.html",
    fields: [{ name: "headline", maxChars: 36 }, { name: "body", maxChars: 80 }],
    palettes: EVERY_PALETTE,
  },
  "new-product": {
    file: "new-product.dc.html",
    fields: [
      { name: "headline", maxChars: 40 },
      { name: "body", maxChars: 90 },
      { name: "price", maxChars: 12 },
    ],
    palettes: EVERY_PALETTE,
  },
  "carousel-cover": {
    file: "carousel-cover.dc.html",
    fields: [{ name: "headline", maxChars: 40 }, { name: "body", maxChars: 80 }],
    palettes: EVERY_PALETTE,
  },
  "carousel-item": {
    file: "carousel-item.dc.html",
    fields: [
      { name: "headline", maxChars: 36 },
      { name: "body", maxChars: 140 },
      { name: "price", maxChars: 12 },
    ],
    palettes: EVERY_PALETTE,
  },
  "carousel-cta": {
    file: "carousel-cta.dc.html",
    fields: [{ name: "headline", maxChars: 40 }, { name: "body", maxChars: 90 }],
    palettes: EVERY_PALETTE,
  },
  // The three photo artboards. Their Java counterparts also declare an `image_brief` field that
  // is deliberately absent here: it steers Gemini's illustration and is never drawn, so it never
  // reaches a render call — its absence from this registry is not drift with InstagramTemplates.
  "photo-card": {
    file: "photo-card.dc.html",
    fields: [{ name: "headline", maxChars: 40 }, { name: "body", maxChars: 90 }],
    palettes: EVERY_PALETTE,
  },
  "photo-menu": {
    file: "photo-menu.dc.html",
    fields: [
      { name: "headline", maxChars: 36 },
      { name: "body", maxChars: 90 },
      { name: "price", maxChars: 12 },
    ],
    palettes: EVERY_PALETTE,
  },
  "carousel-photo-item": {
    file: "carousel-photo-item.dc.html",
    fields: [
      { name: "headline", maxChars: 36 },
      { name: "body", maxChars: 110 },
      { name: "price", maxChars: 12 },
    ],
    palettes: EVERY_PALETTE,
  },
};
