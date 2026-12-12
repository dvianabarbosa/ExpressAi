---
title: Activar los recordatorios de citas
description: Recuerda a los clientes antes de una reserva realizada en el chat y, opcionalmente, refléjala en Google Calendar.
translation: generated
source_hash: 6ac565688ffcaaad70839edd8e8042229074d61ede1f96472008f9cc7a564e97
---

**Recordatorios de citas** guarda las reservas con fecha realizadas con el asistente y envía un recordatorio antes de la cita, la entrega o la visita.

## Antes de empezar

La automatización debe estar disponible para tu asistente y WhatsApp debe estar conectado. Google Calendar es opcional: conéctalo si quieres que las reservas se copien en el calendario elegido. Esto no convierte todos los eventos existentes de Google Calendar en recordatorios para clientes.

## Pasos

1. Abre **Configuración**, **Automatizaciones** y, después, **Recordatorios de citas**.
2. Selecciona **Habilitado** y configura **Horas de recordatorio antes**. Elige entre 1 y 168 horas; el valor predeterminado es 24.
3. Elige una **Plantilla de recordatorio** aprobada y verifica el **Idioma de la plantilla**.
4. Completa las **Variables de la plantilla** en el orden de la plantilla. Los valores admitidos incluyen `{{name}}`, `{{summary}}` y `{{when}}`, separados por comas.
5. Selecciona **Guardar cambios**.
6. Realiza una reserva de prueba en WhatsApp con una fecha y hora claras. Comprueba la confirmación del asistente y, si está conectado, el calendario seleccionado.

## Resultado y límites

Una plantilla aprobada permite enviar recordatorios fuera de la ventana de 24 horas del cliente. Sin ella, los recordatorios solo pueden llegar a clientes activos recientemente. Las conversaciones en pausa se omiten y no se envían recordatorios para citas que ya han pasado.

Desactivar la automatización detiene los envíos pendientes mientras esté desactivada. El modo de vacaciones no suprime automáticamente los recordatorios de citas para las reservas existentes. Mantén coherentes la zona horaria de tu negocio y cualquier zona horaria específica del recordatorio.

## Próximos pasos

Compara los [recordatorios solicitados por el cliente](/es/automations/daily-reminder/) y revisa el [modo de vacaciones](/es/automations/vacation-mode/).