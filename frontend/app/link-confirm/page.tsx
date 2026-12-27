"use client";

import { Suspense, useEffect, useState } from "react";
import { useSearchParams } from "next/navigation";

interface LinkPreview {
  botName?: string;
  accountEmail?: string;
  maskedPhone: string;
}

/** Landing page for the owner-link or manager-link confirmation email. Shows which bot/account
 *  and which (masked) WhatsApp number are about to be linked, and only the explicit button press
 *  confirms — deliberately not the page load, so an email scanner pre-fetching the URL can't link. */
function LinkConfirmContent() {
  const params = useSearchParams();
  const token = params.get("token");
  const kind = params.get("kind");
  const isManager = kind === "manager";
  const [preview, setPreview] = useState<LinkPreview | null>(null);
  const [state, setState] = useState<
    "loading" | "invalid" | "ready" | "confirming" | "done" | "error"
  >("loading");

  const endpoint = isManager
    ? `/api/manager-link-confirm/${encodeURIComponent(token ?? "")}`
    : `/api/owner-link-confirm/${encodeURIComponent(token ?? "")}`;

  useEffect(() => {
    if (!token) {
      setState("invalid");
      return;
    }
    fetch(endpoint)
      .then((r) => (r.ok ? r.json() : Promise.reject(r.status)))
      .then((p: LinkPreview) => {
        setPreview(p);
        setState("ready");
      })
      .catch(() => setState("invalid"));
  }, [token, endpoint]);

  async function confirm() {
    if (!token) return;
    setState("confirming");
    try {
      const res = await fetch(endpoint, {
        method: "POST",
      });
      if (!res.ok) throw new Error();
      setState("done");
    } catch {
      setState("error");
    }
  }

  return (
    <main className="min-h-screen flex items-center justify-center bg-zinc-50 dark:bg-zinc-950 p-6">
      <div className="bg-white dark:bg-zinc-900 rounded-2xl border border-zinc-100 dark:border-zinc-800 p-8 max-w-md w-full text-center">
        {state === "loading" && (
          <p className="text-sm text-zinc-500 dark:text-zinc-400">Cargando…</p>
        )}

        {state === "invalid" && (
          <>
            <div className="text-5xl mb-3">⏱️</div>
            <h1 className="text-xl font-semibold mb-2 text-zinc-900 dark:text-zinc-100">
              Enlace no válido o caducado
            </h1>
            <p className="text-sm text-zinc-500 dark:text-zinc-400">
              {isManager
                ? "Este enlace de confirmación ya no sirve. Genera un código nuevo en el panel (Cuenta → Gestiona desde WhatsApp) y vuelve a enviarlo."
                : "Este enlace de confirmación ya no sirve. Genera un código nuevo en el panel (tu asistente → Ajustes → Integraciones → Acceso admin por WhatsApp) y vuelve a enviarlo a tu bot."}
            </p>
          </>
        )}

        {(state === "ready" || state === "confirming") && preview && (
          <>
            <div className="text-5xl mb-3">🔐</div>
            <h1 className="text-xl font-semibold mb-2 text-zinc-900 dark:text-zinc-100">
              Confirmar acceso admin
            </h1>
            <p className="text-sm text-zinc-500 dark:text-zinc-400">
              El número de WhatsApp{" "}
              <span className="font-mono text-zinc-900 dark:text-zinc-100">
                {preview.maskedPhone}
              </span>{" "}
              quiere vincularse como línea de administración de{" "}
              {isManager ? (
                <>
                  la cuenta{" "}
                  <span className="font-medium text-zinc-900 dark:text-zinc-100">
                    {preview.accountEmail}
                  </span>
                </>
              ) : (
                <span className="font-medium text-zinc-900 dark:text-zinc-100">
                  {preview.botName}
                </span>
              )}
              .
            </p>
            <p className="mt-2 text-xs text-zinc-400 dark:text-zinc-500">
              {isManager
                ? "Si no has sido tú o si alguien te ha pedido que envíes el código, no confirmes y cierra esta página — sin esta confirmación no se vincula nada."
                : "Si no has sido tú, cierra esta página — sin esta confirmación no se vincula nada."}
            </p>
            <button
              type="button"
              onClick={confirm}
              disabled={state === "confirming"}
              className="mt-6 w-full inline-flex items-center justify-center min-h-[40px] bg-[#25D366] text-[#052e16] text-sm font-medium px-4 py-2.5 rounded-lg hover:bg-[#1ebe5d] transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] focus-visible:ring-offset-2 dark:focus-visible:ring-offset-zinc-950 disabled:opacity-50"
            >
              {state === "confirming" ? "Confirmando…" : "Sí, he sido yo — vincular"}
            </button>
          </>
        )}

        {state === "done" && preview && (
          <>
            <div className="text-5xl mb-3">✅</div>
            <h1 className="text-xl font-semibold mb-2 text-zinc-900 dark:text-zinc-100">
              Número vinculado
            </h1>
            <p className="text-sm text-zinc-500 dark:text-zinc-400">
              {isManager
                ? "Ese chat de WhatsApp es ahora tu línea de administración de ExpressAi para todos tus asistentes. Escríbele para gestionar métricas, automatizaciones y configuración."
                : `Ese chat de WhatsApp es ahora tu línea de administración de ${preview.botName}. Escríbele para gestionar métricas, automatizaciones y configuración.`}
            </p>
          </>
        )}

        {state === "error" && (
          <>
            <div className="text-5xl mb-3">⚠️</div>
            <h1 className="text-xl font-semibold mb-2 text-zinc-900 dark:text-zinc-100">
              No se ha podido confirmar
            </h1>
            <p className="text-sm text-zinc-500 dark:text-zinc-400">
              Algo ha fallado al confirmar el enlace. Inténtalo de nuevo, o genera un código
              nuevo desde el panel.
            </p>
          </>
        )}
      </div>
    </main>
  );
}

export default function LinkConfirmPage() {
  return (
    <Suspense>
      <LinkConfirmContent />
    </Suspense>
  );
}
