---
title: Vincula tu número de propietario
description: Gestiona tus asistentes desde tu propio WhatsApp, con un contacto para toda la cuenta o una vinculación por bot.
translation: generated
source_hash: bc25da3d74a5aaf20a8c5e02a09900ad304a53a6498a8d47aa466a98992e32a1
---

Vincula tu número personal de WhatsApp para gestionar tus asistentes desde el chat. Hay dos formas, y el panel muestra la que te corresponde:

- **Un contacto para toda la cuenta.** ExpressAi te da un número de WhatsApp al que escribir, y una sola vinculación cubre todos tus asistentes. Abre **Cuenta**: si ves **Gestiona desde WhatsApp**, usa esta forma.
- **Una vinculación por bot.** Escribes al número del propio bot, y cada bot se vincula por separado. Usa esta forma si **Cuenta** te envía a tus bots, o mientras se prepara tu contacto.

## Vincula tu cuenta

Para esto, tus asistentes no necesitan un número de WhatsApp conectado. Usa tu WhatsApp personal, no un número en el que responda uno de tus asistentes.

1. En el panel, abre **Cuenta** y busca **Gestiona desde WhatsApp**.
2. Selecciona **Vincular mi teléfono**.
3. Escanea el código QR con tu teléfono, o selecciona **Enviar por WhatsApp** si ya estás en él. Envía el mensaje tal cual, en un plazo de 10 minutos.
4. Abre el correo de confirmación, enviado a la dirección con la que inicias sesión, y confirma a través de su enlace en un plazo de 15 minutos. Enviar solo el mensaje no activa el acceso.

También puedes empezar desde la página de un asistente: arrastra el asistente al teléfono, o selecciona **Pasar a mi teléfono**, y continúa desde el paso 3.

WhatsApp muestra entonces **✅ Teléfono vinculado**, y la tarjeta muestra **Número vinculado**. Guarda el número como contacto y pide un resumen general por texto o nota de voz.

Si tienes varios asistentes, el chat te pregunta a cuál te refieres. Envía `/bots` para cambiar. Un teléfono solo puede gestionar una cuenta. Si ya estaba vinculado a uno de tus bots, esa vinculación pasa a tu cuenta.

Quien tenga ese teléfono podrá leer las conversaciones de tus clientes.

## Vincula un solo bot

El bot necesita un número de WhatsApp conectado, y tu teléfono debe usar un número distinto.

1. En **Configuración** de este bot, abre **Integraciones** y busca **Acceso admin por WhatsApp**.
2. Selecciona **Vincular mi teléfono**.
3. Desde tu número personal de WhatsApp, envía el código al número de WhatsApp de este bot en un plazo de 10 minutos. En el teléfono, **Enviar por WhatsApp** abre el chat con el código ya escrito.
4. Abre el correo de confirmación, enviado a la dirección con la que inicias sesión, y confirma a través de su enlace en un plazo de 15 minutos. Enviar solo el código no activa el acceso.

El bot no necesita una cuenta de correo para esto. Cuando se vincula o desvincula un teléfono, ExpressAi avisa por correo a la dirección con la que inicias sesión, y también al correo de notificación del bot si es distinto.

Vuelve a la tarjeta y comprueba **Número vinculado**. Después, escribe al bot desde ese número y pídele un resumen general. No uses la línea vinculada del propietario para probar la experiencia del cliente; utiliza una cuenta diferente.

## Si algo falla

- **«Algo ha fallado» en Acceso admin por WhatsApp.** Recarga la página. Si tu cuenta acaba de recibir su propio contacto, los bots ya no se pueden vincular uno a uno: abre **Cuenta** y vincula allí tu teléfono.
- **El código no es válido o ha caducado.** Genera otro en el panel y envíalo sin cambiar el mensaje.
- **El chat solo responde que vincules tu teléfono.** Escribes desde un teléfono que no está vinculado, o aún no has abierto el correo de confirmación.

Si el correo no llega, revisa el spam y la bandeja de entrada de la dirección con la que inicias sesión. En una instancia autoalojada, quien la administra debe configurar antes el correo de la plataforma. Los enlaces caducados requieren un nuevo intento de vinculación. Nunca compartas un código o un enlace de confirmación con alguien a quien no pretendas autorizar.

## Desvincula de forma segura

Elige **Desvincular número** para eliminar el acceso de administrador de ese número a este bot. Se rechazan las acciones que esperan aprobación, se borran los recordatorios y se restablece el contexto de la IA de administración. Los mensajes existentes se conservan; el antiguo hilo del propietario puede aparecer en el panel etiquetado como desvinculado. No se convierte en destinatario de anuncios por el mero hecho de que se haya retirado el acceso.

Para el contacto de la cuenta, selecciona **Desvincular** en **Cuenta** o envía `/unlink` en el chat. Ocurre lo mismo en todos tus asistentes.

Vincular otro teléfono hace lo mismo con el anterior.

Lee [capacidades del asistente](/es/owner-assistant/capabilities/) y [reglas de confirmación](/es/owner-assistant/confirmations-and-commands/) antes de solicitar acciones.