import type { Metadata } from "next";
import ConnectWhatsappGuidePage from "@/app/help/connect-whatsapp/page";
import { PREFIXED_LOCALES, type Lang } from "@/lib/locale-routes";

export const dynamicParams = false;

export function generateStaticParams() {
  return PREFIXED_LOCALES.map((locale) => ({ locale }));
}

const SITE = process.env.NEXT_PUBLIC_SITE_URL ?? "https://www.expressai.bot";
const PATH = "/help/connect-whatsapp";

const TITLES: Record<string, string> = {
  en: "Connecting your WhatsApp: what Facebook will ask for — ExpressAi",
  va: "Connectar el teu WhatsApp: què et demanarà Facebook — ExpressAi",
};

export async function generateMetadata({
  params,
}: {
  params: Promise<{ locale: string }>;
}): Promise<Metadata> {
  const { locale } = await params;
  return {
    title: TITLES[locale],
    alternates: {
      canonical: `${SITE}/${locale}${PATH}`,
      languages: {
        es: `${SITE}${PATH}`,
        en: `${SITE}/en${PATH}`,
        "ca-ES-valencia": `${SITE}/va${PATH}`,
        "x-default": `${SITE}${PATH}`,
      },
    },
  };
}

export default async function LocalizedConnectWhatsappGuide({
  params,
}: {
  params: Promise<{ locale: string }>;
}) {
  const { locale } = await params;
  return <ConnectWhatsappGuidePage initialLang={locale as Lang} />;
}
