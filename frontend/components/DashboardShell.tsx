"use client";

import { useEffect, useState } from "react";
import Navbar from "@/components/Navbar";
import Sidebar from "@/components/Sidebar";
import SpendCapBanner from "@/components/SpendCapBanner";
import { LanguageProvider } from "@/lib/language-context";
import { OperatorProvider } from "@/lib/operator-context";

// `isOperator` is decided on the server (lib/admin.ts) and only the boolean reaches the browser.
export default function DashboardShell({
  children,
  isOperator,
}: {
  children: React.ReactNode;
  isOperator: boolean;
}) {
  const [sidebarOpen, setSidebarOpen] = useState(false);
  // Theme is applied to <html> before paint by the root-layout init script; this state only
  // drives the toggle icon. The dashboard defaults to the dark room in every flavor.
  const [theme, setTheme] = useState<"light" | "dark">("dark");

  useEffect(() => {
    // Read after mount: the theme lives on <html>, which the server render cannot know.
    // eslint-disable-next-line react-hooks/set-state-in-effect
    setTheme(document.documentElement.classList.contains("dark") ? "dark" : "light");
  }, []);

  const toggleTheme = () => {
    const next = theme === "dark" ? "light" : "dark";
    setTheme(next);
    document.documentElement.classList.toggle("dark", next === "dark");
    try {
      localStorage.setItem("theme", next);
    } catch {
      /* private mode */
    }
  };

  return (
    <LanguageProvider>
      <OperatorProvider isOperator={isOperator}>
        <div className="min-h-screen bg-zinc-50 dark:bg-zinc-950">
          <Navbar
            onMenuToggle={() => setSidebarOpen((v) => !v)}
            theme={theme}
            onToggleTheme={toggleTheme}
          />
          <div className="flex pt-[68px]">
            <Sidebar
              open={sidebarOpen}
              onClose={() => setSidebarOpen(false)}
              isOperator={isOperator}
            />
            <main className="flex-1 p-4 md:p-8 min-w-0">
              <SpendCapBanner />
              {children}
            </main>
          </div>
        </div>
      </OperatorProvider>
    </LanguageProvider>
  );
}
