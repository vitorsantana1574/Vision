# Passo 1 — Diagnóstico ampliado (Lab 0.5.1)

> Passo 1 do plano priorizado em [`reports/Visão noturna Redmi 15C.md`](../reports/Visão%20noturna%20Redmi%2015C.md). **Tipo: medir.** Critério de saída do plano: **JSON sanitizado no repositório, sem dados pessoais.**

## Situação

| Item | Estado |
|---|---|
| Código do diagnóstico ampliado | **Implementado** (`Diagnostic.java`, `CapabilityText.java`) |
| Testes unitários da lógica pura (`CapabilityTextTest`) | **Passam** (6 testes) |
| Compilação do APK e Android Lint | **Passam** no GitHub Actions (`assembleDebug`, `testDebugUnitTest`, `lintDebug`) na branch `claude/beautiful-goodall-lnuqkq` |
| Execução no Redmi 15C | **Não testado** — depende de instalar o APK 0.5.1 e exportar o JSON |
| Identificador do sensor via `dumpsys` | **Pendente** — exige ADB no computador do usuário (o app não tem permissão `DUMP`) |
| JSON sanitizado no repositório | **Pendente** — após a exportação no aparelho |

Nada do caminho de captura/gravação foi alterado: a mudança só acrescenta campos ao JSON exportado pelo botão **"Exportar diagnóstico + amostras JSON"**. A versão mudou para `0.5.1` (`versionCode 6`) para distinguir os relatórios, e o JSON passa a ter `"diagnosticSchema": 2`.

## O que foi acrescentado ao JSON

Por câmera, no objeto `cameras[i].step1`:

| Campo | Chave Camera2 | Para que decide |
|---|---|---|
| `maxAnalogSensitivityISO` | `SENSOR_MAX_ANALOG_SENSITIVITY` | ISO máximo antes do ganho digital → ISO-alvo do modo manual (M4) |
| `flashAvailable` | `FLASH_INFO_AVAILABLE` | Existe LED traseiro utilizável |
| `flashInfoStrengthMaxLevel` / `DefaultLevel` | `FLASH_INFO_STRENGTH_*` (API 33) | Intensidade de `turnOnTorchWithStrengthLevel` (só com a câmera fechada) |
| `torchStrengthMaxLevel` / `DefaultLevel` | `FLASH_TORCH_STRENGTH_*` (API 35) | Se `> 1`, o torch é ajustável **durante a gravação** via `FLASH_STRENGTH_LEVEL` |
| `singleFlashStrengthMaxLevel` / `DefaultLevel` | `FLASH_SINGLE_STRENGTH_*` (API 35) | Referência do flash único |
| `tonemapMaxCurvePoints`, `tonemapModes` | `TONEMAP_*` | Curva tonal própria no ISP |
| `edgeModes`, `hotPixelModes` | `EDGE_*`, `HOT_PIXEL_*` | Matriz A/B do ISP (passo 5) |
| `timestampSource` | `SENSOR_INFO_TIMESTAMP_SOURCE` | `REALTIME` permite alinhar com sensores; `UNKNOWN` não |
| `sessionKeys` | `getAvailableSessionKeys()` | Parâmetros a passar em `SessionConfiguration` (M1) |
| `halInfoVersion` | `INFO_VERSION` | Texto livre do fabricante do HAL |
| `rawWhiteLevel`, `rawBlackLevelPattern`, `rawColorFilterArrangement` | `SENSOR_INFO_WHITE_LEVEL`, `SENSOR_BLACK_LEVEL_PATTERN`, `SENSOR_INFO_COLOR_FILTER_ARRANGEMENT` | Viabilidade de processar RAW |
| `rawOutputs` | tamanhos de `RAW_SENSOR`, `RAW10`, `RAW12`, `RAW_PRIVATE` com `minFrameDurationNs` e `stallDurationNs` | Se RAW atinge taxa de vídeo |
| `mandatoryStreamCombinations` | `SCALER_MANDATORY_STREAM_COMBINATIONS` | Combinações de streams garantidas (formato, maior tamanho) |

Cada campo é lido isoladamente: se um falhar, aparece como `"error: ..."` sem esconder os outros.

No objeto `graphics`:

- `gl`: contexto EGL/GLES 3 fora da tela (1×1) com `vendor`, `renderer`, `version`, `shadingLanguage`, `maxTextureSize`, listas completas `glExtensions`/`eglExtensions` e `planExtensions` com `true/false` para `GL_OES_EGL_image_external_essl3`, `GL_EXT_YUV_target`, `GL_EXT_disjoint_timer_query`, `EGL_ANDROID_presentation_time` e `EGL_ANDROID_recordable`.
- `vulkan`: versão (`android.hardware.vulkan.version` decodificada), nível, compute e nível dEQP declarados pelo sistema.
- `opencl`: presença de bibliotecas OpenCL em `public.libraries.txt` (vendor/system). **A versão OpenCL não é medida**: exige chamada nativa `clGetPlatformInfo` (NDK), que o app não tem. Se a leitura do arquivo for bloqueada pelo sistema, o campo mostra o erro.

## Procedimento no aparelho

1. Baixar o APK 0.5.1 do GitHub Actions (artefato **VisionLab-debug-APK** da execução da branch) e instalar. Se a atualização falhar por assinatura diferente, exportar os relatórios antigos, desinstalar o Lab anterior e instalar o novo; vídeos e fotos na Galeria permanecem.
2. Conferir a tela **VISION / Lab 0.5.1**.
3. **Logo após abrir o app, sem gravar**, tocar em **"Exportar diagnóstico + amostras JSON"** e salvar o arquivo.
4. Enviar o JSON na conversa. Ele será sanitizado antes de entrar no repositório: remover `events`, `captureSamples`, `motionSamples` e qualquer horário absoluto ou nome de arquivo; manter só o inventário.

### Identificador do sensor (opcional, exige computador com ADB)

O app não consegue ler `dumpsys` (permissão `DUMP` é de sistema). Com a depuração USB ligada:

```bash
adb shell dumpsys media.camera > camera_dump.txt
```

```bash
grep -inE "sensor ?name|sensorname|s5k|imx|sc5000|jns" camera_dump.txt | head -40
```

Compartilhar **somente as linhas filtradas** que contenham o nome do sensor. O dump completo pode conter dados do aparelho e não deve ir para o GitHub público.

## Como os resultados alimentam os próximos passos

- `maxAnalogSensitivityISO` → confirma ou derruba a inferência de que ISO 7025–8200 já é ganho digital, e fixa o ISO do M4.
- `torchStrengthMaxLevel` → define se o passo 2 testa torch multinível ou só liga/desliga.
- `planExtensions` + `eglExtensions` → confirmam a viabilidade do M1 (textura OES em GLES 3 e `eglPresentationTimeANDROID` para o encoder). Sem `GL_OES_EGL_image_external_essl3`, os shaders de entrada precisam ser GLSL ES 1.00.
- `rawOutputs` → se o menor `minFrameDurationNs` de RAW for maior que ~41,7 ms, RAW a 24 FPS fica descartado.
- `sessionKeys` e `mandatoryStreamCombinations` → configuração da sessão no M1.
