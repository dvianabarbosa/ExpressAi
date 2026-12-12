import type { Metadata } from "next";
import PrivacyPolicyPage from "@/app/privacy-policy/page";
import { PREFIXED_LOCALES, type Lang } from "@/lib/locale-routes";

export const dynamicParams = false;

export function generateStaticParams() {
  return PREFIXED_LOCALES.map((locale) => ({ locale }));
}

const SITE = process.env.NEXT_PUBLIC_SITE_URL ?? "https://www.expressai.bot";
const PATH = "/privacy-policy";

const TITLES: Record<string, string> = {
  en: "Privacy Policy — ExpressAi",
  va: "Política de Privacitat — ExpressAi",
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

export default async function LocalizedPrivacyPolicy({
  params,
}: {
  params: Promise<{ locale: string }>;
}) {
  const { locale } = await params;
  return <PrivacyPolicyPage initialLang={locale as Lang} />;
}
