---
title: Catalog and products
description: Attach a Meta catalog, connect it to WhatsApp, and manage the products and stock used in checkout.
---

Products live in Meta. ExpressAi's **Settings**, **Catalog** tab lets you attach an existing catalog and manage its products. You need access to that catalog in Meta Commerce Manager, plus a linked WhatsApp Business account to show products in WhatsApp.

## Attach and connect

1. Create the catalog in Meta Commerce Manager if necessary. Find its ID in the catalog's settings.
2. Paste it into **Meta catalog ID** in ExpressAi and select **Attach catalog**.
3. In WhatsApp Manager, open **Account tools**, then **Catalog**, and connect that catalog to the business account.
4. Return to ExpressAi and select **Check connection**. Look for **Connected to WhatsApp**.

Attaching a catalog and connecting it to WhatsApp are separate steps. **Check connection** only checks; it does not establish the connection. Meta does not allow apps to create catalogs or perform this connection step for small-business accounts.

## Manage products and stock

Select **Add product**, enter a name, price, currency, and required image, then **Save**. Description and category are optional; category labels group the WhatsApp product list and allow up to 24 characters. Review **Available** and **Stock (blank = untracked)** before testing.

Paid orders lower tracked stock in Meta. At zero, the product becomes out of stock and is hidden from WhatsApp. When restocking, check both stock and availability. Changes made directly in Meta can take several minutes to appear; ExpressAi changes can also need a short Meta propagation delay.

**Delete** removes a product from Meta. **Detach** removes the catalog from this assistant without deleting it in Meta. Neither action should be used as a temporary stock switch.

## Test ordering

Ask the connected assistant for `menú` from an allowed customer number. Check names, prices, images, and availability. Connect [Stripe in Integrations](/settings/integrations/) for catalog checkout, then follow [orders](/conversations/orders/) to track the result. Catalog products are not compatible with enabling batch pre-order on the same bot.
