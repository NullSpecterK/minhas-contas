# Luna com Cloudflare Workers AI (Gemma 4)

Esta implementação preserva o contrato do assistente que já existe no HTML:

- O navegador continua enviando POST /api/luna para a Vercel.
- A função src/api/luna.js valida origem e limite de mensagens e encaminha o pedido ao Worker.
- O Worker usa env.AI com o modelo @cf/google/gemma-4-26b-a4b-it.
- A resposta continua no formato { "reply": "...", "action": null } ou { "reply": "...", "action": { ... } }.
- O Worker valida novamente cada ação antes de devolvê-la para a tela de confirmação já existente.

## Ações preservadas

O servidor aceita somente estas propostas:

- add_income: name, amount, day opcional, received boolean
- add_bill: name, amount, day opcional
- add_purchase: name, amount, day opcional, paymentMethod avista ou picpay
- mark_bill_paid: billName, paymentMethod avista ou picpay
- mark_income_received: incomeName
- register_picpay_payment: amount
- set_picpay_invoice: amount
- set_current_balance: amount

Valores, dias, nomes e meios de pagamento são validados no servidor. Ações desconhecidas ou inválidas retornam action null. A aplicação existente continua responsável por mostrar a proposta e solicitar confirmação; a IA não grava nada diretamente.

## 1. Publicar o Worker na Cloudflare

É necessário ter uma conta Cloudflare com Workers AI habilitado.

No terminal:

    cd cloudflare
    npm install
    npx wrangler login

Gere um segredo aleatório e guarde-o temporariamente. Ele será usado apenas na comunicação entre a Vercel e a Cloudflare:

    openssl rand -hex 32

Cadastre exatamente o mesmo segredo no Worker:

    npx wrangler secret put LUNA_PROXY_TOKEN --config wrangler.toml

Cole o valor gerado quando o terminal solicitar. Não coloque esse valor no HTML, JavaScript do navegador, GitHub ou em mensagens públicas.

Antes de publicar, rode os testes:

    npm test

Publique:

    npm run deploy

A Cloudflare mostrará um endereço parecido com:

    https://minhas-contas-luna.<seu-subdominio>.workers.dev

A URL completa do endpoint será esse endereço seguido de /api/luna.

## 2. Configurar a Vercel

No projeto minhas-contas, abra Settings → Environment Variables e crie estas duas variáveis:

| Nome | Valor |
|---|---|
| LUNA_WORKER_URL | https://minhas-contas-luna.<seu-subdominio>.workers.dev/api/luna |
| LUNA_PROXY_TOKEN | O mesmo segredo cadastrado no Worker da Cloudflare |

Cadastre-as em Preview primeiro. O proxy também permite automaticamente o domínio único da própria publicação Preview por meio da variável de sistema VERCEL_URL. Depois de testar, configure Production. Não use o valor literal <seu-subdominio>: substitua pelo subdomínio mostrado pela Cloudflare.

O deploy da Vercel precisa incluir src/api/luna.js desta branch. O site publicado não muda até que você faça o deploy intencionalmente.

## 3. Teste

Abra o endereço do Worker com /health. Deve retornar ok: true e o nome do modelo.

Depois, teste a Luna no Preview:
- Pergunte quanto há disponível hoje.
- Pergunte o saldo previsto no fim do mês.
- Peça para sugerir uma nova conta.
- Confira se aparece uma proposta com a opção de confirmar, sem alteração antes da confirmação.

## Segurança e limites

- O segredo de integração fica no servidor, nunca no navegador.
- A Vercel valida o domínio de origem e limita cada IP a 12 mensagens por minuto.
- O Worker exige o segredo compartilhado, limita também o tamanho da mensagem e do contexto e valida todas as ações.
- O limite em memória é uma proteção básica por instância de execução, não um rate limiter global distribuído.
- Não são gravadas conversas pelo Worker.
- Não existe integração com banco, PicPay ou pagamentos reais. O Supabase permanece intocado.
- A IA só sugere ações. O frontend existente precisa pedir confirmação antes de aplicar qualquer mudança.
- A resposta JSON é solicitada pelo prompt e validada pelo servidor. O JSON Mode da Cloudflare não está ativado, pois a lista oficial atual de modelos compatíveis não inclui Gemma 4.

Documentação oficial:
- Modelo Gemma 4: https://developers.cloudflare.com/workers-ai/models/gemma-4-26b-a4b-it/
- Binding Workers AI: https://developers.cloudflare.com/workers-ai/configuration/bindings/
- JSON Mode e lista de modelos: https://developers.cloudflare.com/workers-ai/features/json-mode/
- Wrangler: https://developers.cloudflare.com/workers/wrangler/
