import type { Metadata } from "next";
import DataDeletionPage from "@/app/data-deletion/page";
import { PREFIXED_LOCALES, type Lang } from "@/lib/locale-routes";

export const dynamicParams = false;

export function generateStaticParams() {
  return PREFIXED_LOCALES.map((locale) => ({ locale }));
}

const SITE = process.env.NEXT_PUBLIC_SITE_URL ?? "https://www.expressai.bot";
const PATH = "/data-deletion";

const TITLES: Record<string, string> = {
  en: "Data Deletion Instructions — ExpressAi",
  va: "Eliminació de Dades — ExpressAi",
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

export default async function LocalizedDataDeletion({
  params,
}: {
  params: Promise<{ locale: string }>;
}) {
  const { locale } = await params;
  return <DataDeletionPage initialLang={locale as Lang} />;
}
