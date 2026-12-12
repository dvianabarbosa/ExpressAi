---
title: Claves de API
description: Crea y rota credenciales por bot para la API REST pública.
translation: generated
source_hash: ddf58b58f816e906a654b61c8ce1ea7652cc012cd83658c425952bf71278de00
---

Todos los bots tienen acceso público a la API (la funcionalidad `INTEGRATIONS`). Una clave de API identifica exactamente a un bot; las solicitudes no incluyen un ID de bot en la URL. Actualmente, las claves tienen el mismo acceso público de lectura y envío de mensajes, no ámbitos de solo lectura configurables.

## Crear una clave

1. Abre **Configuración**, **Integraciones**, **Acceso API** en el bot correspondiente.
2. Introduce un **nombre de clave** descriptivo, como el nombre de la integración, y selecciona **Crear clave**.
3. Guarda la clave mostrada de forma segura. El valor completo solo se muestra una vez.
4. Envíala desde tu servidor o herramienta de automatización en cada solicitud a la API.

```http
Authorization: Bearer xai_REPLACE_WITH_YOUR_KEY
```

Alternativamente, envía `X-Api-Key` con el mismo valor. Usa un método de autenticación por solicitud; un token Bearer no vacío tiene prioridad. Las credenciales de inicio de sesión del panel y los secretos de firma de webhooks no son claves de API públicas.

## Mantener el acceso seguro

No incluyas claves en JavaScript del navegador, paquetes móviles, repositorios públicos o capturas de pantalla de soporte. Usa una clave independiente para cada integración, de modo que pueda revocarse de forma independiente. La clave puede leer datos de clientes, incluida la memoria guardada, enviar mensajes a las conversaciones existentes de este bot y enviar plantillas aprobadas a cualquier número de WhatsApp desde el número del bot.

Para rotarla, crea una sustituta, actualiza la integración, pruébala y luego **revoca** la clave antigua. Si una clave queda expuesta, revócala de inmediato. La revocación detiene la autenticación posterior; el secreto antiguo no se puede recuperar.

Las claves ausentes, no válidas o revocadas reciben `401`. Un bot al que se le haya eliminado la funcionalidad recibe `403`. La cuota predeterminada es de 10.000 solicitudes por clave y día; si se supera, se devuelve `429` con `{"error":"rate_limit_exceeded"}`. Evita bucles de reintento muy frecuentes.

Continúa con la [referencia de la API REST](/es/developers/rest-api/) o configura [webhooks](/es/developers/webhooks/) para recibir eventos sin necesidad de sondeo.