# Luna com Cloudflare Workers AI (Gemma 4)

Esta implementação mantém o contrato que o frontend já utiliza:

- O navegador continua enviando POST /api/luna para a Vercel.
- A função src/api/luna.js encaminha o pedido ao Worker da Cloudflare.
- O Worker usa o binding env.AI e o modelo @cf/google/gemma-4-26b-a4b-it.
- A resposta continua no formato { "reply": "...", "action": null }.

O pedido preserva os campos message, context e history. O resumo financeiro é lido como dado fornecido pelo site; o Worker não recalcula os totais e não acessa banco ou PicPay.

## 1. Publicar o Worker na Cloudflare

É necessário ter uma conta Cloudflare com Workers AI habilitado.

No terminal:

    cd cloudflare
    npm install
    npx wrangler login

Gere um segredo aleatório e guarde-o temporariamente. Ele será usado apenas na comunicação entre Vercel e Cloudflare:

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
| LUNA_PROXY_TOKEN | O mesmo segredo usado no comando da Cloudflare |

Cadastre-as nos ambientes que serão usados (Preview para testar primeiro; Production somente quando estiver pronto). Depois publique um novo deploy da branch que contém src/api/luna.js.

Não use o valor literal <seu-subdominio>: substitua pelo subdomínio que a Cloudflare mostrar após publicar o Worker.

## 3. Teste

Abra o endereço do Worker com /health. Deve retornar ok: true e o nome do modelo.

Depois teste a Luna pelo próprio site. Faça perguntas simples e confira se ela diferencia:
- dinheiro disponível hoje;
- saldo previsto no fim do mês;
- resultado do mês inteiro;
- contas pagas e contas ainda abertas.

## Segurança e limitações desta primeira versão

- O segredo de integração fica no servidor, nunca no navegador.
- O Worker valida origem, método, token e tamanho do pedido.
- Não são gravadas conversas no Worker.
- Não há integração com Supabase, bancos ou PicPay; não altere essas configurações para ativar a IA.
- Ações de alteração de contas estão desativadas nesta primeira versão (action: null). A interface antiga tinha um fluxo de confirmação, mas a implementação e o formato completo das ações antigas não foram recuperados. A Luna pode orientar, mas a pessoa precisa fazer alterações pela própria interface.
- A Vercel continua sendo o endereço usado pelo navegador; o Worker é chamado pelo backend da Vercel.
- O uso do Workers AI pode ter cobrança conforme a tabela vigente da Cloudflare.

Consulte a documentação oficial:
- Modelo: https://developers.cloudflare.com/workers-ai/models/gemma-4-26b-a4b-it/
- Binding Workers AI: https://developers.cloudflare.com/workers-ai/configuration/bindings/
- Wrangler: https://developers.cloudflare.com/workers/wrangler/
