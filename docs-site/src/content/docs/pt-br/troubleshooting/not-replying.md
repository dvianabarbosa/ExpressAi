---
title: O assistente não está respondendo
description: Diagnostique respostas silenciosas sem excluir conversas ou reconectar desnecessariamente.
translation: manual
source_hash: 3eed52b5c113ce0ff1a5ce6c68869ec2e46ab021e11be654d502f254471f88d3
---

Envie um texto curto de uma conta de cliente separada e verifique se ele aparece em **Conversations**. Rajadas de texto do WhatsApp são combinadas após um curto período de inatividade, então várias mensagens rápidas podem receber uma única resposta combinada. Espere pela resposta em vez de enviar testes repetidos imediatamente.

## Se a mensagem aparecer

| Verificação | O que fazer |
| --- | --- |
| Conversa pausada | Uma resposta manual ou uma intervenção podem ter pausado a automação. Selecione **Resume bot** quando estiver pronto para devolver o controle. |
| Contato silenciado | Verifique **Settings**, **General**, **Contacts**. Remova o silenciamento intencionalmente, ou use **Unmute and resume** na conversa. Resume-all ignora contatos silenciados. |
| Modo de resposta | Se **Whitelist** estiver selecionado, adicione o número de teste com seu código de país ou escolha o modo de resposta mais amplo apropriado. |
| Limite diário ou mensal | Verifique o limite diário do bot e o uso em **Billing** da conta. Estes são contadores separados. |
| Orçamento de IA esgotado, ou sua chave de IA parou de funcionar | Um aviso no painel e a barra **AI budget this month** em **Billing** mostram isso. Cada cliente recebe um aviso curto, depois silêncio até o dia 1º. Responda manualmente ou adicione ou substitua sua chave da Anthropic em **Your AI keys**; veja [AI budget](/pt-br/billing/plans-and-usage/). |
| Férias ou horário de funcionamento | Verifique datas, horários e fuso horário. Um fechamento muda o que o assistente pode oferecer e pode bloquear pedidos; nem sempre é uma falha silenciosa. |
| Número do proprietário vinculado | Este número alcança o owner assistant, não o fluxo do cliente. Teste a partir de outra conta. |

Não redefina a memória como uma correção de conexão: isso limpa o contexto e os fatos salvos sem reparar a entrega. Retomar também não significa que toda mensagem recebida enquanto pausado será respondida retroativamente; envie um novo teste.

## Se a mensagem estiver ausente

Verifique primeiro o número conectado ou a conta do Instagram. Confirme que o cliente enviou para a conta pretendida e, em seguida, siga [WhatsApp connection troubleshooting](/pt-br/troubleshooting/whatsapp-connection/) ou [Instagram troubleshooting](/pt-br/troubleshooting/instagram/).

Se ainda falhar, forneça ao suporte o nome do bot, canal, horário do teste e fuso horário, status visível e texto do erro. Exclua senhas, tokens e conteúdos de mensagens privadas de clientes, a menos que explicitamente necessário por meio de um canal de suporte apropriado.