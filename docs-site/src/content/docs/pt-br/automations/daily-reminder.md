---
title: Configurar lembretes para clientes
description: Ative assinaturas diárias e lembretes pontuais que os clientes solicitam no WhatsApp.
translation: generated
source_hash: 0ed3b47e97c3acf627b82d860042493531e87d476161b2f1c78f462c99e699a8
---

**Reminders** permite que os clientes escolham um horário diário para lembrete ou solicitem uma mensagem pontual. Não se limita a restaurantes.

## Antes de começar

Conecte o WhatsApp e decida o que um lembrete recorrente deve dizer. Para mensagens diárias fora do período de 24 horas desde a última mensagem do cliente, prepare um template do WhatsApp aprovado.

## Passos

1. Abra **Settings**, **Automations**, depois **Reminders**.
2. Selecione **Enable reminders** e verifique o fuso horário, como `Europe/Madrid`.
3. Preencha **Content for the daily reminder (optional for one-offs)**. Deixe em branco apenas se você não precisar de conteúdo recorrente.
4. Configure o template diário e suas variáveis quando necessário. Para cardápios que mudam, mantenha os valores semanais e as substituições por data, ou o feed suportado.
5. Escolha **Save reminder settings**.
6. Peça a um cliente de teste, com consentimento, que solicite um lembrete diário em um horário específico no WhatsApp. Verifique a confirmação do assistente e a contagem de **Subscribers**.

## Resultado e limites

Cada assinante escolhe seu próprio horário diário; não há um único horário de envio para todos. Os envios diários são verificados periodicamente e ignoram conversas pausadas e períodos de férias.

Lembretes pontuais exigem uma data futura dentro de 30 dias. Eles são separados da entrega de templates recorrentes: o caminho atual para lembretes pontuais envia texto comum, então um lembrete salvo não é uma garantia de entrega fora da janela de 24 horas do WhatsApp.

## Próximos passos

Para lembretes de template relacionados a reservas, use [appointment reminders](/pt-br/automations/appointment-reminders/). Verifique os [operating hours](/pt-br/automations/operating-hours/) antes de prometer um dia de entrega.