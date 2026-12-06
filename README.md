# Minhas Contas

Backup recuperado do frontend publicado na Vercel.

## Recuperar o HTML

Os arquivos `source-backup/index.html.gz.b64.part-*` são partes do mesmo arquivo: primeiro foi aplicado gzip ao HTML publicado e depois Base64 para transferi-lo sem corromper caracteres.

Na raiz do repositório, execute:

```bash
bash scripts/restore-production-html.sh
```

O script gera `index.html` com o HTML capturado da versão publicada.

## Estado desta cópia

- Frontend: recuperado do deploy publicado.
- Assistente Luna: o frontend conserva a chamada ao endpoint existente.
- Backend `/api/luna`: a implementação original ainda está hospedada como Vercel Function e não foi incluída nesta recuperação. Não substitua nem redeploye a partir deste repositório até reconstruirmos e testarmos esse backend.
- Supabase: nenhuma configuração, tabela ou dado foi alterado nesta etapa. Não há credenciais privadas incluídas neste backup.

Este repositório é privado e serve como cópia de segurança inicial do projeto.

## Integração da Luna com Gemma 4

A branch `feat/cloudflare-gemma4-luna` contém a primeira implementação para ligar o chat atual à Cloudflare Workers AI, mantendo a rota `/api/luna` usada pelo frontend.

- Worker Cloudflare: `cloudflare/worker.js`
- Configuração do modelo: `cloudflare/wrangler.toml`
- Proxy Vercel: `src/api/luna.js`
- Testes do Worker: `cloudflare/test/worker.test.mjs`
- Instruções de ativação: `cloudflare/README.md`

Esta branch ainda não foi publicada em produção. A configuração das variáveis secretas na Cloudflare e na Vercel é necessária antes da ativação. O Supabase permanece intocado. A primeira versão mantém o chat em modo de orientação e devolve `action: null`, pois o formato do antigo sistema de ações com confirmação ainda não foi recuperado.
