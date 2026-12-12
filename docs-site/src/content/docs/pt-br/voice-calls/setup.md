---
title: Configurar chamadas de voz
description: Ative o botão de chamada do WhatsApp e atenda chamadas recebidas com seu assistente de voz com IA.
translation: manual
source_hash: 51f4bcdf4659d422a0a1d4b391cbdaca40ec48732bc1ac057acb0d45c2ebd2c3
---

As chamadas de voz permitem que os clientes liguem para o número do WhatsApp Business conectado e falem com um assistente de IA. Todo bot tem o painel **Voice calls**; o botão nesse painel é a única etapa necessária. Você não precisa entrar em contato com o suporte nem configurar nada no Meta.

## Ativar e testar

1. Abra **Settings** do seu bot, depois **Automations**, depois **Voice calls**.
2. Ative **Answer calls with the AI assistant**.
3. Defina **Greeting name**, o nome que o assistente usa ao atender.
4. Selecione **Save voice settings**.
5. Observe **Call button & voicemail**. O ExpressAi primeiro configura a caixa postal no seu número, depois ativa o botão de chamada do WhatsApp. O status mostra **Setting up…** até que ambos estejam concluídos e **Active since** quando estiverem.
6. Ligue de outra conta do WhatsApp. Verifique a introdução, as informações da empresa e o registro da chamada na conversa.

O assistente informa aos interlocutores que estão falando com uma IA. Ele usa a personalidade do bot, o perfil da empresa e o conhecimento cadastrado, então corrija essas configurações antes de testar preços, horários de funcionamento ou informações de entrega. Ele encerra a chamada por conta própria quando o interlocutor terminar, e desliga após um longo silêncio de ambos os lados. Os lembretes de cliente suportados dependem da automação de lembretes estar ativada.

## Desativar chamadas

Desative **Answer calls with the AI assistant** e salve. O status mostra **Turning off the call button…** enquanto o ExpressAi remove o botão de chamada do seu número; os clientes não podem mais iniciar uma chamada depois que ele desaparece. Ativar o botão novamente repete a configuração acima.

## Conheça os limites

As chamadas de voz exigem um plano pago e a sua própria chave da OpenAI (adicione-a em **Your AI keys**, na página do Billing); a chamada usa a sua chave e a OpenAI a cobra na sua conta. Sem as duas coisas, o interruptor não pode ser ativado e informa o que falta, e quem liga ouve que você não pode atender. Veja [planos e uso](/pt-br/billing/plans-and-usage/).

As chamadas são apenas receptivas: o assistente não liga para clientes ou potenciais clientes. A transferência ao vivo para um humano não está implementada. Embora o painel contenha **Transfer to a human**, um número de celular e campos de disponibilidade, não conte com eles para conectar uma chamada ao vivo. O encaminhamento para um humano é uma solicitação de acompanhamento, não uma transferência telefônica.

Contatos silenciados não são, no momento, uma lista de bloqueio de chamadas de voz.

Em seguida, verifique [o status do botão de chamada e da caixa postal](/pt-br/voice-calls/voicemail/) e prepare o [pedido por voz](/pt-br/voice-calls/ordering/) caso você venda produtos.