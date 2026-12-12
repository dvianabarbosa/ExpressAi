---
title: Confirmaciones y comandos
description: Confirme las acciones de email con exactitud, cancele de forma segura y use los comandos de chat del propietario.
translation: generated
source_hash: ed1ac50d8275ecd33e277e4d89f3953cd66e8ba02bcadc00633684ea1aa4a916
---

Los envíos y respuestas de email quedan pendientes de aprobación en lugar de enviarse de inmediato. Solo puede haber una acción pendiente en un hilo del propietario, y caduca a los 10 minutos. Un borrador de sustitución reemplaza a la acción anterior.

Una tarea en segundo plano nunca envía nada por sí sola: informa de borradores y hallazgos cuando responde, y el envío —de email o de otro tipo— sigue pasando por este mismo flujo de acción confirmada en el chat.

## Confirmar o cancelar

Para ejecutar una acción pendiente en vivo, su siguiente mensaje debe contener exactamente `YES`, `SI` o `SÍ`. La coincidencia ignora mayúsculas/minúsculas y los espacios en blanco circundantes. Palabras adicionales, puntuación o emojis no cuentan. Por ejemplo, `sí, mándalo` cancela; el portugués `SIM` no se acepta.

Cualquier otra cosa cancela la acción pendiente. El asistente informa de la cancelación y puede entonces responder al nuevo mensaje, pero el borrador antiguo no se envía. Si la acción caducó, solicite un nuevo borrador y apruebe ese. Un YES sin una acción pendiente en vivo no puede autorizar un borrador antiguo.

Compruebe la respuesta de ejecución, no solo el email propuesto anteriormente. El asistente conserva evidencia de las acciones ejecutadas, canceladas, reemplazadas y caducadas, incluso después de un reinicio de la memoria del chat.

## Comandos del propietario

- `/bot`: reanuda las conversaciones pausadas elegibles para este bot. Omite los contactos pausados por la lista de contactos silenciados.
- `/bot <number>`: reanuda la conversación de ese número y quita el silencio de su entrada de contacto. Sustituya el marcador de posición por el número completo, incluido el prefijo de país.
- `/reset`: cancela una acción pendiente y reinicia la memoria conversacional del asistente del propietario, incluidos los datos guardados. Los mensajes y el historial de acciones se conservan; esto no deshace un email ni un evento de calendario.

Estos comandos requieren el número de propietario vinculado. **Reset chat memory** en **WhatsApp admin access** ofrece la alternativa de reinicio desde el panel. Los cambios habituales de automatización, los eventos de calendario y los recordatorios del propietario no están sujetos a la confirmación con YES; redacte las solicitudes con cuidado.

Consulte [pause and resume](/es/conversations/pause-and-resume/) para conocer la toma de control manual y el comportamiento de los contactos silenciados.