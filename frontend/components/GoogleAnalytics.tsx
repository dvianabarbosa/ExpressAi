"use client";

import Script from "next/script";
import { usePathname } from "next/navigation";
import { useEffect, useState } from "react";

// Per-host GA4 measurement IDs from NEXT_PUBLIC_ANALYTICS_IDS, formatted `host=G-XXXX,host=G-YYYY`.
// Hosts not listed (the app dashboard, localhost) get no GA, and when the variable is unset no
// analytics script is ever loaded. The literal `process.env.NEXT_PUBLIC_*` access is what lets
// Next inline the value at build time.
function parseAnalyticsIds(raw: string | undefined): Record<string, string> {
  const ids: Record<string, string> = {};
  for (const pair of (raw ?? "").split(",")) {
    const [host, id] = pair.split("=").map((s) => s.trim());
    if (host && id) ids[host] = id;
  }
  return ids;
}

const GA_IDS = parseAnalyticsIds(process.env.NEXT_PUBLIC_ANALYTICS_IDS);

// Must match CookieConsent's storage key/shape.
const CONSENT_KEY = "cookie-consent-v1";

function readConsent(): { analytics: boolean; marketing: boolean } {
  try {
    const raw = localStorage.getItem(CONSENT_KEY);
    if (!raw) return { analytics: false, marketing: false };
    const p = JSON.parse(raw);
    return { analytics: p?.analytics === true, marketing: p?.marketing === true };
  } catch {
    return { analytics: false, marketing: false };
  }
}

// Google Consent Mode v2. gtag loads with consent defaulted to "denied" — it sends
// cookieless pings (for modeling) but sets no cookies until the visitor opts in via
// the cookie banner, at which point we push a consent "update". GDPR-compliant while
// still recovering conversion/traffic modeling for non-consenters.
export default function GoogleAnalytics() {
  const pathname = usePathname();
  const [gaId, setGaId] = useState<string | null>(null);

  // Resolve host → GA property (client-side; app dashboard/localhost excluded).
  useEffect(() => {
    const id = GA_IDS[window.location.hostname];
    // The hostname is only known after mount, not during the server render.
    // eslint-disable-next-line react-hooks/set-state-in-effect
    if (id) setGaId(id);
  }, []);

  // Push consent updates from the cookie banner. Runs on mount (reflecting any
  // previously stored choice) and on same-session / cross-tab changes.
  useEffect(() => {
    if (!gaId) return;
    const apply = () => {
      const w = window as unknown as { gtag?: (...args: unknown[]) => void };
      if (typeof w.gtag !== "function") return;
      const { analytics, marketing } = readConsent();
      w.gtag("consent", "update", {
        analytics_storage: analytics ? "granted" : "denied",
        ad_storage: marketing ? "granted" : "denied",
        ad_user_data: marketing ? "granted" : "denied",
        ad_personalization: marketing ? "granted" : "denied",
      });
    };
    apply();
    window.addEventListener("cookie-consent-changed", apply);
    window.addEventListener("storage", apply);
    return () => {
      window.removeEventListener("cookie-consent-changed", apply);
      window.removeEventListener("storage", apply);
    };
  }, [gaId]);

  // Track client-side (SPA) navigations.
  useEffect(() => {
    if (!gaId) return;
    const w = window as unknown as { gtag?: (...args: unknown[]) => void };
    if (typeof w.gtag === "function") {
      w.gtag("config", gaId, { page_path: pathname });
    }
  }, [gaId, pathname]);

  if (!gaId) return null;

  return (
    <>
      {/* Consent defaults MUST be pushed to the dataLayer before the config command. */}
      <Script id="ga-consent-default" strategy="afterInteractive">
        {`
          window.dataLayer = window.dataLayer || [];
          function gtag(){dataLayer.push(arguments);}
          window.gtag = gtag;
          gtag('consent', 'default', {
            ad_storage: 'denied',
            ad_user_data: 'denied',
            ad_personalization: 'denied',
            analytics_storage: 'denied',
            wait_for_update: 500
          });
          gtag('set', 'url_passthrough', true);
        `}
      </Script>
      <Script
        src={`https://www.googletagmanager.com/gtag/js?id=${gaId}`}
        strategy="afterInteractive"
      />
      <Script id="ga-init" strategy="afterInteractive">
        {`
          gtag('js', new Date());
          gtag('config', '${gaId}');
        `}
      </Script>
    </>
  );
}
