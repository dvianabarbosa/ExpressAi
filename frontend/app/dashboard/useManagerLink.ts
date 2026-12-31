"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import QRCode from "qrcode";

export interface ManagerLinkStatus {
  available: boolean;
  number: string | null;
  confirmationEmailAvailable: boolean;
  linked: boolean;
  maskedPhone: string | null;
  verifiedAt: string | null;
}

interface LinkCode {
  code: string;
  expiresAt: string;
}

const LINK_POLL_MS = 5_000;
const CONFIRM_TTL_MS = 15 * 60_000;

/**
 * Linking the owner's phone to the account's manager contact: the status, the one-time code and
 * the wa.me message that carries it. The owner always writes first, so WhatsApp lets the manager
 * answer without a template.
 */
export function useManagerLink(messagePrefix: string) {
  const [status, setStatus] = useState<ManagerLinkStatus | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(false);
  const [code, setCode] = useState<LinkCode | null>(null);
  const [codeExpired, setCodeExpired] = useState(false);
  const [qrDataUrl, setQrDataUrl] = useState<string | null>(null);

  const load = useCallback(() => {
    fetch("/api/account/manager-link")
      .then((r) => (r.ok ? r.json() : Promise.reject()))
      .then((s: ManagerLinkStatus) => {
        setStatus(s);
        setError(false);
      })
      .catch(() => setError(true));
  }, []);

  useEffect(() => {
    load();
  }, [load]);

  const linked = status?.linked ?? false;

  useEffect(() => {
    if (!code || linked) return;
    const expiresAt = new Date(code.expiresAt).getTime();
    const timer = setInterval(() => {
      const now = Date.now();
      setCodeExpired(now >= expiresAt);
      if (now >= expiresAt + CONFIRM_TTL_MS) {
        clearInterval(timer);
        return;
      }
      if (document.hidden) return;
      fetch("/api/account/manager-link")
        .then((r) => (r.ok ? r.json() : Promise.reject()))
        .then((s: ManagerLinkStatus) => {
          setStatus(s);
          if (s.linked) setCode(null);
        })
        .catch(() => {});
    }, LINK_POLL_MS);
    return () => clearInterval(timer);
  }, [code, linked]);

  const digits = status?.number?.replace(/\D/g, "") ?? "";
  const message = code ? `${messagePrefix}${code.code}` : "";
  const openChatUrl = digits ? `https://wa.me/${digits}` : "";
  const sendUrl = digits && message ? `${openChatUrl}?text=${encodeURIComponent(message)}` : "";

  useEffect(() => {
    if (!sendUrl) {
      setQrDataUrl(null);
      return;
    }
    let live = true;
    QRCode.toDataURL(sendUrl, { margin: 2, color: { dark: "#000000", light: "#ffffff" }, width: 180 })
      .then((url) => live && setQrDataUrl(url))
      .catch(() => live && setQrDataUrl(null));
    return () => {
      live = false;
    };
  }, [sendUrl]);

  // A ref, because the pet calls this without waiting for a render.
  const requesting = useRef(false);

  /** True once there is a code to send. */
  async function requestCode(): Promise<boolean> {
    if (busy || requesting.current) return false;
    requesting.current = true;
    setBusy(true);
    setError(false);
    try {
      const res = await fetch("/api/account/manager-link/code", { method: "POST" });
      if (!res.ok) throw new Error();
      setCode(await res.json());
      setCodeExpired(false);
      return true;
    } catch {
      setError(true);
      return false;
    } finally {
      requesting.current = false;
      setBusy(false);
    }
  }

  /** True once the phone is unlinked. */
  async function unlink(): Promise<boolean> {
    if (busy) return false;
    setBusy(true);
    setError(false);
    try {
      const res = await fetch("/api/account/manager-link", { method: "DELETE" });
      if (!res.ok) throw new Error();
      setCode(null);
      load();
      return true;
    } catch {
      setError(true);
      return false;
    } finally {
      setBusy(false);
    }
  }

  return { status, busy, error, code, codeExpired, qrDataUrl, message, sendUrl, openChatUrl, load, requestCode, unlink };
}

export type ManagerLink = ReturnType<typeof useManagerLink>;
