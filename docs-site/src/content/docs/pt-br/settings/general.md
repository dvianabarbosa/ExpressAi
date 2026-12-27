---
title: Configurações gerais
description: Configure identidade, permissões de resposta, fuso horário, limites diários e destinatários de notificação para um assistente.
translation: generated
source_hash: dd7a6907e0b9f638efd37c1143190c156eff6c93d09d447986995610323ff064
---

Abra seu assistente, selecione **Settings** e depois **General**. Tenha à mão o fuso horário comercial preferido, o endereço de notificação e quaisquer números de telefone de teste. Essas configurações pertencem a este assistente, não a todos os bots da sua conta.

## Configurar e salvar

1. Defina **Bot name**, **Avatar** e **Personality prompt**. Use as instruções para orientar o comportamento, não como substituto da conexão de serviços.
2. Escolha **Category** para o caso de uso do negócio. Isso afeta quais automações são oferecidas, mas não concede automaticamente recursos restritos.
3. Defina **Bot language** para as mensagens do sistema e **Timezone** para o relógio do negócio. Um recurso com seu próprio fuso horário substitui este padrão. Escolha a localização real do seu negócio em vez de depender do horário padrão de Madri.
4. Selecione **Reply mode**: **All** responde às mensagens recebidas elegíveis; **Whitelist** limita as respostas ao self-chat e aos números listados; **Self-chat only** não é o mesmo que conceder acesso de owner-admin a um número pessoal. Para testes confiáveis do WhatsApp, coloque um segundo telefone na lista de permissões no formato internacional, começando com `+` e o código do país.
5. Opcionalmente, defina **Daily message limit per phone number**. Deixe vazio para não haver limite diário por número; isso não remove os limites do plano.
6. Defina **Notification email** e quaisquer **Additional allowed recipients**, depois selecione **Save Changes** e verifique se aparece **Saved**.

As notificações por e-mail também exigem uma [Email integration](/pt-br/settings/integrations/) conectada. A restrição de destinatários se aplica a e-mails acionados pelo cliente; os e-mails do owner-assistant seguem suas próprias regras de confirmação, separadas.

## Volte a um prompt anterior

Abra **Earlier versions** abaixo de **Personality prompt** para ver os textos que ele teve antes, com a data e se foi você ou o assistente do proprietário que os substituiu. Selecione **Restore** para usar um deles de novo; os clientes o recebem a partir da próxima mensagem. Os 50 mais recentes são mantidos, e uma restauração também pode ser desfeita. Você também pode [pedir ao assistente do proprietário](/pt-br/owner-assistant/capabilities/) que altere ou desfaça as instruções.

## Verifique o resultado

Envie uma nova mensagem de teste após salvar. O Instagram precisa de **All** porque não tem números de telefone de clientes para colocar na lista de permissões. Contatos silenciados ou pausados ainda podem permanecer em silêncio mesmo com **All** selecionado.

Os campos de [Business profile](/pt-br/settings/business-profile/) compartilham o mesmo botão de salvar. [Knowledge documents](/pt-br/settings/knowledge/) e [Contacts](/pt-br/settings/contacts/) salvam suas próprias alterações imediatamente. Se as respostas ainda falharem, use [a lista de verificação de respostas](/pt-br/troubleshooting/not-replying/).