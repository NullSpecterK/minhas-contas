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