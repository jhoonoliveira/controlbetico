# ControlBético — regras para assistentes de desenvolvimento

Este repositório (`jhoonoliveira/controlbetico`, branch `main`) é desenvolvido pelo Jhoonatas com **dois assistentes**: Claude Code e Muse. A última alteração pode ter sido feita pelo outro assistente, e não por você.

## Regra principal: sempre olhar antes de mexer

Antes de alterar qualquer arquivo:

1. Busque a versão mais recente da branch `main` no GitHub (`git fetch` / `git pull`, ou o equivalente na sua interface).
2. Veja os últimos commits e o que mudou desde a sua última sessão.
3. Trabalhe em cima dessa versão mais recente. Nunca sobrescreva, reverta ou apague alterações que você não fez sem o Jhoonatas pedir explicitamente.
4. Se houver divergência ou conflito entre a sua cópia e a `main`, pare e avise o Jhoonatas antes de continuar.
5. Antes de publicar (commit/push), confira de novo se a `main` não mudou enquanto você trabalhava.

Outras regras de coordenação:

- Um assistente de cada vez mexendo no mesmo arquivo ou na mesma funcionalidade.
- Mensagens de commit claras e descritivas, para o outro assistente entender o que mudou só de ler o histórico. A mensagem do commit vira a nota de "o que mudou" da atualização no app, então escreva pensando no Jhoonatas.
- Não presuma que o estado que você lembra da conversa anterior ainda é o estado atual do código: confira no repositório.

## Contexto rápido do projeto

- App Android pessoal de controle de glicemia, carboidratos e insulina, feito com Capacitor. A tabela de alimentos (TACO) fica no repositório separado `jhoonoliveira/controlbetico-dados`.
- `www/index.html` concentra a interface e a lógica; `src/plugins-entry.js` expõe os plugins Capacitor em `window.CBN`; `android-src/MainActivity.java` é copiado para o projeto Android gerado. `www/versao.js` e `www/plugins.js` são gerados no build — não edite nem versione.
- Todo push na `main` dispara o workflow `.github/workflows/apk.yml`, que compila e assina o APK, testa no emulador, publica a release e o pacote de atualização automática (o app se atualiza por dentro, sem baixar APK novo). Ou seja: publicar na `main` gera uma versão nova do app.
- `nativo.txt` é o marcador de versão nativa: aumente o número quando uma mudança exigir instalar um APK novo (por exemplo, ao adicionar um plugin nativo). Mudanças só de web/JS não precisam aumentar.

## Regras do produto (pedidos do Jhoonatas)

- A parte de **glicemia está ótima do jeito que está**: não altere cálculo de dose, alimentos, histórico, relatórios nem registros de glicemia sem ele pedir explicitamente. Funcionalidades novas entram de forma aditiva e separada.
- **Pressão arterial e batimentos** é uma funcionalidade **opcional e separada**: liga/desliga em Ajustes → Funcionalidades, começa desligada, e desligada o app fica como antes (card, seletor e tela somem; os registros ficam guardados, só ocultos). Os registros ficam em `S.pressao`, separados dos de glicemia (`S.registros`), e não entram no cálculo de dose. Sem campo de braço (esquerdo/direito). O mapa/relatório de pressão é próprio, com períodos de 7/30/90 dias, tudo ou intervalo de datas escolhido.
