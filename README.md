# moonglish-android

App Android (Kotlin, Jetpack Compose) do Moonglish.

Faz parte do Moonglish. Produto, specs, tickets e os agentes ficam no hub [moonglish-development](https://github.com/dsonbaker/moonglish-development); abra o Claude Code lá. Veja `CLAUDE.md`.

## Requisitos

- JDK 21 (o Gradle roda com ele; configure `org.gradle.java.home` no `~/.gradle/gradle.properties` se o JDK padrão for outro).
- Android SDK com a plataforma `android-37.2` (compileSdk) e build-tools 36. Na primeira build, o AGP baixa a plataforma se as licenças já estiverem aceitas.
- Nada de Gradle instalado: use o wrapper (`./gradlew`, Gradle 9.9.3).

| Item | Valor |
|---|---|
| `applicationId` / pacote | `com.moonglish.app` |
| minSdk / targetSdk / compileSdk | 26 / 36 / 37.2 |
| UI | Compose, Material 3, edge-to-edge, Splash Screen API |
| Navegação | Navigation 3, uma pilha por aba |
| Versões | `gradle/libs.versions.toml` |

## Configuração local

Crie `local.properties` na raiz (já está no `.gitignore`, nunca versione):

```properties
sdk.dir=/caminho/para/Android/Sdk

# Opcional. Sem chave, o PostHog não inicia.
moonglish.posthog.apiKey=phc_...
# Opcional. Padrão: nuvem dos EUA (ADR-0001, P20).
moonglish.posthog.host=https://us.i.posthog.com
# Opcional. Padrão: endereço provisório até a página da Política existir.
moonglish.privacyPolicyUrl=https://...

# Opcional, só debug. Padrão: o mock do contrato em http://127.0.0.1:4010/ (ver abaixo).
moonglish.api.baseUrl=http://127.0.0.1:4010/
# Opcional, só debug e só contra o mock: cabeçalho Prefer em toda chamada, para ver os estados de
# Hoje no aparelho (ex.: code=500 para o erro, example=lista-vazia para o vazio).
moonglish.api.mockPrefer=
```

O build de release usa `moonglish.api.releaseBaseUrl` (ou `MOONGLISH_API_BASE_URL` no CI); sem isso, aponta para `https://api.moonglish.invalid/` e falha de forma clara.

### API no debug (mock do contrato)

```bash
# no repositório moonglish-api
go run ./cmd/mock                       # escuta em 127.0.0.1:4010
# com o aparelho ou emulador no adb
adb -s <serial> reverse tcp:4010 tcp:4010
```

HTTP sem TLS só é aceito no debug e só para `127.0.0.1`, `localhost` e `10.0.2.2` (`src/debug/res/xml/network_security_config.xml`).

No CI, as mesmas chaves entram por variável de ambiente: `MOONGLISH_POSTHOG_API_KEY`, `MOONGLISH_POSTHOG_HOST`, `MOONGLISH_PRIVACY_POLICY_URL` (ou `-Pmoonglish.posthog.apiKey=...`).

## Comandos

```bash
./gradlew assembleDebug        # APK de debug
./gradlew testDebugUnitTest    # testes de unidade e de UI Compose (Robolectric, sem emulador)
./gradlew lintDebug            # Android lint
./gradlew ktlintCheck          # estilo Kotlin
./gradlew -p build-logic test  # testes do gerador de tema
```

## Testes de ponta a ponta (Maestro)

Fluxos em `.maestro/` (configuração em `.maestro/config.yaml`). Precisam de um aparelho ou emulador pelo adb e do [Maestro](https://docs.maestro.dev) no PATH ou em `~/.maestro/bin`.

Os fluxos rodam com as animações do sistema desligadas ("Remover animações"). Com elas ligadas, a barra de tempo do trecho redesenha a cada quadro, a tela nunca para, e o Maestro espera até o limite depois de cada toque (ticket 04, P34e). Desligue antes e religue depois:

```bash
for s in animator_duration_scale transition_animation_scale window_animation_scale; do adb -s <serial> shell settings put global $s 0; done
ANDROID_SERIAL=<serial> ./gradlew installDebug
maestro --device <serial> test .maestro                         # todos os fluxos
maestro --device <serial> test .maestro --test-output-dir /tmp/maestro   # capturas fora do repositório
for s in animator_duration_scale transition_animation_scale window_animation_scale; do adb -s <serial> shell settings put global $s 1; done
```

Sem `--test-output-dir`, as capturas do `takeScreenshot` vão para `~/.maestro/tests/`. Seletores pelo texto de `strings.xml` até as tags de teste virarem `resource-id` (`testTagsAsResourceId`).

## Tema gerado dos tokens de design

O tema vem de `design/tokens/` do hub (decisão DD-0001, T3). O gerador fica neste repositório, em `build-logic/` (plugin Gradle `moonglish.design-tokens`), e a saída gerada é versionada aqui, para o build e o CI não dependerem do hub.

Regenerar depois de uma mudança nos tokens do hub:

```bash
./gradlew :app:generateDesignTokens
# caminho padrão dos tokens: ../moonglish-development/design/tokens
./gradlew :app:generateDesignTokens -Pmoonglish.designTokensDir=/outro/caminho/design/tokens
```

Conferir se a saída versionada está em dia com os tokens (sem o hub no caminho, só avisa):

```bash
./gradlew :app:checkDesignTokens
```

Arquivos gerados (não edite à mão):

| Arquivo | Conteúdo |
|---|---|
| `app/src/main/kotlin/com/moonglish/app/designsystem/generated/MoonglishColorSchemes.kt` | `ColorScheme` claro e escuro do Material 3 e as cores estendidas (acerto, destaque da redução, mídia, esqueleto) |
| `app/src/main/kotlin/com/moonglish/app/designsystem/generated/MoonglishDimensions.kt` | espaçamento, raio e `Shapes`, alvo mínimo de toque, duração de movimento |
| `app/src/main/kotlin/com/moonglish/app/designsystem/generated/MoonglishTypography.kt` | papel de tipografia para o estilo da escala M3 (sem tamanho fixo) |
| `app/src/main/res/values/tokens_colors.xml`, `values-night/tokens_colors.xml` | cores para o que o Compose não alcança: splash do sistema, fundo da janela e ícone |

A cor dinâmica do Android 12+ fica desligada (decisão T2). Telas usam só `MaterialTheme`, `MoonglishTheme.extendedColors` e os objetos `Moonglish*` gerados, nunca cor ou `dp` literal.

## Telemetria

PostHog Android, conforme o ADR-0001 do hub: inicia só com chave configurada, começa desligado (opt-out) até existir o consentimento, sem captura automática de telas, toques, deep links, gravação de sessão, pesquisas ou erros, e com GeoIP desligado. Código em `app/src/main/kotlin/com/moonglish/app/analytics/PostHogSetup.kt`.
