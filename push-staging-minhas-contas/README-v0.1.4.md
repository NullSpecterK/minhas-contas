# Minha Contas v0.1.4-corrigida — pacote-fonte

Pacote pronto para compilar e publicar. **Não contém APK e não inclui a chave
privada de assinatura.** Nada aqui foi publicado no GitHub, na Vercel ou na
Play Store — publicar é um passo separado, quando a Adriana aprovar.

## Base usada

Base: `MinhaContas-projeto-completo-antigo.zip` enviado pela Adriana
(MainActivity da Arena v0.1.4 + o `website/index.html` antigo, que é
byte a byte igual ao site que está no ar hoje em
https://minhas-contas-zeta.vercel.app/).

O APK v0.1.3 que ela tinha (debug, 811 KB) é **mais antigo** que esse projeto:
o APK ainda não tinha a correção de safe-area nem a tela offline. Este pacote
já parte do código mais novo.

## O que foi corrigido aqui (e por quê)

| Problema | Onde estava | Correção |
|---|---|---|
| O app impunha uma paleta azul-marinho a **todos** os temas do site e apagava **todos** os gradientes e sombras (`*{background-image:none!important;box-shadow:none!important}`). Era o que deixava o site "horrível" e sem graça, e o tema ameixa da Adriana virava azul sem ela pedir. | `MainActivity.kt` (CSS injetado) | Removido. O app **não muda mais cor nem layout do site**. Os temas continuam sendo os do site, e os temas extras (oceano, menta, areia, terracota, grafite) foram mantidos porque só **adicionam** opções. |
| Tela de boas-vindas cobrindo o app inteiro a cada abertura ("Bem-vindo ao sistema!"), com animação pesada. | `MainActivity.kt` (overlay `mc-welcome`) | Removido. O app abre direto no Minha Contas. |
| Folga do topo de no mínimo **48 px** empurrava o cabeçalho para baixo demais. | `MainActivity.kt` (regra `.topbar`) | Virou no mínimo **16 px** + a medida real da câmera/barra de estado. O seletor de mês continua sem ficar tampado no Moto G86 (câmera central) e sem sobrar um espaço gigante. |
| O site em si não tinha nenhuma folga no topo: `.topbar` grudado no `top:0`, sem `env(safe-area-inset-top)`. A safe-area só existia embaixo (menu inferior). | `website/index.html` | Adicionado `padding-top: max(.85rem, env(safe-area-inset-top, 0px), var(--mc-safe-top, 0px))` nas duas regras `.topbar` (desktop e celular). Só o topo mudou — cores e layout continuam iguais. |
| Cor da barra do navegador roxa (`theme-color #5B2A4F`). | `website/index.html` e ícone do app | Mudada para azul-marinho `#17394F` (meta `theme-color` e `ic_launcher.xml`). |
| Girar o celular recarregava o WebView do zero (podia perder o mês aberto). | `AndroidManifest.xml` | `configChanges` agora inclui `smallestScreenSize`, `screenLayout` e `uiMode`. |

## O que foi mantido porque já estava certo

- Safe-area real no app: `WindowInsets` (barras do sistema + recorte da câmera)
  passados para a página como `--mc-safe-top` / `--mc-safe-bottom`.
- Tela offline amigável ("Sem conexão no momento") com botão
  "Tentar novamente" — na v0.1.3 do APK não existia.
- Restaurar cópia JSON (seletor de arquivos) e exportar cópia ("Salvar como").
- Links externos abrem no navegador; só o site do Minha Contas fica no app.
- Cache `LOAD_DEFAULT` (reaproveita o que já carregou quando a rede cai).
  **Não é offline total**: o site mora na Vercel, o app precisa de internet.
- `api/luna.js` **não foi alterado**.

## Estrutura

- `website/index.html` — site com a correção do topo. Para atualizar o site:
  copie para a raiz do projeto web, faça antes uma cópia do `index.html`
  atual, preserve a pasta `api/`, crie uma prévia (`vercel deploy`) e só
  publique depois de aprovar no celular.
- `api/luna.js` — função da Luna (sem alterações).
- `android/` — projeto Kotlin/Gradle do WebView (versionCode 5, 0.1.4).
- `.github/workflows/build-android.yml` — compila o APK Release assinado.

## Compilar o APK Release (GitHub Actions — recomendado)

1. Crie o repositório no GitHub (nome e público/privado a escolha da Adriana)
   e envie estes arquivos.
2. Em **Settings → Secrets and variables → Actions**, crie:
   `MC_RELEASE_KEYSTORE_BASE64`, `MC_RELEASE_STORE_PASSWORD`,
   `MC_RELEASE_KEY_ALIAS`, `MC_RELEASE_KEY_PASSWORD`.
3. **Actions → Build signed Android release → Run workflow** e baixe o APK.

A chave de assinatura **não está neste pacote**. Guarde a keystore e a senha
em lugar seguro: **todas** as próximas versões Release precisam da mesma chave.

## Compilar localmente

Requisitos: JDK 21, Android SDK Platform 35 e Gradle 8.7.
Defina as variáveis `MC_RELEASE_KEYSTORE`, `MC_RELEASE_STORE_PASSWORD`,
`MC_RELEASE_KEY_ALIAS` e `MC_RELEASE_KEY_PASSWORD` e, na pasta `android/`:

```
gradle assembleRelease
```

(O projeto não inclui o `gradle-wrapper.jar`; com o Gradle instalado, rode
`gradle wrapper` uma vez para gerá-lo, ou compile com o Gradle instalado.)

## Antes de instalar a 0.1.4 — leia, é importante

A v0.1.3 que está no celular é **debug** e esta é **release** (chave diferente).
O Android **não** instala uma por cima da outra. Para não perder os dados:

1. No app atual, exporte a cópia JSON e confirme onde ela foi salva.
2. Desinstale o app debug.
3. Instale o APK Release 0.1.4.
4. No app novo, restaure a cópia JSON.

O `allowBackup` continua `false` de propósito: o backup do Android não salva
o `localStorage` do WebView de forma confiável — a cópia JSON é o backup real.

## Teste no celular antes de distribuir (não foi possível testar aqui)

Não havia celular físico nem emulador neste ambiente, então **nada foi testado
em aparelho**. Antes de usar como versão final, testar no Moto G86:

- [ ] Seletor de mês 100% visível e clicável, sem a câmera cobrir nada.
- [ ] Girar o celular não perde o mês aberto nem o que foi digitado.
- [ ] Trocar de mês, adicionar transação, trocar de tema (o tema escolhido
      tem que continuar o mesmo depois de fechar e abrir o app).
- [ ] Exportar JSON, desinstalar, instalar, restaurar JSON (dados voltam).
- [ ] Sem internet: aparece "Sem conexão no momento" e o botão tenta de novo.
- [ ] Botões e seletores com no mínimo 48 px de altura, sem texto cortado.

## O que ainda falta (não está neste pacote)

- Widget da tela inicial (mostrar próximo passo e frase do dia, sem mostrar
  saldo negativo em vermelho) — precisa de código nativo novo; não foi feito.
- As 100 frases motivacionais dentro do app/widget — dependem do widget.
- Teste real em aparelho com câmera central, com notch e sem notch.
