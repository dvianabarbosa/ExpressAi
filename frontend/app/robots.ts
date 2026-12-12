import type { MetadataRoute } from "next";

// Same derivation as app/sitemap.ts — the two files must agree on the origin.
const SITE = process.env.NEXT_PUBLIC_SITE_URL ?? "https://www.expressai.bot";

/**
 * Advertises the sitemap (which is how `/en` and `/va` get discovered) and
 * keeps crawlers out of the private surfaces: the dashboard, auth screens,
 * API routes, Stripe checkout and the short-link redirector.
 */
export default function robots(): MetadataRoute.Robots {
  return {
    rules: {
      userAgent: "*",
      allow: "/",
      disallow: ["/dashboard", "/auth", "/api", "/checkout", "/c"],
    },
    sitemap: `${SITE}/sitemap.xml`,
  };
}
