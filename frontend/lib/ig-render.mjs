import { readFile } from "node:fs/promises";
import path from "node:path";
import puppeteer from "puppeteer-core";
import { TEMPLATES } from "./ig-templates/index.mjs";

/** @typedef {{ templateKey: string, palette: string, fields: Record<string,string>,
 *             avatarDataUrl?: string,
 *             photoDataUrl?: string,
 *             brandColors?: {background: string, text: string, accent: string},
 *             pageNumber?: {n: number, of: number} }} RenderInput */

const WIDTH = 1080;
const HEIGHT = 1350;
const IDLE_SHUTDOWN_MS = 60_000;

let browserPromise = null;
let idleTimer = null;
// Renders are serialized: three containers share one Lightsail node and the backend already
// pins a 1GB heap, so two concurrent Chromium screenshots is the one avoidable way this
// feature takes the node down. A render is ~1-2s, so the queue is invisible.
let queue = Promise.resolve();

async function browser() {
  if (!browserPromise) {
    const launching = puppeteer.launch({
      executablePath: process.env.PUPPETEER_EXECUTABLE_PATH || "/usr/bin/chromium-browser",
      args: ["--no-sandbox", "--disable-dev-shm-usage", "--hide-scrollbars"],
    });
    browserPromise = launching;
    // Both ways this can end badly leave a cached promise that can never produce a page again:
    // a launch that rejects, and a browser that dies under us (OOM on a shared node is the
    // realistic case). Either one must clear the cache, or every later render fails until the
    // container is restarted. The identity check keeps a late event from clobbering a newer
    // browser that has already replaced this one.
    launching.then(
      (instance) => {
        instance.on("disconnected", () => {
          if (browserPromise === launching) browserPromise = null;
        });
      },
      () => {
        if (browserPromise === launching) browserPromise = null;
      },
    );
  }
  return browserPromise;
}

function clearIdleTimer() {
  if (idleTimer) clearTimeout(idleTimer);
  idleTimer = null;
}

function touchIdleTimer() {
  clearIdleTimer();
  idleTimer = setTimeout(async () => {
    const current = browserPromise;
    browserPromise = null;
    idleTimer = null;
    try {
      (await current)?.close();
    } catch {
      // already gone
    }
  }, IDLE_SHUTDOWN_MS);
  idleTimer.unref?.();
}

function serialize(work) {
  const run = queue.then(work, work);
  queue = run.then(
    () => undefined,
    () => undefined,
  );
  return run;
}


const BRAND_HEX = /^#[0-9a-f]{6}$/;

/** Strict parse of the three brand colours. Anything but exact #rrggbb throws — these values are
 *  substituted into a style attribute, so the shape check is an injection guard. */
function parseBrandColors(brandColors) {
  if (!brandColors || typeof brandColors !== "object") {
    throw new Error("the brand palette needs brandColors {background, text, accent}");
  }
  const out = {};
  for (const key of ["background", "text", "accent"]) {
    const value = String(brandColors[key] ?? "").trim().toLowerCase();
    if (!BRAND_HEX.test(value)) {
      throw new Error(`brandColors.${key} must be #rrggbb`);
    }
    out[key] = value;
  }
  return out;
}

function hexChannels(hex) {
  return [1, 3, 5].map((i) => parseInt(hex.slice(i, i + 2), 16));
}

function relativeLuminance(hex) {
  const [r, g, b] = hexChannels(hex).map((c) => {
    const s = c / 255;
    return s <= 0.03928 ? s / 12.92 : ((s + 0.055) / 1.055) ** 2.4;
  });
  return 0.2126 * r + 0.7152 * g + 0.0722 * b;
}

function contrastRatio(a, b) {
  const la = relativeLuminance(a);
  const lb = relativeLuminance(b);
  return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05);
}

function mix(a, b, weight) {
  const ca = hexChannels(a);
  const cb = hexChannels(b);
  const c = ca.map((v, i) => Math.round(v * (1 - weight) + cb[i] * weight));
  return "#" + c.map((v) => v.toString(16).padStart(2, "0")).join("");
}

/** Derives the artboard's full eight-variable palette from the owner's three colours, the same
 *  roles the baked preset blocks define. Text-on-accent is picked by contrast, never trusted to
 *  the owner — a wrong choice there is the one that renders an unreadable price pill. */
function brandVariables(brandColors) {
  const { background, text, accent } = parseBrandColors(brandColors);
  const accentInk = contrastRatio(accent, "#111111") >= contrastRatio(accent, "#f8f8f8")
    ? mix(accent, "#000000", 0.82)
    : mix(accent, "#ffffff", 0.88);
  const accentText = contrastRatio(accent, background) >= 3 ? accent : text;
  return {
    "--bg": background,
    "--surface": mix(background, text, 0.08),
    "--hairline": mix(background, text, 0.24),
    "--fg": text,
    "--muted": mix(text, background, 0.26),
    "--accent": accent,
    "--accent-ink": accentInk,
    "--accent-text": accentText,
  };
}

async function buildHtml(input) {
  const template = TEMPLATES[input.templateKey];
  if (!template) {
    throw new Error(`unknown template '${input.templateKey}'`);
  }
  if (!template.palettes.includes(input.palette)) {
    throw new Error(`palette '${input.palette}' is not supported by '${input.templateKey}'`);
  }
  const file = path.join(process.cwd(), "lib", "ig-templates", template.file);
  let html = await readFile(file, "utf8");
  if (input.palette === "brand") {
    // No baked CSS block exists for "brand": the owner's colours arrive per request and are
    // injected as inline variables, which outrank any [data-palette] block by specificity.
    const style = Object.entries(brandVariables(input.brandColors))
      .map(([k, v]) => `${k}: ${v}`)
      .join("; ");
    html = html.replace('data-palette="__PALETTE__"', `data-palette="brand" style="${style}"`);
  } else {
    html = html.replaceAll("__PALETTE__", input.palette);
  }
  for (const field of template.fields) {
    const value = input.fields[field.name] ?? "";
    html = html.replaceAll(`{{${field.name}}}`, escapeHtml(value));
  }
  if (input.pageNumber && Number.isInteger(input.pageNumber.n) && Number.isInteger(input.pageNumber.of)) {
    html = html.replaceAll("{{page_n}}", String(input.pageNumber.n));
    html = html.replaceAll("{{page_of}}", String(input.pageNumber.of));
  }
  // Any slot the template declares but this call did not fill.
  html = html.replace(/\{\{[a-z_]+\}\}/g, "");
  return html;
}

function escapeHtml(value) {
  return value
    .replaceAll("&", "&amp;")
    .replaceAll("<", "&lt;")
    .replaceAll(">", "&gt;")
    .replaceAll('"', "&quot;");
}

/** Only an inline image is ever assigned to the logo's src. The field is named for a data URL,
 *  but an http(s) one would be fetched by Chromium from inside the web container — an SSRF
 *  reachable from whatever can reach the renderer. Anything else is dropped: a post without its
 *  logo is recoverable, and the route rejects the malformed input separately and loudly. */
export function isUsableAvatar(value) {
  return typeof value === "string" && value.startsWith("data:image/");
}

async function withPage(input, fn) {
  const html = await buildHtml(input);
  return serialize(async () => {
    // The idle timer is armed for a browser this render is about to use: a render starting one
    // second before it fires would otherwise have the browser closed out from under it.
    clearIdleTimer();
    let page = null;
    try {
      page = await (await browser()).newPage();
      await page.setViewport({ width: WIDTH, height: HEIGHT, deviceScaleFactor: 1 });
      await page.setContent(html, { waitUntil: "load" });
      // Both slots follow the same rule (only an inline image is ever assigned — see
      // isUsableAvatar's doc comment) and the same fill/strip dance, so one loop drives both
      // rather than duplicating the block per slot. The photo slot is the one the illustrated
      // artboards draw into — photo-card, photo-menu and carousel-photo-item declare a
      // [data-slot-src="photo"] element; on every other template that half of the loop finds no
      // marks and is a harmless no-op.
      for (const [slot, dataUrl] of [
        ["avatar", input.avatarDataUrl],
        ["photo", input.photoDataUrl],
      ]) {
        if (isUsableAvatar(dataUrl)) {
          // Assigning src discards the painted placeholder at once, so the screenshot catches an
          // empty box unless the new image is decoded first. setContent's "load" only waited for
          // the images the markup already had, and fonts.ready below waits for fonts, not images.
          await page.evaluate(async ({ slot, src }) => {
            const marks = [...document.querySelectorAll(`[data-slot-src='${slot}']`)];
            await Promise.all(marks.map(async (el) => {
              el.src = src;
              try {
                await el.decode();
              } catch {
                // Undecodable image: leave the box rather than fail the whole post.
              }
            }));
          }, { slot, src: dataUrl });
        } else {
          // A post without this slot filled is recoverable; a render blocked on a slow image
          // host is not.
          await page.evaluate((slot) => {
            document.querySelectorAll(`[data-slot-src='${slot}']`).forEach((el) => el.remove());
          }, slot);
        }
      }
      await page.evaluateHandle("document.fonts.ready");
      return await fn(page);
    } finally {
      // Never let cleanup mask the real failure, and never leave the browser without an idle
      // timer — this is the only place that re-arms it.
      try {
        await page?.close();
      } catch {
        // page or browser already gone
      }
      touchIdleTimer();
    }
  });
}

/** @param {RenderInput} input @returns {Promise<Buffer>} */
export async function renderJpeg(input) {
  return withPage(input, async (page) => {
    const shot = await page.screenshot({
      type: "jpeg",
      quality: 90,
      clip: { x: 0, y: 0, width: WIDTH, height: HEIGHT },
    });
    return Buffer.from(shot);
  });
}

/** Names every slot whose content does not fit its box. Used by the template test, so a
 *  maxChars that drifts from the artboard fails a build rather than a customer's feed. */
/** @param {RenderInput} input @returns {Promise<string[]>} */
export async function overflowReport(input) {
  return withPage(input, (page) =>
    page.evaluate(() => {
      const bad = [];
      document.querySelectorAll("[data-slot]").forEach((el) => {
        const overflows =
          el.scrollWidth > el.clientWidth + 1 || el.scrollHeight > el.clientHeight + 1;
        const outside =
          el.getBoundingClientRect().bottom > 1350 || el.getBoundingClientRect().right > 1080;
        if (overflows || outside) bad.push(el.dataset.slot || "unnamed");
      });
      return bad;
    }),
  );
}
