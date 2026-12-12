"use client";

import { useState } from "react";
import { useLanguage } from "@/lib/language-context";
import { translations } from "@/lib/translations";

type Notice = { kind: "success" | "error"; text: string };

/** Starts Instagram Business Login: asks for the authorize URL and leaves the page for it. */
export function useInstagramConnect(botId: string) {
  const { lang } = useLanguage();
  const t = translations[lang];
  const [connecting, setConnecting] = useState(false);
  const [notice, setNotice] = useState<Notice | null>(null);

  async function start() {
    setConnecting(true);
    setNotice(null);
    try {
      const res = await fetch(`/api/instagram/connect/start?botId=${encodeURIComponent(botId)}`);
      if (!res.ok) {
        setNotice({ kind: "error", text: t.instagramConnectError });
        return;
      }
      const { authorizeUrl } = await res.json();
      // Full-page redirect to instagram.com — no popup/JS SDK for Business Login.
      window.location.href = authorizeUrl;
    } catch {
      setNotice({ kind: "error", text: t.instagramConnectError });
    } finally {
      setConnecting(false);
    }
  }

  return { connecting, notice, setNotice, start };
}
