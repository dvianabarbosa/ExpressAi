---
title: Configuración general
description: Configure identidad, permisos de respuesta, zona horaria, límites diarios y destinatarios de notificaciones para un asistente.
translation: generated
source_hash: b0900a7eacfe17c984d445d2b56f0a4640418b6d7a7012f5fe164d53d437ab04
---

Abra su asistente, seleccione **Configuración** y, a continuación, **General**. Tenga a mano la zona horaria comercial que prefiera, la dirección de notificaciones y cualquier número de teléfono de prueba. Estos ajustes pertenecen a este asistente, no a todos los bots de su cuenta.

## Configurar y guardar

1. Establezca **Bot name**, **Avatar** y **Personality prompt**. Use las instrucciones para el comportamiento, no como sustituto de la conexión de servicios.
2. Elija **Category** para el caso de uso empresarial. Esto afecta a qué automatizaciones se ofrecen, pero no concede automáticamente funciones restringidas.
3. Establezca **Bot language** para los mensajes del sistema y **Timezone** para el reloj de la empresa. Una función con su propia zona horaria anula este valor predeterminado. Elija la ubicación real de su empresa en lugar de confiar en la hora predeterminada de Madrid.
4. Seleccione **Reply mode**: **All** responde a los mensajes entrantes que cumplan los requisitos; **Whitelist** limita las respuestas al chat propio y a los números indicados; **Self-chat only** no es lo mismo que conceder a un número personal acceso de administrador propietario. Para realizar pruebas fiables en WhatsApp, incluya en la lista blanca un segundo teléfono en formato internacional, empezando por `+` y el código de país.
5. Opcionalmente, establezca **Daily message limit per phone number**. Déjelo vacío para que no haya un límite diario por número; esto no elimina los límites del plan.
6. Establezca **Notification email** y cualquier **Additional allowed recipients**, luego seleccione **Save Changes** y compruebe que aparece **Saved**.

Las notificaciones por correo electrónico también requieren una [integración de correo electrónico](/es/settings/integrations/) conectada. La restricción de destinatarios se aplica a los correos electrónicos activados por el cliente; los correos del asistente del propietario siguen sus propias reglas de confirmación.

## Comprobar el resultado

Envíe un mensaje de prueba nuevo después de guardar. Instagram necesita **All** porque no tiene números de teléfono de clientes para incluir en la lista blanca. Los contactos silenciados o en pausa pueden seguir sin responder incluso con **All** seleccionado.

Los campos de [Perfil de empresa](/es/settings/business-profile/) comparten el mismo botón de guardado. [Documentos de conocimiento](/es/settings/knowledge/) y [Contactos](/es/settings/contacts/) guardan sus propios cambios de inmediato. Si las respuestas siguen fallando, use [la lista de comprobación de respuestas](/es/troubleshooting/not-replying/).