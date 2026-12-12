---
title: Planos e uso
description: O que cada plano inclui, como funciona o período de teste de 14 dias e como fazer upgrade ou gerenciar a cobrança pelo dashboard.
translation: manual
source_hash: 39c1f7e5934a45b362c28476c79719019415170fdc75e61bbf57d33f93fa9d52
---

Abra **Billing** na barra lateral do dashboard. **Plan & usage** mostra seu plano atual, **Messages this month**, sua quantidade de bots e os recursos incluídos no seu plano. Os limites se aplicam a toda a conta, não a cada bot separadamente.

## Planos

Todo plano começa com um período de teste gratuito de 14 dias: sem cartão, sem taxa de configuração, cancele quando quiser. A cobrança anual oferece dois meses grátis.

| Plano | Preço | Bots | Mensagens mensais | Inclui |
| --- | --- | --- | --- | --- |
| Basic | EUR 29/mês | 1 | 1.000 | Respostas por IA, FAQs e horário de funcionamento, agendamento de compromissos, suporte por e-mail |
| Pro | EUR 79/mês | Até 3 | 5.000 | Tudo do Basic, pedidos e pagamentos (Bizum/Stripe), lembretes e pesquisas |
| Advanced | EUR 199/mês | Até 10 | 20.000 | Tudo do Pro, chamadas de voz por IA, Instagram DM e acesso à API |
| Enterprise | Personalizado | Ilimitado | Ilimitado | Tudo do Advanced, integração dedicada, integrações personalizadas, SLA e suporte prioritário |

Não há plano gratuito. Uma conta nova fica em um nível gratuito destinado a configuração e testes: um assistente e 100 mensagens por mês, exibido como **Gratis** na página do Billing. Migre para um plano pago antes de divulgar o número aos clientes.

Os preços não incluem IVA. O checkout do Stripe mostra o valor final e os termos antes do pagamento.

## Orçamento de IA e suas chaves de IA

Todos os planos, gratuitos ou pagos, incluem um orçamento de IA de **USD 2** por mês. Ele cobre o trabalho de IA que o ExpressAi paga: respostas aos clientes em todos os canais, transcrição de notas de voz, o owner assistant e suas tarefas em segundo plano, geração no Instagram Lab, atualizações de conhecimento do site e o chat de teste. A barra **AI budget this month** na página do Billing mostra o quanto já foi usado. O trabalho feito com suas próprias chaves de IA, descritas abaixo, não conta.

- Em 80%, um aviso aparece no topo do dashboard e você recebe um e-mail.
- Em 100%, você recebe um segundo e-mail e a IA é pausada até o dia 1º do mês seguinte (horário de Madri), a menos que você tenha adicionado sua própria chave da Anthropic. Cada cliente que escrever enquanto estiver pausada recebe uma mensagem curta, uma vez por conversa por mês, e depois não há mais respostas automáticas. Essa mensagem é visível na conversa e nunca menciona dinheiro nem chaves.
- Enquanto pausada, você ainda pode responder aos clientes manualmente pelo dashboard. Comandos, catálogo, checkout e códigos de indicação continuam funcionando porque não usam IA. O owner assistant e o chat de teste respondem que o orçamento foi usado e indicam as chaves de IA, e o Instagram Lab recusa novas gerações com IA.

### Suas chaves de IA

**Your AI keys**, na página do Billing, permite adicionar uma chave de cada provedor. Ao adicionar uma, o trabalho desse provedor passa a usar a sua chave e é cobrado pelo provedor na sua própria conta, sem contar no orçamento.

| Chave | O que libera |
| --- | --- |
| Anthropic | Respostas de IA aos clientes, o owner assistant, o chat de teste, o texto do Instagram Lab e o conhecimento do site, depois que o orçamento gratuito se esgota |
| OpenAI | Notas de voz e chamadas de voz. As chamadas de voz exigem um plano pago e a sua própria chave da OpenAI |
| Gemini | Designs de imagem com IA no Instagram Lab. Os designs de template continuam funcionando sem ela |

O ExpressAi testa a chave com o provedor antes de salvá-la. Ela é armazenada criptografada e só os últimos quatro caracteres são exibidos. Use **Replace key** para trocá-la e **Remove** para excluí-la.

Se mais tarde o provedor recusar sua chave (revogada, digitada errado ou sem crédito), o ExpressAi nunca usa a própria chave no lugar. A chave aparece como **Not working**, você recebe um e-mail e um aviso no dashboard, e os recursos desse provedor ficam pausados até você substituir a chave.

As contas que já não tinham limite de IA antes de existirem chaves próprias o mantêm por 30 dias. O dashboard mostra a data a partir da qual sua própria chave da Anthropic é necessária, e você recebe um e-mail no início e outro uma semana antes do fim.

## Upgrade

A página do Billing oferece **Upgrade to Básico** (o rótulo do dashboard para Basic) e **Upgrade to Pro**, que abrem o checkout do Stripe. Após o pagamento, aguarde um pequeno atraso para o plano ser atualizado; recarregue a página se ela ainda mostrar o plano antigo.

Advanced e Enterprise são configurados conosco: escreva para o operador da sua instância (o endereço de contato está no site) ou use **Request a demo** no site. Uma conta em um desses planos mostra **Business** na página do Billing.

Os recursos do plano e as capacidades por bot são controles separados. Um upgrade de plano disponibiliza chamadas de voz, acesso à API ou Instagram Lab para sua conta; cada um ainda precisa ser ativado no bot que precisa dele.

## Gerenciar cobrança

**Manage billing**, disponível nos planos Basic e Pro, abre o portal do cliente do Stripe para forma de pagamento, faturas e cancelamento. Verifique a data efetiva mostrada ali. Excluir um bot não cancela a assinatura.

O uso mensal é reiniciado no início do próximo mês civil. O limite diário de mensagens por bot, o orçamento de IA, o contador de gerações do Instagram Lab e a cota diária da API pública são limites separados. Se as respostas pararem, descubra qual contador foi atingido antes de fazer upgrade; veja [o assistente não responde](/pt-br/troubleshooting/not-replying/).

## Custos fora da assinatura

A Meta cobra pelas mensagens de template do WhatsApp (anúncios, lembretes enviados fora da janela de 24 horas) e as fatura diretamente na sua própria conta do WhatsApp Business, não por meio da ExpressAi: adicione uma forma de pagamento no WhatsApp Manager para que essas mensagens possam ser enviadas. Respostas dentro de 24 horas após a mensagem de um cliente são gratuitas. O Stripe cobra taxas de processamento de pagamento nas compras de seus clientes. Nenhum dos dois faz parte da assinatura da ExpressAi, e ambos variam de acordo com o país e a categoria da mensagem. O Stripe Connect processa os pagamentos do catálogo dos seus clientes; não é o seu portal de cobrança da ExpressAi.

Veja [Instagram Lab](/pt-br/instagram-lab/create-post/) para sua cota de geração separada.