# Minhas Contas · redesenho do painel

Ramificação `redesign-financas`. O arquivo `index.html` na raiz é a nova interface completa (HTML, CSS e JavaScript em um só arquivo, sem bibliotecas novas).

## O que foi preservado
- Mesmos dados no navegador (`localStorage`: `contas`, `fs`, `contas-theme`, `contas-personalizacao`). Quem já usa o site continua vendo seus registros.
- Cálculos idênticos: resultado do mês, saldo previsto no fim do mês, fatura e limite PicPay, simulador "Cabe no orçamento?", análise do mês e plano de contas.
- Cópia de segurança (baixar e restaurar arquivos antigos), compartilhar pelo WhatsApp e copiar resumo.
- Assistente Luna, com a mesma chamada a `/api/luna` e confirmação antes de salvar.

## O que é novo
- Navegação com 7 seções: Visão geral, Transações, Contas e cartões, Orçamentos, Metas, Relatórios, Configurações.
- Categorias com ícones, orçamentos por categoria, metas financeiras e perfil (guardados em `minhas-contas-extras`, incluídos na cópia de segurança).
- Dados de exemplo apenas para quem ainda não tem registros, sempre sinalizados e nunca salvos.

## Atenção
O backend `/api/luna` continua fora deste repositório. Não publique na Vercel a partir daqui sem ele.
