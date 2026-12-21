# Vision — arquitetura técnica verificada e arquitetura proposta

> **Atualização 21/12/2026 — Vision 0.6:** os marcos **M1 a M4** (entrada de quadros, análise de sinal, prévia processada, denoise temporal com compensação de movimento e MP4 processado via MediaCodec/MediaMuxer) foram **implementados no código**, com processamento em GPU (OpenGL ES 3) em vez de YUV na CPU. Verificados por compilação, testes, lint e simulação; **ainda não testados no Redmi 15C**. Detalhes em [VISION_0_6_NOTURNO.md](VISION_0_6_NOTURNO.md). O texto abaixo é preservado como estava em 06/12/2026.

> **Atualizado em 06/12/2026.** Documento de engenharia para continuidade com o **Claude** ou outra LLM. **As seções "atual" são verificadas no código da branch main; as seções "proposta" não são funcionalidades existentes.** Visão geral/histórico em [PROJETO_VISION_PARA_CLAUDE.md](PROJETO_VISION_PARA_CLAUDE.md).

## 1. Resumo arquitetural

**Objetivo final:** criar um gravador Android pessoal que maximize **detalhe real** em vídeo com pouca luz e **câmera em movimento**, preservando FPS útil, nitidez, foco, latência, durabilidade do MP4 e aquecimento aceitável. A interface será PT-BR, sem conta, operação local/offline. Fotos são secundárias.

**Estado entregue:** `Vision Lab 0.5.0`, APK experimental funcional **para diagnóstico e gravação sem processamento noturno próprio**. O app atual não é um pipeline de vídeo GPU/IA. A captura trabalha com `Camera2` e `MediaRecorder` e obtém telemetria em paralelo.

**A grande mudança arquitetural seguinte** é inserir **acesso aos frames de vídeo antes do codificador**, mantendo um modo de captura original/seguro para comparação e recuperação em caso de falha.

## 2. Ambiente, estrutura e dependências atuais (VERIFICADOS)

| Elemento | Estado no GitHub |
|---|---|
| Plataforma | Android nativo Java, pacote `com.nightcapture.lab` |
| Projeto | Gradle, plugin Android `8.7.3`, Gradle executado em CI `8.9`, Java `17` |
| SDK | `compileSdk 35`, `minSdk 35`, `targetSdk 35` |
| Versão | `versionCode 5`, `versionName 0.5.0` |
| `MainActivity.java` | Interface programática, Camera2, MediaRecorder, JPEG, MediaStore, eventos, sensores e exportação |
| `Diagnostic.java` | Inventário de hardware Camera2, codecs, recursos gráficos/sensores, status térmico |
| `AndroidManifest.xml` | `CAMERA`, activity principal `portrait`, `allowBackup=false`, tráfego em texto claro desabilitado |
| CI | `.github/workflows/android-apk.yml` compila `assembleDebug`; `android-quality.yml` executa `testDebugUnitTest` e `lintDebug` |
| Distribuição | `publish-lab-0_5.yml` compila e cria uma release experimental específica da versão 0.5, não é fluxo de release genérico |
| Armazenamento de vídeo | `MediaStore` em `Movies/VisionLab`, gravação MP4 |
| Armazenamento de foto | `MediaStore` em `Pictures/VisionLab`, JPEG |
| Exportação | `ACTION_CREATE_DOCUMENT`, formatos JSON/CSV, usuário escolhe onde salvar |
| Privacidade de runtime | Sem `INTERNET`, sem permissão de microfone, gravação local; JSON bruto exportado pelo usuário possui horários/identificadores e deve ser sanitizado antes do GitHub |

**Não há diretórios de testes instrumentados ou módulos de processamento próprios no tree atual**. O CI chama uma tarefa de teste, mas isso **não equivale** à existência de testes unitários abrangentes nem a ensaio físico do Redmi.

### Pastas atuais

```text
Vision/
  app/
    build.gradle
    src/main/
      AndroidManifest.xml
      java/com/nightcapture/lab/
        MainActivity.java        # UI + camera + video + foto + sensores + exportacao
        Diagnostic.java          # inventario de capacidades
  .github/workflows/
    android-apk.yml
    android-quality.yml
    publish-lab-0_5.yml
  RESULTADOS/
    RELATORIO_CONSOLIDADO.md
    STATUS_TESTES.md
    videos_medicoes.csv
    fotos_medicoes.csv
    inventario_camera_sanitizado.json
    RODADA_2026-11-24/...
    RODADA_2026-12-06/...
  PROTOCOLO_DE_TESTES.md
  README.md
  docs/
    PROJETO_VISION_PARA_CLAUDE.md
    ARQUITETURA_VISION.md
```

## 3. Fluxo de execução EXISTENTE (não mudar sem teste)

```text
Activity onCreate
   |-- solicita permissao CAMERA
   |-- inicia HandlerThread "vision-camera"
   |-- descobre cameras e escolhe traseira com maior pixel array
   |-- abre CameraDevice (Camera2)
   v
CameraCaptureSession de PREVIA
   |-- TextureView / Surface de preview
   |-- ImageReader JPEG
   |-- CaptureCallback de metadados a cada captura, amostra a cada 5 quadros
   v
Botao iniciar video
   |-- cria entrada MediaStore IS_PENDING=1
   |-- configura MediaRecorder de VIDEO, sem AUDIO
   |-- fecha sessao anterior; cria sessao PREVIEW + MediaRecorder Surface
   |-- setRepeatingRequest(TEMPLATE_RECORD)
   |-- inicia MediaRecorder ao confirmar nova sessao
   v
Gravacao ativa
   |-- sensor metadata: ISO, exposicao, FPS, AE/AF/AWB, foco reportado
   |-- sensores inerciais: acelerometro/rotacao virtual (se existentes)
   |-- eventos com nome de clipe e estado termico inicial
   v
Botao parar / onPause
   |-- encerra sessao/repeating
   |-- MediaRecorder.stop/release
   |-- IS_PENDING=0 se arquivo valido ou remove MP4 se stop falhou
   |-- reconfigura preview
   v
Exportar diagnosticos por seletor de documentos: JSON / CSV
```

**Pormenores relevantes:**
- `MainActivity.request()` constrói o pedido Camera2. `Automático` usa AE ligado e range de FPS exato quando anunciado; `Manual` desliga AE, define ISO/exposição e limita o tempo de exposição em vídeo ao orçamento de um quadro. `Detalhes`/`Movimento` são, no código, caminhos de AE normal sem filtro próprio; seus nomes não comprovam melhor qualidade.
- `MediaRecorder` usa bitrate **6 Mbps em 720p** ou **12 Mbps em 1080p** nominal; o MP4 é a referência de FPS realmente codificado, não o FPS na interface ou nos `captureSamples`.
- O `CaptureCallback` coleta dados de sensor a cada 5 capturas, até limite de **10.000** amostras. `onSensorChanged` registra aproximadamente a cada **100 ms por tipo**, limite de **12.000** amostras de movimento; `TYPE_ROTATION_VECTOR` é representado como **magnitude angular entre leituras**, não orientação completa calibrada.
- `Diagnostic.inventory()` enumera características, inclusive `nightExtensionAdvertised`, `lowLightBoostAdvertised`, codecs/saídas YUV possíveis; **a capacidade anunciada não garante execução de sessão simultânea ou velocidade real**.
- O `onPause()` **interrompe vídeo e fecha câmera**. Não há `Service` de background, áudio ou gravação oculta.
- O JPEG utiliza `ImageReader` em sessão de prévia, não durante a sessão do `MediaRecorder`; o formato é separado do fluxo de MP4.
- Os arquivos JSON/CSV são **diagnósticos brutos**, não prontos para versionar publicamente. A sanitização dos resultados publicados em `RESULTADOS/` é uma etapa de análise, distinta da exportação do APK.

### Limitações arquiteturais do app atual

1. **Sem YUV frame processor:** não há fila de frames `YUV_420_888` ligada ao fluxo de vídeo, shader de imagem, MediaCodec com entrada processada ou codificação após o processamento.
2. `MainActivity` concentra câmera, UI, estado, armazenamento e diagnósticos; isso funcionou para laboratório, mas dificulta introduzir processamento com segurança.
3. O HAL pode rejeitar combinações de saídas em paralelo. **Nunca presumir** que `preview + MediaRecorder + ImageReader YUV + JPEG` funciona só porque cada tamanho aparece isoladamente no inventário.
4. Campos de ISO/exposição continuam editáveis em modo automático e aparecem como `requested` nos logs, embora não sejam aplicados; a UI futura deve desabilitar/indicar explicitamente quando ignorados.
5. Há códigos de foco/distância inconsistentes no HAL: não tratar `focusDistanceDiopters` negativo como distância válida.
6. Os eventos brutos usam horários absolutos/nome de gravação. Não versionar relatórios crus do usuário em GitHub público.

## 4. Arquitetura PROPOSTA do Vision com processamento

**Não implementar tudo de uma vez.** Introduzir módulos progressivamente, sem romper a opção de vídeo original.

```text
                         UI PT-BR (uma pessoa)
                             |
                    CaptureCoordinator (estado)
                             |
                  Camera2Source + capacidades
                         /             \
               RAW caminho seguro    Pipeline de processar (PoC)
               MediaRecorder         YUV_420_888 / buffer limitado
               MP4 normal               |
                                   FrameAnalyzer
                              luminancia/ruido/sinal util
                                        |
                                 MotionEstimator
                          delta de rotacao + fluxo visual
                                        |
                                Denoise / ToneMapper
                           controles e limites conservadores
                                        |
                               PreviewRenderer (GPU)
                                        |
                              ProcessedVideoEncoder
                        Surface/EGL -> MediaCodec -> MediaMuxer
                                        |
                                   MediaStore MP4
                             + MetricsCollector
```

Este diagrama descreve **componentes a construir**; nada nessa cadeia de análise/pós-processamento está pronto na `main`.

### Responsabilidades e arquivos possíveis (NÃO EXISTEM AINDA)

| Módulo sugerido | Responsabilidade | Prioridade |
|---|---|---|
| `CaptureCoordinator` | Máquina de estados `IDLE → PREVIEW → STARTING → RECORDING → STOPPING`, erros e cleanup robusto | P0 |
| `Camera2Source` | Abstrair criação e negociação de streams, capacidades, controles AE/AF/ISO/FPS e fallback | P0 |
| `RawRecorder` | Preservar o caminho MP4 atual via MediaRecorder, sem transformações | P0 |
| `FrameAnalyzer` | Receber YUV, histograma, estimativa de brilho/textura/sinal útil, sem salvar frames | P1 |
| `PreviewProcessor` | Transformar frames para preview, realce conservador e denoise espacial inicial | P1 |
| `MotionEstimator` | Integrar rotação virtual (quando disponível) e movimento visual com confiança | P2 |
| `TemporalDenoiser` | Fusão temporal de poucos quadros, com proteção contra ghosting/oclusões | P2 |
| `ProcessedVideoEncoder` | Codificar frames processados em MP4 com PTS coerentes e finalização segura | P3 |
| `DiagnosticsCollector` | Centralizar FPS de captura/processamento/MP4, latência, calor e falhas | P0–P3 |
| `MediaStoreRepository` | Encapsular inserção `IS_PENDING`, persistência, cancelamento/rollback | P0 |
| `UsbIrCameraSource` | Integração **futura/opcional** UVC e iluminação IR após compatibilidade demonstrada | Fora da PoC |

Nomes sugeridos servem para orientar refatoração; não mudar o projeto inteiro só para coincidir com esta lista. Começar por separar responsabilidade **sem alteração de comportamento**, validando o APK antes de novas superfícies Camera2.

## 5. Estratégia de processamento e integridade de vídeo (PROPOSTA)

### P1: primeiro pipeline demonstrável

1. Experimentar `ImageReader` com `YUV_420_888` em resolução limitada (ex.: 640×360 ou 720p, **de acordo com o HAL**); não confundir capacidades isoladas com suporte de streams simultâneos. Usar `acquireLatestImage()` ou fila com atraso limitado e **fechar todas as imagens**; evitar acumular buffers, ANR e travar câmera.
2. Processar o sinal **apenas na prévia** inicialmente: níveis pretos, transformação de sombras monotônica limitada, correção de cor com saturação controlada, denoise espacial conservador. Registrar FPS de processamento e latências p50/p95. Não inventar detalhes invisíveis.
3. Possibilidade de GPU via OpenGL ES foi anunciada, mas a velocidade **precisa ser medida** no Helio G81. CPU fallback simples e sistema capaz de desabilitar filtros sem derrubar câmera.
4. A/B visual com o preview original e o preview transformado e comparação **com as mesmas cenas**. O caminho `RawRecorder` continua como plano de segurança. Não rotular preview processado como vídeo processado no arquivo.

### P2: processamento temporal sensível a movimento

- Um pequeno buffer de frames, com orçamento explícito de memória e latência, apenas em RAM; não persistir frames por padrão.
- Estimar movimento por diferenças/fluxo visual e `rotation_step_deg` como pista adicional, com **confiança baixa** quando houver muito ruído. Alinhar de forma robusta; limitar mistura temporal em bordas, objetos móveis e oclusões; nunca usar fusão temporal ingênua que gera rastros.
- Aplicar a exposição manual somente em modo Manual e logar o valor **efetivo**. O ajuste adaptativo de exposição deve obedecer aos controles disponíveis e considerar blur em movimento; não assumir que AE suporta transição instantânea sem reiniciar a sessão.
- Detectar cena de **sinal insuficiente** e mostrar mensagem informativa; nenhuma IA deve reconstruir objetos como se fossem capturados.

### P3: vídeo processado (difícil e independente do preview)

- Criar codificação usando `MediaCodec` com `input Surface`/EGL ou caminho equivalente comprovado no dispositivo, e `MediaMuxer` para MP4, **sem perder ordem nem timestamps**.
- Tratar orientação, stride/crop/color space de YUV, PTS original e sincronização, diferença entre taxa de quadros de sensor e MP4 e arquivo `IS_PENDING` recuperável em falhas.
- Não pressupor que preview processado = MP4 processado. O arquivo final precisa ser reaberto, ter PTS monotônicos e passar em análise externa.
- Para comparação A/B: preferir **ensaios sequenciais controlados** ou opção de guardar captura original em execução separada. Dupla gravação simultânea só depois de comprovar bandwidth/streams e calor; evitar quebrar a captura.
- Medir `capture FPS`, `process FPS`, `encode FPS`, tempo por frame, `p95` de latência, drops, duplicações, travamentos, tamanho final, temperatura e bateria. **24 FPS é ponto de partida experimental**, não requisito rígido nem promessa.

### Regras de fallback

- Se falta YUV simultâneo, codec processado ou performance, retornar à **gravação original** e emitir aviso de capacidade não suportada.
- Se o pipeline atrasar, **descartar trabalho de preview antigo** antes de deixar a fila crescer indefinidamente; decisões sobre descarte de frames de gravação precisam ser explícitas e medidas.
- Em falha de codificador, fechar surfaces/codecs com segurança, não publicar MP4 inválido, restaurar a captura básica se possível e registrar evento.
- Isolar threading (UI, callbacks Camera2, render GPU, codificador) e impedir operações pesadas na thread principal.

## 6. Requisitos não funcionais e critérios de avanço

- **Gravação antes de efeitos**: nenhum ganho visual justifica corromper um MP4 ou travar durante um giro.
- **Nitidez real em movimento**: testar caminhada, giro lateral, giro rápido, foco aproximando/afastando, objeto móvel, transição entre luz fraca e escuridão. Evitar aprovação baseada em quadro parado.
- **Qualidade comparada por cenário controlado**: mesma iluminação aproximada, trajeto, distância e objeto texturizado; comparar quadros equivalentes e relatar incerteza.
- **Sem promessa impossível**: o teste [ESC01/ESC02](../RESULTADOS/RODADA_2026-12-06/RELATORIO_ESC01_ESC02_LUZ_AUXILIAR.md) mostrou que luz adicional torna detalhes visíveis; não provou limiar em lux nem IR.
- **Termal e autonomia**: vídeos de 20–40 s deram thermalStatus=0 no início/fim; ensaio de 5 min caminhando continua necessário antes de afirmar uso prolongado.
- **Privacidade local**: sem rede por padrão; mídia sempre no aparelho; exportar diagnósticos por ação explícita do usuário. Sanitizar eventos antes de publicar no GitHub.
- **Teste físico indispensável**: sucesso em `assembleDebug`, `lintDebug` e `testDebugUnitTest` não assegura que MediaCodec/Camera2 funcionem no Redmi. Reportar falha/sem teste com clareza.

### Testes básicos de regressão que o Claude deve preservar

1. Abrir app em Android 16 e obter prévia traseira sem tela preta.
2. Gravar um MP4 original 720p/H.264/24 FPS e validá-lo com decoder/ffprobe, sem trocas de cores inesperadas nem corrupção.
3. Conferir 30 FPS e mudança de ISO/exposição reais no JSON/CSV.
4. Escolher Manual ISO/exposição e **confirmar efetividade pelo `CaptureResult`**, não apenas por campos preenchidos.
5. Salvar JPEG e confirmar tamanho/visibilidade na Galeria.
6. Interromper gravação, voltar à prévia e reiniciar sem vazamento de `CameraDevice`, `ImageReader` ou `MediaRecorder`.
7. Testar pausa/Home/erro de sessão e arquivo `IS_PENDING` limpo corretamente.
8. Exportar JSON/CSV e conferir identidade da versão, estado AF/AE, dados de movimento e separação de clipes.
9. Validar que o pipeline **não publica imagens reais**, apenas métricas sanitizadas e texto técnico.
10. Só depois testar preview processado e vídeo processado em trajetos noturnos, comparando contra raw.

## 7. Infravermelho, iluminação e limites físicos

**Visão com zero luz visível usando somente o sensor traseiro atual NÃO foi comprovada.** O sensor tem resposta óptica limitada e pode ter filtro IR; não assumir que LED IR tornará o Redmi uma câmera noturna. Quando não chegam fótons detectáveis ao sensor, software não recupera forma fiel dos objetos.

**Linha de pesquisa futura separada**:
- Validar **USB host/OTG** no Redmi e suporte de Android à câmera externa com dispositivo USB **UVC efetivamente compatível**.
- Usar câmera sabidamente sensível a infravermelho e iluminador seguro, com projeto físico que **não obstrua a lente, não aqueça contra a pele e respeite segurança ocular**.
- Avaliar autonomia, formato entregue (MJPEG/YUY2 etc.), acesso a frames no Android, FPS, sincronização e gravação local.
- Não priorizar essa linha acima do PoC de baixo brilho com a câmera existente, a não ser que o requisito "sem luz visível" seja obrigatório para a versão inicial.

## 8. Trabalho colaborativo e fonte de verdade para o Claude

1. **Antes de alterar arquivos:** ler [projeto/hand-off](PROJETO_VISION_PARA_CLAUDE.md), este documento, `MainActivity.java`, `Diagnostic.java`, `PROTOCOLO_DE_TESTES.md`, `RESULTADOS/STATUS_TESTES.md` e `RESULTADOS/RELATORIO_CONSOLIDADO.md`.
2. **Classificar cada afirmação:** `implementado no código`, `validado em Xiaomi`, `proposto` ou `não testado`; nunca misturar as categorias.
3. Fazer mudanças incrementalmente em **branch própria/PR**, quando viável, preservar a linha principal da câmera e executar CI e teste físico antes de considerar recurso pronto.
4. Manter registros do que foi modificado, falhou, validado e próximo passo, indicando arquivos/commits. Não sobrescrever relatórios antigos; novas rodadas ficam em `RESULTADOS/` como métricas derivadas.
5. **Não versionar vídeos/fotos/frames/áudio** ou diagnósticos crus com informações pessoais. O repo é público. O usuário quer poder excluir os anexos e continuar desenvolvendo a partir das análises preservadas; isso **não permite reprocessar os pixels de arquivos excluídos**.
6. Atualizar este documento quando a arquitetura **de fato mudar**; até lá, este texto permanece a distinção entre fluxo existente e design futuro.

## 9. Plano de implementação com marcos verificáveis

| Marco | Entrega concreta (não apenas documentação) | Critério mínimo |
|---|---|---|
| **M0** | Snapshot do baseline 0.5, regressões e fallback de captura | Build/lint ok + MP4 íntegro em aparelho |
| **M1** | Entrada YUV + análise de sinal e preview original preservado | Sem vazamento de `Image`, sem travar captura |
| **M2** | Preview aprimorado básico (realce conservador + denoise espacial) | A/B real e indicadores de desempenho |
| **M3** | Temporal denoise com detector de movimento | Reduz ruído sem ghosting evidente em caminhada e giros |
| **M4** | MP4 processado de verdade via codificador e muxer | Arquivo válido com quadros/PTS corretos |
| **M5** | Sessões prolongadas, foco, ajustes térmicos/energia, opção de perfil automático | Gravação em movimento sustentada no Redmi |
| **M6 opcional** | Pesquisa de câmera externa IR/UVC | Dispositivo real testado; não prometer compatibilidade antes |

**Próximo passo para o Claude:** começar pelo **M0 → M1**, sem quebrar o caminho atual de `MediaRecorder`. As medições já apontam que precisamos de processamento real, não mais testes de ISO/FPS repetidos sem mudança de algoritmo.
