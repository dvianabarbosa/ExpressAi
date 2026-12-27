"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { useLanguage } from "@/lib/language-context";
import { translations, type TranslationKey } from "@/lib/translations";

declare global {
  interface Window {
    FB?: {
      init: (params: Record<string, unknown>) => void;
      login: (
        callback: (response: {
          authResponse?: { code?: string } | null;
          status?: string;
        }) => void,
        options: Record<string, unknown>,
      ) => void;
    };
    fbAsyncInit?: () => void;
  }
}

interface CoexistenceConfig {
  appId?: string;
  configId?: string;
  graphVersion?: string;
  enabled?: boolean;
}

interface SessionInfo {
  wabaId: string;
  phoneNumberId: string;
}

const FB_SDK_URL = "https://connect.facebook.net/en_US/sdk.js";

/**
 * Connecting WhatsApp through Meta's Embedded Signup: the SDK, the preflight gate, FB.login and the
 * popup's session message. Every entry point calls `start`, which only opens the preflight, so
 * FB.login always runs from that modal's own click.
 */
export function useWhatsappConnect({
  botId: id,
  loading,
  isConnected,
  onConnected: fetchBot,
}: {
  botId: string;
  loading: boolean;
  isConnected: boolean;
  onConnected: () => Promise<void>;
}) {
  const { lang } = useLanguage();
  const t = translations[lang];
  const [config, setConfig] = useState<CoexistenceConfig | null>(null);
  const [sdkReady, setSdkReady] = useState(false);
  const [connecting, setConnecting] = useState(false);
  const [connectError, setConnectError] = useState<string | null>(null);
  const [sdkBlocked, setSdkBlocked] = useState(false);
  const [showPreflight, setShowPreflight] = useState(false);
  // The two halves of the onboarding handshake arrive independently: the auth `code` from the
  // FB.login callback, and the WABA/phone ids from the embedded-signup `message` event. We POST
  // only once both are present.
  const codeRef = useRef<string | null>(null);
  const sessionInfoRef = useRef<SessionInfo | null>(null);

  // Meta's popup reports its failures only in the browser, so mirror them to the server —
  // otherwise a customer whose signup breaks leaves no trace anywhere in our logs.
  const reportDiagnostic = useCallback(
    (stage: string, detail: Record<string, unknown>) => {
      console.error(`[coexistence] ${stage}`, detail);
      void fetch("/api/whatsapp/coexistence/report", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ botId: id, stage, detail }),
        keepalive: true,
      }).catch(() => {
        // Diagnostics are best-effort; never surface a logging failure to the owner.
      });
    },
    [id],
  );

  // Submit the onboarding request once we hold both the auth code and the WABA session info.
  const submitOnboarding = useCallback(async () => {
    const code = codeRef.current;
    const info = sessionInfoRef.current;
    if (!code || !info) return;

    setConnecting(true);
    setConnectError(null);
    try {
      const res = await fetch("/api/whatsapp/coexistence/onboard", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          botId: id,
          code,
          wabaId: info.wabaId,
          phoneNumberId: info.phoneNumberId,
        }),
      });
      if (!res.ok) {
        if (res.status === 409) {
          setConnectError(t.coexistenceNumberInUse);
        } else if (res.status === 400 || res.status === 502) {
          setConnectError(t.coexistenceOnboardingFailed);
        } else {
          const text = await res.text().catch(() => "");
          setConnectError(text || t.coexistenceOnboardingFailed);
        }
        return;
      }
      // Success: clear the handshake and refetch the (now CONNECTED) bot.
      codeRef.current = null;
      sessionInfoRef.current = null;
      await fetchBot();
    } catch {
      setConnectError(t.coexistenceOnboardingFailed);
    } finally {
      setConnecting(false);
    }
  }, [id, fetchBot, t.coexistenceNumberInUse, t.coexistenceOnboardingFailed]);

  // Load the coexistence config and the Meta FB JS SDK once, when the bot is not yet connected.
  useEffect(() => {
    if (loading || isConnected) return;
    let cancelled = false;

    (async () => {
      try {
        const res = await fetch("/api/whatsapp/coexistence/config");
        if (!res.ok) {
          if (!cancelled) setConfig({ enabled: false });
          return;
        }
        const cfg: CoexistenceConfig = await res.json();
        if (cancelled) return;
        setConfig(cfg);

        if (!cfg.enabled || !cfg.appId || !cfg.configId) return;

        const init = () => {
          if (!window.FB) return;
          window.FB.init({
            appId: cfg.appId,
            autoLogAppEvents: true,
            xfbml: true,
            version: cfg.graphVersion,
          });
          if (!cancelled) setSdkReady(true);
        };

        if (window.FB) {
          init();
          return;
        }

        // Guard against injecting the SDK script twice across remounts.
        const existing = document.getElementById("facebook-jssdk");
        window.fbAsyncInit = init;
        if (!existing) {
          const script = document.createElement("script");
          script.id = "facebook-jssdk";
          script.src = FB_SDK_URL;
          script.async = true;
          script.defer = true;
          script.crossOrigin = "anonymous";
          // Ad blockers and tracking-protection extensions routinely block this script. Without
          // this handler the connect button just sits there disabled, with no explanation.
          script.onerror = () => {
            if (cancelled) return;
            setSdkBlocked(true);
            reportDiagnostic("sdk-load-failed", { src: FB_SDK_URL });
          };
          document.body.appendChild(script);
        }
      } catch {
        if (!cancelled) setConfig({ enabled: false });
      }
    })();

    return () => {
      cancelled = true;
    };
  }, [loading, isConnected, reportDiagnostic]);

  // Listen for the embedded-signup session info posted by Meta's popup. It carries the WABA id and
  // phone number id we need to finish onboarding.
  useEffect(() => {
    if (isConnected) return;

    const onMessage = (event: MessageEvent) => {
      if (
        event.origin !== "https://www.facebook.com" &&
        event.origin !== "https://web.facebook.com"
      ) {
        return;
      }

      let parsed: { type?: string; event?: string; data?: Record<string, string> };
      try {
        parsed = JSON.parse(event.data);
      } catch {
        // Non-JSON messages from these origins are unrelated to embedded signup.
        return;
      }
      if (parsed?.type !== "WA_EMBEDDED_SIGNUP") return;

      const data = parsed.data ?? {};

      // Abandoning the popup ends the handshake for good — the pending code is useless, so drop
      // it and say what happened rather than leaving the owner on a spinner.
      if (parsed.event === "CANCEL") {
        codeRef.current = null;
        sessionInfoRef.current = null;
        setConnecting(false);
        const step = data.current_step;
        setConnectError(step ? `${t.coexistenceCancelled} (${step})` : t.coexistenceCancelled);
        reportDiagnostic("popup-cancelled", { currentStep: step ?? null });
        return;
      }

      // Meta's own failure (ineligible number, blocked login, expired session...). Its
      // error_message is the single most useful thing we can show and record.
      if (parsed.event === "ERROR") {
        codeRef.current = null;
        sessionInfoRef.current = null;
        setConnecting(false);
        setConnectError(
          data.error_message
            ? `${t.coexistenceMetaError} ${data.error_message}`
            : t.coexistenceMetaError,
        );
        reportDiagnostic("popup-error", {
          errorMessage: data.error_message ?? null,
          errorId: data.error_id ?? null,
          sessionId: data.session_id ?? null,
        });
        return;
      }

      if (data.waba_id && data.phone_number_id) {
        sessionInfoRef.current = {
          wabaId: data.waba_id,
          phoneNumberId: data.phone_number_id,
        };
        void submitOnboarding();
        return;
      }

      // Finished without a number (e.g. FINISH_ONLY_WABA): there is nothing to attach, and
      // waiting for a session info that will never arrive would hang the flow silently.
      // Scoped to FINISH* only — Meta may post other events mid-flow, and treating one of
      // those as terminal would abort a signup that is still progressing.
      if (parsed.event?.startsWith("FINISH")) {
        codeRef.current = null;
        setConnecting(false);
        setConnectError(t.coexistenceMissingNumber);
        reportDiagnostic("popup-incomplete", {
          event: parsed.event,
          wabaId: data.waba_id ?? null,
          phoneNumberId: data.phone_number_id ?? null,
        });
      }
    };

    window.addEventListener("message", onMessage);
    return () => window.removeEventListener("message", onMessage);
  }, [
    isConnected,
    submitOnboarding,
    reportDiagnostic,
    t.coexistenceCancelled,
    t.coexistenceMetaError,
    t.coexistenceMissingNumber,
  ]);

  function launchSignup() {
    if (sdkBlocked) {
      setConnectError(t.coexistenceSdkBlocked);
      return;
    }
    // The SDK may still be in flight, or have failed in a way that never fired onerror.
    if (!sdkReady || !window.FB || !config?.configId) {
      setConnectError(t.coexistenceSdkLoading);
      reportDiagnostic("sdk-not-ready-on-click", {
        sdkReady,
        hasFb: Boolean(window.FB),
        hasConfigId: Boolean(config?.configId),
      });
      return;
    }
    setConnectError(null);
    window.FB.login(
      (response) => {
        const code = response?.authResponse?.code;
        if (code) {
          codeRef.current = code;
          void submitOnboarding();
          return;
        }
        // No code: the owner dismissed the dialog, denied consent, or Meta refused the login
        // outright (e.g. while the app has an App Review submission pending).
        setConnecting(false);
        setConnectError(t.coexistencePopupClosed);
        reportDiagnostic("login-no-code", { status: response?.status ?? null });
      },
      {
        config_id: config.configId,
        response_type: "code",
        override_default_response_type: true,
        extras: {
          setup: {},
          featureType: "whatsapp_business_app_onboarding",
          sessionInfoVersion: "3",
        },
      },
    );
  }

  const disabled = config != null && (!config.enabled || !config.appId || !config.configId);

  // Each connect failure has a section in the public guide that explains the fix.
  // Compared against translated strings rather than an error code because the errors are
  // set as literal t.* values at their call sites, and introducing a code would mean
  // touching the Meta integration path this phase leaves untouched. Scanned across every
  // locale, not just the current one, because the language switcher here (see
  // useLanguage) swaps `t` in place without remounting the page: an owner can hit an
  // error, switch language, then click the link, by which point connectError still holds
  // the old-language string and a current-locale-only comparison would miss it.
  const matchesInAnyLocale = (key: TranslationKey) =>
    Object.values(translations).some((locale) => connectError === locale[key]);

  const helpAnchor = matchesInAnyLocale("coexistencePopupClosed")
    ? "#forgot-password"
    : matchesInAnyLocale("coexistenceSdkBlocked") || matchesInAnyLocale("coexistenceSdkLoading")
      ? "#blocked-script"
      : null;

  return {
    disabled,
    connecting,
    error: connectError,
    helpAnchor,
    preflightOpen: showPreflight,
    start: () => setShowPreflight(true),
    cancelPreflight: () => setShowPreflight(false),
    confirmPreflight: () => {
      setShowPreflight(false);
      launchSignup();
    },
  };
}
