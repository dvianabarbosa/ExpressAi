---
title: Recibir alertas de actividad de clientes
description: Reciba un resumen de WhatsApp cuando los clientes visiten o necesiten su atención personal.
translation: generated
source_hash: 93fdc6235fc8efce63607fcb8d102bc671406f2725bd20b0253a674173d2ac18
---

translation: generated

**Alertas de actividad de clientes** le mantiene informado sin enviar una notificación separada por cada mensaje de cliente.

## Antes de empezar

Vincule el número de administrador de WhatsApp de este asistente en **Configuración**, **Integraciones**, **Acceso de administrador de WhatsApp**. La vinculación termina con un enlace de confirmación enviado por correo a la dirección con la que inicia sesión. El interruptor de alerta por sí solo no es suficiente.

## Pasos

1. Abra **Configuración**, **Automatizaciones** y, a continuación, **Alertas de actividad de clientes**.
2. Marque **Activado**; esta función está activada de forma predeterminada.
3. En **Sobre qué alertar**, escriba `ALL` para visitas de clientes, `NEW_ONLY` para clientes nuevos, o `HANDOFF_ONLY` para conversaciones que necesitan una persona.
4. Elija **Guardar cambios**.
5. Haga que un cliente de prueba escriba al asistente y compruebe el chat de WhatsApp vinculado para ver el resumen.

## Resultado y límites

Una nueva visita significa un primer mensaje o un regreso tras al menos una hora de silencio. La actividad ordinaria espera aproximadamente tres minutos antes de agruparse y la plataforma comprueba una vez por minuto, por lo que puede esperar el resumen **entre tres y cuatro minutos después del primer mensaje del cliente** (un cliente que escribe a las 19:17 aparece en su chat sobre las 19:21). Los traspasos son elegibles en la siguiente comprobación de minuto. Los mensajes de contactos silenciados también pueden aparecer en el resumen, según el alcance seleccionado.

Fuera de su propia ventana de 24 horas de WhatsApp, la entrega necesita una plantilla de alerta de actividad aprobada. De lo contrario, las alertas esperan hasta que usted escriba al asistente; las alertas de más de 24 horas caducan. Esto es un resumen, no una notificación de emergencia inmediata garantizada.

## Próximos pasos

Abra la [bandeja de entrada](/es/conversations/inbox/) para gestionar una solicitud y, a continuación, [reanude las respuestas](/es/conversations/pause-and-resume/) cuando termine.