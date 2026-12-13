import type { Metadata } from "next";
import { BCP47, localePrefix, type Lang } from "@/lib/locale-routes";
import { CONTACT_EMAIL, SOURCE_URL } from "@/lib/operator-info";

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
    title: "ExpressAi — Asistente IA de código abierto para empresas en WhatsApp",
    description:
      "Un asistente IA de código abierto hecho para empresas, con WhatsApp en el centro: atiende a tus clientes a cualquier hora, toma pedidos, cobra, agenda citas y contesta llamadas. También Instagram, Gmail y Google Calendar. Instálalo en tu servidor o úsalo alojado. Hecho en Benicàssim.",
    shareAlt: "ExpressAi: el asistente 24/7 de tu negocio en WhatsApp, de código abierto",
  },
  en: {
    title: "ExpressAi — Open-source AI assistant for businesses on WhatsApp",
    description:
      "An open-source AI assistant built for businesses, with WhatsApp first-class: it serves your customers at any hour, takes orders, takes payment, books appointments and answers calls. Also Instagram, Gmail and Google Calendar. Self-host it or use it hosted. Built in Benicàssim.",
    shareAlt: "ExpressAi: your business's 24/7 assistant on WhatsApp, open source",
  },
  va: {
    title: "ExpressAi — Assistent d'IA de codi obert per a empreses en WhatsApp",
    description:
      "Un assistent d'IA de codi obert fet per a empreses, amb WhatsApp al centre: atén els teus clients a qualsevol hora, pren comandes, cobra, agenda cites i contesta telefonades. També Instagram, Gmail i Google Calendar. Instal·la'l al teu servidor o usa'l allotjat. Fet a Benicàssim.",
    shareAlt: "ExpressAi: l'assistent 24/7 del teu negoci en WhatsApp, de codi obert",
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
 * what the page states — the page shows no prices, so no offers; no trial, no ratings. The
 * license is the source's (AGPL-3.0); nothing here says the hosted service is free.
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
        license: "https://www.gnu.org/licenses/agpl-3.0.html",
        sameAs: SOURCE_URL,
        inLanguage: BCP47[lang],
        image: shareImageUrl(lang),
        publisher: { "@id": `${SITE}/#organization` },
      },
    ],
  };
}
