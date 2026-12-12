---
title: Catálogo e produtos
description: Anexe um catálogo da Meta, conecte-o ao WhatsApp e gerencie os produtos e o estoque usados no checkout.
translation: generated
source_hash: fdf923cf79879a097893a6d45ee1525bab47ffd8761d85685734253f0b932dcc
---

Os produtos ficam na Meta. A aba **Catalog** em **Settings** do ExpressAi permite anexar um catálogo existente e gerenciar seus produtos. Você precisa de acesso a esse catálogo no Meta Commerce Manager, além de uma conta do WhatsApp Business vinculada para exibir produtos no WhatsApp.

## Anexar e conectar

1. Crie o catálogo no Meta Commerce Manager, se necessário. Encontre o ID dele nas configurações do catálogo.
2. Cole-o em **Meta catalog ID** no ExpressAi e selecione **Attach catalog**.
3. No WhatsApp Manager, abra **Ferramentas da conta**, depois **Catalog**, e conecte esse catálogo à conta comercial.
4. Volte ao ExpressAi e selecione **Verificar conexão**. Procure por **Conectado ao WhatsApp**.

Anexar um catálogo e conectá-lo ao WhatsApp são etapas separadas. **Verificar conexão** apenas verifica; ela não estabelece a conexão. A Meta não permite que aplicativos criem catálogos ou realizem essa etapa de conexão para contas de pequenas empresas.

## Gerenciar produtos e estoque

Selecione **Adicionar produto**, informe um nome, preço, moeda e a imagem obrigatória, depois **Salvar**. Descrição e categoria são opcionais; os rótulos de categoria agrupam a lista de produtos do WhatsApp e permitem até 24 caracteres. Revise **Disponível** e **Estoque (em branco = não rastreado)** antes de testar.

Pedidos pagos reduzem o estoque rastreado na Meta. Ao chegar a zero, o produto fica sem estoque e é ocultado do WhatsApp. Ao reabastecer, verifique tanto o estoque quanto a disponibilidade. Alterações feitas diretamente na Meta podem levar vários minutos para aparecer; alterações no ExpressAi também podem precisar de um pequeno atraso de propagação da Meta.

**Excluir** remove um produto da Meta. **Desanexar** remove o catálogo deste assistente sem excluí-lo na Meta. Nenhuma das ações deve ser usada como uma alternância temporária de estoque.

## Testar pedidos

Peça ao assistente conectado por `menú` a partir de um número de cliente permitido. Verifique nomes, preços, imagens e disponibilidade. Conecte o [Stripe em Integrations](/pt-br/settings/integrations/) para o checkout do catálogo e, em seguida, siga [pedidos](/pt-br/conversations/orders/) para acompanhar o resultado. Produtos de catálogo não são compatíveis com a ativação de pré-pedido em lote no mesmo bot.