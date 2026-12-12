---
title: Configurações gerais
description: Configure identidade, permissões de resposta, fuso horário, limites diários e destinatários de notificação para um assistente.
translation: generated
source_hash: 736348ffd7626811f2abf8efe5e7f67f823270d671977c75139b6799d46d3fbe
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

## Verifique o resultado

Envie uma nova mensagem de teste após salvar. O Instagram precisa de **All** porque não tem números de telefone de clientes para colocar na lista de permissões. Contatos silenciados ou pausados ainda podem permanecer em silêncio mesmo com **All** selecionado.

Os campos de [Business profile](/pt-br/settings/business-profile/) compartilham o mesmo botão de salvar. [Knowledge documents](/pt-br/settings/knowledge/) e [Contacts](/pt-br/settings/contacts/) salvam suas próprias alterações imediatamente. Se as respostas ainda falharem, use [a lista de verificação de respostas](/pt-br/troubleshooting/not-replying/).