# Minha Contas v0.1.4 — pacote-fonte

Versão Android: **0.1.4** · `versionCode 5` · APK Release assinado pelo GitHub Actions.

Este pacote contém o site, a API, o projeto Android e a rotina de compilação. O APK não vem dentro do repositório: ele é gerado pelo workflow depois que as credenciais privadas de assinatura forem configuradas.

## Estrutura

- `android/` — app Android WebView e widget nativo.
- `api/luna.js` — função da assistente Luna.
- `website/index.html` — site Minha Contas.
- `docs/daily-motivations-original.json` — arquivo-fonte com as 100 frases.
- `.github/workflows/build-android.yml` — compilação do APK Release.
- `README-v0.1.4.md` — estas instruções.

## Widget e frases

O widget nativo **Minha Contas — frase do dia** foi incluído no aplicativo. Ele usa as 100 frases de `android/app/src/main/assets/daily-motivations.json` (cópia do arquivo de `docs/`), mostra uma frase por dia e abre o aplicativo ao tocar.

Para adicionar: instale o APK, pressione uma área vazia da tela inicial, abra **Widgets** e arraste **Minha Contas — frase do dia** para a tela.

O widget não lê nem exibe saldo, contas ou dados financeiros do WebView. O “próximo passo” exibido é uma orientação fixa para abrir o app e conferir o que precisa ser organizado; assim, ele não mostra saldo negativo nem valores desatualizados. O Android pode atualizar o widget periodicamente (intervalo configurado de 30 minutos).

## O que foi preservado/corrigido no app

- O app não força uma paleta de cores nem remove gradientes e sombras do site.
- A abertura vai direto ao Minha Contas, sem a tela de boas-vindas que cobria o app.
- A safe-area superior considera a barra de status e o recorte da câmera.
- A rotação preserva a Activity sem recarregar a WebView.
- Continuam disponíveis a tela offline, exportação e restauração de cópia JSON.
- A API `api/luna.js` permanece sem alteração em relação ao pacote recebido.

## Configurar a assinatura no GitHub

Em **Settings → Secrets and variables → Actions**, crie estes quatro repository secrets:

1. `MC_RELEASE_KEYSTORE_BASE64` — conteúdo da keystore em Base64, sem quebras de linha.
2. `MC_RELEASE_STORE_PASSWORD` — senha do arquivo keystore.
3. `MC_RELEASE_KEY_ALIAS` — alias da chave.
4. `MC_RELEASE_KEY_PASSWORD` — senha da chave.

A keystore **não está incluída** neste pacote. Use a chave de assinatura definitiva do aplicativo e mantenha uma cópia segura fora do GitHub. Todas as versões Release futuras precisam da mesma chave para permitir atualização por cima da versão anterior. Não publique nem envie a keystore ou as senhas ao repositório.

Depois, abra **Actions → Build signed Android release → Run workflow** na branch `main`. O workflow compila com JDK 21, Android SDK 35 e Gradle 8.7, verifica a assinatura e publica o APK como artifact `MinhaContas-Android-v0.1.4-release` (retenção de 30 dias).

## Compilação local

Requisitos: JDK 21, Android SDK Platform 35 e Gradle 8.7. Defina `MC_RELEASE_KEYSTORE`, `MC_RELEASE_STORE_PASSWORD`, `MC_RELEASE_KEY_ALIAS` e `MC_RELEASE_KEY_PASSWORD` no ambiente e execute `gradle assembleRelease` dentro de `android/`.

## Instalação e teste

A versão debug e a versão Release assinada com outra chave não podem ser instaladas uma por cima da outra. Antes de trocar, exporte e confira a cópia JSON. Se precisar desinstalar o app debug para instalar o Release, restaure a cópia depois.

O widget e a navegação do app devem ser conferidos em um aparelho Android real. Não houve teste em aparelho físico nesta etapa.
