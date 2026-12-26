---
title: Receba Alertas de Atividade de Clientes
description: Receba um resumo por WhatsApp quando clientes visitarem ou precisarem da sua atenção pessoal.
translation: generated
source_hash: 89a89167467940411843402b62b9bc48edf207299e686ce5883e1e30e40c1b4e
---

**Alertas de atividade de clientes** mantém você informado sem enviar uma notificação separada para cada mensagem de cliente.

## Antes de Começar

Vincule seu número de administrador do WhatsApp para este assistente em **Settings**, **Integrations**, **WhatsApp admin access**. A vinculação termina com um link de confirmação enviado por e-mail ao endereço com o qual você faz login. Apenas ativar o alerta não é suficiente.

## Passos

1. Abra **Settings**, **Automations**, depois **Customer activity alerts**.
2. Marque **Enabled**; este recurso está ativado por padrão.
3. Em **What to alert about**, digite `ALL` para visitas de clientes, `NEW_ONLY` para clientes de primeira visita, ou `HANDOFF_ONLY` para conversas que precisam de uma pessoa.
4. Escolha **Save Changes**.
5. Peça a um cliente de teste que escreva ao assistente e verifique seu chat vinculado do WhatsApp para conferir o resumo.

## Resultado e Limites

Uma nova visita significa uma primeira mensagem ou um retorno após pelo menos uma hora de silêncio. A atividade comum aguarda aproximadamente três minutos antes de ser agrupada, e a plataforma verifica uma vez por minuto, então espere o resumo **de três a quatro minutos após a primeira mensagem do cliente** (um cliente que escreve às 19:17 aparece no seu chat por volta das 19:21). Os handoffs são elegíveis na próxima verificação de minuto. Mensagens de contatos silenciados também podem aparecer no resumo, sujeitas ao escopo selecionado.

Fora da sua própria janela de 24 horas do WhatsApp, a entrega requer um modelo de alerta de atividade aprovado. Caso contrário, os alertas aguardam até que você envie uma mensagem ao assistente; alertas com mais de 24 horas expiram. Isto é um resumo, não uma notificação de emergência imediata garantida.

## Próximos Passos

Abra a [caixa de entrada](/pt-br/conversations/inbox/) para lidar com uma solicitação, depois [retome as respostas](/pt-br/conversations/pause-and-resume/) quando terminar.