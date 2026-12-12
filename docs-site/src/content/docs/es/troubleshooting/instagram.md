---
title: Solucionar problemas de Instagram
description: Diferenciar entre fallos de conexión de Instagram, mensajes directos y publicación.
translation: generated
source_hash: 8a252196d43b1eb4dd2f07a4e28346a89260aa95fa4e9b7ebcc24c90f2d4ce82
---

Primero identifica qué falló: conectar la cuenta, responder a un DM, generar una obra de arte o publicar una publicación guardada. Estos usan permisos diferentes y pueden fallar de forma independiente.

## Conexión y mensajes directos

Comprueba la cuenta de Instagram conectada del bot y utiliza una cuenta profesional compatible. Vuelve a conectarla si el acceso fue revocado, la cuenta cambió o Meta solicita una nueva autorización. Concede los permisos solicitados para las funciones que pretendes usar; que el perfil sea visible por sí solo no demuestra que la mensajería o el acceso de publicación funcionen.

Prueba enviando un nuevo DM desde una cuenta diferente. El asistente no puede buscar un nombre de usuario público e iniciar una conversación no solicitada. La API de Instagram solo puede responder en una conversación iniciada por la otra persona, sujeta a las restricciones de mensajería de Meta.

En una configuración de Meta de desarrollo o solo para probadores, figurar como probador no siempre es suficiente: la cuenta invitada debe aceptar la invitación, y el acceso de la app no aprobado puede seguir excluyendo a clientes normales. Pide a soporte que verifique el modo de la app y la aprobación de permisos si las pruebas solo funcionan para cuentas seleccionadas. No añadas clientes como probadores como solución alternativa en producción.

## Instagram Lab

Si **Generar publicación** no está disponible, comprueba el aviso de disponibilidad del Lab y el contador mensual de generaciones. La publicación de publicaciones existentes y la generación de nuevas obras de arte son operaciones independientes. Si la generación falla, usa **Reintentar** cuando se ofrezca y espera el resultado.

En caso de fallo de publicación, lee **Instagram lo rechazó:**, verifica la cuenta conectada y los permisos de publicación, y guarda las ediciones pendientes antes de reintentar. Las exportaciones retocadas deben ser JPEG, de exactamente 1080 por 1350 píxeles y como máximo 8 MB. Comprueba Instagram después de un resultado de publicación incierto antes de volver a enviarlo.

Consulta [Conexión de Instagram](/es/getting-started/connect-instagram/) y [programación y publicación](/es/instagram-lab/schedule-and-publish/). Informa del paso que falló, la hora, el estado y el error, sin tokens de acceso ni DMs privados.