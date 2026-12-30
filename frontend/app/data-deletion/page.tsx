"use client";

import Link from "next/link";
import ContactEmail from "@/components/ContactEmail";
import CurrentYear from "@/components/CurrentYear";
import Navbar from "@/components/Navbar";
import { contactPhoneTail } from "@/lib/operator-info";
import { LanguageProvider, useLanguage, pick, type Lang } from "@/lib/language-context";
import { localeHref } from "@/lib/locale-routes";

const t = {
  en: {
    title: "Data Deletion Instructions",
    lastUpdated: "Last updated: May 31, 2026",
    intro:
      "You can ask us to delete the personal data we hold about you at any time. This page explains exactly how to request deletion, what gets removed, and how long it takes. It applies whether you used our website, our dashboard, or messaged one of our WhatsApp Business AI agents.",
    backHome: "← Back to home",
    sections: [
      {
        h: "1. How to request deletion",
        body: (
          <>
            <p>
              Send a deletion request by email to{" "}
              <ContactEmail lang="en" subject={"Data deletion request"} />{" "}
              with the subject <strong>“Data deletion request”</strong>. To help
              us locate and verify your data, please include:
            </p>
            <ul className="list-disc pl-6 mt-3 space-y-1.5">
              <li>
                The <strong>phone number</strong> you used on WhatsApp, and/or
                the <strong>email</strong> of your dashboard account.
              </li>
              <li>
                A short note confirming you are the owner of that number or
                account (we may ask one verification question to prevent
                fraudulent requests).
              </li>
            </ul>
            <p className="mt-3">
              If you have a dashboard account, you can also delete your bots and
              their conversation data directly from the dashboard, and delete
              the account itself from account settings.
            </p>
          </>
        ),
      },
      {
        h: "2. Deleting your WhatsApp conversation data",
        body: (
          <p>
            If you only messaged one of our WhatsApp agents and have no
            dashboard account, you can request erasure of that conversation by
            emailing us as described above from, or referencing, the same phone
            number. You can also stop the conversation at any time by writing
            “stop” or by blocking the number — though that alone does not erase
            past messages; email us to have them deleted.
          </p>
        ),
      },
      {
        h: "3. What gets deleted",
        body: (
          <>
            <p>On a verified request we delete:</p>
            <ul className="list-disc pl-6 mt-3 space-y-1.5">
              <li>Your account profile and login credentials (if any).</li>
              <li>
                Bots, agent settings, knowledge base content, and prompts you
                configured.
              </li>
              <li>
                WhatsApp conversation logs and message content associated with
                your number.
              </li>
              <li>Contact and demo-request details you submitted to us.</li>
            </ul>
          </>
        ),
      },
      {
        h: "4. What we may need to keep",
        body: (
          <>
            <p>
              We may retain a limited subset of data where the law requires it
              or where we have an overriding legal basis, for example:
            </p>
            <ul className="list-disc pl-6 mt-3 space-y-1.5">
              <li>
                Invoicing, tax, and accounting records (5–10 years under Spanish
                law).
              </li>
              <li>
                Records needed to establish, exercise, or defend legal claims,
                or to comply with a legal obligation.
              </li>
            </ul>
            <p className="mt-3">
              Such data is kept only for as long as strictly necessary and is
              then deleted. Note that data processed by{" "}
              <strong>Meta / WhatsApp</strong> is also subject to{" "}
              <a
                href="https://www.whatsapp.com/legal/privacy-policy"
                target="_blank"
                rel="noopener noreferrer"
                className="text-[#25D366] underline"
              >
                WhatsApp&apos;s own Privacy Policy
              </a>{" "}
              and deletion controls, which you manage with Meta directly.
            </p>
          </>
        ),
      },
      {
        h: "5. Timeline & confirmation",
        body: (
          <p>
            We acknowledge requests promptly and complete deletion within{" "}
            <strong>30 days</strong>, in line with GDPR. We will email you to
            confirm once your data has been deleted. If a request affects data
            held by one of our processors, we instruct them to delete it as
            well.
          </p>
        ),
      },
      {
        h: "6. More information & contact",
        body: (
          <p>
            For full detail on what we collect and why, see our{" "}
            <Link href={localeHref("/privacy-policy", "en")} className="text-[#25D366] underline">
              Privacy Policy
            </Link>
            . For any question about deletion, contact{" "}
            <ContactEmail lang="en" />{contactPhoneTail("en")}
          </p>
        ),
      },
    ],
  },
  es: {
    title: "Instrucciones de Eliminación de Datos",
    lastUpdated: "Última actualización: 31 de mayo de 2026",
    intro:
      "Puedes solicitarnos en cualquier momento que eliminemos los datos personales que tenemos sobre ti. Esta página explica exactamente cómo solicitar la eliminación, qué se borra y cuánto tarda. Se aplica tanto si usaste nuestro sitio web, nuestro panel, o escribiste a uno de nuestros agentes IA de WhatsApp Business.",
    backHome: "← Volver al inicio",
    sections: [
      {
        h: "1. Cómo solicitar la eliminación",
        body: (
          <>
            <p>
              Envía una solicitud de eliminación por email a{" "}
              <ContactEmail lang="es" subject={"Solicitud de eliminación de datos"} />{" "}
              con el asunto{" "}
              <strong>“Solicitud de eliminación de datos”</strong>. Para
              ayudarnos a localizar y verificar tus datos, incluye por favor:
            </p>
            <ul className="list-disc pl-6 mt-3 space-y-1.5">
              <li>
                El <strong>número de teléfono</strong> que usaste en WhatsApp y/o
                el <strong>email</strong> de tu cuenta del panel.
              </li>
              <li>
                Una breve nota confirmando que eres el titular de ese número o
                cuenta (podemos hacerte una pregunta de verificación para evitar
                solicitudes fraudulentas).
              </li>
            </ul>
            <p className="mt-3">
              Si tienes una cuenta en el panel, también puedes eliminar tus bots
              y los datos de sus conversaciones directamente desde el panel, y
              eliminar la propia cuenta desde los ajustes.
            </p>
          </>
        ),
      },
      {
        h: "2. Eliminar los datos de tus conversaciones de WhatsApp",
        body: (
          <p>
            Si solo escribiste a uno de nuestros agentes de WhatsApp y no tienes
            cuenta en el panel, puedes solicitar la supresión de esa conversación
            escribiéndonos como se indica arriba desde, o haciendo referencia a,
            el mismo número de teléfono. También puedes detener la conversación
            en cualquier momento escribiendo “stop” o bloqueando el número, pero
            eso por sí solo no borra los mensajes anteriores; escríbenos para
            eliminarlos.
          </p>
        ),
      },
      {
        h: "3. Qué se elimina",
        body: (
          <>
            <p>Ante una solicitud verificada eliminamos:</p>
            <ul className="list-disc pl-6 mt-3 space-y-1.5">
              <li>Tu perfil de cuenta y credenciales de acceso (si las hay).</li>
              <li>
                Bots, ajustes del agente, base de conocimiento y prompts que
                configuraste.
              </li>
              <li>
                Registros de conversaciones de WhatsApp y contenido de mensajes
                asociados a tu número.
              </li>
              <li>
                Datos de contacto y de solicitudes de demo que nos enviaste.
              </li>
            </ul>
          </>
        ),
      },
      {
        h: "4. Qué podríamos necesitar conservar",
        body: (
          <>
            <p>
              Podemos conservar un subconjunto limitado de datos cuando la ley
              lo exija o cuando tengamos una base legal prevalente, por ejemplo:
            </p>
            <ul className="list-disc pl-6 mt-3 space-y-1.5">
              <li>
                Registros de facturación, fiscales y contables (5–10 años según
                la legislación española).
              </li>
              <li>
                Registros necesarios para formular, ejercer o defender
                reclamaciones legales, o para cumplir una obligación legal.
              </li>
            </ul>
            <p className="mt-3">
              Dichos datos se conservan solo el tiempo estrictamente necesario y
              luego se eliminan. Ten en cuenta que los datos tratados por{" "}
              <strong>Meta / WhatsApp</strong> también están sujetos a la{" "}
              <a
                href="https://www.whatsapp.com/legal/privacy-policy"
                target="_blank"
                rel="noopener noreferrer"
                className="text-[#25D366] underline"
              >
                propia Política de Privacidad de WhatsApp
              </a>{" "}
              y a sus controles de eliminación, que gestionas directamente con
              Meta.
            </p>
          </>
        ),
      },
      {
        h: "5. Plazos y confirmación",
        body: (
          <p>
            Acusamos recibo de las solicitudes con prontitud y completamos la
            eliminación en un plazo de <strong>30 días</strong>, conforme al
            RGPD. Te escribiremos para confirmar cuando tus datos hayan sido
            eliminados. Si una solicitud afecta a datos en poder de alguno de
            nuestros encargados, les indicamos que también los eliminen.
          </p>
        ),
      },
      {
        h: "6. Más información y contacto",
        body: (
          <p>
            Para conocer en detalle qué recopilamos y por qué, consulta nuestra{" "}
            <Link href={localeHref("/privacy-policy", "es")} className="text-[#25D366] underline">
              Política de Privacidad
            </Link>
            . Para cualquier consulta sobre la eliminación, escribe a{" "}
            <ContactEmail lang="es" />{contactPhoneTail("es")}
          </p>
        ),
      },
    ],
  },
  va: {
    title: "Eliminació de Dades",
    lastUpdated: "Última actualització: 31 de maig de 2026",
    intro:
      "Pots sol·licitar-nos en qualsevol moment que eliminem les dades personals que tenim sobre tu. Esta pàgina explica exactament com sol·licitar l'eliminació, què s'esborra i quant de temps es tarda. S'aplica tant si vas utilitzar el nostre lloc web o el nostre panell, com si vas escriure a un dels nostres agents d'IA de WhatsApp Business.",
    backHome: "← Tornar a l'inici",
    sections: [
      {
        h: "1. Com sol·licitar l'eliminació",
        body: (
          <>
            <p>
              Envia una sol·licitud d&apos;eliminació per email a{" "}
              <ContactEmail lang="va" subject={"Sol·licitud d'eliminació de dades"} />{" "}
              amb l&apos;assumpte{" "}
              <strong>“Sol·licitud d&apos;eliminació de dades”</strong>. Per a
              ajudar-nos a localitzar i verificar les teues dades, inclou-hi per
              favor:
            </p>
            <ul className="list-disc pl-6 mt-3 space-y-1.5">
              <li>
                El <strong>número de telèfon</strong> que vas utilitzar en
                WhatsApp i/o l&apos;<strong>email</strong> del teu compte del
                panell.
              </li>
              <li>
                Una breu nota confirmant que eres el titular d&apos;eixe número
                o compte (podem fer-te una pregunta de verificació per a evitar
                sol·licituds fraudulentes).
              </li>
            </ul>
            <p className="mt-3">
              Si tens un compte en el panell, també pots eliminar els teus bots
              i les dades de les seues converses directament des del panell, i
              eliminar el compte mateix des dels ajustos.
            </p>
          </>
        ),
      },
      {
        h: "2. Eliminar les dades de les teues converses de WhatsApp",
        body: (
          <p>
            Si només vas escriure a un dels nostres agents de WhatsApp i no tens
            compte en el panell, pots sol·licitar la supressió d&apos;eixa
            conversa escrivint-nos com s&apos;indica més amunt des del mateix
            número de telèfon, o fent-hi referència. També pots detindre la
            conversa en qualsevol moment escrivint “stop” o bloquejant el
            número, però això per si sol no esborra els missatges anteriors;
            escriu-nos per a eliminar-los.
          </p>
        ),
      },
      {
        h: "3. Què s'elimina",
        body: (
          <>
            <p>Davant una sol·licitud verificada eliminem:</p>
            <ul className="list-disc pl-6 mt-3 space-y-1.5">
              <li>
                El teu perfil de compte i les credencials d&apos;accés (si
                n&apos;hi ha).
              </li>
              <li>
                Bots, ajustos de l&apos;agent, base de coneixement i prompts que
                vas configurar.
              </li>
              <li>
                Registres de converses de WhatsApp i contingut dels missatges
                associats al teu número.
              </li>
              <li>
                Dades de contacte i de sol·licituds de demo que ens vas enviar.
              </li>
            </ul>
          </>
        ),
      },
      {
        h: "4. Què podríem necessitar conservar",
        body: (
          <>
            <p>
              Podem conservar un subconjunt limitat de dades quan la llei ho
              exigisca o quan tinguem una base jurídica prevalent, per exemple:
            </p>
            <ul className="list-disc pl-6 mt-3 space-y-1.5">
              <li>
                Registres de facturació, fiscals i comptables (5–10 anys segons
                la legislació espanyola).
              </li>
              <li>
                Registres necessaris per a formular, exercir o defensar
                reclamacions legals, o per a complir una obligació legal.
              </li>
            </ul>
            <p className="mt-3">
              Estes dades es conserven només el temps estrictament necessari i
              després s&apos;eliminen. Tin en compte que les dades tractades per{" "}
              <strong>Meta / WhatsApp</strong> també estan subjectes a la seua
              pròpia{" "}
              <a
                href="https://www.whatsapp.com/legal/privacy-policy"
                target="_blank"
                rel="noopener noreferrer"
                className="text-[#25D366] underline"
              >
                Política de Privacitat de WhatsApp
              </a>{" "}
              i als seus controls d&apos;eliminació, que gestiones directament
              amb Meta.
            </p>
          </>
        ),
      },
      {
        h: "5. Terminis i confirmació",
        body: (
          <p>
            Acusem recepció de les sol·licituds amb promptitud i completem
            l&apos;eliminació en un termini de <strong>30 dies</strong>,
            conforme al RGPD. T&apos;escriurem per a confirmar-t&apos;ho quan
            les teues dades hagen sigut eliminades. Si una sol·licitud afecta
            dades en poder d&apos;algun dels nostres encarregats del tractament,
            els indiquem que també les eliminen.
          </p>
        ),
      },
      {
        h: "6. Més informació i contacte",
        body: (
          <p>
            Per a conéixer amb detall què recollim i per què, consulta la nostra{" "}
            <Link href={localeHref("/privacy-policy", "va")} className="text-[#25D366] underline">
              Política de Privacitat
            </Link>
            . Per a qualsevol consulta sobre l&apos;eliminació, escriu a{" "}
            <ContactEmail lang="va" />{contactPhoneTail("va")}
          </p>
        ),
      },
    ],
  },
};

function DataDeletionContent() {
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
          <h1 className="mt-4 text-4xl md:text-5xl font-extrabold tracking-tight">
            {s.title}
          </h1>
          <p className="mt-3 text-sm text-zinc-500">{s.lastUpdated}</p>
          <p className="mt-6 text-zinc-700 leading-relaxed">{s.intro}</p>

          <div className="mt-10 space-y-10">
            {s.sections.map((sec) => (
              <section key={sec.h}>
                <h2 className="text-xl font-bold text-zinc-900 mb-3">{sec.h}</h2>
                <div className="text-zinc-700 leading-relaxed text-[15px] space-y-2">
                  {sec.body}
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

export default function DataDeletionPage({ initialLang }: { initialLang?: Lang }) {
  return (
    <LanguageProvider initialLang={initialLang} localeRouted>
      <DataDeletionContent />
    </LanguageProvider>
  );
}
