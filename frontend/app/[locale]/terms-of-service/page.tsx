import type { Metadata } from "next";
import TermsOfServicePage from "@/app/terms-of-service/page";
import { PREFIXED_LOCALES, type Lang } from "@/lib/locale-routes";

export const dynamicParams = false;

export function generateStaticParams() {
  return PREFIXED_LOCALES.map((locale) => ({ locale }));
}

const SITE = process.env.NEXT_PUBLIC_SITE_URL ?? "https://www.expressai.bot";
const PATH = "/terms-of-service";

const TITLES: Record<string, string> = {
  en: "Terms of Service — ExpressAi",
  va: "Condicions del Servici — ExpressAi",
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

export default async function LocalizedTermsOfService({
  params,
}: {
  params: Promise<{ locale: string }>;
}) {
  const { locale } = await params;
  return <TermsOfServicePage initialLang={locale as Lang} />;
}
