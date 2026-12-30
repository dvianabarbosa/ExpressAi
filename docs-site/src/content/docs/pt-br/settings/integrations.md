---
title: Integrations
description: Conecte e-mail, leitura de caixa de entrada, Google Calendar, Stripe, acesso administrativo do WhatsApp e seu próprio software ao seu assistente.
translation: generated
source_hash: 5f002de799c9b3a57953a8fbc7fbc96fefa3d89664e287c15edcc5d717df7f90
---

Abra as **Settings** do seu assistente e, em seguida, **Integrations**. As conexões pertencem a este assistente. Entrar no ExpressAi com o Google não concede automaticamente permissão para enviar e-mail ou usar sua agenda. Conecte contas que você está autorizado a usar para o negócio.

## Enviar e-mail

No card **Email**, escolha um método:

- **Sign in with Google**: selecione a conta do Gmail e aprove o acesso. Este método apenas envia e-mail; ele não habilita a leitura da caixa de entrada.
- **Connect with app password**: insira o host SMTP, porta, segurança, nome de usuário e senha de aplicativo do seu provedor. Defina **From address** se for diferente do nome de usuário e seu provedor permitir. **Quick setup** oferece predefinições, mas verifique-as em relação aos requisitos do seu provedor. Selecione **Verify & connect** e aguarde **Connected**.

O método de senha de aplicativo do Gmail exige a verificação em duas etapas do Google. Outros provedores podem restringir o acesso baseado em senha; uma predefinição não substitui a política deles. Se a verificação falhar, verifique as configurações e credenciais do provedor em vez de enviar o mesmo formulário repetidamente.

Em [General settings](/pt-br/settings/general/), salve **Notification email** como o destino para notificações do negócio. Configure **Additional allowed recipients** apenas onde necessário para e-mails acionados por clientes. Conectar uma conta de e-mail define o remetente, não o destinatário das notificações.

## Ler a caixa de entrada

Escolha **Enable inbox reading** para configurar o IMAP para a mesma caixa de correio. Conexões apenas com Google precisam de uma senha de aplicativo adicionada primeiro. Insira o host, a porta e a segurança do IMAP e, em seguida, **Verify & connect**. Uma conexão de senha de aplicativo existente pode habilitar a leitura sem inserir a senha novamente.

Quando a leitura está ativada, o owner assistant pode buscar e ler mensagens sob demanda e detectar respostas a e-mails que ele enviou. Se os métodos Google e senha de aplicativo estiverem ambos conectados, o envio e a leitura usam a conta de senha de aplicativo enquanto a leitura estiver habilitada; caso contrário, o Google tem precedência para envio. Verifique o status do card antes de testar.

**Turn off inbox reading** interrompe a leitura sem desconectar o envio. Veja [owner email and alerts](/pt-br/owner-assistant/email-and-alerts/) para confirmações, limites e notificações de resposta.

## Escolher um Google calendar

1. Selecione **Connect Google Calendar**, escolha a conta do Google e aprove o acesso.
2. Após a conexão, use **Calendar** para escolher a agenda para agendamentos e verificações de disponibilidade. Somente agendas que você possui ou pode editar aparecem.
3. Aguarde **Calendar saved**. A seleção é salva imediatamente e se aplica a agendamentos de clientes e ações de agenda do owner assistant.

Sem uma escolha específica, a agenda principal da conta é usada. A reautorização preserva sua escolha; desconectar a apaga. Verifique o fuso horário do negócio em General e confira um agendamento de teste na agenda selecionada. Veja [appointment reminders](/pt-br/automations/appointment-reminders/) para lembretes relacionados a agendamentos.

## Conectar o Stripe

Selecione **Connect Stripe**, complete a autorização do Stripe e confirme **Connected**. Isso habilita novos links de checkout para [catalog products](/pt-br/settings/catalog/); é separado do pagamento da sua assinatura do ExpressAi. Os métodos de pagamento disponíveis dependem da conta Stripe e da elegibilidade de checkout. Desconectar interrompe novos pagamentos e checkouts até a reconexão.

## Vincular acesso do proprietário

Se este cartão tiver o título **Manage from WhatsApp**, sua conta tem o próprio contato e uma única vinculação cobre todos os seus bots. Os passos a seguir são para vincular um único bot.

**WhatsApp admin access** permite gerenciar este bot pelo seu próprio telefone. O bot precisa de um número de WhatsApp conectado, mas não de uma conta de e-mail. Selecione **Link my phone**, envie o código do seu WhatsApp pessoal para o bot dentro de dez minutos e, em seguida, abra o link de confirmação, enviado ao endereço com o qual você faz login, dentro de quinze minutos. Apenas enviar o código não ativa o acesso.

Confirme **Linked number** antes de usar o assistente para tarefas do proprietário. Cada bot deve ser vinculado separadamente. Siga [link your number](/pt-br/owner-assistant/link-number/) para o procedimento completo.

## Conectar seu próprio software

**API access** e **Webhooks** estão disponíveis em todos os bots. Use-os para ler clientes, pedidos, agendamentos e produtos, enviar mensagens e templates aprovados, retransmitir um chat do site para você, ou receber eventos assinados em seu próprio sistema. Comece com [API keys](/pt-br/developers/api-keys/) e [webhooks](/pt-br/developers/webhooks/).