---
title: Alertas de e-mail e do proprietário
description: Habilite a leitura de caixa de entrada, aprove envios de e-mail e entenda o momento dos alertas do WhatsApp.
translation: generated
source_hash: 50c5d37fd54d198bc335b0c23a9b25a4dc7adfe579ce17e75a3b551e9602d225
---

O owner assistant usa a conexão de e-mail deste bot, não uma caixa de entrada compartilhada do ExpressAi. Conecte o Gmail ou SMTP em **Settings**, **Integrations** para envio. Para pesquisar e ler e-mails, habilite a leitura da caixa de entrada no cartão **Email** usando o método de senha de aplicativo e as configurações IMAP do provedor.

## Trabalhando com e-mail

Peça uma pesquisa restrita e depois peça para ler ou responder a um resultado. As pesquisas retornam no máximo 15 cabeçalhos de mensagem, e o texto da mensagem é limitado a 4.000 caracteres, então um resultado pode não representar um e-mail longo ou anexo por completo.

Envios e respostas de e-mail exigem sua [aprovação](/pt-br/owner-assistant/confirmations-and-commands/) e compartilham um limite de 20 e-mails por dia para o bot. Os envios do proprietário não são restringidos pela lista de permissões de destinatários de e-mail do cliente; verifique os destinatários você mesmo. Com a leitura via IMAP habilitada na conta de Email, essa conta tem precedência sobre o OAuth legado do Gmail para envio, mantendo as respostas na mesma caixa de entrada.

## Entendendo os alertas

Respostas a e-mails realmente enviados pelo owner assistant podem disparar um alerta do WhatsApp. Isso usa informações de encadeamento de e-mail, portanto não é uma notificação para toda mensagem não relacionada em sua caixa de entrada.

Os alertas de atividade do cliente são controlados pela automação **Owner activity alerts**. Eles combinam visitas, atividade de contatos silenciados e transferências (handoffs) em um resumo (digest), em vez de notificar a cada bolha de mensagem. Transferências são elegíveis na próxima checagem por minuto; a atividade comum aguarda pelo menos três minutos. O escopo selecionado pode excluir eventos.

### Quando esperar o resumo (digest)

O resumo (digest) é deliberadamente não instantâneo. A visita de um cliente é agrupada por três minutos para que vários clientes chegando juntos produzam uma única mensagem, e a plataforma verifica uma vez por minuto, então o resumo (digest) chega ao seu chat de administração **três a quatro minutos após a primeira mensagem do cliente**. Exemplo: um cliente escreve às 19h17, o assistente responde imediatamente, e seu resumo (digest) chega às 19h21. Uma transferência (handoff) pula a espera de três minutos e é enviada na próxima checagem por minuto.

Apenas uma visita conta: a primeira mensagem do cliente de todos os tempos, ou sua primeira mensagem após pelo menos uma hora de silêncio. Um cliente que continua conversando dentro dessa hora não dispara outro resumo (digest). Se você verificar o chat de administração antes do resumo (digest) ter sido enviado, pergunte ao assistente "o que aconteceu hoje?" — ele lê a mesma atividade e pode dizer quem escreveu mesmo antes de o resumo (digest) chegar.

Dentro da janela de atendimento de 24 horas do seu WhatsApp, os alertas podem usar texto comum. Fora dela, eles precisam de um template aprovado; caso contrário, aguardam sua próxima mensagem. Os alertas de atividade do cliente expiram após 24 horas. Um número de administração vinculado é necessário para essas notificações de WhatsApp do proprietário.

Revise as [regras de confirmação](/pt-br/owner-assistant/confirmations-and-commands/) e as [configurações de atividade do proprietário](/pt-br/automations/owner-activity-alerts/).