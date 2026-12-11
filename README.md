# Minha Contas

Aplicativo de finanças pessoais com frontend web e app Android em Kotlin. O app abre o site em uma WebView, mantém os registros financeiros no armazenamento local do navegador e oferece widgets nativos.

> [!IMPORTANT]
> **Todos os dados mostrados na demonstração são fictícios. “Helena” e o salário de R$ 4.850 são exemplos inventados e não representam uma pessoa ou renda real.** Não use dados financeiros reais em capturas de tela.

## Recursos

- Organização local de entradas, contas, cartões, orçamentos e metas.
- Exportação e restauração de cópias JSON pelo app Android.
- Widgets nativos de resumo e frase do dia.
- Assistente Luna opcional, que envia a pergunta e um resumo do mês ao backend configurado.

## Tecnologias

- Kotlin, Android SDK e WebView
- HTML, CSS e JavaScript
- Vercel Functions para `/api/luna`

## Como abrir

### Frontend

Abra `website/index.html` em um navegador para ver a interface. A chamada da Luna depende da função `/api/luna` e das variáveis de ambiente configuradas no projeto Vercel.

### Android

Abra a pasta `android/` no Android Studio. O projeto declara `compileSdk 35`, Android Gradle Plugin 8.6.1 e Kotlin 2.0.20. O workflow usa JDK 21 e Gradle 8.7.

Para gerar um APK debug, sincronize o Gradle e compile a variante `debug`. O APK Release assinado exige a keystore e as credenciais configuradas como GitHub Actions secrets; esses arquivos e valores não devem ser adicionados ao repositório.

### Backend da Luna

`api/luna.js` encaminha as solicitações ao worker configurado por `LUNA_WORKER_URL` e `LUNA_PROXY_TOKEN`. Configure esses valores somente no ambiente da Vercel. Sem eles, a função responde que a integração não está configurada.

## Capturas de tela

Captura da demonstração. O painel informa que os valores são fictícios e não são salvos.

![Painel do Minha Contas com dados de demonstração fictícios](docs/screenshots/dashboard-demo.png)

## Site publicado

[Abrir Minha Contas](https://minhas-contas-zeta.vercel.app/)

## Estrutura

```text
android/       aplicativo Android e widgets
api/           função da assistente Luna
docs/          documentação e dados de exemplo
scripts/       restauração do snapshot mantido em source-backup/
source-backup/ partes compactadas da captura de referência
website/       frontend web atual
```

## Privacidade

Os registros financeiros ficam no armazenamento local do navegador. Ao usar a Luna, a pergunta e um resumo do mês aberto são encaminhados ao serviço configurado. Não envie senhas, CPF, números completos de cartão ou conta. Os exemplos deste repositório não contêm contas financeiras reais.
