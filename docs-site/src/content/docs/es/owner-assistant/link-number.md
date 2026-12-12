---
title: Vincula tu número de propietario
description: Activa el acceso de administrador de WhatsApp por bot con un código y confirmación por correo electrónico.
translation: generated
source_hash: d0e13115df7fcce8da26e67eb4699627c3bb89212e38d2085861a3f3120a8a23
---

translation: generated

Vincula tu número personal de WhatsApp para gestionar un bot desde el chat. La vinculación es independiente para cada bot y no concede acceso a otros bots de tu cuenta.

## Prepara y vincula

1. En **Configuración**, **General** de este bot, define el correo electrónico de notificación con una bandeja de entrada que controles.
2. En **Integraciones**, conecta Gmail o una cuenta de correo SMTP para este mismo bot. ExpressAi usa esa conexión para enviar la confirmación.
3. Busca **Acceso de administrador de WhatsApp** y selecciona **Generar código de enlace**.
4. Desde tu número personal de WhatsApp, envía el código al número de WhatsApp de este bot en un plazo de 10 minutos.
5. Abre el correo de confirmación y completa la confirmación a través de su enlace en un plazo de 15 minutos. Enviar solo el código no activa el acceso.

Vuelve a la tarjeta y comprueba **Número vinculado**. Después, escribe al bot desde ese número y pídele un resumen general. No uses la línea vinculada del propietario para probar la experiencia del cliente; utiliza una cuenta diferente.

Si el correo no llega, revisa el spam, la dirección de notificación y la conexión de correo electrónico del bot. Los enlaces caducados requieren un nuevo intento de vinculación. Nunca compartas un código o un enlace de confirmación con alguien a quien no pretendas autorizar.

## Desvincula de forma segura

Elige **Desvincular número** para eliminar el acceso de administrador de ese número a este bot. Se borran las acciones y los recordatorios pendientes del propietario, y se restablece el contexto de la IA de administración. Los mensajes existentes se conservan; el antiguo hilo del propietario puede aparecer en el panel etiquetado como desvinculado. No se convierte en destinatario de anuncios por el mero hecho de que se haya retirado el acceso.

Lee [capacidades del asistente](/es/owner-assistant/capabilities/) y [reglas de confirmación](/es/owner-assistant/confirmations-and-commands/) antes de solicitar acciones.