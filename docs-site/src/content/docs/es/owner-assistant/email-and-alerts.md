---
title: Correo electrónico y alertas al propietario
description: Habilite la lectura de correo, apruebe el envío de correos y comprenda los tiempos de las alertas de WhatsApp.
translation: generated
source_hash: 60b5317b90131f2b1fd1695921f67f30bfa1c49c3a688c5b7aa7f7861cdbc66a
---

El asistente del propietario utiliza la conexión de correo electrónico de este bot, no una bandeja de entrada compartida de ExpressAi. Conecte Gmail o SMTP en **Configuración**, **Integraciones** para el envío. Para buscar y leer correo, habilite la lectura de la bandeja de entrada en la tarjeta **Email** utilizando el método de contraseña de aplicación y la configuración IMAP del proveedor.

## Trabajar con el correo electrónico

Solicite una búsqueda acotada y luego pida leer o responder a un resultado. Las búsquedas devuelven como máximo 15 encabezados de mensajes, y el texto de los mensajes está limitado a 4.000 caracteres, por lo que un resultado puede no representar un correo largo completo o un adjunto.

Tanto el envío de correos como las respuestas necesitan su [aprobación](/es/owner-assistant/confirmations-and-commands/) y comparten un límite de 20 correos por día para el bot. Los envíos del propietario no están restringidos por la lista de destinatarios permitidos de correo del cliente; verifique los destinatarios usted mismo. Con la lectura IMAP habilitada en la cuenta de Email, esa cuenta tiene prioridad sobre el antiguo OAuth de Gmail para el envío, manteniendo las respuestas en la misma bandeja de entrada.

## Comprender las alertas

Las respuestas a correos realmente enviados por el asistente del propietario pueden desencadenar una alerta de WhatsApp. Esto utiliza información de encadenamiento de correos, por lo que no es una notificación para cada mensaje no relacionado en su bandeja de entrada.

Las alertas de actividad del cliente están controladas por la automatización **Owner activity alerts**. Combinan visitas, actividad de contactos silenciados y traspasos en un resumen en lugar de notificar en cada burbuja. Los traspasos son elegibles en la siguiente comprobación por minuto; la actividad ordinaria espera al menos tres minutos. El alcance seleccionado puede excluir eventos.

### Cuándo esperar el resumen

El resumen deliberadamente no es instantáneo. Una visita de un cliente se agrupa durante tres minutos para que varios clientes que llegan juntos generen un solo mensaje, y la plataforma comprueba una vez por minuto, por lo que el resumen llega a su chat de administrador **entre tres y cuatro minutos después del primer mensaje del cliente**. Ejemplo: un cliente escribe a las 19:17, el asistente le responde de inmediato, y su resumen llega a las 19:21. Un traspaso omite la espera de tres minutos y se envía en la siguiente comprobación por minuto.

Solo cuenta como visita: el primer mensaje del cliente en toda la conversación, o su primer mensaje tras al menos una hora de silencio. Un cliente que sigue conversando dentro de esa hora no desencadena otro resumen. Si comprueba el chat de administrador antes de que se haya enviado el resumen, pregúntele al asistente "¿qué pasó hoy?"; lee la misma actividad y puede decirle quién escribió incluso antes de que llegue el resumen.

Dentro de la ventana de servicio de 24 horas de WhatsApp, las alertas pueden usar texto ordinario. Fuera de ella, necesitan una plantilla aprobada; de lo contrario, esperan a su próximo mensaje. Las alertas de actividad del cliente caducan a las 24 horas. Se requiere un número de administrador vinculado para estas notificaciones de WhatsApp al propietario.

Consulte [reglas de confirmación](/es/owner-assistant/confirmations-and-commands/) y [configuración de actividad del propietario](/es/automations/owner-activity-alerts/).