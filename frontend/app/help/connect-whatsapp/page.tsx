"use client";

import Link from "next/link";
import CurrentYear from "@/components/CurrentYear";
import Navbar from "@/components/Navbar";
import { LanguageProvider, useLanguage, pick, type Lang } from "@/lib/language-context";
import { CONTACT_EMAIL } from "@/lib/operator-info";
import { MetaScreens, type ScreenLabels } from "./diagrams";

const FB_RECOVER = "https://www.facebook.com/login/identify";
// The "write to us" link exists only when the operator configured a contact address.
const CONTACT_LINK: Pick<GuideSection, "link"> = CONTACT_EMAIL
  ? { link: { href: `mailto:${CONTACT_EMAIL}`, label: CONTACT_EMAIL } }
  : {};

/**
 * Declared explicitly so the three locale blocks are forced into the same shape.
 * Without this, TypeScript infers the `sections` element type as a union of
 * "section with a link" and "section without one", and `sec.link` fails to
 * compile because it does not exist on every member.
 */
type GuideSection = {
  id: string;
  h: string;
  body: string[];
  link?: { href: string; label: string };
};

type GuideCopy = {
  title: string;
  intro: string;
  backHome: string;
  sections: GuideSection[];
  screens: ScreenLabels;
};

const t: { es: GuideCopy; en: GuideCopy; va: GuideCopy } = {
  es: {
    title: "Conectar tu WhatsApp: qué te pedirá Facebook",
    intro:
      "Para conectar tu número por la vía oficial, Meta abre una ventana de Facebook. Esta guía explica por qué, qué verás y qué hacer si te quedas atascado.",
    backHome: "← Volver al inicio",
    sections: [
      {
        id: "why-facebook",
        h: "1. ¿Por qué me pide Facebook?",
        body: [
          "WhatsApp Business pertenece a Meta, la misma empresa que Facebook. Para conectar tu número por la vía oficial, Meta exige que te identifiques con una cuenta de Facebook. No es un requisito de ExpressAi y no podemos saltárnoslo.",
          "La ventana que se abre es de Facebook, no nuestra: escribes tu contraseña en los servidores de Meta. ExpressAi nunca la ve ni la guarda.",
        ],
      },
      {
        id: "business-portfolio",
        h: "2. ¿Necesito un portfolio de empresa?",
        body: [
          "No hace falta que lo crees antes. Un portfolio empresarial es simplemente la carpeta donde Meta guarda las cuentas de tu negocio: tu cuenta de WhatsApp Business vivirá dentro.",
          "Si todavía no tienes ninguno, la propia ventana te ofrecerá crearlo en ese momento. Solo te pedirá el nombre de tu negocio. No es una página de Facebook, no se publica nada y nadie lo verá.",
        ],
      },
      {
        id: "screens",
        h: "3. Las pantallas que verás",
        body: [
          "Meta te llevará por cinco pantallas. Ninguna te pedirá datos de pago.",
        ],
      },
      {
        id: "forgot-password",
        h: "4. He olvidado mi contraseña de Facebook",
        body: [
          "Es lo más habitual, y tiene solución en dos minutos. Abre la página de recuperación de Facebook, busca tu cuenta por email o por teléfono, introduce el código que te envíen y elige una contraseña nueva. Después vuelve aquí y pulsa Conectar otra vez.",
          "Si hace años que no entras, Facebook puede pedirte que confirmes tu identidad con una foto. Es un proceso suyo: no podemos acelerarlo, pero suele resolverse el mismo día.",
        ],
        link: { href: FB_RECOVER, label: "Recuperar mi contraseña de Facebook" },
      },
      {
        id: "popup-language",
        h: "5. La ventana salió en otro idioma",
        body: [
          "Meta muestra esa ventana en el idioma de tu cuenta de Facebook, no en el de ExpressAi. Si tu Facebook está en inglés, verás la ventana en inglés aunque el panel esté en español.",
          "Para cambiarlo: entra en Facebook, ve a Configuración y privacidad → Idioma, elige español y vuelve a intentarlo.",
        ],
      },
      {
        id: "blocked-script",
        h: "6. La ventana no llega a abrirse",
        body: [
          "Casi siempre es un bloqueador de anuncios o la protección antirrastreo del navegador, que impiden cargar el script de Facebook.",
          "Desactívalos para esta página y recarga. Si sigue sin abrirse, prueba en una ventana normal (no de incógnito) o en otro navegador.",
        ],
      },
      {
        id: "stuck",
        h: "7. Sigo atascado",
        body: [
          "Escríbenos y lo miramos contigo. Si Facebook te mostró un error, mándanos una captura de pantalla: nos dice exactamente en qué paso se cortó.",
        ],
        ...CONTACT_LINK,
      },
    ],
    screens: {
      caption:
        "Si ya has iniciado sesión en Facebook en este navegador, la primera pantalla no te pedirá la contraseña.",
      screens: [
        { title: "Iniciar sesión", rows: ["Correo o teléfono", "Contraseña"] },
        { title: "Permisos", rows: ["Qué podrá hacer ExpressAi", "Aceptar condiciones"] },
        { title: "Portfolio", rows: ["Elegir uno existente", "o crear uno nuevo"] },
        { title: "Cuenta de WhatsApp", rows: ["Nombre del negocio", "Categoría"] },
        { title: "Verificar número", rows: ["Tu número", "Código por SMS"] },
      ],
    },
  },
  en: {
    title: "Connecting your WhatsApp: what Facebook will ask for",
    intro:
      "To connect your number the official way, Meta opens a Facebook window. This guide explains why, what you'll see, and what to do if you get stuck.",
    backHome: "← Back to home",
    sections: [
      {
        id: "why-facebook",
        h: "1. Why is it asking for Facebook?",
        body: [
          "WhatsApp Business belongs to Meta, the same company as Facebook. To connect your number the official way, Meta requires you to identify yourself with a Facebook account. This is not an ExpressAi requirement and we cannot skip it.",
          "The window that opens is Facebook's, not ours: you type your password into Meta's servers. ExpressAi never sees it and never stores it.",
        ],
      },
      {
        id: "business-portfolio",
        h: "2. Do I need a business portfolio?",
        body: [
          "You don't need to create one beforehand. A business portfolio is simply the folder where Meta keeps your business accounts — your WhatsApp Business account will live inside it.",
          "If you don't have one yet, the window will offer to create it right there. All it asks for is your business name. It is not a Facebook Page, nothing is published, and nobody else will see it.",
        ],
      },
      {
        id: "screens",
        h: "3. The screens you'll see",
        body: ["Meta will take you through five screens. None of them asks for payment details."],
      },
      {
        id: "forgot-password",
        h: "4. I've forgotten my Facebook password",
        body: [
          "This is the most common snag, and it takes about two minutes to fix. Open Facebook's recovery page, find your account by email or phone, enter the code they send you, and pick a new password. Then come back here and press Connect again.",
          "If you haven't logged in for years, Facebook may ask you to confirm your identity with a photo. That's their process — we can't speed it up, but it usually clears the same day.",
        ],
        link: { href: FB_RECOVER, label: "Recover my Facebook password" },
      },
      {
        id: "popup-language",
        h: "5. The window appeared in another language",
        body: [
          "Meta shows that window in your Facebook account's language, not ExpressAi's. If your Facebook is in English, you'll see the window in English even when the dashboard is in Spanish.",
          "To change it: open Facebook, go to Settings & privacy → Language, choose your language, and try again.",
        ],
      },
      {
        id: "blocked-script",
        h: "6. The window never opens",
        body: [
          "This is almost always an ad blocker or the browser's tracking protection stopping Facebook's script from loading.",
          "Turn them off for this page and reload. If it still won't open, try a normal (non-private) window, or a different browser.",
        ],
      },
      {
        id: "stuck",
        h: "7. I'm still stuck",
        body: [
          "Write to us and we'll look at it with you. If Facebook showed you an error, send us a screenshot — it tells us exactly which step broke.",
        ],
        ...CONTACT_LINK,
      },
    ],
    screens: {
      caption:
        "If you're already signed in to Facebook in this browser, the first screen won't ask for your password.",
      screens: [
        { title: "Sign in", rows: ["Email or phone", "Password"] },
        { title: "Permissions", rows: ["What ExpressAi may do", "Accept terms"] },
        { title: "Portfolio", rows: ["Pick an existing one", "or create a new one"] },
        { title: "WhatsApp account", rows: ["Business name", "Category"] },
        { title: "Verify number", rows: ["Your number", "Code by SMS"] },
      ],
    },
  },
  va: {
    title: "Connectar el teu WhatsApp: què et demanarà Facebook",
    intro:
      "Per a connectar el teu número per la via oficial, Meta obri una finestra de Facebook. Esta guia explica per què, què veuràs i què fer si et quedes encallat.",
    backHome: "← Tornar a l'inici",
    sections: [
      {
        id: "why-facebook",
        h: "1. Per què em demana Facebook?",
        body: [
          "WhatsApp Business pertany a Meta, la mateixa empresa que Facebook. Per a connectar el teu número per la via oficial, Meta exigix que t'identifiques amb un compte de Facebook. No és un requisit d'ExpressAi i no podem saltar-nos-el.",
          "La finestra que s'obri és de Facebook, no nostra: escrius la contrasenya als servidors de Meta. ExpressAi no la veu mai ni la guarda.",
        ],
      },
      {
        id: "business-portfolio",
        h: "2. Necessite un portfolio d'empresa?",
        body: [
          "No cal que el crees abans. Un portfolio empresarial és simplement la carpeta on Meta guarda els comptes del teu negoci: el teu compte de WhatsApp Business viurà dins.",
          "Si encara no en tens cap, la mateixa finestra t'oferirà crear-lo en eixe moment. Només et demanarà el nom del teu negoci. No és una pàgina de Facebook, no es publica res i ningú no ho veurà.",
        ],
      },
      {
        id: "screens",
        h: "3. Les pantalles que veuràs",
        body: ["Meta et portarà per cinc pantalles. Cap no et demanarà dades de pagament."],
      },
      {
        id: "forgot-password",
        h: "4. He oblidat la contrasenya de Facebook",
        body: [
          "És el més habitual, i té solució en dos minuts. Obri la pàgina de recuperació de Facebook, busca el teu compte per correu o per telèfon, introduïx el codi que t'envien i tria una contrasenya nova. Després torna ací i prem Connectar una altra vegada.",
          "Si fa anys que no hi entres, Facebook pot demanar-te que confirmes la teua identitat amb una foto. És un procés seu: no podem accelerar-lo, però sol resoldre's el mateix dia.",
        ],
        link: { href: FB_RECOVER, label: "Recuperar la meua contrasenya de Facebook" },
      },
      {
        id: "popup-language",
        h: "5. La finestra ha eixit en un altre idioma",
        body: [
          "Meta mostra eixa finestra en l'idioma del teu compte de Facebook, no en el d'ExpressAi. Si el teu Facebook està en anglés, veuràs la finestra en anglés encara que el panell estiga en valencià.",
          "Per a canviar-ho: entra en Facebook, ves a Configuració i privacitat → Idioma, tria l'idioma i torna a provar-ho.",
        ],
      },
      {
        id: "blocked-script",
        h: "6. La finestra no arriba a obrir-se",
        body: [
          "Quasi sempre és un bloquejador d'anuncis o la protecció contra el rastreig del navegador, que impedixen carregar l'script de Facebook.",
          "Desactiva'ls per a esta pàgina i recarrega. Si continua sense obrir-se, prova en una finestra normal (no d'incògnit) o en un altre navegador.",
        ],
      },
      {
        id: "stuck",
        h: "7. Continue encallat",
        body: [
          "Escriu-nos i ho mirem amb tu. Si Facebook t'ha mostrat un error, envia'ns una captura de pantalla: ens diu exactament en quin pas s'ha tallat.",
        ],
        ...CONTACT_LINK,
      },
    ],
    screens: {
      caption:
        "Si ja has iniciat sessió en Facebook en este navegador, la primera pantalla no et demanarà la contrasenya.",
      screens: [
        { title: "Iniciar sessió", rows: ["Correu o telèfon", "Contrasenya"] },
        { title: "Permisos", rows: ["Què podrà fer ExpressAi", "Acceptar condicions"] },
        { title: "Portfolio", rows: ["Triar-ne un d'existent", "o crear-ne un de nou"] },
        { title: "Compte de WhatsApp", rows: ["Nom del negoci", "Categoria"] },
        { title: "Verificar número", rows: ["El teu número", "Codi per SMS"] },
      ],
    },
  },
};

function ConnectWhatsappGuideContent() {
  const { lang, localeLink } = useLanguage();
  const s = pick(t, lang);

  return (
    <div className="min-h-screen bg-white text-zinc-900 font-sans">
      <Navbar />
      <main className="pt-32 pb-24 px-6">
        <div className="max-w-3xl mx-auto">
          <Link href={localeLink("/")} className="text-sm text-zinc-500 hover:text-zinc-800">
            {s.backHome}
          </Link>
          <h1 className="mt-4 text-4xl md:text-5xl font-extrabold tracking-tight">{s.title}</h1>
          <p className="mt-6 text-zinc-700 leading-relaxed">{s.intro}</p>

          <div className="mt-10 space-y-10">
            {s.sections.map((sec) => (
              <section key={sec.id} id={sec.id} className="scroll-mt-28">
                <h2 className="text-xl font-bold text-zinc-900 mb-3">{sec.h}</h2>
                <div className="text-zinc-700 leading-relaxed text-[15px] space-y-2">
                  {sec.body.map((p) => (
                    <p key={p}>{p}</p>
                  ))}
                  {sec.id === "screens" && <MetaScreens labels={s.screens} />}
                  {sec.link && (
                    <p className="pt-1">
                      <a
                        href={sec.link.href}
                        target={sec.link.href.startsWith("http") ? "_blank" : undefined}
                        rel={sec.link.href.startsWith("http") ? "noopener noreferrer" : undefined}
                        className="text-green-700 underline font-medium"
                      >
                        {sec.link.label}
                      </a>
                    </p>
                  )}
                </div>
              </section>
            ))}
          </div>
        </div>
      </main>
      <footer className="py-8 px-6 border-t border-zinc-100 text-center text-sm text-zinc-400">
        &copy; <CurrentYear /> ExpressAi
      </footer>
    </div>
  );
}

export default function ConnectWhatsappGuidePage({ initialLang }: { initialLang?: Lang }) {
  return (
    <LanguageProvider initialLang={initialLang} localeRouted>
      <ConnectWhatsappGuideContent />
    </LanguageProvider>
  );
}
