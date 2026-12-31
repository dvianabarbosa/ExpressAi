"use client";

import { useEffect, useRef, useState } from "react";
import { useLanguage, pick } from "@/lib/language-context";
import { translations } from "@/lib/translations";
import { branded } from "@/lib/flavor";

const FB_SIGNUP = "https://www.facebook.com/r.php";
const FB_RECOVER = "https://www.facebook.com/login/identify";
// Host-relative would resolve against the dashboard host (app.expressai.bot), which
// middleware.ts rewrites onto /dashboard/*, 404ing this guide. Same convention as
// app/sitemap.ts, app/robots.ts and the guide page itself: pin to the public site host.
const SITE = process.env.NEXT_PUBLIC_SITE_URL ?? "https://www.expressai.bot";
const GUIDE = `${SITE}/help/connect-whatsapp`;

const NUMBER = {
  en: "In Meta's window, choose the number for your customers:",
  es: "En la ventana de Meta, elige el número para tus clientes:",
  va: "En la finestra de Meta, tria el número per als teus clients:",
};

const FOCUSABLE_SELECTOR =
  'a[href], button:not([disabled]), input:not([disabled]), [tabindex]:not([tabindex="-1"])';

export default function ConnectPreflightModal({
  number,
  onConfirm,
  onCancel,
}: {
  /** The number the owner told the admin assistant their customers write to. */
  number?: string | null;
  onConfirm: () => void;
  onCancel: () => void;
}) {
  const { lang } = useLanguage();
  const t = translations[lang];
  const [checked, setChecked] = useState({ account: false, password: false, phone: false });

  const allChecked = checked.account && checked.password && checked.phone;

  const dialogRef = useRef<HTMLDivElement>(null);
  // A drag that starts inside the dialog (e.g. selecting the intro text) and releases over the
  // backdrop fires a click whose target is the nearest common ancestor of the mousedown and
  // mouseup targets — the overlay itself — so stopPropagation() on the inner dialog never runs.
  // Latching where the mousedown began lets us tell that apart from a genuine backdrop click.
  const mouseDownOnOverlay = useRef(false);

  useEffect(() => {
    function onKey(e: KeyboardEvent) {
      if (e.key === "Escape") {
        onCancel();
        return;
      }
      if (e.key !== "Tab") return;
      const dialog = dialogRef.current;
      if (!dialog) return;
      const focusable = Array.from(dialog.querySelectorAll<HTMLElement>(FOCUSABLE_SELECTOR));
      if (focusable.length === 0) return;
      const first = focusable[0];
      const last = focusable[focusable.length - 1];
      const active = document.activeElement as HTMLElement | null;
      // Anything that isn't one of the dialog's own focusable descendants gets redirected
      // back inside. This covers the initial state — focus sits on the dialog container
      // itself right after open, which `tabIndex={-1}` and `FOCUSABLE_SELECTOR` deliberately
      // exclude from `focusable` — as well as any focus that has otherwise drifted outside
      // the dialog. Forward Tab from the container would have reached `first` anyway via the
      // browser's default DOM order, but Shift+Tab from the container matches neither branch
      // below and would otherwise escape permanently to whatever precedes the modal on the
      // page, defeating the trap for the rest of the session.
      if (!active || !focusable.includes(active)) {
        e.preventDefault();
        (e.shiftKey ? last : first).focus();
        return;
      }
      if (e.shiftKey && active === first) {
        e.preventDefault();
        last.focus();
      } else if (!e.shiftKey && active === last) {
        e.preventDefault();
        first.focus();
      }
    }
    document.addEventListener("keydown", onKey);
    return () => document.removeEventListener("keydown", onKey);
  }, [onCancel]);

  // Move focus into the dialog on open, lock background scroll while it's mounted, and on
  // close restore both the previous inline `overflow` value and focus to whatever triggered
  // the modal — a keyboard user's next Tab must not silently land on background content they
  // can't see.
  useEffect(() => {
    const previouslyFocused = document.activeElement as HTMLElement | null;
    dialogRef.current?.focus();

    const previousOverflow = document.body.style.overflow;
    document.body.style.overflow = "hidden";

    return () => {
      document.body.style.overflow = previousOverflow;
      previouslyFocused?.focus();
    };
  }, []);

  const items = [
    {
      key: "account" as const,
      label: t.preflightHasAccount,
      help: t.preflightHasAccountHelp,
      href: FB_SIGNUP,
    },
    {
      key: "password" as const,
      label: t.preflightKnowsPassword,
      help: t.preflightKnowsPasswordHelp,
      href: FB_RECOVER,
    },
    { key: "phone" as const, label: t.preflightPhoneReady, help: null, href: null },
  ];

  return (
    <div
      className="fixed inset-0 z-50 bg-black/40 flex items-center justify-center p-4"
      onMouseDown={(e) => {
        mouseDownOnOverlay.current = e.target === e.currentTarget;
      }}
      onClick={(e) => {
        if (mouseDownOnOverlay.current && e.target === e.currentTarget) onCancel();
        mouseDownOnOverlay.current = false;
      }}
    >
      <div
        ref={dialogRef}
        role="dialog"
        aria-modal="true"
        aria-label={t.preflightTitle}
        tabIndex={-1}
        className="bg-white dark:bg-zinc-900 rounded-2xl w-full max-w-md max-h-[90vh] overflow-y-auto p-6"
        onClick={(e) => e.stopPropagation()}
      >
        <h2 className="text-lg font-bold">{t.preflightTitle}</h2>
        <p className="mt-2 text-sm text-zinc-600 dark:text-zinc-300">{branded(t.preflightIntro)}</p>
        {number && (
          <p className="mt-3 text-sm font-medium text-zinc-800 dark:text-zinc-100">
            {pick(NUMBER, lang)} <span className="font-mono">{number}</span>
          </p>
        )}

        <div className="mt-5 space-y-4">
          {items.map((item) => (
            <label key={item.key} className="flex gap-3 items-start cursor-pointer">
              <input
                type="checkbox"
                checked={checked[item.key]}
                onChange={(e) =>
                  setChecked((c) => ({ ...c, [item.key]: e.target.checked }))
                }
                className="mt-0.5 w-4 h-4 accent-[#25D366]"
              />
              <span className="text-sm">
                <span className="block text-zinc-800 dark:text-zinc-100">{item.label}</span>
                {item.help && item.href && (
                  <a
                    href={item.href}
                    target="_blank"
                    rel="noopener noreferrer"
                    onClick={(e) => e.stopPropagation()}
                    className="mt-0.5 inline-block text-xs text-green-700 dark:text-[#25D366] hover:underline"
                  >
                    {item.help} →
                  </a>
                )}
              </span>
            </label>
          ))}
        </div>

        <div className="mt-6 flex items-center justify-between gap-3">
          <a
            href={GUIDE}
            target="_blank"
            rel="noopener noreferrer"
            className="text-xs text-zinc-500 dark:text-zinc-400 hover:underline"
          >
            {t.preflightGuideLink} →
          </a>
          <div className="flex gap-2">
            <button
              onClick={onCancel}
              className="text-sm border border-zinc-200 dark:border-zinc-700 px-4 py-2 rounded-lg hover:bg-zinc-50 dark:hover:bg-zinc-800 transition-colors"
            >
              {t.preflightCancel}
            </button>
            <button
              onClick={onConfirm}
              disabled={!allChecked}
              className="bg-[#25D366] text-[#052e16] text-sm font-medium px-5 py-2 rounded-lg hover:bg-[#1ebe5d] transition-colors disabled:opacity-40 disabled:cursor-not-allowed"
            >
              {t.preflightContinue}
            </button>
          </div>
        </div>
      </div>
    </div>
  );
}
