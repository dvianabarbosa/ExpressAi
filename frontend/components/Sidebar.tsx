"use client";

import Link from "next/link";
import { usePathname } from "next/navigation";
import { useEffect, useState } from "react";
import UnreadBadge from "@/components/UnreadBadge";
import { useLanguage } from "@/lib/language-context";
import { translations } from "@/lib/translations";

interface SidebarProps {
  open?: boolean;
  onClose?: () => void;
  /** Decided on the server from OPERATOR_EMAILS; shows the operator links. */
  isOperator?: boolean;
}

export default function Sidebar({ open, onClose, isOperator }: SidebarProps) {
  const pathname = usePathname();
  const { lang } = useLanguage();
  const t = translations[lang];
  const [unread, setUnread] = useState(0);

  // Refreshed on navigation, when a thread is read, and every minute for proactive posts.
  useEffect(() => {
    let cancelled = false;
    const load = () => {
      if (document.hidden) return;
      fetch("/api/bots")
        .then((r) => (r.ok ? r.json() : []))
        .then((bots: { ownerUnread?: number }[]) => {
          if (!cancelled && Array.isArray(bots)) {
            setUnread(bots.reduce((sum, bot) => sum + (bot.ownerUnread ?? 0), 0));
          }
        })
        .catch(() => {});
    };
    load();
    const timer = window.setInterval(load, 60_000);
    window.addEventListener("xai-owner-read", load);
    return () => {
      cancelled = true;
      window.clearInterval(timer);
      window.removeEventListener("xai-owner-read", load);
    };
  }, [pathname]);

  // Catalogs are not a top-level concept anymore — each bot owns at most one catalog as an
  // asset row. Catalog management lives inside the bot's settings page.
  const links = [
    {
      href: "/",
      label: t.summary,
      icon: (
        <>
          <path d="M3 9l9-7 9 7v11a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z" />
          <path d="M9 22V12h6v10" />
        </>
      ),
    },
    {
      href: "/bots",
      label: t.myBots,
      icon: (
        <path d="M21 11.5a8.38 8.38 0 0 1-.9 3.8 8.5 8.5 0 0 1-7.6 4.7 8.38 8.38 0 0 1-3.8-.9L3 21l1.9-5.7a8.38 8.38 0 0 1-.9-3.8 8.5 8.5 0 0 1 4.7-7.6 8.38 8.38 0 0 1 3.8-.9h.5a8.48 8.48 0 0 1 8 8z" />
      ),
    },
    {
      href: "/billing",
      label: t.billing,
      icon: (
        <>
          <rect x="2" y="5" width="20" height="14" rx="2" />
          <path d="M2 10h20" />
        </>
      ),
    },
    {
      href: "/account",
      label: t.account,
      icon: (
        <>
          <path d="M20 21v-2a4 4 0 0 0-4-4H8a4 4 0 0 0-4 4v2" />
          <circle cx="12" cy="7" r="4" />
        </>
      ),
    },
  ];

  // Operator-only (English, not translated): cross-account spend, manager numbers and access requests. The pages and APIs re-check.
  if (isOperator) {
    links.push({
      href: "/admin/spend",
      label: "Account spend",
      icon: (
        <>
          <path d="M12 2v20" />
          <path d="M17 5H9.5a3.5 3.5 0 0 0 0 7h5a3.5 3.5 0 0 1 0 7H6" />
        </>
      ),
    });
    links.push({
      href: "/admin/manager-numbers",
      label: "Manager numbers",
      icon: (
        <>
          <rect x="6" y="2" width="12" height="20" rx="2" />
          <path d="M11 18h2" />
        </>
      ),
    });
    links.push({
      href: "/admin/access-requests",
      label: "Access requests",
      icon: (
        <>
          <circle cx="9" cy="7" r="4" />
          <path d="M2 21v-2a4 4 0 0 1 4-4h6a4 4 0 0 1 4 4v2" />
          <path d="M19 8v6M22 11h-6" />
        </>
      ),
    });
  }

  return (
    <>
      {/* Mobile overlay */}
      {open && (
        <div
          className="fixed inset-0 z-40 bg-black/30 md:hidden"
          onClick={onClose}
        />
      )}

      {/* Sidebar. z-40 keeps it below the z-50 navbar (as a flex item its z-index applies even
          when md:static, so z-50 here would paint it over the header once the page scrolls),
          while still covering the z-40 mobile backdrop rendered just before it. top matches the
          navbar's 68px height. */}
      <aside
        className={`
          fixed top-[68px] left-0 z-40 h-[calc(100vh-68px)] w-56 shrink-0 border-r border-zinc-100 bg-white dark:border-zinc-800 dark:bg-zinc-950/95
          transition-transform duration-200 ease-in-out
          md:static md:translate-x-0
          ${open ? "translate-x-0" : "-translate-x-full"}
        `}
      >
        <nav className="p-4 space-y-1">
          {links.map(({ href, label, icon }) => {
            const active =
              pathname === href ||
              pathname === `/dashboard${href === "/" ? "" : href}`;
            return (
              <Link
                key={href}
                href={href}
                onClick={onClose}
                className={`flex items-center gap-3 px-3 py-2.5 rounded-lg text-sm font-medium transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] ${
                  active
                    ? "bg-[#f0fdf4] text-green-700 dark:text-[#25D366] dark:bg-[#25D366]/10"
                    : "text-zinc-600 hover:bg-zinc-50 dark:text-zinc-300 dark:hover:bg-zinc-800 dark:hover:text-white"
                }`}
              >
                <svg
                  className={`w-[18px] h-[18px] shrink-0 ${active ? "" : "text-zinc-400 dark:text-zinc-500"}`}
                  viewBox="0 0 24 24"
                  fill="none"
                  stroke="currentColor"
                  strokeWidth={2}
                  strokeLinecap="round"
                  strokeLinejoin="round"
                  aria-hidden="true"
                >
                  {icon}
                </svg>
                {label}
                {href === "/bots" && <UnreadBadge count={unread} />}
              </Link>
            );
          })}
        </nav>
      </aside>
    </>
  );
}
