# Pipeline de vídeo processado em tempo real no Android (Camera2 → GPU → prévia + MP4) para Redmi 15C (Helio G81 / Mali-G52 MC2, Android 16 / HyperOS 3)

> Notas de pesquisa de 18/12/2026. Fontes primárias: documentação developer.android.com (acessível nesta sessão), código do Grafika (google/grafika), código do Open Camera (sourceforge), README do MotionCam (fork espelhado), documentação AndroidX/Media3, e os **dados do próprio aparelho** já salvos no repositório (`RESULTADOS/inventario_camera_sanitizado.json`). Não foi possível acessar developer.arm.com, gist.githubusercontent.com nem a API do GitHub (bloqueio de proxy).

---

## 0. Contexto do aparelho e do projeto (dados verificados no repositório)

### Takeaway
O inventário Camera2 do próprio Redmi 15C mostra um HAL MediaTek **HARDWARE_LEVEL_3** com MANUAL_SENSOR, MANUAL_POST_PROCESSING, RAW e reprocessamento YUV/PRIVATE, **todos os modos de redução de ruído (0–4)**, mas **apenas estabilização OFF** (sem EIS/OIS públicos) e **sem giroscópio**. Isso favorece um pipeline GPU próprio com controle fino do ISP, mas obriga a fazer estimativa de movimento por imagem.

### Cited Findings
- Aparelho: Xiaomi `25078RA3EL`, codinome `dew`, hardware `mt6768`, Android 16 (SDK 36), build `OS3.0.307.0.WBNMIXM` — [inventario_camera_sanitizado.json](../../RESULTADOS/inventario_camera_sanitizado.json)
- Câmera traseira id 0: `hardwareLevel: 3` (= `INFO_SUPPORTED_HARDWARE_LEVEL_3`), capabilities `[0,1,2,5,3,6,4,7]` (BACKWARD_COMPATIBLE, MANUAL_SENSOR, MANUAL_POST_PROCESSING, READ_SENSOR_SETTINGS, RAW, BURST_CAPTURE, PRIVATE_REPROCESSING, YUV_REPROCESSING); ISO 50–16000; exposição 0,1 ms–400 ms; f/1.8; pixel array 4080×3072 — [inventario](../../RESULTADOS/inventario_camera_sanitizado.json)
- `noiseReductionModes: [0,1,2,3,4]` (OFF, FAST, HIGH_QUALITY, MINIMAL, ZERO_SHUTTER_LAG); `stabilizationModes: [0]` (só OFF); `opticalStabilizationModes: [0]`; faixas AE FPS `10-10, 15-15, 15-20, 20-20, 24-24, 5-30, 15-30, 30-30` — [inventario](../../RESULTADOS/inventario_camera_sanitizado.json)
- Tamanhos de saída PRIVATE e YUV_420_888 incluem 1280×720, 960×720, 640×480, 640×360, 320×240 etc.; máximo listado 2560×1920 — [inventario](../../RESULTADOS/inventario_camera_sanitizado.json)
- Chaves de request expostas incluem `android.tonemap.curve`, `android.tonemap.mode`, `android.edge.mode`, `android.hotPixel.mode`, `android.noiseReduction.mode`, `android.control.videoStabilizationMode`, e vendor tags MediaTek como `com.mediatek.nrfeature.3dnrmode`, `com.mediatek.eisfeature.eismode`, `com.mediatek.eisfeature.previeweis`, `com.mediatek.mfnrfeature.mfbmode`, `com.mediatek.control.capture.singleYuvNr`, `com.mediatek.streamingfeature.recordState`, `com.mediatek.3afeature.aeCustomPlineMode`, além de `xiaomi.pro.video.movie.enabled` — [inventario](../../RESULTADOS/inventario_camera_sanitizado.json)
- Codificadores: `c2.mtk.avc.encoder` e `c2.mtk.hevc.encoder` acelerados por hardware, 720p30 e 1080p30 suportados; encoders de software Google limitados a 640 px — [inventario](../../RESULTADOS/inventario_camera_sanitizado.json)
- GPU: OpenGL ES **3.2** reportado; features `android.hardware.vulkan.compute`, `vulkan.level`, `vulkan.version` presentes — [inventario](../../RESULTADOS/inventario_camera_sanitizado.json)
- Helio G81: 2× Cortex-A75 @ 2,0 GHz + 6× Cortex-A55 @ 1,7 GHz, 12 nm, Mali-G52 MC2 até 820 MHz segundo a MediaTek (Notebookcheck cita 950 MHz — conflito) — [MediaTek Helio G81](https://www.mediatek.com/products/smartphones/mediatek-helio-g81); [Notebookcheck](https://www.notebookcheck.net/Mediatek-Helio-G81-Processor-Benchmarks-and-Specs.976930.0.html)
- O app atual (Lab 0.5) usa `TextureView` + `MediaRecorder` (Surface) + `ImageReader` JPEG via `camera.createCaptureSession(List<Surface>, ...)` (API antiga), bitrate 6 Mbps em 720p; o sensor **não anuncia giroscópio**, só acelerômetro e rotation vector virtual — [MainActivity.java](../../app/src/main/java/com/nightcapture/lab/MainActivity.java); [RELATORIO_CONSOLIDADO.md](../../RESULTADOS/RELATORIO_CONSOLIDADO.md)
- Medições: em 24 FPS o AE estabiliza em ISO ~7025 e 41,668 ms (≈ 1/24 s, limite de quadro); 30 FPS → ISO 8200 / 33,3 ms. MP4 720p H.264 íntegros a ~23,95 FPS — [RELATORIO_CONSOLIDADO.md](../../RESULTADOS/RELATORIO_CONSOLIDADO.md)

### Inferences
- Como o AE já está saturado no limite de tempo de quadro (41,7 ms a 24 FPS) e ISO muito alto, o ganho de software virá principalmente de **redução de ruído temporal** (média de vários quadros alinhados) e de curva tonal — não de "mais exposição".
- Sem giroscópio e sem EIS, o alinhamento temporal precisa ser por **imagem** (fluxo óptico/blocos em baixa resolução), com o rotation vector só como pista grosseira.
- "LEVEL_3" é o nível mais alto do Camera2; isso não garante desempenho, mas garante combinações de stream e controle manual de pós-processamento.

### Gaps
- O inventário não lista `EDGE_AVAILABLE_EDGE_MODES`, `HOT_PIXEL_AVAILABLE_HOT_PIXEL_MODES`, `TONEMAP_AVAILABLE_TONE_MAP_MODES`, `TONEMAP_MAX_CURVE_POINTS`, `SENSOR_INFO_TIMESTAMP_SOURCE` nem `getAvailableSessionKeys()`; recomendo acrescentar ao `Diagnostic.java`.
- Tipo de memória (LPDDR4X?) e largura de banda do G81 não verificados.

---

## 1. Melhor caminho de frames: SurfaceTexture/OES + GLES 3.x vs ImageReader YUV + CPU

### Takeaway
Para 720p@24–30 FPS no Mali-G52 MC2, o caminho recomendado é **Camera2 (stream PRIVATE) → `SurfaceTexture` (`GL_TEXTURE_EXTERNAL_OES`) → shaders GLES 3.x → (a) tela e (b) Surface do encoder**, sem cópias para a CPU. `ImageReader YUV_420_888` deve ficar restrito a um **stream pequeno de análise** (ex.: 320×240/640×480) ou a fallback. RenderScript está descontinuado; o substituto oficial (Intrinsics Replacement Toolkit) é **CPU-only** e não serve para o caminho principal.

### Cited Findings
- Garantias de combinação de streams: dispositivos LIMITED suportam `PRIV PREVIEW + PRIV RECORD` ("High-resolution video recording with preview"), `PRIV PREVIEW + YUV RECORD` ("in-app video processing with preview"), `YUV PREVIEW + YUV RECORD`; FULL acrescenta `PRIV PREVIEW + PRIV MAXIMUM` ("Maximum-resolution GPU processing with preview") e `YUV 640x480 + PRIV PREVIEW + YUV MAXIMUM` — [CameraDevice](https://developer.android.com/reference/android/hardware/camera2/CameraDevice)
- LEVEL_3 acrescenta `PRIV PREVIEW + PRIV 640x480 + YUV MAXIMUM + RAW MAXIMUM` ("In-app viewfinder analysis with dynamic selection of output format") — [CameraDevice](https://developer.android.com/reference/android/hardware/camera2/CameraDevice)
- `CameraDevice.isSessionConfigurationSupported(SessionConfiguration)` permite checar uma combinação concreta antes de criar a sessão — [CameraDevice](https://developer.android.com/reference/android/hardware/camera2/CameraDevice)
- `SurfaceTexture.getTimestamp()`: "For camera sources, timestamps should be strictly monotonic"; para produtores EGL, o timestamp é o tempo definido com `EGL_ANDROID_presentation_time` — [SurfaceTexture](https://developer.android.com/reference/android/graphics/SurfaceTexture)
- `ImageReader.acquireLatestImage()` descarta imagens antigas e é "recomendado ... para processamento em tempo real"; exige `maxImages ≥ 2` para descartar; lança `IllegalStateException` se `maxImages` já foram adquiridas — [ImageReader](https://developer.android.com/reference/android/media/ImageReader)
- RenderScript Intrinsics Replacement Toolkit (v0.8 BETA): blend, blur, color matrix, convolve, histogram, LUT/LUT3D, resize, YUV→RGB; "These functions execute multithreaded on the CPU" com Neon; "twice as fast" que intrinsics RS na CPU; não suporta float nem ByteBuffer direto — [README do Toolkit](https://github.com/android/renderscript-intrinsics-replacement-toolkit/blob/main/README.md)
- Grafika "Texture from Camera" renderiza a prévia como textura GLES; "Show + capture camera" exibe e grava 720p simultaneamente; "Continuous capture" desenha o mesmo frame da `SurfaceTexture` na tela e no encoder — [Grafika README](https://github.com/google/grafika/blob/master/README.md)
- O dispositivo reporta GLES 3.2 e Vulkan compute — [inventario](../../RESULTADOS/inventario_camera_sanitizado.json)

### Inferences
- **Zero-cópia**: a stream PRIVATE vai direto do ISP para um buffer gráfico amostrado pela GPU como textura externa; YUV via `ImageReader` exige `Image.getPlanes()`, leitura de stride e (no caminho CPU) cópias/convertidas — que, a 720p×30 (≈1,4 MB/frame Y+UV) num A55/A75 com Java, consomem orçamento e geram GC.
- Com GL no meio, a câmera precisa produzir **um único stream de vídeo** (PRIV 720p para a `SurfaceTexture`), e o GL desenha para tela e encoder. Isso reduz o risco de o HAL MediaTek rejeitar combinações (preview + recorder + YUV + JPEG), uma limitação já registrada em `ARQUITETURA_VISION.md`.
- Combinação sugerida para o pipeline processado: `PRIV 1280×720 (SurfaceTexture/GL)` + opcional `YUV 320×240 ou 640×480 (ImageReader, análise de luminância/movimento)`. Isso cabe na linha "PRIV PREVIEW + YUV RECORD" (LIMITED) e pode ser validado com `isSessionConfigurationSupported`.
- Shader de fragmento GLES 3.0 com `samplerExternalOES` (extensão `GL_OES_EGL_image_external_essl3`) é o mais portável; compute shaders GLES 3.1 não podem amostrar OES diretamente de forma portátil — faça um primeiro passe "OES → textura 2D RGBA8/R8+RG8" e use compute/fragment nos passes seguintes. Vulkan compute é possível, mas importar o buffer da câmera exige `AHardwareBuffer` + NDK, aumentando complexidade num projeto Java-only.
- Para 720p no Mali-G52 MC2 (GPU de entrada, 2 núcleos), manter poucos passes de tela cheia (≈4–6) e fazer estimativa de movimento em resolução reduzida (1/4 ou 1/8) é a estratégia mais segura. **Desempenho precisa ser medido** — não há benchmark público verificado desse caso.

### Gaps
- Não encontrei benchmark publicado de shaders de denoise 720p no Mali-G52 MC2.
- Não verifiquei se o driver Mali do G81 expõe `GL_EXT_YUV_target` (permitiria ler/escrever YUV nativo); checar com `glGetString(GL_EXTENSIONS)` no aparelho.

---

## 2. Como codificar frames processados (MediaCodec + EGL, MediaRecorder persistente, CameraX/Media3)

### Takeaway
O padrão consagrado é o do Grafika: **contexto EGL compartilhado → `WindowSurface` sobre `MediaCodec.createInputSurface()` → `eglPresentationTimeANDROID(timestamp da SurfaceTexture)` → `swapBuffers` → drenar encoder → `MediaMuxer`**. Uma alternativa interessante para este projeto (que já domina `MediaRecorder`) é **`MediaRecorder.setInputSurface(MediaCodec.createPersistentInputSurface())`**, renderizando nela via EGL. CameraX + `Media3Effect` existe, mas ainda está em **alpha** e tira controle fino do Camera2; não recomendo como caminho principal em 2026 para este app.

### Cited Findings
- `MediaCodec.createInputSurface()`: só após `configure` e antes de `start`; "The Surface must be rendered with a hardware-accelerated API, such as OpenGL ES"; com input Surface, `dequeueInputBuffer` lança exceção e o fim é sinalizado com `signalEndOfInputStream()` — [MediaCodec](https://developer.android.com/reference/android/media/MediaCodec)
- `MediaCodec.createPersistentInputSurface()` (API 23) cria uma surface reutilizável entre codecs — [MediaCodec](https://developer.android.com/reference/android/media/MediaCodec)
- `MediaRecorder.setInputSurface(Surface)`: "Configures the recorder to use a persistent surface when using SURFACE video source. May only be called before prepare()"; "Frames rendered to the Surface before start() will be discarded"; exige surface criada por `createPersistentInputSurface` — [MediaRecorder](https://developer.android.com/reference/android/media/MediaRecorder)
- Grafika `ContinuousCaptureActivity.drawFrame()`: `updateTexImage()` → `getTransformMatrix()` → desenha na tela → `mEncoderSurface.makeCurrent()` → desenha de novo → `setPresentationTime(mCameraTexture.getTimestamp())` → `swapBuffers()` — [ContinuousCaptureActivity.java](https://github.com/google/grafika/blob/master/app/src/main/java/com/android/grafika/ContinuousCaptureActivity.java)
- `EglCore.setPresentationTime()` chama `EGLExt.eglPresentationTimeANDROID(display, surface, nsecs)` — [EglCore.java](https://github.com/google/grafika/blob/master/app/src/main/java/com/android/grafika/gles/EglCore.java)
- `TextureMovieEncoder.frameAvailable(SurfaceTexture st)` usa `st.getTimestamp()` e repassa para `setPresentationTime(timestampNanos)`, com `drainEncoder(false)` a cada quadro e `drainEncoder(true)` ao parar — [TextureMovieEncoder.java](https://github.com/google/grafika/blob/master/app/src/main/java/com/android/grafika/TextureMovieEncoder.java)
- Grafika "Record GL app" desenha simultaneamente na tela e no encoder "using framebuffer objects to avoid re-rendering"; "Show + capture camera": o filtro **não** é aplicado na gravação (limitação da demo) e grava em 640×480 com distorção de aspecto — [Grafika README](https://github.com/google/grafika/blob/master/README.md)
- "Continuous capture" mantém vídeo codificado em **buffer circular** (7 s, ~5 MB a 6 Mbps) e salva a partir de um sync frame — [Grafika README](https://github.com/google/grafika/blob/master/README.md)
- CameraX `CameraEffect`: permite injetar `SurfaceProcessor` ou `ImageProcessor` no pipeline CameraX para PREVIEW/VIDEO_CAPTURE/IMAGE_CAPTURE — [CameraEffect.java (androidx)](https://github.com/androidx/androidx/blob/androidx-main/camera/camera-core/src/main/java/androidx/camera/core/CameraEffect.java)
- `androidx.camera.media3:media3-effect` (`Media3Effect`): adapter entre `CameraEffect` e efeitos Media3, aplicável "on the fly without restarting the camera"; versões 1.0.0-alpha01 (11/12/2024), alpha03 (07/05/2025), alpha04 (13/08/2025, corrige crash com Media3 1.7+) — [Media3Effect](https://developer.android.com/reference/androidx/camera/media3/effect/Media3Effect); [camera-media3 releases](https://developer.android.com/jetpack/androidx/releases/camera-media3)
- CameraX 1.8.0-alpha01 publicado em 16/12/2026 — [CameraX releases](https://developer.android.com/jetpack/androidx/releases/camera)
- Media3 Transformer permite "custom effects" em edição de mídia (pós-captura) — [Media3 Transformer transformations](https://developer.android.com/media/media3/transformer/transformations)

### Inferences
- **Arquitetura de threads recomendada** (adaptando Grafika): `CameraThread` (callbacks Camera2) → `GLThread` (único dono do `EGLContext`; recebe `onFrameAvailable`, faz `updateTexImage`, roda passes, desenha em `WindowSurface(display)` e `WindowSurface(encoder)`) → `EncoderThread` (drena `MediaCodec` e escreve `MediaMuxer`). Renderizar o resultado uma vez num FBO e depois só "blitar" para tela/encoder (padrão "Record GL app") evita processar duas vezes.
- **Preservar o timestamp do sensor**: usar `SurfaceTexture.getTimestamp()` do frame que originou a saída (não `System.nanoTime()`), e normalizar PTS do muxer como `(ts − ts0)/1000` µs. Com denoise temporal, o PTS é o do frame **atual** (o mais novo da janela).
- **MediaRecorder com surface persistente** mantém o ciclo de vida/finalização de MP4 que o projeto já validou (IS_PENDING, stop/release) e facilita áudio futuro; `MediaCodec+MediaMuxer` dá mais controle (bitrate mode, I-frame interval, VFR, tratamento de erro granular). Sugestão: começar com MediaCodec+MediaMuxer (padrão Grafika, mais documentado) e manter `MediaRecorder` direto da câmera como **fallback "vídeo original"**.
- Com denoise, considerar bitrate ≥ 8–10 Mbps em 720p H.264 ou usar HEVC; ruído consome bitrate e o encoder a 6 Mbps pode reintroduzir blocos/"smear" no escuro (inferência, medir).
- CameraX+Media3Effect: os efeitos Media3 prontos (brilho, contraste, LUT) são de quadro único; denoise temporal exigiria um `GlShaderProgram` customizado com estado — possível, mas a biblioteca está em alpha e controle manual ISO/exposição/NR exigiria `Camera2Interop`. Útil apenas como protótipo comparativo.

### Gaps
- Página "CameraX effects" do developer.android.com retornou 404 no caminho tentado; não verifiquei o guia oficial atual de `OverlayEffect`.
- Não verifiquei se `c2.mtk.avc.encoder` respeita `KEY_PREPEND_HEADER_TO_SYNC_FRAMES`/`BITRATE_MODE_CQ`; testar no aparelho.

---

## 3. Processamento temporal multi-quadro na GPU (ping-pong, histórico, memória, pacing, latência)

### Takeaway
Use **denoise temporal recursivo** (estilo filtro IIR/Kalman por pixel: `acc = mix(acc_warped, cur, α(movimento, ruído))`) com **2 texturas de acumulador em ping-pong** + estimativa de movimento em baixa resolução, em vez de janelas longas de N quadros. Isso mantém memória (~10–20 MB) e latência (1 frame) baixas, e o descarte seguro é feito no nível da `SurfaceTexture` (sempre latchar o mais recente).

### Cited Findings
- MotionCam (pipeline RAW): calcula fluxo óptico entre imagens e a referência com "Fast Optical Flow using Dense Inverse Search" e funde cada canal com uma pirâmide gaussiana simplificada; modo noturno usa exposição até 1/3 s e mais imagens RAW — [README MotionCam (espelho v6p)](https://github.com/v6p/motioncam/blob/master/README.md); [DIS optical flow, arXiv 1603.03590](https://arxiv.org/abs/1603.03590)
- Grafika Continuous capture: buffer circular de **vídeo já codificado** (não de frames crus) para limitar memória (≈5 MB para 7 s) — [Grafika README](https://github.com/google/grafika/blob/master/README.md)
- `acquireLatestImage()` descarta quadros antigos (estratégia de "drop" para análise CPU) — [ImageReader](https://developer.android.com/reference/android/media/ImageReader)
- Timestamps da câmera em `SurfaceTexture` são estritamente monotônicos — [SurfaceTexture](https://developer.android.com/reference/android/graphics/SurfaceTexture)

### Inferences
- **Orçamento de memória (720p)**: RGBA8 = 1280×720×4 ≈ 3,7 MB; RGBA16F ≈ 7,4 MB. Proposta: 1 textura de entrada convertida (Y R8 + UV RG8 meia-res ≈ 1,4 MB, ou RGBA8 3,7 MB), 2 acumuladores ping-pong RGBA16F (≈14,7 MB) ou RGBA8 com dithering (≈7,4 MB), pirâmide de luma ¼/⅛ (<1 MB), mapa de movimento ⅛ (<0,1 MB) → **~10–20 MB de VRAM**. Janela de 4–6 quadros completos sem compressão chegaria a 15–45 MB e multiplicaria largura de banda — evitar.
- **Passes sugeridos por frame** (24–30 FPS → orçamento 33–41 ms total, mirar ≤ 20 ms de GPU para folga térmica):
  1. OES → luma/croma linearizados (+ downsample ¼ e ⅛ no mesmo passo ou em mipmaps);
  2. Movimento: block matching/fluxo em ⅛ de resolução entre luma atual e acumulador anterior (busca pequena ±4 px em ⅛ ≈ ±32 px em 720p); confiança por SAD;
  3. Warp do acumulador anterior + mistura com peso dependente de (diferença residual vs. sigma de ruído esperado por ISO) — protege bordas/objetos móveis (anti-ghosting);
  4. Denoise espacial leve onde a mistura temporal foi rejeitada (bilateral/guided 3×3–5×5);
  5. Curva tonal/gamma de sombras + saturação controlada + (opcional) sharpening leve;
  6. Blit para tela e encoder.
- **Frame pacing e latência limitada**: no `onFrameAvailable`, apenas sinalizar o GLThread; no GLThread chamar `updateTexImage()` uma vez por iteração (latcha o buffer mais recente da fila; se o GL atrasar, a BufferQueue enche e a câmera/HAL descarta). Nunca enfileirar trabalho de GL por frame em `Handler` sem limite. Medir "frames chegando × frames processados × frames codificados".
- Para **drops no MP4**: `MediaMuxer` aceita VFR; o PTS do sensor preserva o tempo real, então um drop vira um quadro mais longo, não um "salto" de tempo. Registrar drops em métricas.
- **Reset de histórico**: zerar/encurtar a acumulação quando o movimento global estimado for grande (giro rápido), quando AE/ISO mudar bruscamente (ler `SENSOR_SENSITIVITY`/`SENSOR_EXPOSURE_TIME` do `TotalCaptureResult` casando por timestamp) ou quando AF mudar de estado.
- Preferir travar AE/AWB (`CONTROL_AE_LOCK`, `CONTROL_AWB_LOCK`) ou exposição manual durante gravação processada para não "bombear" o acumulador.

### Gaps
- Não encontrei medições publicadas de block-matching/fluxo em GLES no Mali-G52 a 720p.
- Correlacionar `CaptureResult` com frame da `SurfaceTexture` via `SENSOR_TIMESTAMP` é prática comum, mas não verifiquei garantia documentada de igualdade exata no HAL MediaTek; validar empiricamente.

---

## 4. ISP: o que o HAL já faz (NR, edge, tonemap, hot pixel, estabilização) e melhores ajustes para NR próprio

### Takeaway
O ISP MediaTek aplica NR/edge por padrão; para um NR temporal próprio, o ponto de partida recomendado é **`NOISE_REDUCTION_MODE_MINIMAL` (ou FAST), `EDGE_MODE_OFF`, `HOT_PIXEL_MODE_FAST`, `CONTROL_VIDEO_STABILIZATION_MODE_OFF`** e tonemap padrão (FAST) — com A/B contra `NOISE_REDUCTION_MODE_OFF` e `FAST`. O HAL expõe vendor tags de 3DNR/EIS MediaTek, mas **não há documentação pública** — tratar como experimento.

### Cited Findings
- `NOISE_REDUCTION_MODE`: OFF = sem NR "for both raw and YUV domain"; MINIMAL = "only sensor raw domain basic noise reduction ... to remove demosaicing or other processing artifacts"; FAST/HIGH_QUALITY = filtragem determinada pelo dispositivo; FAST "will not slow down capture rate" e "may be the same as MINIMAL if MINIMAL is listed"; ZERO_SHUTTER_LAG aplica NR apenas em streams de baixa resolução; "Every output stream will have a similar amount of enhancement applied" — [CaptureRequest](https://developer.android.com/reference/android/hardware/camera2/CaptureRequest#NOISE_REDUCTION_MODE)
- `EDGE_MODE`: OFF = sem realce; FAST pode equivaler a OFF se o realce reduzir a taxa; ZSL aplica realce só em streams de baixa resolução — [CaptureRequest](https://developer.android.com/reference/android/hardware/camera2/CaptureRequest#EDGE_MODE)
- `HOT_PIXEL_MODE`: OFF/FAST/HIGH_QUALITY; corrige pixels presos/hipersensíveis — [CaptureRequest](https://developer.android.com/reference/android/hardware/camera2/CaptureRequest#HOT_PIXEL_MODE)
- `CONTROL_VIDEO_STABILIZATION_MODE`: pode cortar a imagem; recomenda-se definir via `SessionConfiguration.setSessionParameters()` porque costuma ser *session parameter* e mudar durante a sessão causa "delays / glitches" — [CaptureRequest](https://developer.android.com/reference/android/hardware/camera2/CaptureRequest#CONTROL_VIDEO_STABILIZATION_MODE)
- O Redmi 15C anuncia apenas estabilização OFF e OIS OFF — [inventario](../../RESULTADOS/inventario_camera_sanitizado.json)
- O Open Camera implementa perfis de vídeo via `TONEMAP_MODE_CONTRAST_CURVE` (curvas "jtvideo", "jtlog", "jtlog2"), checa `TONEMAP_MAX_CURVE_POINTS` e força ≥ 64 pontos (32 em Samsung, por bug de brilho máximo reduzido com > 32 pontos) — [CameraController2.java (Open Camera)](https://sourceforge.net/p/opencamera/code/ci/master/tree/app/src/main/java/net/sourceforge/opencamera/cameracontroller/CameraController2.java)
- Vendor tags MediaTek/Xiaomi presentes no aparelho (`com.mediatek.nrfeature.3dnrmode`, `com.mediatek.eisfeature.eismode`, `com.mediatek.streamingfeature.recordState`, `xiaomi.pro.video.movie.enabled`, etc.) — [inventario](../../RESULTADOS/inventario_camera_sanitizado.json); buscas por documentação pública desses tags não retornaram nada ([busca: MediaTek Imagiq](https://www.mediatek.com/features/imagiq-camera) só descreve NR em termos de marketing)

### Inferences
- Com NR do ISP forte (FAST/HQ), o NR espacial do ISP apaga textura fina **antes** do seu NR temporal, que perde a chance de recuperá-la pela média; com OFF, o croma pode ficar muito ruidoso a ISO 7000–8000 e consumir GPU. **MINIMAL** é o compromisso teórico; FAST pode ser idêntico a MINIMAL neste HAL (doc permite). Testar os três com cena texturizada estática e em movimento.
- `EDGE_MODE_OFF` é importante: sharpening do ISP amplifica ruído de alta frequência e cria halos que viram "ghosts" na fusão; faça sharpening leve **depois** do denoise.
- Tonemap: manter a curva do HAL inicialmente (FAST). Se usar `CONTRAST_CURVE` linear/log (à la Open Camera), ganha-se mais latitude nas sombras para a curva própria na GPU, mas exige validar `TONEMAP_MAX_CURVE_POINTS` e cuidar de banding em 8 bits.
- `com.mediatek.nrfeature.3dnrmode` sugere 3DNR (NR temporal do ISP). Se for possível desligá-lo, evita "duplo temporal" e smearing; se ligar for melhor que o seu NR, é um baseline grátis. Experimento: `new CaptureRequest.Key<>("com.mediatek.nrfeature.3dnrmode", int[].class)` (tipo não verificado) e checar se aparece no `CaptureResult`. **Nunca depender disso em produção.**
- Considerar também `CONTROL_AE_TARGET_FPS_RANGE` fixo (24-24) já validado, e `CONTROL_CAPTURE_INTENT_VIDEO_RECORD` / `TEMPLATE_RECORD` para o stream único de GL (o HAL MediaTek pode ajustar tuning por intent).

### Gaps
- Não existe documentação pública verificada sobre o comportamento do ISP MediaTek (3DNR, MFNR, EIS) via Camera2 nem dos tipos/valores dos vendor tags; só é possível descobrir por `dumpsys media.camera` e A/B no aparelho.
- Não verifiquei se o HAL aplica 3DNR por padrão em `TEMPLATE_RECORD` vs `TEMPLATE_PREVIEW`.

---

## 5. Projetos open source de referência

### Takeaway
**Grafika** é a referência mais direta para "câmera → GL → tela + encoder"; **Open Camera** para controle Camera2 robusto (tonemap, workarounds por fabricante, ciclo de vida); **MotionCam** para algoritmo de fusão multi-quadro com fluxo óptico (RAW, nativo C++); **FreeDcam** para controles manuais e perfis por aparelho (inclui MTK/Xiaomi).

### Cited Findings
- Grafika: "Continuous capture", "Show + capture camera", "Texture from Camera", "Record GL app" (FBO para evitar re-render), utilitários `EglCore`/`WindowSurface` — [Grafika README](https://github.com/google/grafika/blob/master/README.md); [EglCore.java](https://github.com/google/grafika/blob/master/app/src/main/java/com/android/grafika/gles/EglCore.java)
- Open Camera `CameraController2`: suporte a curvas de tonemap para vídeo/log, detecção de estabilização, modos de edge/NR, e várias soluções de contorno específicas Samsung (ex.: exposição manual ignorada em Android 11) — [CameraController2.java](https://sourceforge.net/p/opencamera/code/ci/master/tree/app/src/main/java/net/sourceforge/opencamera/cameracontroller/CameraController2.java)
- MotionCam: "replaces the entire camera pipeline", consome RAW, fusão multi-imagem com fluxo DIS + pirâmide gaussiana, vídeo RAW até 60 FPS em aparelhos suportados — [README (espelho v6p/motioncam)](https://github.com/v6p/motioncam/blob/master/README.md); decoder oficial do formato MCRAW — [mirsadm/motioncam-decoder](https://github.com/mirsadm/motioncam-decoder)
- Status do código do MotionCam é incerto: PetaPixel (2021) o chamou de open source; AlternativeTo o lista como proprietário/freemium e um comentário de 2022 diz que o código foi removido; o README de `mirsadm/motioncam` não foi encontrado (404) nesta sessão — [PetaPixel](https://petapixel.com/2021/12/03/motioncam-app-is-the-first-to-enable-raw-video-on-android-devices/); [AlternativeTo](https://alternativeto.net/software/motioncam/about/)
- FreeDcam: app de câmera com camera2, editor de perfis de vídeo (VideoProfileEditor) e tabela de compatibilidade por aparelho incluindo "Xiaomi Redmi Note 3 (Snap/MTK)" — [FreeDcam README](https://github.com/KillerInk/FreeDcam/blob/master/README.md)
- RenderScript Toolkit: substituto CPU para intrinsics — [README](https://github.com/android/renderscript-intrinsics-replacement-toolkit/blob/main/README.md)

### Inferences
- MotionCam mostra que vídeo RAW é possível em alguns aparelhos, mas o caminho RAW (demosaico + NR + tonemap próprios) é inviável em tempo real a 720p30 num G81 em Java/GLES sem anos de trabalho; manter o ISP fazendo demosaico/AWB/lens shading e operar no YUV/PRIV.
- Open Camera não faz (até onde verifiquei) processamento GPU do vídeo; seu valor é como catálogo de configurações Camera2 e workarounds.

### Gaps
- HedgeCam: README não encontrado nos caminhos testados; não verificado.
- Não localizei um app open source de "night video" com denoise temporal GPU em tempo real mantido em 2026.

---

## 6. Térmico e energia (Thermal API, headroom, ADPF)

### Takeaway
Use `PowerManager.getThermalHeadroom(forecastSeconds)` (~1×/s) junto com `getThermalHeadroomThresholds()` (API 35) e `OnThermalStatusChangedListener` para escalar a qualidade, e uma **`PerformanceHintManager.Session`** para a thread GL/encoder com alvo = duração de frame, reportando a duração real a cada frame.

### Cited Findings
- `getThermalHeadroom(int forecastSeconds)`: 1,0 = throttling SEVERE; rastreia sensores lentos (pele); "no benefit to calling this function more frequently than about once per second", chamadas muito frequentes podem retornar NaN; os primeiros segundos não têm previsão — [PowerManager](https://developer.android.com/reference/android/os/PowerManager)
- `getThermalHeadroomThresholds()` (API 35): mapa status→headroom; ex.: se LIGHT=0,7 e `getThermalHeadroom(10)=0,75`, espera-se LIGHT em 10 s — [PowerManager](https://developer.android.com/reference/android/os/PowerManager)
- `PerformanceHintManager.createHintSession(int[] tids, long initialTargetWorkDurationNanos)` retorna null se não suportado; `Session.reportActualWorkDuration()` faz o sistema ajustar núcleo/frequência; `updateTargetWorkDuration()`; `setPreferPowerEfficiency(boolean)`; `setThreads()` (API 34) — [PerformanceHintManager](https://developer.android.com/reference/android/os/PerformanceHintManager); [Session](https://developer.android.com/reference/android/os/PerformanceHintManager.Session)
- ADPF: "set of APIs that allow games and performance-intensive apps to interact more directly with power and thermal systems" — Thermal API, Performance Hint API, etc. — [ADPF overview](https://developer.android.com/games/optimize/adpf)
- Gravações de 20–40 s no aparelho começaram e terminaram com `thermalStatus=0`; ensaio de 5 min pendente — [ARQUITETURA_VISION.md](../../docs/ARQUITETURA_VISION.md)

### Inferences
- Escada de qualidade sugerida (degrade em ordem): (0) completo; (1) reduzir raio do denoise espacial; (2) estimar movimento em ⅛ em vez de ¼; (3) baixar acumulador para RGBA8; (4) desligar processamento da prévia (mostrar só blit) mantendo o do encoder; (5) cair de 30 para 24 FPS; (6) fallback para gravação original via MediaRecorder. Gatilho por headroom previsto (ex.: `getThermalHeadroom(10)` ≥ limiar LIGHT) com histerese.
- A sessão de hint só cobre threads de CPU (GL thread, encoder drain); a GPU em si não é controlada, mas a latência de submissão/`swapBuffers` sim.
- Manter a tela em brilho moderado e `FLAG_KEEP_SCREEN_ON` só durante gravação; a prévia processada é um custo extra — permitir prévia em resolução menor.

### Gaps
- Não verifiquei se o HyperOS 3 no MT6768 implementa hint sessions (pode retornar null) nem se `getThermalHeadroomThresholds()` retorna mapa vazio; testar no aparelho.

---

## 7. Ferramentas de profiling e medição de latência p50/p95

### Takeaway
No Mali-G52 do Redmi, **Arm Streamline (Arm Performance Studio)** funciona sem root para app `debuggable` e lê contadores Mali; o **Android GPU Inspector não lista** o G52 entre dispositivos suportados. Para latência por frame, instrumente o próprio pipeline (timestamps do sensor → fim do GL → saída do encoder) e use **Perfetto** com `Trace.beginSection` para o detalhe.

### Cited Findings
- AGI lista como suportados Pixel 4–7, Galaxy S10/S20/S21/Note, OPPO/OnePlus específicos (Mali-G76/G77/G78/G710 e Adreno); **Mali-G52 não aparece** — [AGI supported devices](https://developer.android.com/agi/supported-devices)
- Arm Streamline suporta captura em Android não-rooteado para app debuggable, com contadores de CPU e GPU Mali; root dá acesso a todos os contadores — [Arm Learning Path: Streamline](https://learn.arm.com/learning-paths/mobile-graphics-and-gaming/ams/streamline/); [Set up an Android application for profiling](https://learn.arm.com/learning-paths/mobile-graphics-and-gaming/ams/setup_tasks/); [Streamline for developers (blog Arm)](https://community.arm.com/arm-community-blogs/b/graphics-gaming-and-vr-blog/posts/streamline-for-developers)

### Inferences
- **Métrica de latência por frame**: para cada frame, registrar `t_sensor` (SurfaceTexture.getTimestamp, base `SystemClock.elapsedRealtimeNanos` se `SENSOR_INFO_TIMESTAMP_SOURCE=REALTIME`), `t_latch` (após `updateTexImage`), `t_gl_done` (após `glFinish`/fence `EGL_SYNC_FENCE` sinalizado — usar só em modo diagnóstico), `t_enc_out` (`BufferInfo.presentationTimeUs` saindo do encoder + relógio no momento). Guardar num ring buffer de primitivos (sem alocação) e calcular p50/p95/p99 ao final (ordenar array). Exportar no JSON de diagnóstico já existente.
- Perfetto: `Trace.beginSection("gl:denoise")` etc. + trace de sistema com `gfx`, `camera`, `sched`, `freq` mostra o caminho câmera → GPU → codec e throttling de frequência.
- Contadores GPU via timer queries (`GL_EXT_disjoint_timer_query`) são úteis se o driver expuser; verificar.

### Gaps
- Não consegui acessar developer.arm.com para confirmar lista de contadores do Mali-G52 (Bifrost) no Streamline atual.
- Não verifiquei suporte de `GL_EXT_disjoint_timer_query` no driver Mali do G81.

---

## 8. Testes em CI sem o aparelho

### Takeaway
Separe a matemática de imagem em **Java puro** (testável com JUnit no `testDebugUnitTest` já existente) com implementações de referência dos shaders; use Robolectric só para lógica de estado/ciclo de vida (há shadows de `CameraManager`, mas não há GPU/encoder real); deixe GL/MediaCodec/Camera2 para **testes instrumentados** em emulador (GLES via SwiftShader/host) e, principalmente, no Redmi.

### Cited Findings
- Robolectric possui `ShadowCameraManager` (shadow de `CameraManager`) — [ShadowCameraManager.java](https://github.com/robolectric/robolectric/blob/master/shadows/framework/src/main/java/org/robolectric/shadows/ShadowCameraManager.java)
- O CI atual roda `assembleDebug`, `testDebugUnitTest` e `lintDebug`; não há testes instrumentados — [ARQUITETURA_VISION.md](../../docs/ARQUITETURA_VISION.md)

### Inferences
- Unidades testáveis em JVM: (1) curva tonal/LUT (monotonicidade, preto/branco preservados); (2) peso de mistura temporal em função de diferença/sigma (sem ghosting para movimento grande); (3) block matching em arrays sintéticos (translação conhecida → vetor correto); (4) cálculo de PTS (monotônico, normalização, tratamento de drops); (5) máquina de estados `CaptureCoordinator` (IDLE→PREVIEW→STARTING→RECORDING→STOPPING, falhas); (6) escada térmica com histerese; (7) estatísticas p50/p95.
- Testes "golden": rodar o shader no aparelho/emulador num frame sintético, `glReadPixels`, comparar com a implementação Java de referência com tolerância (ex.: ±2 LSB).
- Teste instrumentado de encoder: gerar N frames sintéticos via EGL → MediaCodec → MediaMuxer, reabrir com `MediaExtractor` e verificar contagem de quadros e PTS monotônicos (padrão dos testes CTS de encoder; não verificado nesta sessão).
- Robolectric não executa GLES nem MediaCodec de verdade; não usar para validar pixels.

### Gaps
- Não verifiquei suporte atual do emulador Android 35/36 a câmera virtual + GLES 3.1 em runners de CI do GitHub sem aceleração KVM.

---

## 9. Avaliação da arquitetura proposta (M0–M6) e correções sugeridas

### Takeaway
A arquitetura em `docs/ARQUITETURA_VISION.md` está correta nos princípios (fallback "vídeo original", medição, threads isoladas, não inventar detalhe), mas **o P1 baseado em `ImageReader YUV_420_888` + processamento de prévia é o caminho errado para desempenho** e a ordem dos marcos coloca o encoder (M4) tarde demais. Recomendo trocar para **"PRIV → SurfaceTexture → GL → tela + encoder" desde M1**, com um shader identidade, e usar YUV pequeno apenas para análise.

### Cited Findings
- Proposta atual: P1 = "Experimentar ImageReader com YUV_420_888 em resolução limitada", processar "apenas na prévia inicialmente"; P3/M4 = MediaCodec com input Surface/EGL + MediaMuxer — [ARQUITETURA_VISION.md](../../docs/ARQUITETURA_VISION.md)
- Garantias: `PRIV PREVIEW + YUV RECORD` ("High-resolution in-app video processing with preview") e FULL "Maximum-resolution GPU processing with preview" — [CameraDevice](https://developer.android.com/reference/android/hardware/camera2/CameraDevice)
- Padrão Grafika de um frame de câmera desenhado na tela e no encoder com o mesmo timestamp — [ContinuousCaptureActivity.java](https://github.com/google/grafika/blob/master/app/src/main/java/com/android/grafika/ContinuousCaptureActivity.java)
- Estabilização de vídeo deve ser parâmetro de sessão via `SessionConfiguration.setSessionParameters()` — [CaptureRequest](https://developer.android.com/reference/android/hardware/camera2/CaptureRequest#CONTROL_VIDEO_STABILIZATION_MODE)

### Inferences — correções concretas
1. **M1 novo: "GL pass-through gravado"** — Camera2 `SessionConfiguration` com 1 stream PRIV 1280×720 para `SurfaceTexture` (+ opcional YUV 320×240 para análise) → GLThread com shader identidade → `SurfaceView`/`TextureView` + `MediaCodec` (H.264, 720p, 24/30) → `MediaMuxer` → MediaStore `IS_PENDING`. Critério: MP4 válido, PTS = timestamps do sensor, ≥ 99% dos frames, sem vazamento. Isso **de-risca o M4 logo no início**; todo efeito posterior é só um shader a mais.
2. **M2**: curva tonal + denoise espacial no GL (mesmo shader para prévia e MP4 → "o que você vê é o que grava", eliminando a ambiguidade "preview processado ≠ vídeo processado").
3. **M3**: denoise temporal recursivo com movimento em baixa resolução (seção 3).
4. **`FrameAnalyzer` em CPU** só com YUV pequeno (`acquireLatestImage`, `maxImages=3`) ou, melhor, calcular histograma/luminância na própria GPU num passe ⅛ e ler 1 textura minúscula por `glReadPixels` com PBO a cada N frames.
5. **Sessão**: migrar de `createCaptureSession(List<Surface>)` para `SessionConfiguration` + `isSessionConfigurationSupported` + `setSessionParameters` (NR/estabilização/FPS); manter o caminho atual (preview + MediaRecorder) intacto como `RawRecorder`/fallback.
6. **Configuração do ISP para o modo processado**: `TEMPLATE_RECORD`, AE FPS 24-24 (ou 30-30), `NOISE_REDUCTION_MODE_MINIMAL` (A/B com FAST/OFF), `EDGE_MODE_OFF`, `HOT_PIXEL_MODE_FAST`, estabilização OFF; registrar no diagnóstico os valores **efetivos** do `CaptureResult`.
7. **Alinhamento**: como não há giroscópio físico nem EIS, o `MotionEstimator` deve ser visual-primeiro (rotation vector como prior grosseiro), coerente com o que o doc já sugere.
8. **Encoder**: preferir MediaCodec+MediaMuxer (controle), com `MediaRecorder.setInputSurface(createPersistentInputSurface())` como variante; bitrate maior que 6 Mbps para conteúdo denoised (medir).
9. **Métricas**: adicionar p50/p95 de latência sensor→encoder, frames recebidos/processados/codificados, headroom térmico 1×/s, nível da escada de qualidade.
10. **CameraX/Media3Effect**: não adotar como base (alpha, menos controle); opcional como protótipo comparativo.
11. **M6 (UVC/IR)**: manter separado; não altera o pipeline GL (uma fonte UVC também pode alimentar uma `SurfaceTexture`).

### Gaps
- Nenhuma das recomendações de desempenho foi medida no Redmi 15C; os números de memória e passes são estimativas de engenharia.
- O comportamento real do HAL MediaTek com `TEMPLATE_RECORD` numa stream PRIVATE que não é encoder (SurfaceTexture) — se o HAL aplica tuning de vídeo/3DNR — precisa ser verificado por A/B.
