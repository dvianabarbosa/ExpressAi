---
title: Programar anuncios recurrentes
description: Envía un anuncio guardado de WhatsApp en los días de la semana seleccionados y revisa cada ejecución.
translation: generated
source_hash: 9d66ffcfa34679641da57b74835329f5bce23f2c7ad9227af76ed58f32ff7216
---

Los anuncios programados repiten una plantilla, una audiencia y un conjunto de valores guardados. Son programaciones semanales recurrentes, no un selector de fecha puntual.

## Antes de empezar

Tu asistente necesita tener WhatsApp conectado, una plantilla aprobada y la automatización **Anuncios programados** disponible. Confirma el permiso de marketing y la zona horaria prevista antes de activar una programación.

## Pasos

1. Abre **Configuración**, **Automatizaciones**, y luego configura **Anuncios programados**.
2. Elige **+ Nueva programación** y asígnale un **Nombre** reconocible.
3. Selecciona la plantilla, rellena todas las variables y revisa la vista previa.
4. Configura **Días de la semana**, **Hora de envío** y **Zona horaria**. Comprueba explícitamente la zona horaria; el nuevo formulario comienza con `Europe/Madrid`.
5. Elige **Todos los contactos suscritos (incluidos los futuros)** u **Solo los contactos seleccionados**. La primera audiencia se amplía a medida que aparecen nuevas conversaciones elegibles.
6. Activa **Activo** y elige **Guardar programación**. Edítala más tarde para desmarcar **Activo** y guarda cuando quieras pausarla.

## Resultado y límites

Cada ejecución utiliza los valores guardados y aparece en los informes de anuncios cuando se envía. El envío se produce después de la hora elegida en una comprobación periódica, no necesariamente en el minuto exacto, y como máximo una vez por día local programado.

Las bajas y los chats ocultos se excluyen en el momento del envío; pausar o silenciar por sí solo no excluye a un cliente. El modo vacaciones suprime los anuncios programados. **Último envío** no es prueba de que todos los destinatarios hayan recibido el mensaje.

## Próximos pasos

Revisa [los informes de entrega y las reglas de audiencia](/es/announcements/send/) y el [modo vacaciones](/es/automations/vacation-mode/).