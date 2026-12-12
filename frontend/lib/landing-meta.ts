import type { Metadata } from "next";
import { BCP47, localePrefix, type Lang } from "@/lib/locale-routes";
import { CONTACT_EMAIL } from "@/lib/operator-info";

/** Public origin of the marketing site. Same derivation as app/sitemap.ts and app/robots.ts. */
export const SITE = process.env.NEXT_PUBLIC_SITE_URL ?? "https://www.expressai.bot";

/**
 * Copy for the landing's <title>, description and share previews, per language.
 * Bookings stay attached to chat: the voice agent's tools are handoff, reminder and
 * order only — it cannot book, and it cannot call a customer back. Keep the phone
 * clause scoped to answering and ordering.
 */
const COPY: Record<Lang, { title: string; description: string; shareAlt: string }> = {
  es: {
    title: "ExpressAi — Tu asistente 24/7 para tu negocio",
    description:
      "Un asistente IA que atiende a tus clientes por WhatsApp, Instagram y teléfono a cualquier hora: responde, toma pedidos, cobra y agenda citas. Y a ti te cuenta lo que importa cuando le preguntas desde tu panel. Hecho en Benicàssim.",
    shareAlt: "ExpressAi: tu asistente 24/7 para tu negocio",
  },
  en: {
    title: "ExpressAi — Your 24/7 assistant for your business",
    description:
      "An AI assistant that serves your customers on WhatsApp, Instagram and the phone at any hour: it answers, takes orders, takes payment and books appointments. And it tells you what matters when you ask it in your dashboard. Built in Benicàssim.",
    shareAlt: "ExpressAi: your 24/7 assistant for your business",
  },
  va: {
    title: "ExpressAi — El teu assistent 24/7 per al teu negoci",
    description:
      "Un assistent d'IA que atén els teus clients per WhatsApp, Instagram i telèfon a qualsevol hora: respon, pren comandes, cobra i agenda cites. I a tu et conta el que importa quan li preguntes des del teu panell. Fet a Benicàssim.",
    shareAlt: "ExpressAi: el teu assistent 24/7 per al teu negoci",
  },
};

/** Open Graph locales (Valencian is a Catalan variant, shared as ca_ES). */
const OG_LOCALE: Record<Lang, string> = { es: "es_ES", en: "en_GB", va: "ca_ES" };

const ALL: Lang[] = ["es", "en", "va"];

/** Absolute URL of the landing in a language. Spanish is the unprefixed root. */
export function landingUrl(lang: Lang): string {
  return lang === "es" ? SITE : `${SITE}${localePrefix(lang)}`;
}

/** Absolute URL of the 1200×630 share image for a language (files live in public/og). */
export function shareImageUrl(lang: Lang): string {
  return `${SITE}/og/expressai-${lang}.png`;
}

/** Title, description, canonical + hreflang, Open Graph and Twitter card for the landing. */
export function landingMetadata(lang: Lang): Metadata {
  const m = COPY[lang];
  const image = {
    url: shareImageUrl(lang),
    width: 1200,
    height: 630,
    alt: m.shareAlt,
  };
  return {
    title: m.title,
    description: m.description,
    alternates: {
      canonical: landingUrl(lang),
      languages: {
        ...Object.fromEntries(ALL.map((l) => [BCP47[l], landingUrl(l)])),
        "x-default": SITE,
      },
    },
    openGraph: {
      type: "website",
      siteName: "ExpressAi",
      url: landingUrl(lang),
      title: m.title,
      description: m.description,
      locale: OG_LOCALE[lang],
      alternateLocale: ALL.filter((l) => l !== lang).map((l) => OG_LOCALE[l]),
      images: [image],
    },
    twitter: {
      card: "summary_large_image",
      title: m.title,
      description: m.description,
      images: [image.url],
    },
  };
}

/**
 * schema.org JSON-LD for the landing: the organisation and the product. It states only
 * what the page states — the page shows no prices, so no offers; no trial, no ratings.
 */
export function landingJsonLd(lang: Lang): Record<string, unknown> {
  const m = COPY[lang];
  return {
    "@context": "https://schema.org",
    "@graph": [
      {
        "@type": "Organization",
        "@id": `${SITE}/#organization`,
        name: "ExpressAi",
        url: SITE,
        logo: `${SITE}/icon.png`,
        ...(CONTACT_EMAIL ? { email: CONTACT_EMAIL } : {}),
        address: {
          "@type": "PostalAddress",
          addressLocality: "Benicàssim",
          addressRegion: "Castellón",
          addressCountry: "ES",
        },
      },
      {
        "@type": "WebSite",
        "@id": `${SITE}/#website`,
        url: SITE,
        name: "ExpressAi",
        inLanguage: ALL.map((l) => BCP47[l]),
        publisher: { "@id": `${SITE}/#organization` },
      },
      {
        "@type": "SoftwareApplication",
        name: "ExpressAi",
        url: landingUrl(lang),
        description: m.description,
        applicationCategory: "BusinessApplication",
        operatingSystem: "Web, WhatsApp",
        inLanguage: BCP47[lang],
        image: shareImageUrl(lang),
        publisher: { "@id": `${SITE}/#organization` },
      },
    ],
  };
}
