"use client";

import Link from "next/link";
import ContactEmail from "@/components/ContactEmail";
import CurrentYear from "@/components/CurrentYear";
import Navbar from "@/components/Navbar";
import { CONTACT_PHONE, contactPhoneTail, operatorName } from "@/lib/operator-info";
import { LanguageProvider, useLanguage, pick, type Lang } from "@/lib/language-context";

const t = {
  en: {
    title: "Privacy Policy",
    lastUpdated: "Last updated: May 31, 2026",
    intro:
      "This Privacy Policy describes how ExpressAi (operating expressai.bot, hereafter “we”, “us”, “our”) collects, uses, and protects personal information when you visit our website, contact us, or interact with our WhatsApp Business AI agents.",
    backHome: "← Back to home",
    sections: [
      {
        h: "1. Data Controller",
        body: (
          <>
            <p>
              The data controller is <strong>{operatorName("en")}</strong>, trading as{" "}
              <strong>ExpressAi</strong>, operating the website{" "}
              <strong>expressai.bot</strong> and providing AI agents over
              WhatsApp Business for local businesses and tourism in Benicàssim,
              Spain.
            </p>
            <ul className="list-disc pl-6 mt-3 space-y-1">
              <li>Email: <ContactEmail lang="en" /></li>
              {CONTACT_PHONE && <li>Spain: {CONTACT_PHONE}</li>}
            </ul>
            <p className="mt-3">
              <strong>Data protection contact:</strong> for any question about
              how your personal data is processed, or to exercise your rights,
              contact us at{" "}
              <ContactEmail lang="en" />
              .
            </p>
          </>
        ),
      },
      {
        h: "2. Personal Data We Collect",
        body: (
          <>
            <p>We collect information in the following categories:</p>
            <ul className="list-disc pl-6 mt-3 space-y-1.5">
              <li>
                <strong>Contact information:</strong> name, email, phone number,
                business name.
              </li>
              <li>
                <strong>Business information:</strong> industry, role, type of
                services offered, business hours.
              </li>
              <li>
                <strong>Communication data:</strong> messages exchanged via
                WhatsApp, email, or website forms — including any media,
                attachments, and the WhatsApp profile information shared by your
                device (display name, profile picture, phone number).
              </li>
              <li>
                <strong>Service configuration data:</strong> agent settings,
                knowledge base content, prompts, and integrations you configure
                in our dashboard.
              </li>
              <li>
                <strong>Connected email account:</strong> if you connect an
                email account integration, the AI assistant reads messages in
                that mailbox only when you ask it to, and can detect replies to
                emails the assistant sent on your behalf. Message content from
                that mailbox is processed to answer your request and is not
                stored on our servers.
              </li>
              <li>
                <strong>Technical data:</strong> IP address, browser type,
                device, pages visited, timestamps, and basic analytics events.
              </li>
            </ul>
          </>
        ),
      },
      {
        h: "3. Purpose and Legal Basis for Processing",
        body: (
          <>
            <p>
              We process personal data under the following GDPR lawful bases:
            </p>
            <ul className="list-disc pl-6 mt-3 space-y-1.5">
              <li>
                <strong>Contractual necessity:</strong> to deliver the AI agent
                service you have requested, respond to demo requests, and
                operate your account.
              </li>
              <li>
                <strong>Legitimate interest:</strong> answering tourism and
                local-business queries on WhatsApp, securing our website,
                improving service quality, and preventing abuse.
              </li>
              <li>
                <strong>Consent:</strong> marketing communications and
                non-essential cookies. You can withdraw consent at any time.
              </li>
              <li>
                <strong>Legal obligation:</strong> tax, accounting, and any
                applicable record-keeping or law-enforcement requirements.
              </li>
            </ul>
          </>
        ),
      },
      {
        h: "4. WhatsApp Business & Meta Platforms",
        body: (
          <>
            <p>
              Our service uses the WhatsApp Business Platform provided by Meta
              Platforms Ireland Ltd. When you message us on WhatsApp:
            </p>
            <ul className="list-disc pl-6 mt-3 space-y-1.5">
              <li>
                Your messages, phone number, and WhatsApp profile information
                are processed by Meta Platforms in accordance with{" "}
                <a
                  href="https://www.whatsapp.com/legal/privacy-policy"
                  target="_blank"
                  rel="noopener noreferrer"
                  className="text-[#25D366] underline"
                >
                  WhatsApp&apos;s Privacy Policy
                </a>
                .
              </li>
              <li>
                Replies may be generated by an AI assistant. You will be
                informed at the start of the conversation, and you can request
                human assistance at any time by replying with “human” or
                “agente”.
              </li>
              <li>
                Conversation content is processed to generate responses and may
                be stored in encrypted form to maintain context, audit quality,
                and improve the service.
              </li>
              <li>
                WhatsApp communication with us is voluntary. You may stop the
                conversation at any time by writing “stop” or by blocking the
                number.
              </li>
            </ul>
          </>
        ),
      },
      {
        h: "5. Data Sharing & Third Parties",
        body: (
          <>
            <p>We may share data with the following categories of recipients:</p>
            <ul className="list-disc pl-6 mt-3 space-y-1.5">
              <li>
                <strong>Meta Platforms</strong> — for delivery and processing of
                WhatsApp messages.
              </li>
              <li>
                <strong>AI providers</strong> (such as OpenAI and Anthropic) —
                to generate AI responses; messages are sent over encrypted
                channels and are not used to train their public models when
                processed via the business APIs we use.
              </li>
              <li>
                <strong>Hosting and infrastructure providers</strong> (such as
                AWS, in the EU region where possible) — to host the
                application and store data securely.
              </li>
              <li>
                <strong>Email and analytics providers</strong> — to send
                operational emails and measure traffic.
              </li>
              <li>
                <strong>Local businesses</strong> you choose to contact through
                our WhatsApp bot — only the information necessary to fulfil
                your request is forwarded.
              </li>
              <li>
                <strong>Authorities</strong> — when required by law or legal
                process.
              </li>
            </ul>
            <p className="mt-3">
              We do <strong>not sell</strong> your personal data, and we do not
              use it for automated decision-making with legal or similarly
              significant effects.
            </p>
          </>
        ),
      },
      {
        h: "6. International Data Transfers",
        body: (
          <p>
            Our infrastructure is hosted in the European Union where possible.
            Some processors (such as Meta and AI providers) may process data in
            the United States or other jurisdictions. Such transfers are
            safeguarded by the EU-US Data Privacy Framework and/or Standard
            Contractual Clauses, in accordance with GDPR.
          </p>
        ),
      },
      {
        h: "7. Data Retention",
        body: (
          <>
            <p>We keep personal data only for as long as necessary:</p>
            <ul className="list-disc pl-6 mt-3 space-y-1.5">
              <li>
                <strong>Client and contract data:</strong> duration of the
                relationship plus 6 years.
              </li>
              <li>
                <strong>Demo requests and website submissions:</strong> up to 12
                months.
              </li>
              <li>
                <strong>WhatsApp conversation logs:</strong> up to 12 months,
                unless a longer period is required by law.
              </li>
              <li>
                <strong>Tax and accounting records:</strong> 5–10 years per
                Spanish law.
              </li>
            </ul>
          </>
        ),
      },
      {
        h: "8. Your Rights",
        body: (
          <>
            <p>Under GDPR you have the right to:</p>
            <ul className="list-disc pl-6 mt-3 space-y-1.5">
              <li>Access, rectify, and erase your personal data.</li>
              <li>Restrict or object to processing.</li>
              <li>Data portability.</li>
              <li>Withdraw consent at any time.</li>
              <li>
                Lodge a complaint with the Spanish Data Protection Agency (AEPD,{" "}
                <a
                  href="https://www.aepd.es"
                  target="_blank"
                  rel="noopener noreferrer"
                  className="text-[#25D366] underline"
                >
                  aepd.es
                </a>
                ).
              </li>
            </ul>
            <p className="mt-3">
              To exercise any of these rights, email{" "}
              <ContactEmail lang="en" />
              . We respond within 30 days.
            </p>
          </>
        ),
      },
      {
        h: "9. Cookies & Tracking Technologies",
        body: (
          <p>
            Our website uses essential cookies (no consent required) and
            optional analytics and marketing cookies (consent required). You can
            manage your choices through the cookie banner shown on first visit,
            or by clearing site data in your browser to see the banner again.
          </p>
        ),
      },
      {
        h: "10. Data Security",
        body: (
          <p>
            We protect your data with TLS encryption in transit, encrypted
            storage at rest, role-based access controls, and confidentiality
            agreements with our processors. API keys you upload are encrypted
            before reaching our database.
          </p>
        ),
      },
      {
        h: "11. Children's Privacy",
        body: (
          <p>
            Our service is not directed at individuals under 16. If we learn
            that we have inadvertently collected personal data from a child, we
            will delete it promptly upon notification.
          </p>
        ),
      },
      {
        h: "12. Changes to This Policy",
        body: (
          <p>
            We may update this Privacy Policy from time to time to reflect
            changes in our practices or applicable law. The “Last updated” date
            at the top will reflect any change; material changes will be
            announced on the website or by email when appropriate.
          </p>
        ),
      },
      {
        h: "13. Contact",
        body: (
          <p>
            For any question about this Policy or to exercise your rights,
            contact us at{" "}
            <ContactEmail lang="en" />{contactPhoneTail("en")}
          </p>
        ),
      },
    ],
  },
  es: {
    title: "Política de Privacidad",
    lastUpdated: "Última actualización: 31 de mayo de 2026",
    intro:
      "Esta Política de Privacidad describe cómo ExpressAi (operadora de expressai.bot, en adelante “nosotros”) recopila, usa y protege la información personal cuando visitas nuestro sitio web, te pones en contacto con nosotros o interactúas con nuestros agentes IA en WhatsApp Business.",
    backHome: "← Volver al inicio",
    sections: [
      {
        h: "1. Responsable del Tratamiento",
        body: (
          <>
            <p>
              La responsable del tratamiento es <strong>{operatorName("es")}</strong>,
              que opera bajo el nombre comercial <strong>ExpressAi</strong>,
              titular del sitio web <strong>expressai.bot</strong> y
              proveedora de agentes IA por WhatsApp Business para negocios
              locales y turismo en Benicàssim, España.
            </p>
            <ul className="list-disc pl-6 mt-3 space-y-1">
              <li>Email: <ContactEmail lang="es" /></li>
              {CONTACT_PHONE && <li>España: {CONTACT_PHONE}</li>}
            </ul>
            <p className="mt-3">
              <strong>Contacto de protección de datos:</strong> para cualquier
              consulta sobre cómo se tratan tus datos personales, o para ejercer
              tus derechos, escríbenos a{" "}
              <ContactEmail lang="es" />
              .
            </p>
          </>
        ),
      },
      {
        h: "2. Datos Personales que Recopilamos",
        body: (
          <>
            <p>Recopilamos información en las siguientes categorías:</p>
            <ul className="list-disc pl-6 mt-3 space-y-1.5">
              <li>
                <strong>Información de contacto:</strong> nombre, email,
                teléfono, nombre del negocio.
              </li>
              <li>
                <strong>Información del negocio:</strong> sector, cargo, tipo de
                servicios, horario.
              </li>
              <li>
                <strong>Datos de comunicación:</strong> mensajes intercambiados
                por WhatsApp, email o formularios — incluidos archivos
                adjuntos y la información de perfil de WhatsApp compartida por
                tu dispositivo (nombre, foto de perfil, número de teléfono).
              </li>
              <li>
                <strong>Datos de configuración del servicio:</strong> ajustes
                del agente, base de conocimiento, prompts e integraciones que
                configures en nuestro panel.
              </li>
              <li>
                <strong>Cuenta de correo conectada:</strong> si conectas una
                integración de cuenta de correo, el asistente de IA lee los
                mensajes de ese buzón solo cuando se lo pides, y puede detectar
                las respuestas a los correos que el asistente envió en tu
                nombre. El contenido de esos mensajes se procesa para responder
                a tu solicitud y no se almacena en nuestros servidores.
              </li>
              <li>
                <strong>Datos técnicos:</strong> dirección IP, tipo de
                navegador, dispositivo, páginas visitadas, marcas de tiempo y
                eventos básicos de analítica.
              </li>
            </ul>
          </>
        ),
      },
      {
        h: "3. Finalidad y Base Legal del Tratamiento",
        body: (
          <>
            <p>
              Tratamos los datos personales bajo las siguientes bases legales
              del RGPD:
            </p>
            <ul className="list-disc pl-6 mt-3 space-y-1.5">
              <li>
                <strong>Necesidad contractual:</strong> para prestar el servicio
                de agente IA que has solicitado, atender solicitudes de demo y
                gestionar tu cuenta.
              </li>
              <li>
                <strong>Interés legítimo:</strong> responder consultas
                turísticas y de negocios locales por WhatsApp, proteger nuestro
                sitio, mejorar la calidad del servicio y prevenir abusos.
              </li>
              <li>
                <strong>Consentimiento:</strong> comunicaciones de marketing y
                cookies no esenciales. Puedes retirar el consentimiento en
                cualquier momento.
              </li>
              <li>
                <strong>Obligación legal:</strong> obligaciones fiscales,
                contables, de conservación de registros o requerimientos
                legales.
              </li>
            </ul>
          </>
        ),
      },
      {
        h: "4. WhatsApp Business y Meta Platforms",
        body: (
          <>
            <p>
              Nuestro servicio utiliza la plataforma WhatsApp Business
              proporcionada por Meta Platforms Ireland Ltd. Cuando nos escribes
              por WhatsApp:
            </p>
            <ul className="list-disc pl-6 mt-3 space-y-1.5">
              <li>
                Tus mensajes, número de teléfono y datos de perfil de WhatsApp
                son tratados por Meta Platforms conforme a la{" "}
                <a
                  href="https://www.whatsapp.com/legal/privacy-policy"
                  target="_blank"
                  rel="noopener noreferrer"
                  className="text-[#25D366] underline"
                >
                  Política de Privacidad de WhatsApp
                </a>
                .
              </li>
              <li>
                Las respuestas pueden ser generadas por un asistente de IA. Te
                lo indicaremos al inicio de la conversación y podrás solicitar
                atención humana en cualquier momento respondiendo “humano” o
                “agente”.
              </li>
              <li>
                El contenido de la conversación se trata para generar respuestas
                y puede almacenarse de forma cifrada para mantener contexto,
                auditar calidad y mejorar el servicio.
              </li>
              <li>
                Comunicarte con nosotros por WhatsApp es voluntario. Puedes
                detener la conversación en cualquier momento escribiendo “stop”
                o bloqueando el número.
              </li>
            </ul>
          </>
        ),
      },
      {
        h: "5. Compartición de Datos y Terceros",
        body: (
          <>
            <p>
              Podemos compartir datos con las siguientes categorías de
              destinatarios:
            </p>
            <ul className="list-disc pl-6 mt-3 space-y-1.5">
              <li>
                <strong>Meta Platforms</strong> — para la entrega y tratamiento
                de mensajes de WhatsApp.
              </li>
              <li>
                <strong>Proveedores de IA</strong> (como OpenAI y Anthropic) —
                para generar respuestas; los mensajes se envían por canales
                cifrados y no se utilizan para entrenar sus modelos públicos
                cuando se procesan a través de las APIs de negocio que
                utilizamos.
              </li>
              <li>
                <strong>Proveedores de hosting e infraestructura</strong> (como
                AWS, en región UE cuando es posible) — para alojar la aplicación
                y almacenar datos de forma segura.
              </li>
              <li>
                <strong>Proveedores de email y analítica</strong> — para enviar
                emails operativos y medir el tráfico.
              </li>
              <li>
                <strong>Negocios locales</strong> que decidas contactar a través
                de nuestro bot de WhatsApp — solo se reenvía la información
                necesaria para atender tu solicitud.
              </li>
              <li>
                <strong>Autoridades</strong> — cuando lo exija la ley o un
                requerimiento legal.
              </li>
            </ul>
            <p className="mt-3">
              <strong>No vendemos</strong> tus datos personales y no los usamos
              para decisiones automatizadas con efectos jurídicos o
              significativos para ti.
            </p>
          </>
        ),
      },
      {
        h: "6. Transferencias Internacionales de Datos",
        body: (
          <p>
            Nuestra infraestructura se aloja en la Unión Europea cuando es
            posible. Algunos encargados (como Meta o proveedores de IA) pueden
            tratar datos en Estados Unidos u otras jurisdicciones. Tales
            transferencias se protegen mediante el EU-US Data Privacy Framework
            y/o Cláusulas Contractuales Tipo, conforme al RGPD.
          </p>
        ),
      },
      {
        h: "7. Plazos de Conservación",
        body: (
          <>
            <p>
              Conservamos los datos personales solo durante el tiempo
              necesario:
            </p>
            <ul className="list-disc pl-6 mt-3 space-y-1.5">
              <li>
                <strong>Datos de cliente y contrato:</strong> duración de la
                relación más 6 años.
              </li>
              <li>
                <strong>Solicitudes de demo y formularios web:</strong> hasta 12
                meses.
              </li>
              <li>
                <strong>Registros de conversaciones de WhatsApp:</strong> hasta
                12 meses, salvo que la ley exija un plazo mayor.
              </li>
              <li>
                <strong>Registros fiscales y contables:</strong> 5–10 años
                según la legislación española.
              </li>
            </ul>
          </>
        ),
      },
      {
        h: "8. Tus Derechos",
        body: (
          <>
            <p>Conforme al RGPD, tienes derecho a:</p>
            <ul className="list-disc pl-6 mt-3 space-y-1.5">
              <li>Acceder, rectificar y suprimir tus datos personales.</li>
              <li>Limitar u oponerte al tratamiento.</li>
              <li>Portabilidad de los datos.</li>
              <li>Retirar el consentimiento en cualquier momento.</li>
              <li>
                Presentar una reclamación ante la Agencia Española de Protección
                de Datos (AEPD,{" "}
                <a
                  href="https://www.aepd.es"
                  target="_blank"
                  rel="noopener noreferrer"
                  className="text-[#25D366] underline"
                >
                  aepd.es
                </a>
                ).
              </li>
            </ul>
            <p className="mt-3">
              Para ejercer cualquiera de estos derechos, escribe a{" "}
              <ContactEmail lang="es" />
              . Respondemos en un plazo de 30 días.
            </p>
          </>
        ),
      },
      {
        h: "9. Cookies y Tecnologías de Seguimiento",
        body: (
          <p>
            Nuestro sitio web usa cookies esenciales (no requieren
            consentimiento) y cookies opcionales de analítica y marketing
            (requieren consentimiento). Puedes gestionar tu elección desde el
            banner de cookies que aparece en la primera visita, o borrando los
            datos del sitio en tu navegador para verlo de nuevo.
          </p>
        ),
      },
      {
        h: "10. Seguridad de los Datos",
        body: (
          <p>
            Protegemos tus datos con cifrado TLS en tránsito, almacenamiento
            cifrado en reposo, controles de acceso por roles y acuerdos de
            confidencialidad con nuestros encargados. Las claves API que subes
            se cifran antes de llegar a nuestra base de datos.
          </p>
        ),
      },
      {
        h: "11. Privacidad de Menores",
        body: (
          <p>
            Nuestro servicio no está dirigido a menores de 16 años. Si
            descubrimos que hemos recopilado datos personales de un menor sin
            consentimiento adecuado, los eliminaremos a la mayor brevedad tras
            la notificación.
          </p>
        ),
      },
      {
        h: "12. Cambios en esta Política",
        body: (
          <p>
            Podemos actualizar esta Política de Privacidad ocasionalmente para
            reflejar cambios en nuestras prácticas o en la normativa aplicable.
            La fecha de “Última actualización” en la parte superior reflejará
            cualquier cambio; los cambios sustanciales se anunciarán en el
            sitio web o por email cuando proceda.
          </p>
        ),
      },
      {
        h: "13. Contacto",
        body: (
          <p>
            Para cualquier consulta sobre esta Política o para ejercer tus
            derechos, escríbenos a{" "}
            <ContactEmail lang="es" />{contactPhoneTail("es")}
          </p>
        ),
      },
    ],
  },
  va: {
    title: "Política de Privacitat",
    lastUpdated: "Última actualització: 31 de maig de 2026",
    intro:
      "Esta Política de Privacitat descriu com ExpressAi (operadora d'expressai.bot, d'ara en avant “nosaltres”) recull, utilitza i protegix la informació personal quan visites el nostre lloc web, contactes amb nosaltres o interactues amb els nostres agents d'IA en WhatsApp Business.",
    backHome: "← Tornar a l'inici",
    sections: [
      {
        h: "1. Responsable del Tractament",
        body: (
          <>
            <p>
              La responsable del tractament és <strong>{operatorName("es")}</strong>, que
              opera sota el nom comercial <strong>ExpressAi</strong>, titular
              del lloc web <strong>expressai.bot</strong> i proveïdora
              d&apos;agents d&apos;IA per WhatsApp Business per a negocis
              locals i turisme a Benicàssim, Espanya.
            </p>
            <ul className="list-disc pl-6 mt-3 space-y-1">
              <li>Email: <ContactEmail lang="va" /></li>
              {CONTACT_PHONE && <li>Espanya: {CONTACT_PHONE}</li>}
            </ul>
            <p className="mt-3">
              <strong>Contacte de protecció de dades:</strong> per a qualsevol
              consulta sobre com es tracten les teues dades personals, o per a
              exercir els teus drets, escriu-nos a{" "}
              <ContactEmail lang="va" />
              .
            </p>
          </>
        ),
      },
      {
        h: "2. Dades Personals que Recollim",
        body: (
          <>
            <p>Recollim informació en les categories següents:</p>
            <ul className="list-disc pl-6 mt-3 space-y-1.5">
              <li>
                <strong>Informació de contacte:</strong> nom, email, telèfon,
                nom del negoci.
              </li>
              <li>
                <strong>Informació del negoci:</strong> sector, càrrec, tipus de
                servicis, horari.
              </li>
              <li>
                <strong>Dades de comunicació:</strong> missatges intercanviats
                per WhatsApp, email o formularis — inclosos els fitxers
                adjunts i la informació del perfil de WhatsApp compartida pel
                teu dispositiu (nom, foto de perfil, número de telèfon).
              </li>
              <li>
                <strong>Dades de configuració del servici:</strong> ajustos de
                l&apos;agent, base de coneixement, prompts i integracions que
                configures en el nostre panell.
              </li>
              <li>
                <strong>Compte de correu connectat:</strong> si connectes una
                integració de compte de correu, l&apos;assistent d&apos;IA
                llig els missatges d&apos;eixa bústia només quan li ho
                demanes, i pot detectar les respostes als correus que
                l&apos;assistent va enviar en el teu nom. El contingut d&apos;eixos
                missatges es processa per a respondre a la teua sol·licitud i
                no s&apos;emmagatzema als nostres servidors.
              </li>
              <li>
                <strong>Dades tècniques:</strong> adreça IP, tipus de navegador,
                dispositiu, pàgines visitades, marques de temps i esdeveniments
                bàsics d&apos;analítica.
              </li>
            </ul>
          </>
        ),
      },
      {
        h: "3. Finalitat i Base Jurídica del Tractament",
        body: (
          <>
            <p>
              Tractem les dades personals a l&apos;empara de les bases
              jurídiques següents del RGPD:
            </p>
            <ul className="list-disc pl-6 mt-3 space-y-1.5">
              <li>
                <strong>Necessitat contractual:</strong> per a prestar el
                servici d&apos;agent d&apos;IA que has sol·licitat, atendre les
                sol·licituds de demo i gestionar el teu compte.
              </li>
              <li>
                <strong>Interés legítim:</strong> respondre consultes
                turístiques i de negocis locals per WhatsApp, protegir el nostre
                lloc web, millorar la qualitat del servici i previndre abusos.
              </li>
              <li>
                <strong>Consentiment:</strong> comunicacions de màrqueting i
                cookies no essencials. Pots retirar el consentiment en qualsevol
                moment.
              </li>
              <li>
                <strong>Obligació legal:</strong> obligacions fiscals,
                comptables, de conservació de registres o requeriments legals.
              </li>
            </ul>
          </>
        ),
      },
      {
        h: "4. WhatsApp Business i Meta Platforms",
        body: (
          <>
            <p>
              El nostre servici utilitza la plataforma WhatsApp Business
              proporcionada per Meta Platforms Ireland Ltd. Quan ens escrius per
              WhatsApp:
            </p>
            <ul className="list-disc pl-6 mt-3 space-y-1.5">
              <li>
                Els teus missatges, el número de telèfon i les dades del perfil
                de WhatsApp són tractats per Meta Platforms d&apos;acord amb la{" "}
                <a
                  href="https://www.whatsapp.com/legal/privacy-policy"
                  target="_blank"
                  rel="noopener noreferrer"
                  className="text-[#25D366] underline"
                >
                  Política de Privacitat de WhatsApp
                </a>
                .
              </li>
              <li>
                Les respostes poden ser generades per un assistent d&apos;IA.
                T&apos;ho indicarem a l&apos;inici de la conversa i podràs
                sol·licitar atenció humana en qualsevol moment responent
                “humano” o “agente”.
              </li>
              <li>
                El contingut de la conversa es tracta per a generar respostes i
                pot emmagatzemar-se de forma xifrada per a mantindre el context,
                auditar la qualitat i millorar el servici.
              </li>
              <li>
                Comunicar-te amb nosaltres per WhatsApp és voluntari. Pots
                detindre la conversa en qualsevol moment escrivint “stop” o
                bloquejant el número.
              </li>
            </ul>
          </>
        ),
      },
      {
        h: "5. Compartició de Dades i Tercers",
        body: (
          <>
            <p>
              Podem compartir dades amb les categories de destinataris següents:
            </p>
            <ul className="list-disc pl-6 mt-3 space-y-1.5">
              <li>
                <strong>Meta Platforms</strong> — per a l&apos;entrega i el
                tractament dels missatges de WhatsApp.
              </li>
              <li>
                <strong>Proveïdors d&apos;IA</strong> (com OpenAI i Anthropic) —
                per a generar respostes; els missatges s&apos;envien per canals
                xifrats i no s&apos;utilitzen per a entrenar els seus models
                públics quan es processen a través de les APIs de negoci que
                utilitzem.
              </li>
              <li>
                <strong>Proveïdors d&apos;hosting i infraestructura</strong>{" "}
                (com AWS, en regió UE quan és possible) — per a allotjar
                l&apos;aplicació i emmagatzemar les dades de forma segura.
              </li>
              <li>
                <strong>Proveïdors d&apos;email i analítica</strong> — per a
                enviar emails operatius i mesurar el trànsit.
              </li>
              <li>
                <strong>Negocis locals</strong> amb els quals decidisques
                contactar a través del nostre bot de WhatsApp — només es
                reenvia la informació necessària per a atendre la teua
                sol·licitud.
              </li>
              <li>
                <strong>Autoritats</strong> — quan ho exigisca la llei o un
                requeriment legal.
              </li>
            </ul>
            <p className="mt-3">
              <strong>No venem</strong> les teues dades personals i no les usem
              per a decisions automatitzades amb efectes jurídics o
              significatius per a tu.
            </p>
          </>
        ),
      },
      {
        h: "6. Transferències Internacionals de Dades",
        body: (
          <p>
            La nostra infraestructura s&apos;allotja a la Unió Europea quan és
            possible. Alguns encarregats del tractament (com Meta o els
            proveïdors d&apos;IA) poden tractar dades als Estats Units o en
            altres jurisdiccions. Estes transferències es protegixen mitjançant
            l&apos;EU-US Data Privacy Framework i/o les Clàusules Contractuals
            Tipus, d&apos;acord amb el RGPD.
          </p>
        ),
      },
      {
        h: "7. Terminis de Conservació",
        body: (
          <>
            <p>
              Conservem les dades personals només durant el temps necessari:
            </p>
            <ul className="list-disc pl-6 mt-3 space-y-1.5">
              <li>
                <strong>Dades de client i contracte:</strong> duració de la
                relació més 6 anys.
              </li>
              <li>
                <strong>Sol·licituds de demo i formularis web:</strong> fins a
                12 mesos.
              </li>
              <li>
                <strong>Registres de converses de WhatsApp:</strong> fins a 12
                mesos, llevat que la llei exigisca un termini major.
              </li>
              <li>
                <strong>Registres fiscals i comptables:</strong> 5–10 anys
                segons la legislació espanyola.
              </li>
            </ul>
          </>
        ),
      },
      {
        h: "8. Els Teus Drets",
        body: (
          <>
            <p>D&apos;acord amb el RGPD, tens dret a:</p>
            <ul className="list-disc pl-6 mt-3 space-y-1.5">
              <li>
                Accedir a les teues dades personals, rectificar-les i
                suprimir-les.
              </li>
              <li>Limitar el tractament o oposar-t&apos;hi.</li>
              <li>Portabilitat de les dades.</li>
              <li>Retirar el consentiment en qualsevol moment.</li>
              <li>
                Presentar una reclamació davant l&apos;Agència Espanyola de
                Protecció de Dades (AEPD,{" "}
                <a
                  href="https://www.aepd.es"
                  target="_blank"
                  rel="noopener noreferrer"
                  className="text-[#25D366] underline"
                >
                  aepd.es
                </a>
                ).
              </li>
            </ul>
            <p className="mt-3">
              Per a exercir qualsevol d&apos;estos drets, escriu a{" "}
              <ContactEmail lang="va" />
              . Responem en un termini de 30 dies.
            </p>
          </>
        ),
      },
      {
        h: "9. Cookies i Tecnologies de Seguiment",
        body: (
          <p>
            El nostre lloc web utilitza cookies essencials (no requerixen
            consentiment) i cookies opcionals d&apos;analítica i màrqueting
            (requerixen consentiment). Pots gestionar la teua elecció des del
            bàner de cookies que apareix en la primera visita, o esborrant les
            dades del lloc web en el teu navegador per a tornar a veure&apos;l.
          </p>
        ),
      },
      {
        h: "10. Seguretat de les Dades",
        body: (
          <p>
            Protegim les teues dades amb xifratge TLS en trànsit,
            emmagatzematge xifrat en repòs, controls d&apos;accés per rols i
            acords de confidencialitat amb els nostres encarregats del
            tractament. Les claus API que puges es xifren abans d&apos;arribar a
            la nostra base de dades.
          </p>
        ),
      },
      {
        h: "11. Privacitat dels Menors",
        body: (
          <p>
            El nostre servici no està dirigit a menors de 16 anys. Si descobrim
            que hem recollit dades personals d&apos;un menor sense el
            consentiment adequat, les eliminarem al més prompte possible després
            de la notificació.
          </p>
        ),
      },
      {
        h: "12. Canvis en esta Política",
        body: (
          <p>
            Podem actualitzar esta Política de Privacitat ocasionalment per a
            reflectir canvis en les nostres pràctiques o en la normativa
            aplicable. La data d&apos;“Última actualització” de la part superior
            reflectirà qualsevol canvi; els canvis substancials s&apos;anunciaran
            en el lloc web o per email quan siga procedent.
          </p>
        ),
      },
      {
        h: "13. Contacte",
        body: (
          <p>
            Per a qualsevol consulta sobre esta Política o per a exercir els
            teus drets, escriu-nos a{" "}
            <ContactEmail lang="va" />{contactPhoneTail("va")}
          </p>
        ),
      },
    ],
  },
};

function PrivacyPolicyContent() {
  const { lang, localeLink } = useLanguage();
  const s = pick(t, lang);

  return (
    <div className="min-h-screen bg-white text-zinc-900 font-sans">
      <Navbar />
      <main className="pt-32 pb-24 px-6">
        <div className="max-w-3xl mx-auto">
          <Link
            href={localeLink("/")}
            className="text-sm text-zinc-500 hover:text-zinc-800"
          >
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
                <h2 className="text-xl font-bold text-zinc-900 mb-3">
                  {sec.h}
                </h2>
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

export default function PrivacyPolicyPage({ initialLang }: { initialLang?: Lang }) {
  return (
    <LanguageProvider initialLang={initialLang} localeRouted>
      <PrivacyPolicyContent />
    </LanguageProvider>
  );
}
