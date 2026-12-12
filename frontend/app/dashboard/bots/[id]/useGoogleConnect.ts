"use client";

import { useEffect, useState } from "react";
import type { translations } from "@/lib/translations";

type T = (typeof translations)["en"];

export type GoogleReturnTo = "ASSISTANT" | "SETTINGS";

/** What the consent is FOR. Every target asks Google for the same permissions, but only the one
 *  named here may replace a connection that already works; GOOGLE (the assistant page) only fills
 *  what is missing. */
export type GoogleConnectTarget = "GOOGLE" | "GOOGLE_CALENDAR" | "GMAIL";

/**
 * Starts Connect Google: one consent for Calendar and Gmail sending. Full-page redirect to our
 * authorize route, which sends the owner to Google and, after the consent, back to `returnTo`.
 * Every Google connect button (assistant page, owner-thread card, pet drop, Settings) goes
 * through here, so they all ask for the same permissions.
 */
export function useGoogleConnect(botId: string, returnTo: GoogleReturnTo) {
  const [connecting, setConnecting] = useState(false);

  // Coming back with the browser's Back button restores the page as it was left: not connecting.
  useEffect(() => {
    const reset = (e: PageTransitionEvent) => {
      if (e.persisted) setConnecting(false);
    };
    window.addEventListener("pageshow", reset);
    return () => window.removeEventListener("pageshow", reset);
  }, []);

  function startFor(target: GoogleConnectTarget) {
    setConnecting(true);
    window.location.href =
      `/api/google/authorize?botId=${encodeURIComponent(botId)}&type=${target}&returnTo=${returnTo}`;
  }

  // Takes no argument on purpose: it is passed straight to onClick, which hands it the event.
  function start() {
    startFor("GOOGLE");
  }

  return { connecting, start, startFor };
}

export type GoogleReturnFlag = "connected" | "partial" | "cancelled";

/** Reads the ?google= flag the callback bounced back with, once, and strips it from the URL. */
export function useGoogleReturnFlag() {
  const [flag, setFlag] = useState<GoogleReturnFlag | null>(null);
  useEffect(() => {
    const params = new URLSearchParams(window.location.search);
    const value = params.get("google");
    if (!value) return;
    // The URL is the external source; it is read once, right after the OAuth bounce.
    // eslint-disable-next-line react-hooks/set-state-in-effect
    if (value === "connected" || value === "partial" || value === "cancelled") setFlag(value);
    params.delete("google");
    const query = params.toString();
    window.history.replaceState(null, "", window.location.pathname + (query ? `?${query}` : ""));
  }, []);
  return flag;
}

/** What the owner is told on return: which tools ended up connected, from the live state. */
export function googleReturnNotice(
  t: T,
  flag: GoogleReturnFlag,
  now: { calendar: boolean; gmail: boolean; mailbox: boolean },
): string {
  // A cancel changes nothing, but the owner may already be connected from before: say only that.
  if (flag === "cancelled") return t.googleNoticeCancelled;
  const email = now.gmail || now.mailbox;
  if (now.calendar && email) {
    return now.gmail ? t.googleNoticeCalendarEmail : t.googleNoticeCalendarMailbox;
  }
  if (now.calendar) return t.googleNoticeCalendarOnly;
  if (now.gmail) return t.googleNoticeEmailOnly;
  return t.googleNoticeNothing;
}
