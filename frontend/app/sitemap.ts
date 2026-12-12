import type { MetadataRoute } from "next";
import { BCP47, LOCALES, localePrefix } from "@/lib/locale-routes";

const SITE = process.env.NEXT_PUBLIC_SITE_URL ?? "https://www.expressai.bot";

/** Public, indexable paths. The dashboard and auth screens are excluded. */
const PATHS = ["", "/privacy-policy", "/terms-of-service", "/data-deletion", "/help/connect-whatsapp"];

const url = (prefix: string, path: string) => `${SITE}${prefix}${path}`;

export default function sitemap(): MetadataRoute.Sitemap {
  return PATHS.flatMap((path) =>
    LOCALES.map((lang) => ({
      url: url(localePrefix(lang), path),
      changeFrequency: "monthly" as const,
      priority: path === "" ? 1 : 0.5,
      alternates: {
        languages: Object.fromEntries(
          LOCALES.map((l) => [BCP47[l], url(localePrefix(l), path)]),
        ),
      },
    })),
  );
}
