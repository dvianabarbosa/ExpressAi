---
title: Catálogo y productos
description: Adjunta un catálogo de Meta, conéctalo a WhatsApp y gestiona los productos y el stock utilizados en el checkout.
translation: generated
source_hash: a01110669e6b8d77a6b5fb0a4243362c9d12e526c4077d7ddbd7d6fc8f8af398
---

Los productos residen en Meta. La pestaña **Catálogo** de **Configuración** de ExpressAi te permite adjuntar un catálogo existente y gestionar sus productos. Necesitas acceso a ese catálogo en Meta Commerce Manager, además de una cuenta de WhatsApp Business vinculada para mostrar productos en WhatsApp.

## Adjuntar y conectar

1. Crea el catálogo en Meta Commerce Manager si es necesario. Encuentra su ID en la configuración del catálogo.
2. Pégalo en **Meta catalog ID** en ExpressAi y selecciona **Attach catalog**.
3. En WhatsApp Manager, abre **Account tools**, luego **Catalog**, y conecta ese catálogo a la cuenta de empresa.
4. Vuelve a ExpressAi y selecciona **Check connection**. Comprueba que aparece **Connected to WhatsApp**.

Adjuntar un catálogo y conectarlo a WhatsApp son pasos independientes. **Check connection** solo comprueba; no establece la conexión. Meta no permite que las aplicaciones creen catálogos ni realicen este paso de conexión para cuentas de pequeñas empresas.

## Gestionar productos y stock

Selecciona **Add product**, introduce un nombre, precio, moneda e imagen obligatoria, y luego **Save**. La descripción y la categoría son opcionales; las etiquetas de categoría agrupan la lista de productos de WhatsApp y permiten hasta 24 caracteres. Revisa **Available** y **Stock (blank = untracked)** antes de realizar pruebas.

Los pedidos pagados reducen el stock controlado en Meta. Al llegar a cero, el producto pasa a estar agotado y se oculta de WhatsApp. Al reabastecer, comprueba tanto el stock como la disponibilidad. Los cambios realizados directamente en Meta pueden tardar varios minutos en aparecer; los cambios en ExpressAi también pueden necesitar un breve retraso de propagación de Meta.

**Delete** elimina un producto de Meta. **Detach** elimina el catálogo de este asistente sin eliminarlo en Meta. Ninguna de las dos acciones debe usarse como un interruptor temporal de stock.

## Probar pedidos

Pide al asistente conectado `menú` desde un número de cliente autorizado. Comprueba nombres, precios, imágenes y disponibilidad. Conecta [Stripe en Integraciones](/es/settings/integrations/) para el checkout del catálogo, y luego sigue [pedidos](/es/conversations/orders/) para hacer seguimiento del resultado. Los productos del catálogo no son compatibles con la activación del pre-pedido por lotes en el mismo bot.