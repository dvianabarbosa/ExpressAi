---
title: Confirmaciones y comandos
description: Apruebe o rechace lo que propone el asistente y use los comandos de chat del propietario.
translation: generated
source_hash: 4e4eeb820ef8e5bd217382d3e21031c42b82edf4be7090f5d536a92b97cd4461
---

Algunas acciones solo se ejecutan después de que usted las apruebe: enviar o responder correos, cambiar o cancelar un evento de calendario, cambiar una automatización, añadir algo a lo que sabe el asistente y cambiar o restaurar sus instrucciones o ajustes. La regla es la misma en WhatsApp y en el panel, y no se puede desactivar pidiéndoselo al asistente.

Una tarea en segundo plano nunca envía nada por sí sola: informa de borradores y hallazgos cuando responde, y el envío sigue necesitando esta misma aprobación.

## Aprobar o rechazar

El asistente muestra exactamente lo que va a ocurrir, con dos botones: **Aprobar** y **Rechazar**. Cada par corresponde a una sola acción, así que puede haber varias esperando a la vez. Una acción se ejecuta como máximo una vez y caduca a los 7 días.

En WhatsApp también puede escribir la respuesta cuando hay una sola acción esperando y se mostró hace menos de 10 minutos: exactamente `YES`, `SI` o `SÍ` la aprueba, y exactamente `NO` la rechaza. En otro caso, el asistente vuelve a mostrar los botones. Cualquier otro mensaje, como `sí, mándalo`, se trata como un mensaje normal: no se ejecuta nada y la acción sigue esperando.

Una nota de voz puede pedir algo, pero nunca aprueba ni rechaza.

Compruebe el mensaje de resultado, no solo la propuesta. El asistente guarda un registro de lo que se ejecutó, lo que usted rechazó y lo que caducó, incluso después de reiniciar la memoria del chat.

Para eliminar el asistente o borrar todas las conversaciones de clientes, deje solo esa propuesta pendiente. Escriba `/clear <nombre exacto del asistente>` en el mismo chat y sustituya el texto entre signos por el nombre que aparece en la propuesta. Después pulse **Aprobar** en los diez minutos siguientes. Si cambian el objetivo o los destinatarios, pida otra propuesta. Si desconoce el resultado, compruébelo en el panel antes de repetir.

## Comandos del propietario

- `/bot`: reanuda las conversaciones pausadas elegibles para este bot. Omite los contactos pausados por la lista de contactos silenciados.
- `/bot <number>`: reanuda la conversación de ese número y quita el silencio de su entrada de contacto. Sustituya el marcador de posición por el número completo, incluido el prefijo de país.
- `/reset`: rechaza todas las acciones que esperan en este chat y reinicia la memoria conversacional del asistente del propietario, incluidos los datos guardados. Los mensajes y el historial de acciones se conservan; esto no deshace un email ni un evento de calendario.
- `/bots`: elige con qué asistente hablas. Solo en el [contacto de la cuenta](/es/owner-assistant/link-number/).
- `/unlink`: retira el acceso de este teléfono a tu cuenta. Solo en el contacto de la cuenta.

Estos comandos requieren el número de propietario vinculado. **Reset chat memory** en **WhatsApp admin access** ofrece la alternativa de reinicio desde el panel. Los eventos de calendario nuevos y los recordatorios para usted se ejecutan sin aprobación; redacte esas solicitudes con cuidado.

Consulte [pause and resume](/es/conversations/pause-and-resume/) para conocer la toma de control manual y el comportamiento de los contactos silenciados.