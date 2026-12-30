"use client";

import Link from "next/link";
import ContactEmail from "@/components/ContactEmail";
import CurrentYear from "@/components/CurrentYear";
import Navbar from "@/components/Navbar";
import { CONTACT_PHONE, contactPhoneTail } from "@/lib/operator-info";
import { LanguageProvider, useLanguage, pick, type Lang } from "@/lib/language-context";
import { localeHref } from "@/lib/locale-routes";

const t = {
  en: {
    title: "Terms of Service",
    lastUpdated: "Last updated: May 29, 2026",
    intro:
      "These Terms of Service (“Terms”) govern your access to and use of ExpressAi (operating expressai.bot, hereafter “we”, “us”, “our”), including our website, dashboard, and the WhatsApp Business AI agents we operate on your behalf. By creating an account or using the service, you agree to these Terms.",
    backHome: "← Back to home",
    sections: [
      {
        h: "1. Who We Are",
        body: (
          <>
            <p>
              The service is provided by <strong>ExpressAi</strong>, operating
              the website <strong>expressai.bot</strong> and providing AI
              agents over WhatsApp Business for local businesses and tourism in
              Benicàssim, Spain.
            </p>
            <ul className="list-disc pl-6 mt-3 space-y-1">
              <li>Email: <ContactEmail lang="en" /></li>
              {CONTACT_PHONE && <li>Spain: {CONTACT_PHONE}</li>}
            </ul>
          </>
        ),
      },
      {
        h: "2. The Service",
        body: (
          <>
            <p>
              ExpressAi lets businesses configure and operate AI assistants that
              answer customers over WhatsApp. The service includes:
            </p>
            <ul className="list-disc pl-6 mt-3 space-y-1.5">
              <li>
                A dashboard to create agents, set their personality, manage a
                knowledge base, and review conversations.
              </li>
              <li>
                Connection of a WhatsApp Business number through Meta&apos;s
                official onboarding, including Coexistence where your existing
                number is shared between the WhatsApp Business app and the Cloud
                API.
              </li>
              <li>
                Optional integrations (such as Google Calendar, Gmail, or a
                connected email account) that you choose to enable. A
                connected email account can send messages on your behalf and,
                when you ask your assistant to, read messages in that mailbox
                and detect replies to emails the assistant sent — no message
                content from that mailbox is stored on our servers.
              </li>
            </ul>
            <p className="mt-3">
              We may add, change, or remove features over time. We will give
              reasonable notice of material changes that adversely affect you.
            </p>
          </>
        ),
      },
      {
        h: "3. Accounts & Eligibility",
        body: (
          <>
            <p>
              To use the dashboard you must create an account and be at least 18
              years old (or the age of majority where you live) and authorised
              to act for the business you represent. You agree to:
            </p>
            <ul className="list-disc pl-6 mt-3 space-y-1.5">
              <li>Provide accurate account and business information.</li>
              <li>
                Keep your login credentials confidential and not share your
                account.
              </li>
              <li>
                Be responsible for all activity that occurs under your account.
              </li>
            </ul>
            <p className="mt-3">
              Notify us promptly at <ContactEmail lang="en" /> if you suspect
              unauthorised use of your account.
            </p>
          </>
        ),
      },
      {
        h: "4. WhatsApp, Meta & Third-Party Terms",
        body: (
          <>
            <p>
              The service relies on the WhatsApp Business Platform provided by
              Meta Platforms Ireland Ltd. By connecting a number you also agree
              to comply with:
            </p>
            <ul className="list-disc pl-6 mt-3 space-y-1.5">
              <li>
                The{" "}
                <a
                  href="https://www.whatsapp.com/legal/business-policy"
                  target="_blank"
                  rel="noopener noreferrer"
                  className="text-[#25D366] underline"
                >
                  WhatsApp Business Messaging Policy
                </a>{" "}
                and{" "}
                <a
                  href="https://business.whatsapp.com/policy"
                  target="_blank"
                  rel="noopener noreferrer"
                  className="text-[#25D366] underline"
                >
                  Commerce Policy
                </a>
                .
              </li>
              <li>
                Meta&apos;s applicable platform and developer terms.
              </li>
              <li>
                The terms of any third-party integration you enable (for
                example Google services).
              </li>
            </ul>
            <p className="mt-3">
              You authorise us, as your technology provider, to access and
              manage your WhatsApp Business Account and connected number on your
              behalf solely to provide the service. You may revoke this access
              at any time by disconnecting the number or closing your account.
            </p>
          </>
        ),
      },
      {
        h: "5. Acceptable Use",
        body: (
          <>
            <p>You agree not to use the service to:</p>
            <ul className="list-disc pl-6 mt-3 space-y-1.5">
              <li>
                Send spam, unsolicited bulk messages, or message users without a
                lawful basis or required opt-in.
              </li>
              <li>
                Distribute unlawful, fraudulent, deceptive, harassing, or
                infringing content.
              </li>
              <li>
                Violate the privacy or rights of message recipients, or process
                their data without a valid legal basis.
              </li>
              <li>
                Reverse engineer, disrupt, overload, or attempt unauthorised
                access to the service or its infrastructure.
              </li>
              <li>
                Misrepresent your identity or impersonate another business.
              </li>
            </ul>
            <p className="mt-3">
              You are responsible for the content your agents send and for
              obtaining any consent required from your customers. We may suspend
              or limit the service to protect users, comply with Meta&apos;s
              policies, or stop abuse.
            </p>
          </>
        ),
      },
      {
        h: "6. Your Content & Data",
        body: (
          <>
            <p>
              You retain ownership of the content you provide — agent settings,
              knowledge base, prompts, and the messages exchanged with your
              customers. You grant us a limited licence to host and process this
              content as needed to operate the service.
            </p>
            <p className="mt-3">
              Our handling of personal data is described in our{" "}
              <Link href={localeHref("/privacy-policy", "en")} className="text-[#25D366] underline">
                Privacy Policy
              </Link>
              . You are the controller of your customers&apos; personal data and
              are responsible for having a lawful basis to process it; we act as
              your processor for that data.
            </p>
          </>
        ),
      },
      {
        h: "7. Fees & Payment",
        body: (
          <>
            <p>
              Some plans or features are paid. Where fees apply, you agree to
              pay the prices and billing terms presented at sign-up or in your
              order. Note that messages sent over the WhatsApp Cloud API may
              incur Meta&apos;s own conversation-based charges, which are
              separate from our fees.
            </p>
            <p className="mt-3">
              Unless stated otherwise or required by law, fees are
              non-refundable. We may change pricing with reasonable advance
              notice for future billing periods.
            </p>
          </>
        ),
      },
      {
        h: "8. Service Availability",
        body: (
          <p>
            We aim to keep the service available and reliable, but we do not
            guarantee uninterrupted or error-free operation. The service may be
            temporarily unavailable for maintenance, updates, or due to factors
            outside our control, including outages of Meta, WhatsApp, AI
            providers, or hosting infrastructure.
          </p>
        ),
      },
      {
        h: "9. Intellectual Property",
        body: (
          <p>
            The service, including its software, design, and branding, is owned
            by ExpressAi and protected by intellectual property laws. These
            Terms do not grant you any right to our trademarks or to copy,
            modify, or redistribute the service except as expressly permitted.
          </p>
        ),
      },
      {
        h: "10. Disclaimers",
        body: (
          <p>
            The service is provided “as is” and “as available”. AI-generated
            responses may be inaccurate or incomplete; you are responsible for
            reviewing and, where appropriate, supervising the agent&apos;s
            output. To the extent permitted by law, we disclaim all implied
            warranties, including merchantability and fitness for a particular
            purpose.
          </p>
        ),
      },
      {
        h: "11. Limitation of Liability",
        body: (
          <p>
            To the maximum extent permitted by law, ExpressAi will not be liable
            for indirect, incidental, special, or consequential damages, or for
            lost profits, revenue, or data. Nothing in these Terms limits
            liability that cannot be excluded under applicable law, including
            mandatory consumer-protection rights.
          </p>
        ),
      },
      {
        h: "12. Suspension & Termination",
        body: (
          <>
            <p>
              You may stop using the service and close your account at any time.
              We may suspend or terminate your access if you materially breach
              these Terms, create risk or legal exposure, or violate
              Meta&apos;s policies.
            </p>
            <p className="mt-3">
              On termination, your right to use the service ends. We will delete
              or return your data in line with our{" "}
              <Link href={localeHref("/privacy-policy", "en")} className="text-[#25D366] underline">
                Privacy Policy
              </Link>{" "}
              and applicable retention requirements.
            </p>
          </>
        ),
      },
      {
        h: "13. Changes to These Terms",
        body: (
          <p>
            We may update these Terms from time to time. The “Last updated” date
            above will reflect any change, and we will announce material changes
            on the website or by email when appropriate. Continued use of the
            service after changes take effect means you accept the updated
            Terms.
          </p>
        ),
      },
      {
        h: "14. Governing Law",
        body: (
          <p>
            These Terms are governed by the laws of Spain, without regard to
            conflict-of-law rules. Disputes will be subject to the competent
            courts of Spain, without prejudice to any mandatory consumer rights
            you may have in your country of residence.
          </p>
        ),
      },
      {
        h: "15. Contact",
        body: (
          <p>
            For any question about these Terms, contact us at{" "}
            <ContactEmail lang="en" />{contactPhoneTail("en")}
          </p>
        ),
      },
    ],
  },
  es: {
    title: "Términos del Servicio",
    lastUpdated: "Última actualización: 29 de mayo de 2026",
    intro:
      "Estos Términos del Servicio (“Términos”) regulan tu acceso y uso de ExpressAi (operadora de expressai.bot, en adelante “nosotros”), incluidos nuestro sitio web, el panel y los agentes IA de WhatsApp Business que operamos en tu nombre. Al crear una cuenta o usar el servicio, aceptas estos Términos.",
    backHome: "← Volver al inicio",
    sections: [
      {
        h: "1. Quiénes Somos",
        body: (
          <>
            <p>
              El servicio lo presta <strong>ExpressAi</strong>, operadora del
              sitio web <strong>expressai.bot</strong> y proveedora de
              agentes IA por WhatsApp Business para negocios locales y turismo en
              Benicàssim, España.
            </p>
            <ul className="list-disc pl-6 mt-3 space-y-1">
              <li>Email: <ContactEmail lang="es" /></li>
              {CONTACT_PHONE && <li>España: {CONTACT_PHONE}</li>}
            </ul>
          </>
        ),
      },
      {
        h: "2. El Servicio",
        body: (
          <>
            <p>
              ExpressAi permite a los negocios configurar y operar asistentes IA
              que atienden a sus clientes por WhatsApp. El servicio incluye:
            </p>
            <ul className="list-disc pl-6 mt-3 space-y-1.5">
              <li>
                Un panel para crear agentes, definir su personalidad, gestionar
                una base de conocimiento y revisar conversaciones.
              </li>
              <li>
                La conexión de un número de WhatsApp Business mediante el
                onboarding oficial de Meta, incluida la Coexistencia, en la que
                tu número existente se comparte entre la app de WhatsApp Business
                y la Cloud API.
              </li>
              <li>
                Integraciones opcionales (como Google Calendar, Gmail o una
                cuenta de correo conectada) que decidas activar. Una cuenta de
                correo conectada puede enviar mensajes en tu nombre y, cuando
                se lo pidas a tu asistente, leer los mensajes de ese buzón y
                detectar las respuestas a los correos que el asistente envió;
                no se almacena el contenido de esos mensajes en nuestros
                servidores.
              </li>
            </ul>
            <p className="mt-3">
              Podemos añadir, cambiar o eliminar funciones con el tiempo.
              Avisaremos con antelación razonable de los cambios sustanciales que
              te perjudiquen.
            </p>
          </>
        ),
      },
      {
        h: "3. Cuentas y Requisitos",
        body: (
          <>
            <p>
              Para usar el panel debes crear una cuenta, ser mayor de 18 años (o
              la mayoría de edad en tu país) y estar autorizado para actuar en
              nombre del negocio que representas. Te comprometes a:
            </p>
            <ul className="list-disc pl-6 mt-3 space-y-1.5">
              <li>Facilitar información de cuenta y de negocio veraz.</li>
              <li>
                Mantener la confidencialidad de tus credenciales y no compartir
                tu cuenta.
              </li>
              <li>
                Ser responsable de toda la actividad realizada bajo tu cuenta.
              </li>
            </ul>
            <p className="mt-3">
              Avísanos cuanto antes en <ContactEmail lang="es" /> si sospechas un
              uso no autorizado de tu cuenta.
            </p>
          </>
        ),
      },
      {
        h: "4. WhatsApp, Meta y Términos de Terceros",
        body: (
          <>
            <p>
              El servicio se apoya en la plataforma WhatsApp Business
              proporcionada por Meta Platforms Ireland Ltd. Al conectar un
              número también aceptas cumplir con:
            </p>
            <ul className="list-disc pl-6 mt-3 space-y-1.5">
              <li>
                La{" "}
                <a
                  href="https://www.whatsapp.com/legal/business-policy"
                  target="_blank"
                  rel="noopener noreferrer"
                  className="text-[#25D366] underline"
                >
                  Política de Mensajería de WhatsApp Business
                </a>{" "}
                y la{" "}
                <a
                  href="https://business.whatsapp.com/policy"
                  target="_blank"
                  rel="noopener noreferrer"
                  className="text-[#25D366] underline"
                >
                  Política de Comercio
                </a>
                .
              </li>
              <li>Los términos de plataforma y desarrollador aplicables de Meta.</li>
              <li>
                Los términos de cualquier integración de terceros que actives
                (por ejemplo, servicios de Google).
              </li>
            </ul>
            <p className="mt-3">
              Nos autorizas, como tu proveedor tecnológico, a acceder y gestionar
              tu Cuenta de WhatsApp Business y el número conectado en tu nombre
              únicamente para prestar el servicio. Puedes revocar este acceso en
              cualquier momento desconectando el número o cerrando tu cuenta.
            </p>
          </>
        ),
      },
      {
        h: "5. Uso Aceptable",
        body: (
          <>
            <p>Te comprometes a no usar el servicio para:</p>
            <ul className="list-disc pl-6 mt-3 space-y-1.5">
              <li>
                Enviar spam, mensajes masivos no solicitados o mensajes sin base
                legal ni consentimiento requerido.
              </li>
              <li>
                Difundir contenido ilícito, fraudulento, engañoso, acosador o que
                infrinja derechos.
              </li>
              <li>
                Vulnerar la privacidad o los derechos de los destinatarios, o
                tratar sus datos sin una base legal válida.
              </li>
              <li>
                Realizar ingeniería inversa, interrumpir, sobrecargar o intentar
                accesos no autorizados al servicio o su infraestructura.
              </li>
              <li>Falsear tu identidad o suplantar a otro negocio.</li>
            </ul>
            <p className="mt-3">
              Eres responsable del contenido que envían tus agentes y de obtener
              cualquier consentimiento necesario de tus clientes. Podemos
              suspender o limitar el servicio para proteger a los usuarios,
              cumplir las políticas de Meta o frenar abusos.
            </p>
          </>
        ),
      },
      {
        h: "6. Tu Contenido y Datos",
        body: (
          <>
            <p>
              Conservas la titularidad del contenido que aportas: ajustes del
              agente, base de conocimiento, prompts y los mensajes intercambiados
              con tus clientes. Nos concedes una licencia limitada para alojar y
              tratar ese contenido según sea necesario para operar el servicio.
            </p>
            <p className="mt-3">
              El tratamiento de datos personales se describe en nuestra{" "}
              <Link href={localeHref("/privacy-policy", "es")} className="text-[#25D366] underline">
                Política de Privacidad
              </Link>
              . Eres el responsable de los datos personales de tus clientes y de
              disponer de una base legal para tratarlos; nosotros actuamos como
              encargado del tratamiento.
            </p>
          </>
        ),
      },
      {
        h: "7. Tarifas y Pago",
        body: (
          <>
            <p>
              Algunos planes o funciones son de pago. Cuando apliquen tarifas,
              aceptas pagar los precios y condiciones de facturación indicados al
              contratar o en tu pedido. Ten en cuenta que los mensajes enviados
              por la Cloud API de WhatsApp pueden conllevar cargos propios de
              Meta basados en conversaciones, independientes de nuestras tarifas.
            </p>
            <p className="mt-3">
              Salvo que se indique lo contrario o lo exija la ley, las tarifas no
              son reembolsables. Podemos modificar los precios con un aviso previo
              razonable para periodos de facturación futuros.
            </p>
          </>
        ),
      },
      {
        h: "8. Disponibilidad del Servicio",
        body: (
          <p>
            Procuramos mantener el servicio disponible y fiable, pero no
            garantizamos un funcionamiento ininterrumpido o libre de errores. El
            servicio puede no estar disponible temporalmente por mantenimiento,
            actualizaciones o por factores ajenos a nuestro control, incluidas
            caídas de Meta, WhatsApp, proveedores de IA o la infraestructura de
            alojamiento.
          </p>
        ),
      },
      {
        h: "9. Propiedad Intelectual",
        body: (
          <p>
            El servicio, incluidos su software, diseño y marca, es propiedad de
            ExpressAi y está protegido por las leyes de propiedad intelectual.
            Estos Términos no te otorgan ningún derecho sobre nuestras marcas ni
            para copiar, modificar o redistribuir el servicio salvo lo
            expresamente permitido.
          </p>
        ),
      },
      {
        h: "10. Renuncias de Garantía",
        body: (
          <p>
            El servicio se presta “tal cual” y “según disponibilidad”. Las
            respuestas generadas por IA pueden ser inexactas o incompletas; eres
            responsable de revisar y, cuando proceda, supervisar el resultado del
            agente. En la medida permitida por la ley, renunciamos a toda
            garantía implícita, incluidas las de comerciabilidad e idoneidad para
            un fin concreto.
          </p>
        ),
      },
      {
        h: "11. Limitación de Responsabilidad",
        body: (
          <p>
            En la máxima medida permitida por la ley, ExpressAi no será
            responsable de daños indirectos, incidentales, especiales o
            consecuentes, ni de pérdida de beneficios, ingresos o datos. Nada en
            estos Términos limita la responsabilidad que no pueda excluirse según
            la ley aplicable, incluidos los derechos imperativos de protección al
            consumidor.
          </p>
        ),
      },
      {
        h: "12. Suspensión y Terminación",
        body: (
          <>
            <p>
              Puedes dejar de usar el servicio y cerrar tu cuenta en cualquier
              momento. Podemos suspender o cancelar tu acceso si incumples
              sustancialmente estos Términos, generas riesgo o exposición legal,
              o vulneras las políticas de Meta.
            </p>
            <p className="mt-3">
              Al terminar, finaliza tu derecho a usar el servicio. Eliminaremos o
              devolveremos tus datos conforme a nuestra{" "}
              <Link href={localeHref("/privacy-policy", "es")} className="text-[#25D366] underline">
                Política de Privacidad
              </Link>{" "}
              y a los plazos de conservación aplicables.
            </p>
          </>
        ),
      },
      {
        h: "13. Cambios en estos Términos",
        body: (
          <p>
            Podemos actualizar estos Términos ocasionalmente. La fecha de “Última
            actualización” reflejará cualquier cambio y anunciaremos los cambios
            sustanciales en el sitio web o por email cuando proceda. El uso
            continuado del servicio tras la entrada en vigor de los cambios
            implica que aceptas los Términos actualizados.
          </p>
        ),
      },
      {
        h: "14. Ley Aplicable",
        body: (
          <p>
            Estos Términos se rigen por la legislación española, sin atender a
            las normas de conflicto de leyes. Las controversias se someterán a
            los tribunales competentes de España, sin perjuicio de los derechos
            imperativos como consumidor que puedas tener en tu país de
            residencia.
          </p>
        ),
      },
      {
        h: "15. Contacto",
        body: (
          <p>
            Para cualquier consulta sobre estos Términos, escríbenos a{" "}
            <ContactEmail lang="es" />{contactPhoneTail("es")}
          </p>
        ),
      },
    ],
  },
  va: {
    title: "Condicions del Servici",
    lastUpdated: "Última actualització: 29 de maig de 2026",
    intro:
      "Estes Condicions del Servici (“Condicions”) regulen el teu accés i ús d'ExpressAi (operadora d'expressai.bot, d'ara en avant “nosaltres”), inclosos el nostre lloc web, el panell i els agents d'IA de WhatsApp Business que operem en nom teu. En crear un compte o utilitzar el servici, acceptes estes Condicions.",
    backHome: "← Tornar a l'inici",
    sections: [
      {
        h: "1. Qui Som",
        body: (
          <>
            <p>
              El servici el presta <strong>ExpressAi</strong>, operadora del
              lloc web <strong>expressai.bot</strong> i proveïdora
              d&apos;agents d&apos;IA per WhatsApp Business per a negocis
              locals i turisme a Benicàssim, Espanya.
            </p>
            <ul className="list-disc pl-6 mt-3 space-y-1">
              <li>Email: <ContactEmail lang="va" /></li>
              {CONTACT_PHONE && <li>Espanya: {CONTACT_PHONE}</li>}
            </ul>
          </>
        ),
      },
      {
        h: "2. El Servici",
        body: (
          <>
            <p>
              ExpressAi permet als negocis configurar i operar assistents
              d&apos;IA que atenen els seus clients per WhatsApp. El servici
              inclou:
            </p>
            <ul className="list-disc pl-6 mt-3 space-y-1.5">
              <li>
                Un panell per a crear agents, definir la seua personalitat,
                gestionar una base de coneixement i revisar converses.
              </li>
              <li>
                La connexió d&apos;un número de WhatsApp Business mitjançant
                l&apos;onboarding oficial de Meta, inclosa la Coexistència, en
                la qual el teu número existent es compartix entre l&apos;app de
                WhatsApp Business i la Cloud API.
              </li>
              <li>
                Integracions opcionals (com Google Calendar, Gmail o un
                compte de correu connectat) que decidisques activar. Un
                compte de correu connectat pot enviar missatges en el teu nom
                i, quan li ho demanes al teu assistent, llegir els missatges
                d&apos;eixa bústia i detectar les respostes als correus que
                l&apos;assistent va enviar; no s&apos;emmagatzema el
                contingut d&apos;eixos missatges als nostres servidors.
              </li>
            </ul>
            <p className="mt-3">
              Podem afegir, canviar o eliminar funcions amb el temps. Avisarem
              amb antelació raonable dels canvis substancials que et
              perjudiquen.
            </p>
          </>
        ),
      },
      {
        h: "3. Comptes i Requisits",
        body: (
          <>
            <p>
              Per a utilitzar el panell has de crear un compte, ser major de 18
              anys (o tindre la majoria d&apos;edat al teu país) i estar
              autoritzat per a actuar en nom del negoci que representes. Et
              compromets a:
            </p>
            <ul className="list-disc pl-6 mt-3 space-y-1.5">
              <li>Facilitar informació de compte i de negoci veraç.</li>
              <li>
                Mantindre la confidencialitat de les teues credencials i no
                compartir el teu compte.
              </li>
              <li>
                Ser responsable de tota l&apos;activitat realitzada amb el teu
                compte.
              </li>
            </ul>
            <p className="mt-3">
              Avisa&apos;ns al més prompte possible a <ContactEmail lang="va" /> si
              sospites un ús no autoritzat del teu compte.
            </p>
          </>
        ),
      },
      {
        h: "4. WhatsApp, Meta i Condicions de Tercers",
        body: (
          <>
            <p>
              El servici es basa en la plataforma WhatsApp Business
              proporcionada per Meta Platforms Ireland Ltd. En connectar un
              número també acceptes complir amb:
            </p>
            <ul className="list-disc pl-6 mt-3 space-y-1.5">
              <li>
                La{" "}
                <a
                  href="https://www.whatsapp.com/legal/business-policy"
                  target="_blank"
                  rel="noopener noreferrer"
                  className="text-[#25D366] underline"
                >
                  Política de Missatgeria de WhatsApp Business
                </a>{" "}
                i la{" "}
                <a
                  href="https://business.whatsapp.com/policy"
                  target="_blank"
                  rel="noopener noreferrer"
                  className="text-[#25D366] underline"
                >
                  Política de Comerç
                </a>
                .
              </li>
              <li>
                Les condicions de plataforma i de desenvolupador aplicables de
                Meta.
              </li>
              <li>
                Les condicions de qualsevol integració de tercers que actives
                (per exemple, servicis de Google).
              </li>
            </ul>
            <p className="mt-3">
              Ens autoritzes, com a proveïdor tecnològic teu, a accedir al teu
              Compte de WhatsApp Business i al número connectat i a
              gestionar-los en nom teu, únicament per a prestar el servici. Pots
              revocar este accés en qualsevol moment desconnectant el número o
              tancant el teu compte.
            </p>
          </>
        ),
      },
      {
        h: "5. Ús Acceptable",
        body: (
          <>
            <p>Et compromets a no utilitzar el servici per a:</p>
            <ul className="list-disc pl-6 mt-3 space-y-1.5">
              <li>
                Enviar spam, missatges massius no sol·licitats o missatges sense
                base jurídica ni el consentiment requerit.
              </li>
              <li>
                Difondre contingut il·lícit, fraudulent, enganyós, assetjador o
                que infringisca drets.
              </li>
              <li>
                Vulnerar la privacitat o els drets dels destinataris, o tractar
                les seues dades sense una base jurídica vàlida.
              </li>
              <li>
                Realitzar enginyeria inversa, interrompre, sobrecarregar o
                intentar accessos no autoritzats al servici o a la seua
                infraestructura.
              </li>
              <li>Falsejar la teua identitat o suplantar un altre negoci.</li>
            </ul>
            <p className="mt-3">
              Eres responsable del contingut que envien els teus agents i
              d&apos;obtindre qualsevol consentiment necessari dels teus
              clients. Podem suspendre o limitar el servici per a protegir els
              usuaris, complir les polítiques de Meta o frenar abusos.
            </p>
          </>
        ),
      },
      {
        h: "6. El Teu Contingut i les Teues Dades",
        body: (
          <>
            <p>
              Conserves la titularitat del contingut que aportes: ajustos de
              l&apos;agent, base de coneixement, prompts i els missatges
              intercanviats amb els teus clients. Ens concedixes una llicència
              limitada per a allotjar i tractar eixe contingut segons siga
              necessari per a operar el servici.
            </p>
            <p className="mt-3">
              El tractament de dades personals es descriu en la nostra{" "}
              <Link href={localeHref("/privacy-policy", "va")} className="text-[#25D366] underline">
                Política de Privacitat
              </Link>
              . Eres el responsable del tractament de les dades personals dels
              teus clients i de disposar d&apos;una base jurídica per a
              tractar-les; nosaltres actuem com a encarregat del tractament.
            </p>
          </>
        ),
      },
      {
        h: "7. Tarifes i Pagament",
        body: (
          <>
            <p>
              Alguns plans o funcions són de pagament. Quan s&apos;apliquen
              tarifes, acceptes pagar els preus i les condicions de facturació
              indicats en contractar o en la teua comanda. Tin en compte que els
              missatges enviats per la Cloud API de WhatsApp poden comportar
              càrrecs propis de Meta basats en converses, independents de les
              nostres tarifes.
            </p>
            <p className="mt-3">
              Llevat que s&apos;indique el contrari o ho exigisca la llei, les
              tarifes no són reemborsables. Podem modificar els preus amb un
              avís previ raonable per a períodes de facturació futurs.
            </p>
          </>
        ),
      },
      {
        h: "8. Disponibilitat del Servici",
        body: (
          <p>
            Procurem mantindre el servici disponible i fiable, però no garantim
            un funcionament ininterromput o lliure d&apos;errors. El servici pot
            no estar disponible temporalment per manteniment, actualitzacions o
            per factors aliens al nostre control, incloses caigudes de Meta,
            WhatsApp, proveïdors d&apos;IA o la infraestructura
            d&apos;allotjament.
          </p>
        ),
      },
      {
        h: "9. Propietat Intel·lectual",
        body: (
          <p>
            El servici, inclosos el seu programari, disseny i marca, és
            propietat d&apos;ExpressAi i està protegit per les lleis de
            propietat intel·lectual. Estes Condicions no et concedixen cap dret
            sobre les nostres marques ni per a copiar, modificar o redistribuir
            el servici llevat del que estiga expressament permés.
          </p>
        ),
      },
      {
        h: "10. Renúncies de Garantia",
        body: (
          <p>
            El servici es presta “tal com és” i “segons disponibilitat”. Les
            respostes generades per IA poden ser inexactes o incompletes; eres
            responsable de revisar i, quan siga procedent, supervisar el
            resultat de l&apos;agent. En la mesura permesa per la llei,
            renunciem a tota garantia implícita, incloses les de comerciabilitat
            i idoneïtat per a un fi concret.
          </p>
        ),
      },
      {
        h: "11. Limitació de Responsabilitat",
        body: (
          <p>
            En la màxima mesura permesa per la llei, ExpressAi no serà
            responsable de danys indirectes, incidentals, especials o
            conseqüents, ni de la pèrdua de beneficis, ingressos o dades. Cap
            disposició d&apos;estes Condicions limita la responsabilitat que no
            puga excloure&apos;s segons la llei aplicable, inclosos els drets
            imperatius de protecció al consumidor.
          </p>
        ),
      },
      {
        h: "12. Suspensió i Terminació",
        body: (
          <>
            <p>
              Pots deixar d&apos;utilitzar el servici i tancar el teu compte en
              qualsevol moment. Podem suspendre o cancel·lar el teu accés si
              incomplixes substancialment estes Condicions, generes risc o
              exposició jurídica, o vulneres les polítiques de Meta.
            </p>
            <p className="mt-3">
              En finalitzar, s&apos;extingix el teu dret a utilitzar el servici.
              Eliminarem o retornarem les teues dades d&apos;acord amb la nostra{" "}
              <Link href={localeHref("/privacy-policy", "va")} className="text-[#25D366] underline">
                Política de Privacitat
              </Link>{" "}
              i amb els terminis de conservació aplicables.
            </p>
          </>
        ),
      },
      {
        h: "13. Canvis en estes Condicions",
        body: (
          <p>
            Podem actualitzar estes Condicions ocasionalment. La data
            d&apos;“Última actualització” reflectirà qualsevol canvi i
            anunciarem els canvis substancials en el lloc web o per email quan
            siga procedent. L&apos;ús continuat del servici després de
            l&apos;entrada en vigor dels canvis implica que acceptes les
            Condicions actualitzades.
          </p>
        ),
      },
      {
        h: "14. Llei Aplicable",
        body: (
          <p>
            Estes Condicions es regixen per la legislació espanyola, sense
            atendre les normes de conflicte de lleis. Les controvèrsies se
            sotmetran als tribunals competents d&apos;Espanya, sense perjudici
            dels drets imperatius com a consumidor que pugues tindre al teu país
            de residència.
          </p>
        ),
      },
      {
        h: "15. Contacte",
        body: (
          <p>
            Per a qualsevol consulta sobre estes Condicions, escriu-nos a{" "}
            <ContactEmail lang="va" />{contactPhoneTail("va")}
          </p>
        ),
      },
    ],
  },
};

function TermsOfServiceContent() {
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

export default function TermsOfServicePage({ initialLang }: { initialLang?: Lang }) {
  return (
    <LanguageProvider initialLang={initialLang} localeRouted>
      <TermsOfServiceContent />
    </LanguageProvider>
  );
}
