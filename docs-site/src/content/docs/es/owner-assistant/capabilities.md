---
title: Qué puede hacer el asistente del propietario
description: Comprenda las herramientas, acciones inmediatas y límites de permisos del asistente del propietario.
translation: generated
source_hash: 4756f9eeb2de61ac45a002f83741a38e6aef22db9d7c2f431c18778ae332bcfc
---

El asistente del propietario responde en el panel, en **Pregunta por tu negocio**, y en el teléfono que [vincule a este bot](/es/owner-assistant/link-number/), por texto o nota de voz. Es independiente del asistente de clientes y trabaja con los datos de este bot y las cuentas conectadas.

## Pedir ayuda

- Obtenga un resumen del negocio, métricas y las automatizaciones disponibles del bot.
- Lea la configuración de automatizaciones compatible y cámbiela con su aprobación. Los cambios siguen requiriendo la función correspondiente y una configuración válida.
- Programe un recordatorio puntual para usted, incluso cuando los recordatorios diarios de clientes estén desactivados. Si la hora programada cae más de 24 horas después de su último mensaje de WhatsApp, se necesita la plantilla `owner_reminder` aprobada en el idioma del asistente. Sin ella, recibirá el recordatorio cuando vuelva a escribirle.
- Cree un evento de Google Calendar usando el calendario seleccionado para este bot.
- Liste las conversaciones recientes de clientes y lea un hilo para entender qué ha ocurrido.
- Lea el conocimiento del sitio web guardado, busque en la web e inspeccione páginas públicas.
- Busque y lea correos electrónicos cuando la lectura de la bandeja de entrada esté habilitada; redacte un correo nuevo o una respuesta para su aprobación.

Cuando una respuesta se basa en páginas web, las fuentes del asistente se verifican automáticamente. Una afirmación que la página citada no respalde claramente se incluye al final de la respuesta bajo **⚠️ Couldn't confirm from the source:**; compruébelas antes de actuar en consecuencia.

Sea específico sobre fechas, destinatarios y qué configuración cambiar. Las horas usan el reloj del negocio; los cambios de zona horaria para recordatorios, cierre de pedidos u horario de atención pueden afectar a ese reloj. Pida al asistente que indique la zona horaria si una hora es relevante.

## Le recuerda a usted

El asistente guarda datos que usted le indica —sus proveedores, cómo prefiere los informes, quién es su contable— y los usa más adelante sin que se le pida. Diga "recuerda que…" para guardar algo de forma intencionada, o "olvida…" para eliminarlo. Para ver o editar todo lo guardado, abra **Conversaciones**, seleccione su hilo de propietario y use el panel **Memory**, como en la [memoria del cliente](/es/conversations/customer-memory/).

La memoria tiene los mismos límites que la memoria del cliente (hasta 20 datos). `/reset`, **Reset chat memory** y desvincular el número la borran. Pertenece al hilo del propietario vinculado: si vincula un número de teléfono distinto, el asistente empieza con la memoria vacía.

## Responder a visitantes del sitio web

Si el widget de chat de su sitio web está conectado mediante la [API de chat web](/es/developers/rest-api/), un visitante que pide hablar con una persona llega a usted aquí. Cada mensaje de un visitante llega como **🌐 Web #CÓDIGO · nombre**, donde el código permite distinguir a los visitantes. Para responder, **deslice para responder** (swipe-reply) a ese mensaje en WhatsApp: su respuesta va directamente a la ventana de chat del visitante y el asistente no la ve. Un mensaje que envíe sin citar el mensaje de un visitante llega al asistente como de costumbre.

Fuera de la ventana de 24 horas de WhatsApp, recibirá una alerta por visitante en su lugar, y los mensajes retenidos llegarán la próxima vez que escriba al bot. Cada visitante también aparece en **Conversaciones** con una insignia **Web**, para que también pueda responder desde el panel.

## Trabajar en segundo plano

Para algo más grande que una sola respuesta —una búsqueda larga de proveedores, leer una semana de conversaciones, comparar varios sitios web—, el asistente indicará que está trabajando en ello en segundo plano y le responderá en el mismo chat cuando termine. Pregunte "¿cómo va?" en cualquier momento, o dígale que lo cancele.

## Respetar los límites

Leer información, programar su recordatorio y crear un evento de calendario se ejecutan directamente. Los correos, los cambios de automatización, los cambios y cancelaciones de calendario y los conocimientos nuevos esperan su aprobación. La facturación, las claves de API, eliminar el bot y vincular un teléfono solo están en el panel. Existe un límite de seguridad de 200 turnos de IA del propietario al día; las búsquedas pueden tardar más que un chat normal.

El asistente no puede usar un número de teléfono buscado para contacto en frío por WhatsApp. WhatsApp exige una autorización previa (opt-in), y la mensajería de Instagram solo puede responder a conversaciones iniciadas por la otra persona. Un identificador público no constituye permiso ni un destino de API para mensajes directos no solicitados.

No gestiona publicaciones de Instagram Lab ni envía anuncios del panel a través del chat. Revise los datos buscados y los destinatarios de correo antes de aprobar un contacto saliente; un borrador no es prueba de envío.

Consulte [confirmaciones y comandos](/es/owner-assistant/confirmations-and-commands/) y [correo electrónico y alertas](/es/owner-assistant/email-and-alerts/).