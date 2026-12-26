---
title: Vincula tu número de propietario
description: Activa el acceso de administrador de WhatsApp por bot con un código y confirmación por correo electrónico.
translation: generated
source_hash: cbd9cd9da6e5e999bd696e5822edb523b76e03b077c46b77b2f30ad4934188d6
---

Vincula tu número personal de WhatsApp para gestionar un bot desde el chat. La vinculación es independiente para cada bot y no concede acceso a otros bots de tu cuenta.

## Prepara y vincula

El bot necesita un número de WhatsApp conectado, y tu teléfono debe usar un número distinto.

1. En **Configuración** de este bot, abre **Integraciones** y busca **Acceso admin por WhatsApp**.
2. Selecciona **Vincular mi teléfono**.
3. Desde tu número personal de WhatsApp, envía el código al número de WhatsApp de este bot en un plazo de 10 minutos. En el teléfono, **Enviar por WhatsApp** abre el chat con el código ya escrito.
4. Abre el correo de confirmación, enviado a la dirección con la que inicias sesión, y confirma a través de su enlace en un plazo de 15 minutos. Enviar solo el código no activa el acceso.

El bot no necesita una cuenta de correo para esto. Cuando se vincula o desvincula un teléfono, ExpressAi avisa por correo a la dirección con la que inicias sesión, y también al correo de notificación del bot si es distinto.

Vuelve a la tarjeta y comprueba **Número vinculado**. Después, escribe al bot desde ese número y pídele un resumen general. No uses la línea vinculada del propietario para probar la experiencia del cliente; utiliza una cuenta diferente.

Si el correo no llega, revisa el spam y la bandeja de entrada de la dirección con la que inicias sesión. En una instancia autoalojada, quien la administra debe configurar antes el correo de la plataforma. Los enlaces caducados requieren un nuevo intento de vinculación. Nunca compartas un código o un enlace de confirmación con alguien a quien no pretendas autorizar.

## Desvincula de forma segura

Elige **Desvincular número** para eliminar el acceso de administrador de ese número a este bot. Se rechazan las acciones que esperan aprobación, se borran los recordatorios y se restablece el contexto de la IA de administración. Los mensajes existentes se conservan; el antiguo hilo del propietario puede aparecer en el panel etiquetado como desvinculado. No se convierte en destinatario de anuncios por el mero hecho de que se haya retirado el acceso.

Vincular otro teléfono hace lo mismo con el anterior.

Lee [capacidades del asistente](/es/owner-assistant/capabilities/) y [reglas de confirmación](/es/owner-assistant/confirmations-and-commands/) antes de solicitar acciones.