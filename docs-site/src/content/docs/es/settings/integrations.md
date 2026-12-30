---
title: Integraciones
description: Conecta el correo electrónico, la lectura de la bandeja de entrada, Google Calendar, Stripe, el acceso de administrador de WhatsApp y tu propio software a tu asistente.
translation: generated
source_hash: 98d1e768e0130ec581211f534c6966443c3c7ca234be2e94f205ebf6788f15f7
---

Abre **Configuración** de tu asistente y después **Integraciones**. Las conexiones pertenecen a este asistente. Iniciar sesión en ExpressAi con Google no le concede automáticamente permiso para enviar correo electrónico o usar tu calendario. Conecta cuentas para las que estés autorizado a usar en el negocio.

## Enviar correo electrónico

En la tarjeta **Email**, elige un método:

- **Iniciar sesión con Google**: selecciona la cuenta de Gmail y aprueba el acceso. Este método solo envía correo; no habilita la lectura de la bandeja de entrada.
- **Conectar con contraseña de aplicación**: introduce el host SMTP de tu proveedor, el puerto, la seguridad, el nombre de usuario y la contraseña de aplicación. Define **From address** si difiere del nombre de usuario y tu proveedor lo permite. **Quick setup** ofrece valores predefinidos, pero compruébalos con los requisitos de tu proveedor. Selecciona **Verify & connect** y espera a **Connected**.

El método de contraseña de aplicación de Gmail requiere verificación en dos pasos de Google. Otros proveedores pueden restringir el acceso basado en contraseña; un valor predefinido no anula su política. Si la verificación falla, revisa la configuración del proveedor y las credenciales en lugar de enviar repetidamente el mismo formulario.

En [Configuración general](/es/settings/general/), guarda **Notification email** como el destino para las notificaciones del negocio. Configura **Additional allowed recipients** solo donde sea necesario para correos activados por clientes. Conectar una cuenta de correo electrónico establece el remitente, no el destinatario de notificaciones.

## Leer la bandeja de entrada

Elige **Enable inbox reading** para configurar IMAP para el mismo buzón. Las conexiones solo con Google necesitan primero añadir una contraseña de aplicación. Introduce el host IMAP, el puerto y la seguridad, y después **Verify & connect**. Una conexión de contraseña de aplicación existente puede habilitar la lectura sin volver a introducir su contraseña.

Cuando la lectura está activada, el asistente del propietario puede buscar y leer mensajes a petición y detectar respuestas a correos que haya enviado. Si tanto Google como el método de contraseña de aplicación están conectados, el envío y la lectura usan la cuenta de contraseña de aplicación mientras la lectura esté habilitada; en caso contrario, Google tiene prioridad para el envío. Comprueba el estado de la tarjeta antes de hacer pruebas.

**Turn off inbox reading** detiene la lectura sin desconectar el envío. Consulta [correo y alertas del propietario](/es/owner-assistant/email-and-alerts/) para confirmaciones, límites y notificaciones de respuesta.

## Elegir un calendario de Google

1. Selecciona **Connect Google Calendar**, elige la cuenta de Google y aprueba el acceso.
2. Una vez conectado, usa **Calendar** para elegir el calendario para reservas y comprobaciones de disponibilidad. Solo aparecen los calendarios que posees o que puedes editar.
3. Espera a **Calendar saved**. La selección se guarda de inmediato y se aplica a las reservas de clientes y a las acciones de calendario del asistente del propietario.

Sin una elección específica, se usa el calendario principal de la cuenta. La reautorización conserva tu elección; desconectar la borra. Verifica la zona horaria del negocio en General y comprueba una reserva de prueba en el calendario seleccionado. Consulta [recordatorios de citas](/es/automations/appointment-reminders/) para recordatorios relacionados con reservas.

## Conectar Stripe

Selecciona **Connect Stripe**, completa la autorización de Stripe y confirma **Connected**. Esto habilita nuevos enlaces de pago para [productos del catálogo](/es/settings/catalog/); es independiente del pago de tu suscripción a ExpressAi. Los métodos de pago disponibles dependen de la cuenta de Stripe y de la elegibilidad del pago. Desconectar detiene los nuevos pagos y pagos hasta la reconexión.

## Vincular el acceso del propietario

Si esta tarjeta se titula **Gestiona desde WhatsApp**, tu cuenta tiene su propio contacto y una sola vinculación cubre todos tus bots. Los pasos siguientes son para vincular un solo bot.

**Acceso admin por WhatsApp** te permite gestionar este bot desde tu propio teléfono. El bot necesita un número de WhatsApp conectado, pero no una cuenta de correo. Selecciona **Vincular mi teléfono**, envía el código desde tu WhatsApp personal al bot en un plazo de diez minutos y después abre el enlace de confirmación, enviado a la dirección con la que inicias sesión, en un plazo de quince minutos. Enviar solo el código no activa el acceso.

Confirma **Linked number** antes de usar el asistente para tareas de propietario. Cada bot debe vincularse por separado. Sigue [vincula tu número](/es/owner-assistant/link-number/) para el procedimiento completo.

## Conectar tu propio software

**API access** y **Webhooks** están disponibles en todos los bots. Úsalos para leer clientes, pedidos, citas y productos, enviar mensajes y plantillas aprobadas, retransmitirte un chat del sitio web, o recibir eventos firmados en tu propio sistema. Empieza con [claves de API](/es/developers/api-keys/) y [webhooks](/es/developers/webhooks/).