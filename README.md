<div align="center">

<img src="docs/readme-banner.svg" alt="Minhas Contas — finanças pessoais com Kotlin e Android" width="100%">

# Minhas Contas

A demonstração abre no navegador. O diretório Android contém código para compilação, sem APK público validado. A restauração web exige o formato minhas-contas versão 1. Preserve os arquivos antigos. A cópia anterior à restauração fica em localStorage, na chave contas-anterior.

[![Android](https://img.shields.io/badge/ANDROID-3DDC84?style=for-the-badge&logo=android&logoColor=111111)](./android/)
[![Kotlin](https://img.shields.io/badge/KOTLIN-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)](./android/)
[![JavaScript](https://img.shields.io/badge/WEB-334155?style=for-the-badge&logo=javascript&logoColor=F7DF1E)](./website/)
[![Demonstração](https://img.shields.io/badge/ABRIR-DEMO-8B496D?style=for-the-badge&logo=vercel&logoColor=white)](https://minhas-contas-zeta.vercel.app/)

**Finanças pessoais em um app Android com interface WebView e recursos nativos.**

</div>

Aplicativo de finanças pessoais com frontend web e app Android em Kotlin. O app abre o site em uma WebView, mantém os registros financeiros no armazenamento local do navegador e oferece widgets nativos.

> [!IMPORTANT]
> **Todos os dados mostrados na demonstração são fictícios. “Helena” e o salário de R$ 4.850 são exemplos inventados e não representam uma pessoa ou renda real.** Não use dados financeiros reais em capturas de tela.

## Navegação

[Recursos](#recursos) · [Tecnologias](#tecnologias) · [Como abrir](#como-abrir) · [Capturas](#capturas-de-tela) · [Privacidade](#privacidade)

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

![Painel do app Minhas Contas com dados de demonstração fictícios](docs/screenshots/dashboard-demo.png)

## Site publicado

[Abrir Minhas Contas](https://minhas-contas-zeta.vercel.app/)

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

## Pré-requisitos de segurança

O backend da Luna usa LUNA_WORKER_URL (HTTPS), LUNA_PROXY_TOKEN, LUNA_REDIS_URL (endpoint REST HTTPS com EVAL), LUNA_REDIS_TOKEN e LUNA_RATE_SECRET (aleatório, exclusivo, servidor). Sem o contador compartilhado, o envio fica desabilitado. O padrão é 12 pedidos por IP em 60 segundos e 300 no total por janela de 24 horas, ajustável por LUNA_DAILY_LIMIT. Configure o proxy para sobrescrever os cabeçalhos de IP. A API continua pública. Aplique também um teto de gastos no provedor. A autorização de envio de dados na interface não autentica a pessoa.

O aplicativo exige WebView com WEB_MESSAGE_LISTENER, origem HTTPS oficial, arquivo JSON local com tamanho conhecido e no máximo 4 MiB. A CI de assinatura requer o ambiente release protegido, os quatro segredos de assinatura e uma aprovação. Não versione segredos.

### Teste local da Luna

Defina `REDIS_SERVER` com o caminho absoluto do executável redis-server e execute `node --test luna.test.cjs tests/redis.local.cjs`. O teste cria um Redis temporário em loopback, traduz os pedidos REST para RESP e simula o serviço de IA. Sem essa variável o Node pula o teste de integração. A autenticação REST do provedor precisa ser validada separadamente em ambiente de teste.
