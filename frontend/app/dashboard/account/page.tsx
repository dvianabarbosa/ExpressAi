"use client";

import Link from "next/link";
import { useLanguage, pick } from "@/lib/language-context";
import { useSharedManager } from "@/lib/instance-features";
import ManagerAccessCard from "@/app/dashboard/ManagerAccessCard";

const COPY = {
  en: {
    title: "Account",
    adminAccess: "WhatsApp admin access",
    movedExplainer:
      "Admin access is now configured per bot — each bot links its own admin number, using the login email for the confirmation. Find it under the bot's settings, Integrations tab.",
    goToBots: "Go to my bots",
    waiting:
      "Your WhatsApp contact for managing your assistants is being prepared. You will find it here as soon as it is ready.",
    waitingMeanwhile: "Until then you can link your phone to each assistant, in its settings.",
    unknown: "Couldn't load this page. Reload it to try again.",
  },
  es: {
    title: "Cuenta",
    adminAccess: "Acceso admin por WhatsApp",
    movedExplainer:
      "El acceso admin ahora se configura por bot — cada bot vincula su propio número de administración, usando el email de inicio de sesión para la confirmación. Lo encontrarás en los ajustes del bot, pestaña Integraciones.",
    goToBots: "Ir a mis bots",
    waiting:
      "Estamos preparando tu contacto de WhatsApp para gestionar tus asistentes. Lo encontrarás aquí en cuanto esté listo.",
    waitingMeanwhile: "Mientras tanto, puedes vincular tu teléfono a cada asistente desde sus ajustes.",
    unknown: "No se ha podido cargar esta página. Recárgala para intentarlo de nuevo.",
  },
  va: {
    title: "Compte",
    adminAccess: "Accés admin per WhatsApp",
    movedExplainer:
      "L'accés admin ara es configura per bot — cada bot vincula el seu propi número d'administració, usant l'email d'inici de sessió per a la confirmació. Ho trobaràs en els ajustos del bot, pestanya Integracions.",
    goToBots: "Anar als meus bots",
    waiting:
      "Estem preparant el teu contacte de WhatsApp per a gestionar els teus assistents. El trobaràs ací quan estiga llest.",
    waitingMeanwhile: "Mentrestant, pots vincular el teu telèfon a cada assistent des dels seus ajustos.",
    unknown: "No s'ha pogut carregar esta pàgina. Recarrega-la per a tornar-ho a intentar.",
  },
};

export default function AccountPage() {
  const { lang } = useLanguage();
  const c = pick(COPY, lang);
  const { shared, waiting, loading } = useSharedManager();

  return (
    <div className="max-w-3xl">
      <h1 className="text-xl md:text-2xl font-bold mb-6">{c.title}</h1>

      {loading ? null : shared === null ? (
        <p className="text-sm text-red-600 dark:text-red-400" role="alert">
          {c.unknown}
        </p>
      ) : shared ? (
        <ManagerAccessCard />
      ) : (
        <div className="bg-white dark:bg-zinc-900 rounded-2xl border border-zinc-100 dark:border-zinc-800 p-6">
          <p className="text-sm font-semibold text-zinc-700 dark:text-zinc-200">{c.adminAccess}</p>
          <p className="mt-2 text-sm text-zinc-500 dark:text-zinc-400">
            {waiting ? c.waiting : c.movedExplainer}
          </p>
          {waiting && (
            <p className="mt-2 text-sm text-zinc-500 dark:text-zinc-400">{c.waitingMeanwhile}</p>
          )}
          <Link
            href="/dashboard/bots"
            className="mt-4 inline-flex items-center justify-center min-h-[40px] bg-[#25D366] text-[#052e16] text-sm font-medium px-4 py-2 rounded-lg hover:bg-[#1ebe5d] transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] focus-visible:ring-offset-2 dark:focus-visible:ring-offset-zinc-950"
          >
            {c.goToBots}
          </Link>
        </div>
      )}
    </div>
  );
}
