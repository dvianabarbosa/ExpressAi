export type Lang = "en" | "es" | "va";

/** Every locale the site speaks. Spanish is canonical and unprefixed. */
export const LOCALES: Lang[] = ["es", "en", "va"];

/** Locales that get a URL prefix. Spanish is served at the root, so it is absent. */
export const PREFIXED_LOCALES = ["en", "va"] as const;

/**
 * BCP 47 tags, for `hreflang` and the sitemap's alternate annotations.
 * Valencian has no tag of its own; it is a Catalan variant.
 */
export const BCP47: Record<Lang, string> = { es: "es", en: "en", va: "ca-ES-valencia" };

export function localePrefix(lang: Lang): string {
  return lang === "es" ? "" : `/${lang}`;
}

/** Strip any locale prefix, returning the canonical Spanish path. */
export function barePath(pathname: string): string {
  const bare = pathname.replace(/^\/(en|va)(?=\/|$)/, "");
  return bare === "" ? "/" : bare;
}

/**
 * Map a path to its sibling in another locale.
 *   localizedPath("/privacy-policy", "va") === "/va/privacy-policy"
 *   localizedPath("/va/privacy-policy", "es") === "/privacy-policy"
 *   localizedPath("/va", "es") === "/"
 *   localizedPath("/", "va") === "/va"
 */
export function localizedPath(pathname: string, lang: Lang): string {
  const bare = barePath(pathname);
  const prefix = localePrefix(lang);
  if (!prefix) return bare;
  return bare === "/" ? prefix : `${prefix}${bare}`;
}

/**
 * Prefix an internal path with the active locale.
 *   localeHref("/", "va")                 === "/va"
 *   localeHref("/privacy-policy", "va")   === "/va/privacy-policy"
 *   localeHref("/#pricing", "va")         === "/va#pricing"
 *   localeHref("/privacy-policy", "es")   === "/privacy-policy"
 *   localeHref("/#pricing", "es")         === "/#pricing"
 *   localeHref("mailto:x@y.z", "va")      === "mailto:x@y.z" (unchanged: not an internal path)
 *   localeHref("#contact", "va")          === "#contact" (unchanged: bare fragment, not absolute)
 *
 * Expects a canonical, unprefixed internal path — a route literal like
 * "/privacy-policy", not a value that might already carry a locale prefix.
 * Unlike its sibling `localizedPath`, `localeHref` is NOT idempotent: calling
 * it twice on an already-prefixed path double-prefixes
 * (localeHref("/va/privacy-policy", "va") === "/va/va/privacy-policy").
 */
export function localeHref(path: string, lang: Lang): string {
  if (!path.startsWith("/")) return path;
  const prefix = localePrefix(lang);
  if (!prefix) return path;
  if (path === "/") return prefix;
  if (path.startsWith("/#")) return `${prefix}${path.slice(1)}`;
  return `${prefix}${path}`;
}
