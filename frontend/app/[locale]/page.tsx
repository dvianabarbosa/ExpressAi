import type { Metadata } from "next";
import Home from "@/app/_home/HomeClient";
import JsonLd from "@/components/JsonLd";
import { landingJsonLd, landingMetadata } from "@/lib/landing-meta";
import { PREFIXED_LOCALES, type Lang } from "@/lib/locale-routes";

export const dynamicParams = false;

export function generateStaticParams() {
  return PREFIXED_LOCALES.map((locale) => ({ locale }));
}

export async function generateMetadata({
  params,
}: {
  params: Promise<{ locale: string }>;
}): Promise<Metadata> {
  const { locale } = await params;
  return landingMetadata(locale as Lang);
}

export default async function LocalizedHome({
  params,
}: {
  params: Promise<{ locale: string }>;
}) {
  const { locale } = await params;
  return (
    <>
      <JsonLd data={landingJsonLd(locale as Lang)} />
      <Home initialLang={locale as Lang} />
    </>
  );
}
