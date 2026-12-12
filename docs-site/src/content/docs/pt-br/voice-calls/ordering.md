---
title: Faça pedidos por voz
description: Prepare seu catálogo e conexão de pagamento para pedidos durante chamadas do WhatsApp.
translation: generated
source_hash: c8af65ce9d8d55ad291847467d1cada59b49c88fd2fca220284948028cb62bf1
---

O assistente de voz pode montar um pedido a partir do seu catálogo Meta e enviar um link de checkout do Stripe para a conversa do WhatsApp de quem ligou. Um acordo falado não é um pagamento concluído.

## Antes de aceitar pedidos

Ative Voice calls, vincule o catálogo Meta correto, verifique os preços e a disponibilidade dos produtos e conecte o Stripe em **Settings**, **Integrations**. Mantenha as áreas de entrega, instruções de retirada e horários limite de pedidos precisos na configuração e no conhecimento do bot. Fazer pedidos fica indisponível durante um fechamento de férias ativo.

## O que quem liga experimenta

1. O assistente discute os produtos e quantidades disponíveis.
2. Ele lê de volta cada item, quantidade, total, escolha de retirada ou entrega, endereço de entrega se necessário, e o dia de atendimento. Se o horário limite já passou, ele explica o próximo dia de atendimento.
3. Ele pede confirmação explícita falada antes de criar o checkout.
4. O link de pagamento chega no WhatsApp. O assistente pode aguardar brevemente pela confirmação de pagamento; ele não coleta dados do cartão em voz alta.

Se a confirmação não chegar durante a chamada, verifique o status do pagamento antes de tratar o pedido como pago. Não crie outro checkout apenas porque quem ligou ainda não viu uma confirmação. Se o link não puder ser entregue ou o resultado for incerto, o assistente solicita acompanhamento humano.

## Quando uma pessoa precisa ajudar

Perguntas sobre alérgenos ou ingredientes, alterações em um pedido existente, cancelamentos e reembolsos exigem uma pessoa. Para um endereço fora da área de entrega, o assistente pode oferecer retirada. Se quem ligou recusar o pagamento por link, ele solicita acompanhamento em vez de inventar outro método de pagamento. O handoff não transfere a chamada em andamento.

Consulte [configuração do catálogo](/pt-br/settings/catalog/) e [pedidos e entrega](/pt-br/conversations/orders/) para as verificações do lado do proprietário.