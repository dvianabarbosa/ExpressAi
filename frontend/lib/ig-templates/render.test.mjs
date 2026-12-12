// Renders every template with worst-case-length copy and asserts nothing overflows.
// Run: npm run test:render     (needs Chromium; see Dockerfile / PUPPETEER_EXECUTABLE_PATH)
import { test } from "node:test";
import assert from "node:assert/strict";
import { TEMPLATES } from "./index.mjs";
import { renderJpeg, overflowReport } from "../ig-render.mjs";

const WIDTH = 1080;
const HEIGHT = 1350;

// A JPEG's SOF0 marker carries the real pixel dimensions; reading them proves the screenshot
// was taken at the artboard size rather than at whatever the viewport happened to be.
function jpegSize(buf) {
  let i = 2;
  while (i < buf.length) {
    if (buf[i] !== 0xff) { i++; continue; }
    const marker = buf[i + 1];
    if (marker >= 0xc0 && marker <= 0xcf && marker !== 0xc4 && marker !== 0xc8 && marker !== 0xcc) {
      return { height: buf.readUInt16BE(i + 5), width: buf.readUInt16BE(i + 7) };
    }
    i += 2 + buf.readUInt16BE(i + 2);
  }
  throw new Error("no SOF marker in JPEG");
}

// 1x1 PNGs of a single colour, blown up by the logo's/photo's object-fit: cover.
const MAGENTA_DOT =
  "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAIAAACQd1PeAAAADElEQVR4nGP4z/AfAAQAAf8iCjrwAAAAAElFTkSuQmCC";

async function assertRenders(input) {
  const jpeg = await renderJpeg(input);
  const size = jpegSize(jpeg);
  assert.equal(size.width, WIDTH);
  assert.equal(size.height, HEIGHT);

  const overflows = await overflowReport(input);
  assert.deepEqual(overflows, [], `overflowing elements: ${JSON.stringify(overflows)}`);
}

for (const [key, template] of Object.entries(TEMPLATES)) {
  for (const palette of template.palettes.filter((p) => p !== "brand")) {
    test(`${key} / ${palette} renders 1080x1350 with no overflow at maximum length`, async () => {
      const fields = Object.fromEntries(
        template.fields.map((f) => [f.name, "M".repeat(f.maxChars)]),
      );
      const pageNumber = key.startsWith("carousel-") ? { n: 10, of: 10 } : undefined;
      // Photo-backed artboards must degrade cleanly with no photo (the palette block shows
      // through) and also render correctly once a photo actually rides the request.
      const photoDataUrl =
        template.file.startsWith("photo-") || key === "carousel-photo-item" ? MAGENTA_DOT : undefined;

      const input = { templateKey: key, palette, fields, pageNumber };
      await assertRenders(input);
      if (photoDataUrl !== undefined) {
        await assertRenders({ ...input, photoDataUrl });
      }
    });
  }
}

test("an unknown template key is rejected", async () => {
  await assert.rejects(
    () => renderJpeg({ templateKey: "no-such-template", palette: "signal-green", fields: {} }),
    /unknown template/i,
  );
});

// 1x1 PNG of a single colour, blown up by the logo's object-fit: cover.
const BLUE_DOT =
  "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAIAAACQd1PeAAAADElEQVR4nGNgYPgPAAEDAQAIicLsAAAAAElFTkSuQmCC";

const AVATAR_CASE = {
  templateKey: "offer-card",
  palette: "zinc-dark",
  fields: { headline: "Café y tostada por 3 €", body: "Solo hoy, hasta las 12:00." },
};

test("the avatar is decoded before the screenshot is taken", async () => {
  const without = await renderJpeg(AVATAR_CASE);
  const magenta = await renderJpeg({ ...AVATAR_CASE, avatarDataUrl: MAGENTA_DOT });
  const blue = await renderJpeg({ ...AVATAR_CASE, avatarDataUrl: BLUE_DOT });

  assert.notDeepEqual(magenta, without, "supplying an avatar should change the render");
  // Assigning src discards the painted placeholder immediately, and document.fonts.ready waits
  // for fonts, not images. Screenshot too early and both of these are the same blank box.
  assert.notDeepEqual(magenta, blue, "the avatar's own pixels must reach the screenshot");
});

test("an avatar that is not an inline image is dropped, never fetched", async () => {
  const without = await renderJpeg(AVATAR_CASE);
  const withUrl = await renderJpeg({
    ...AVATAR_CASE,
    avatarDataUrl: "http://169.254.169.254/latest/meta-data/",
  });
  assert.deepEqual(withUrl, without, "an http avatar must be dropped, not fetched");
});

// The brand palette has no baked CSS block: the owner's colours are injected per render. One
// template suffices — geometry is palette-independent, so the overflow assertions carry over.
const BRAND = { background: "#12343b", text: "#fcf6f0", accent: "#e1a140" };

test("the brand palette renders 1080x1350 from injected colours with no overflow", async () => {
  const template = TEMPLATES["offer-card"];
  const fields = Object.fromEntries(template.fields.map((f) => [f.name, "M".repeat(f.maxChars)]));
  const jpeg = await renderJpeg({ templateKey: "offer-card", palette: "brand", fields, brandColors: BRAND });
  const size = jpegSize(jpeg);
  assert.equal(size.width, WIDTH);
  assert.equal(size.height, HEIGHT);
  const overflows = await overflowReport({ templateKey: "offer-card", palette: "brand", fields, brandColors: BRAND });
  assert.deepEqual(overflows, []);
});

test("the brand palette without colours is refused, not rendered on defaults", async () => {
  await assert.rejects(
    () => renderJpeg({ templateKey: "offer-card", palette: "brand", fields: {} }),
    /brandColors/,
  );
});

test("a non-hex brand colour is refused before it can reach CSS", async () => {
  await assert.rejects(
    () => renderJpeg({
      templateKey: "offer-card", palette: "brand", fields: {},
      brandColors: { background: "#12343b;)}injected", text: "#fcf6f0", accent: "#e1a140" },
    }),
    /must be #rrggbb/,
  );
});
