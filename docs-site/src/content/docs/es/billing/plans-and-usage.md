---
title: Planes y uso
description: Qué incluye cada plan, cómo funciona la prueba de 14 días y cómo actualizar o gestionar la facturación desde el panel.
translation: manual
source_hash: 50b64117174622320242d3cd446ff32bc443047bf671db9300b60095320e3bd6
---

Abre **Billing** en la barra lateral del panel. **Plan & usage** muestra tu plan actual, **Messages this month**, tu número de bots y las funciones que incluye tu plan. Los límites se aplican a toda la cuenta, no a cada bot por separado.

## Planes

Todos los planes empiezan con una prueba gratuita de 14 días: sin tarjeta, sin cuota de alta, cancelable en cualquier momento. La facturación anual regala dos meses.

| Plan | Precio | Bots | Mensajes mensuales | Incluye |
| --- | --- | --- | --- | --- |
| Basic | 29 EUR/mes | 1 | 1000 | Respuestas de IA, FAQs y horario comercial, reserva de citas, soporte por correo electrónico |
| Pro | 79 EUR/mes | Hasta 3 | 5000 | Todo lo de Basic, pedidos y pagos (Bizum/Stripe), recordatorios y encuestas |
| Advanced | 199 EUR/mes | Hasta 10 | 20 000 | Todo lo de Pro, llamadas de voz con IA, DM de Instagram y acceso a la API |
| Enterprise | A medida | Ilimitado | Ilimitado | Todo lo de Advanced, incorporación dedicada, integraciones personalizadas, SLA y soporte prioritario |

No existe un plan gratuito. Una cuenta nueva se sitúa en un nivel gratuito pensado para la configuración y las pruebas: un asistente y 100 mensajes al mes, mostrado como **Gratis** en la página de Billing. Pasa a un plan de pago antes de dar el número a los clientes.

Los precios no incluyen IVA. El checkout de Stripe muestra el importe final y las condiciones antes de pagar.

## Presupuesto de IA

Cada cuenta tiene un presupuesto de IA al mes, que depende de su plan. Cubre el trabajo de IA que paga ExpressAi: respuestas a clientes en todos los canales, transcripción de notas de voz, llamadas de voz, el asistente del propietario y sus tareas en segundo plano, la generación de Instagram Lab, las actualizaciones del conocimiento del sitio web y el chat de prueba. En el servicio alojado de ExpressAi el valor por defecto es de **2 USD** en el nivel gratuito, **5 USD** en Basic, **15 USD** en Pro y **40 USD** en Business; quien gestione tu instancia puede fijar otros importes, y una instancia sin facturación puede no tener ningún límite. La barra **AI budget this month** en la página de Billing muestra cuánto se ha consumido, y no aparece cuando tu cuenta no tiene límite.

- Al 80%, aparece un aviso en la parte superior del panel y recibes un correo electrónico.
- Al 100%, recibes un segundo correo electrónico y la IA se pausa hasta el día 1 del mes siguiente (hora de Madrid), o hasta que pases a un plan con un presupuesto mayor. Cada cliente que escriba mientras está pausada recibe un mensaje breve, una vez por conversación al mes, y después no recibe más respuestas automáticas. Ese mensaje es visible en la conversación y nunca menciona dinero.
- Mientras está pausada, puedes seguir respondiendo tú mismo a los clientes desde el panel. Los comandos, el catálogo, el checkout y los códigos de referido siguen funcionando porque no usan IA. El asistente del propietario y el chat de prueba responden que el presupuesto está agotado y te remiten a la página de Billing, e Instagram Lab rechaza nuevas generaciones con IA.

No puedes añadir claves de IA propias: todas las llamadas de IA se ejecutan con las claves de la instancia y cuentan para el presupuesto. Las llamadas de voz requieren un plan de pago.

## Actualizar

La página de Billing ofrece **Upgrade to Básico** (la etiqueta del panel para Basic) y **Upgrade to Pro**, que abren el checkout de Stripe. Tras el pago, espera un breve retraso para que el plan se actualice; recarga la página si sigue mostrando el plan anterior.

Advanced y Enterprise se configuran con nosotros: escribe al operador de tu instancia (la dirección de contacto está en el sitio web) o usa **Request a demo** en el sitio web. Una cuenta con uno de estos planes muestra **Business** en la página de Billing.

Las funciones del plan y las capacidades por bot son interruptores independientes. Una actualización de plan hace que las llamadas de voz, el acceso a la API o Instagram Lab estén disponibles para tu cuenta; cada una sigue requiriendo activarse en el bot que la necesite.

## Gestionar la facturación

**Manage billing**, disponible en Basic y Pro, abre el portal de clientes de Stripe para el método de pago, las facturas y la cancelación. Comprueba la fecha efectiva que se muestra allí. Eliminar un bot no cancela la suscripción.

El uso mensual se reinicia al comienzo del siguiente mes natural. El límite diario de mensajes por bot, el presupuesto de IA, el contador de generación de Instagram Lab y la cuota diaria de la API pública son límites independientes. Si las respuestas se detienen, averigua qué contador se alcanzó antes de actualizar; consulta [el asistente no responde](/es/troubleshooting/not-replying/).

## Costes fuera de la suscripción

Meta cobra por los mensajes de plantilla de WhatsApp (anuncios, recordatorios enviados fuera de la ventana de 24 horas) y los factura directamente a tu propia cuenta de WhatsApp Business, no a través de ExpressAi: añade un método de pago en WhatsApp Manager para que esos mensajes puedan enviarse. Las respuestas dentro de las 24 horas siguientes al mensaje de un cliente son gratis. Stripe cobra comisiones de procesamiento de pagos sobre las compras de tus clientes. Ninguno de los dos forma parte de la suscripción de ExpressAi, y ambos varían según el país y la categoría del mensaje. Stripe Connect gestiona los pagos del catálogo de tus clientes; no es tu portal de facturación de ExpressAi.

Consulta [Instagram Lab](/es/instagram-lab/create-post/) para conocer su cuota de generación independiente.