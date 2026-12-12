import type { Metadata } from "next";
import { Geist, Geist_Mono } from "next/font/google";
import "./globals.css";
import SessionProvider from "@/components/SessionProvider";
import GoogleAnalytics from "@/components/GoogleAnalytics";
import { IS_HR, PRODUCT_NAME } from "@/lib/flavor";

const geistSans = Geist({
  variable: "--font-geist-sans",
  subsets: ["latin"],
});

const geistMono = Geist_Mono({
  variable: "--font-geist-mono",
  subsets: ["latin"],
});

export const metadata: Metadata = {
  // Voice belongs to the main product only: the HR flavor has no voice-calls pitch,
  // and its bots are not provisioned for WhatsApp Calling. Keep it out of the HR branch.
  title: IS_HR
    ? "HRExpress — Tu Asistente IA de RRHH en WhatsApp"
    : "ExpressAi — Atiende a tus clientes y dirige tu negocio desde WhatsApp",
  description: IS_HR
    ? "Agentes IA de RRHH en WhatsApp: selección, onboarding y helpdesk de empleados, automatizados."
    : "Agentes IA atienden a tus clientes por chat y teléfono: reservas, pedidos, pagos, 24/7. Y tu asistente de gestión trabaja para ti en el mismo número: métricas, emails, clientes potenciales y el día a día, escribiendo a tu propio bot.",
  // Google Search Console site verification. Not a secret — it is published in
  // the page HTML by design. Removing it un-verifies the property, so leave it
  // in place even after verification succeeds.
  verification: {
    google: "mSlkMjMZfJRd2fgdrPnrIasZJ1vBR49Oe0UmWaQUH0A",
  },
};

// Runs before first paint so the initial theme never flashes. The app surface (app.*
// hostname, or /dashboard paths in dev) defaults to dark; marketing pages default to
// light except in the HR flavor, which is dark everywhere. An explicit user choice in
// localStorage("theme") always wins. The marketing /hr page manages its own theme wrapper.
const THEME_INIT = `(function(){try{var t=localStorage.getItem("theme");if(!t){t=(${IS_HR}||location.hostname.indexOf("app.")===0||location.pathname.indexOf("/dashboard")===0)?"dark":"light"}if(t==="dark")document.documentElement.classList.add("dark");}catch(e){}})();`;

// The root layout is shared by every route and cannot know the locale without
// headers(), which would opt the whole site out of static rendering. The URL
// prefix is authoritative, so read it here — before first paint, like the theme.
const LANG_INIT = `(function(){try{var p=location.pathname;var m=p.match(/^\\/(en|va)(?=\\/|$)/);var l=m?(m[1]==="va"?"ca-ES-valencia":"en"):document.documentElement.lang;document.documentElement.lang=l;}catch(e){}})();`;

export default function RootLayout({
  children,
}: Readonly<{
  children: React.ReactNode;
}>) {
  return (
    <html
      lang="es"
      suppressHydrationWarning
      className={`${geistSans.variable} ${geistMono.variable} h-full antialiased`}
    >
      <body className="min-h-full flex flex-col bg-white text-zinc-900 dark:bg-zinc-950 dark:text-zinc-100">
        <script dangerouslySetInnerHTML={{ __html: THEME_INIT }} />
        <script dangerouslySetInnerHTML={{ __html: LANG_INIT }} />
        <SessionProvider>{children}</SessionProvider>
        <GoogleAnalytics />
      </body>
    </html>
  );
}
