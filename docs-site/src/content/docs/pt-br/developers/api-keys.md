---
title: Chaves de API
description: Crie e rotacione credenciais por bot para a API REST pública.
translation: generated
source_hash: 7347ea0f88525807dc53368164cafa8c65344cc6cc0ccf29766703e487f77c9c
---

Todo bot tem acesso público à API (a capacidade `INTEGRATIONS`). Uma chave de API identifica exatamente um bot; as requisições não incluem um ID de bot na URL. Atualmente, as chaves têm o mesmo acesso público de leitura e envio de mensagens, sem escopos configuráveis de somente leitura.

## Criar uma chave

1. Abra **Settings**, **Integrations**, **API access** no bot desejado.
2. Insira um **Key name** descritivo, como o nome da integração, e selecione **Create key**.
3. Armazene a chave revelada com segurança. O valor completo é exibido apenas uma vez.
4. Envie-a a partir do seu servidor ou ferramenta de automação em toda requisição à API.

```http
Authorization: Bearer xai_REPLACE_WITH_YOUR_KEY
```

Alternativamente, envie `X-Api-Key` com o mesmo valor. Use um método de autenticação por requisição; um token Bearer não vazio tem precedência. Credenciais de login do painel e segredos de assinatura de webhook não são chaves de API públicas.

## Mantenha o acesso seguro

Não incorpore chaves em JavaScript de navegador, pacotes mobile, repositórios públicos ou capturas de tela de suporte. Use uma chave separada para cada integração, para que possa ser revogada independentemente. A chave pode ler dados de clientes, incluindo memória salva, enviar mensagens para as conversas existentes deste bot e enviar templates aprovados para qualquer número do WhatsApp a partir do número do bot.

Para rotacionar, crie uma substituta, atualize a integração, teste-a e depois **Revoke** a chave antiga. Se uma chave for exposta, revogue-a imediatamente. A revogação interrompe autenticações subsequentes; o segredo antigo não pode ser recuperado.

Chaves ausentes, inválidas ou revogadas recebem `401`. Um bot cuja capacidade foi removida recebe `403`. A cota padrão é de 10.000 requisições por chave por dia; excedê-la retorna `429` com `{"error":"rate_limit_exceeded"}`. Evite loops de nova tentativa muito frequentes.

Continue com a [referência da API REST](/pt-br/developers/rest-api/) ou configure [webhooks](/pt-br/developers/webhooks/) para receber eventos sem fazer polling.