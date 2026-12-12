---
title: Definir um horário limite de pedido no mesmo dia
description: Pare de prometer entrega no mesmo dia após o prazo diário de pedidos da sua empresa.
translation: generated
source_hash: 0f51e709e7b16e20675e4c1a61d09d431f28be866360047e21c3d34175b7ac56
---

**Horário limite de pedido no mesmo dia** informa ao assistente quando ele deve oferecer um dia de entrega posterior em vez de prometer a entrega hoje.

## Antes de começar

Esta automação deve estar disponível para o seu assistente de pedidos de comida. Decida o último horário aceitável para pedidos e verifique o fuso horário da sua empresa. Configure também os horários de funcionamento caso você não entregue todos os dias.

## Passos

1. Abra **Settings**, **Automations** e, em seguida, **Same-day order cutoff**.
2. Selecione **Enabled**.
3. Insira **Cutoff hour** de 0 a 23 e **Cutoff minute** de 0 a 59. Para meio-dia, use 12 e 0.
4. Verifique **Timezone**, por exemplo `Europe/Madrid`, e escolha **Save Changes**.
5. Teste uma solicitação de entrega para hoje após o horário limite. Teste também um dia fechado, caso você utilize um horário de funcionamento.

## Resultado e limites

Após o prazo, o assistente oferece o próximo dia disponível em vez do cumprimento no mesmo dia. A regra orienta as conversas no WhatsApp e no Instagram; ela não desativa as mensagens.

O horário limite não é o seu horário de fechamento e não cancela pedidos já combinados. Mantenha a disponibilidade do catálogo e as instruções escritas da sua empresa consistentes com ele. Se o dia proposto estiver incorreto, verifique o fuso horário e os dias de funcionamento em conjunto, em vez de alterar apenas a hora.

## Próximos passos

Defina os [horários de funcionamento](/pt-br/automations/operating-hours/) ou use o [modo de férias](/pt-br/automations/vacation-mode/) para um fechamento de vários dias.