---
title: Plantillas de mensajes de WhatsApp
description: Crea y revisa plantillas aprobadas por Meta para anuncios y mensajes fuera de la ventana de servicio.
translation: generated
source_hash: 2b0c6d4dd1f10aabcdff8be4dd8992c417404766818581692dfe141fbc452cd0
---

Una plantilla es un formato de mensaje revisado por Meta. WhatsApp requiere una plantilla aprobada para enviar un mensaje a un cliente fuera de la ventana de 24 horas posterior a su último mensaje. La aprobación no sustituye el consentimiento para recibir marketing, y la entrega de plantillas puede implicar cargos de Meta.

## Preparar y enviar

1. [Conecta WhatsApp](/es/getting-started/connect-whatsapp/) y abre **Configuración**, luego **Plantillas**. Confirma que la cuenta de WhatsApp Business mostrada pertenece a este asistente. Si la cuenta falta o es incorrecta, resuelve la conexión antes de crear plantillas.
2. En **Crear una plantilla**, introduce un nombre usando letras minúsculas, dígitos y guiones bajos. Elige la categoría y el idioma adecuados.
3. Escribe el cuerpo. Usa variables numeradas como `{{1}}` y `{{2}}` solo donde el envío vaya a proporcionar un valor, y facilita los valores de ejemplo solicitados para la revisión de Meta.
4. Añade un encabezado opcional de texto o imagen, pie de página y botones de respuesta rápida. El formulario admite hasta tres botones, cada uno de un máximo de 25 caracteres. Incluye un botón de cancelación de suscripción para marketing.
5. Envía el formulario y comprueba la lista. Usa **Actualizar** para obtener el estado de revisión más reciente en lugar de suponer que el envío implica aprobación.

## Plantillas de código de un solo uso

Elige la categoría **Autenticación** para enviar códigos de inicio de sesión o verificación desde tu propio software. WhatsApp redacta el mensaje por sí mismo ("*código* es tu código de verificación…"), por lo que el formulario solo solicita:

- **Validez del código (minutos, 1-90)**, que se muestra al destinatario como una nota de caducidad.
- **Etiqueta del botón de copiar código**, de hasta 25 caracteres; déjala vacía para usar el valor predeterminado de WhatsApp.
- **Añadir la recomendación de seguridad**, que agrega la línea de WhatsApp "no compartas este código".

Estas plantillas se envían a través de la [API de mensajes de plantilla](/es/developers/rest-api/), no desde anuncios. Editar una plantilla de Autenticación desde el panel aún no es compatible: crea una nueva con un nombre diferente en su lugar.

## Revisar y usar

Las plantillas pendientes deben esperar la decisión de Meta. Las plantillas rechazadas necesitan corrección; revisa el motivo mostrado cuando esté disponible. Una vez aprobada, selecciona la plantilla en el anuncio o automatización correspondiente y proporciona sus variables. Crearla no programa ni envía una campaña.

Puedes editar una plantilla existente, pero su nombre e idioma no se pueden cambiar. Guardar envía la edición para revisión; la versión aprobada actual continúa utilizándose hasta que la edición sea aprobada. Eliminar una plantilla puede romper automatizaciones que todavía la referencien, así que actualiza primero esas selecciones.

Haz una prueba con un destinatario que haya dado su consentimiento antes de un envío más amplio. Continúa con [anuncios](/es/announcements/send/), [anuncios programados](/es/announcements/scheduled/) y [cancelación de suscripción a marketing](/es/conversations/marketing-opt-out/).