# Minha Contas v0.1.5 — pacote-fonte

Versão Android: **0.1.5** · `versionCode 6`.

## Correções desta versão

- Layout responsivo no WebView para telas estreitas: textos, campos e botões podem quebrar linha e não ficam presos a alturas que cortam conteúdo.
- PicPay com instruções em três etapas: limite, fatura, pagamento no aplicativo PicPay e registro no Minha Contas. Registrar não movimenta dinheiro.
- Widget com mês, saldo disponível informado no app, próxima conta pendente e frase do dia. Usa as 100 frases originais sem repetir na mesma semana; atualiza ao salvar alterações no site e na mudança de data.
- Backup, armazenamento `contas`, preferências, temas e fórmulas financeiras preservados.

## Teste 320 e 420 DPI

O workflow `.github/workflows/build-android.yml` inicia dois Android Virtual Devices (API 35, perfil Pixel 7, retrato com 360×800 dp): 720×1600 px a 320 DPI e 945×2100 px a 420 DPI. Assim a largura lógica é igual e a densidade varia, para comparar a quebra de texto sem dar ao perfil de 320 DPI uma tela lógica artificialmente mais larga. Ele serve a pasta `website/` da própria branch por HTTP dentro do runner e salva capturas de tela como artifacts separados. A permissão HTTP só existe no manifest do build debug de teste; o Release continua com HTTPS e o endereço de produção.

Isso é um teste por emulador, não um teste nos aparelhos físicos.

## APK Release

Depois que os dois emuladores passarem, o workflow tenta gerar o APK Release assinado com a keystore já configurada nos repository secrets:

- `MC_RELEASE_KEYSTORE_BASE64`
- `MC_RELEASE_STORE_PASSWORD`
- `MC_RELEASE_KEY_ALIAS`
- `MC_RELEASE_KEY_PASSWORD`

A keystore não está no repositório. Não gere uma chave substituta caso já exista uma versão Release distribuída; as atualizações precisam manter a mesma chave.

O artifact, quando os secrets estiverem disponíveis, chama-se `MinhaContas-Android-v0.1.5-release`.
