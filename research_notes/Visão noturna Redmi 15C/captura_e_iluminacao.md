# Estratégia de captura (exposição/ISO/FPS) e iluminação ativa — Xiaomi Redmi 15C (25078RA3EL)

> Notas de pesquisa (pt-BR), dez/2026. Rede limitada nesta sessão: source.android.com e arducam.com **não resolveram** (bloqueados); a documentação AOSP foi lida via código-fonte espelhado no GitHub (aosp-mirror). Dados do aparelho vêm do inventário que o próprio projeto exportou: `RESULTADOS/inventario_camera_sanitizado.json` (citado como [Inventário do projeto](https://github.com/vitorsantana1574/Vision/blob/main/RESULTADOS/inventario_camera_sanitizado.json)).

## 0. Fatos do aparelho relevantes (base para os cálculos)

### Takeaway
A câmera principal é exposta ao Camera2 como um array de 4080×3072 (12,5 MP, ou seja, já 4-em-1 binned a partir do sensor de 50 MP / 0,64 µm), nível de hardware LEVEL_3, com capacidade RAW e MANUAL_SENSOR, sem OIS/EIS, f/1.8, focal 3,96 mm (~26 mm equivalente).

### Cited Findings
- Modelo 25078RA3EL = Redmi 15C 4G; GSMArena lista câmera principal 50 MP, f/1.8, 1/2.76", 0,64 µm, PDAF, LED flash e USB Type‑C 2.0 **com OTG** — [GSMArena](https://m.gsmarena.com/xiaomi_redmi_15c_4g-14005.php)
- Xiaomi lista SoC MediaTek Helio G81‑Ultra, bateria 6000 mAh, tela 1600×720 até 120 Hz; páginas oficiais não dão o part number do sensor — [Mi.com specs](https://www.mi.com/global/product/redmi-15c/specs)
- FAQ da Xiaomi cita a Samsung como fornecedora do CMOS traseiro principal (snippet truncado antes do modelo; não verificado) — [Mi FAQ](https://www.mi.com/global/support/faq/details/KA-597672/)
- Inventário do aparelho do usuário (Android 16 / SDK 36, OS3.0.307.0.WBNMIXM, hardware mt6768): câmera 0 com `hardwareLevel 3` (LEVEL_3), `pixelArray 4080x3072`, `physicalSizeMm 5.22x3.93`, ISO `[50, 16000]`, exposição `[0,1 ms, 400 ms]`, `maxFrameDuration 400 ms`, f/1.8, focal 3,96 mm, capabilities `[0..7]` (inclui MANUAL_SENSOR=1, RAW=3, BURST=6, LOGICAL? não), `stabilizationModes [0]`, `opticalStabilizationModes [0]` (sem EIS/OIS), faixas AE de FPS `10-10, 15-15, 15-20, 20-20, 24-24, 5-30, 15-30, 30-30`, maior saída de vídeo/YUV **2560×1920**, sem extensões (Night extension não anunciada), `lowLightBoostAdvertised False`; features incluem `camera.capability.raw`, `manual_sensor`, `level.full`, `camera.flash` e **não** listam `android.hardware.camera.external` — [Inventário do projeto](https://github.com/vitorsantana1574/Vision/blob/main/RESULTADOS/inventario_camera_sanitizado.json)
- Encoders: `c2.mtk.avc.encoder` e `c2.mtk.hevc.encoder` por hardware, 720p/1080p a 15 e 30 fps OK — [Inventário do projeto](https://github.com/vitorsantana1574/Vision/blob/main/RESULTADOS/inventario_camera_sanitizado.json)

### Inferences
- Pixel efetivo do array exposto: 5,22 mm / 4080 = **1,28 µm** = 2×0,64 µm → o HAL já entrega o modo 4‑em‑1 (binned, 12,5 MP). Pedir saídas maiores (máx. 2560×1920) não dá acesso ao modo 50 MP "full"; todas as saídas de vídeo saem do mesmo modo binned (escalonadas pelo ISP). Isso é inferência a partir das dimensões; o modo de sensor exato por stream não é exposto.
- Equivalente 35 mm: diagonal do array 6,53 mm → fator 6,6 → 3,96 mm × 6,6 ≈ **26 mm**; FOV horizontal ≈ 2·atan(2,61/3,96) ≈ **67°** (4:3). Em 1280×720 (corte 16:9 da largura total) a focal em pixels é f_px ≈ 3,96 / (5,22/1280) ≈ **971 px** → ~17 px por grau no centro.

### Gaps
- Part number do sensor (candidatos típicos dessa faixa: Samsung JN1 / OmniVision OV50D etc.) não confirmado por fonte pública acessível.
- O inventário não registrou `SENSOR_MAX_ANALOG_SENSITIVITY`, tamanhos de `RAW_SENSOR`/`RAW10`, nem `FLASH_TORCH_STRENGTH_MAX_LEVEL` — o app deveria logar esses três campos (ver seções abaixo).

## 1. Borrão de movimento vs. tempo de exposição (lente ~26 mm, 720p)

### Takeaway
Borrão (px) ≈ f_px × ω(rad/s) × t_exp. Em 720p (~17 px/°), cada 1°/s de rotação gera ~0,7 px de borrão a 41,7 ms; uma pessoa andando com o celular na mão facilmente gira dezenas de °/s, então 41–66 ms produz borrões de dezenas de pixels — o borrão domina o ruído, e a regra "180°" (1/48 s) é um teto, não um alvo, para câmera em movimento.

### Cited Findings
- Deslocamento na imagem obtido da rotação via d = r·tan θ (focal × ângulo), integrando a velocidade angular do giroscópio durante a exposição — [Patente US 9503646](https://image-ppubs.uspto.gov/dirsearch-public/print/downloadPdf/9503646)
- Modelo de borrão como média do sinal ao longo do tempo de exposição; grau de borrão proporcional à velocidade do dispositivo — [SelfHVD, arXiv 2508.08605](https://arxiv.org/pdf/2508.08605)
- Em fotografia com câmera em movimento a velocidade angular raramente cruza zero (deriva sustentada, não só tremor oscilatório) — [Patente US 6345152](https://image-ppubs.uspto.gov/dirsearch-public/print/downloadPdf/6345152)
- Em câmeras na cabeça, a degradação vem principalmente das rotações, não da translação da marcha — [SciTePress 2022, head motion & VO](https://www.scitepress.org/Papers/2022/108815/108815.pdf)
- Estabilização por giroscópio em celular (Bell/Troccoli/Pulli, ECCV 2014) remove tremor pequeno e suaviza movimentos grandes, janela de 3–5 quadros — [NVIDIA Research](https://research.nvidia.com/publication/2014-09_non-linear-filter-gyroscope-based-video-stabilization.md)
- O aparelho não tem OIS nem EIS (`stabilizationModes [0]`, `opticalStabilizationModes [0]`) — [Inventário do projeto](https://github.com/vitorsantana1574/Vision/blob/main/RESULTADOS/inventario_camera_sanitizado.json)

### Inferences
- Tabela calculada (f_px = 971 em 1280×720; borrão = 971 × ω·π/180 × t):

| ω (°/s) | 10 ms | 20 ms | 33,3 ms | 41,7 ms | 66 ms |
|---|---|---|---|---|---|
| 2 (tremor parado) | 0,3 px | 0,7 | 1,1 | 1,4 | 2,2 |
| 10 (andar, segurando firme) | 1,7 | 3,4 | 5,6 | 7,1 | 11,2 |
| 30 (andar/virar) | 5,1 | 10,2 | 16,9 | 21,2 | 33,6 |
| 60 (panorâmica rápida) | 10,2 | 20,3 | 33,9 | 42,4 | 67,1 |

- Para manter borrão ≤ ~2–3 px a 10°/s seria preciso ~12–20 ms; isso custa 1–2 stops de luz vs. 41,7 ms. Em 1080p o borrão em px é 1,5× maior (f_px ≈ 1457).
- Regra de 180° (1/48 s a 24 fps ≈ 20,8 ms) é convenção estética para cadência de cinema; para leitura de detalhes com câmera andando, borrão longo é informação perdida e não recuperável por denoise. 41,7 ms (360° a 24 fps) e 66 ms são exposições máximas, úteis apenas parado ou com movimento lento.
- Como o aparelho não tem giroscópio físico (segundo a tarefa), não é possível estimar ω por IMU para escolher a exposição dinamicamente; alternativa: estimar movimento global por fluxo óptico/frame differencing no preview.

### Gaps
- Não encontrei fonte com estatística publicada de velocidade angular (°/s) de celular na mão durante caminhada; os valores 2/10/30/60 °/s da tabela são cenários ilustrativos, não medidos. Datasets como RuDaCoP (giroscópio em rad/s de pedestres) poderiam fornecer isso — [RuDaCoP, arXiv 1908.03609](https://arxiv.org/pdf/1908.03609).

## 2. Ganho analógico vs. digital, ISO alto e estratégia de FPS

### Takeaway
O Camera2 define `SENSOR_MAX_ANALOG_SENSITIVITY`: acima desse ISO, o ganho pode ser misto analógico+digital. ISO acima do limite analógico só multiplica números (ruído inclusive) e, com quantização de 10 bits, pode até ser melhor feito em pós — mas o valor desse limite no Redmi 15C não é público e precisa ser lido do aparelho. A estratégia recomendada é exposição curta o suficiente para o movimento + ganho até o limite analógico + denoise temporal com alinhamento, em vez de esticar a exposição.

### Cited Findings
- `SENSOR_MAX_ANALOG_SENSITIVITY`: "Maximum sensitivity that is implemented purely through analog gain. For SENSOR_SENSITIVITY values less than or equal to this, all applied gain must be analog. For values above this, the gain applied can be a mix of analog and digital." Opcional; obrigatório em dispositivos FULL — [CameraCharacteristics.java (AOSP)](https://raw.githubusercontent.com/aosp-mirror/platform_frameworks_base/main/core/java/android/hardware/camera2/CameraCharacteristics.java)
- `SENSOR_SENSITIVITY`: se menor que maxAnalogSensitivity, garante uso apenas de amplificação analógica; valores não suportados são reduzidos ao mais próximo — [CaptureRequest.java (AOSP)](https://raw.githubusercontent.com/aosp-mirror/platform_frameworks_base/main/core/java/android/hardware/camera2/CaptureRequest.java)
- Dispositivo é LEVEL_3 e anuncia `level.full`, portanto `SENSOR_MAX_ANALOG_SENSITIVITY` deve estar presente — [Inventário do projeto](https://github.com/vitorsantana1574/Vision/blob/main/RESULTADOS/inventario_camera_sanitizado.json) + [CameraCharacteristics.java](https://raw.githubusercontent.com/aosp-mirror/platform_frameworks_base/main/core/java/android/hardware/camera2/CameraCharacteristics.java)
- Faixas AE disponíveis incluem as variáveis `5-30`, `15-20`, `15-30` e as fixas `10`, `15`, `20`, `24`, `30` — [Inventário do projeto](https://github.com/vitorsantana1574/Vision/blob/main/RESULTADOS/inventario_camera_sanitizado.json)
- Medições do projeto (fornecidas na tarefa): AUTO limita em ~41,7 ms / ISO 7025 a 15/20/24 fps e 33,3 ms / ISO 8200 a 30 fps; MANUAL chegou a ISO 6400 / 66 ms a 15 fps.

### Inferences
- O teto de ~41,7 ms no AUTO a 15/20/24 fps indica que o AE da MediaTek limita exposição a ~1/24 s independentemente do FPS (política do AE, não limite do sensor: exposição manual vai até 400 ms). Para ganhar luz além disso só em MANUAL (`CONTROL_AE_MODE_OFF`).
- ISO 7025–8200 está muito provavelmente acima do limite analógico (sensores móveis típicos têm ganho analógico máx. de 16× a 64×, i.e., ISO ~800–6400 com base ISO 50–100) — inferência sem fonte específica para este sensor. Ação: ler `SENSOR_MAX_ANALOG_SENSITIVITY` e travar ISO manual nesse valor; qualquer ganho extra aplicar depois (no shader/pós), onde se pode combinar com denoise.
- Estratégia de FPS recomendada para caminhar: (1) **MANUAL** com exposição 16–25 ms e ISO = maxAnalog (ou ligeiramente acima), FPS 30 ou 24; (2) denoise temporal *alinhado* (média de 3–8 quadros após registro global/fluxo óptico) recupera ~√N em SNR sem acrescentar borrão por quadro; (3) usar faixa AE variável (`[15,30]`/`[5,30]`) só no modo "parado", onde exposição longa é aceitável. Exposição de 66 ms a 15 fps só se justifica com o aparelho apoiado.
- Comparação aproximada: 41,7 ms → 20 ms perde 1,06 stop; uma média temporal de 4 quadros alinhados recupera ~1 stop de SNR (√4=2), com menos borrão — mas só funciona se o alinhamento for bom; em cenas com objetos em movimento próprio surge ghosting.

### Gaps
- Valor de `SENSOR_MAX_ANALOG_SENSITIVITY` do Redmi 15C: não há fonte pública; precisa ser logado pelo app.
- Não verifiquei se o pipeline de NR do ISP MediaTek (`NOISE_REDUCTION_MODE_HIGH_QUALITY`) já faz NR temporal em vídeo neste aparelho.

## 3. Binning, tamanhos de stream e RAW em taxa de vídeo

### Takeaway
O Camera2 já expõe o sensor como 4080×3072 (binned), então 720p/1080p vêm do modo 4‑em‑1; pedir stream maior não muda o ruído por área de cena, só a resolução (e o custo). O aparelho anuncia capacidade RAW, mas tamanhos/taxa do RAW_SENSOR não foram logados; em MediaTek de entrada, RAW costuma ser para foto, não vídeo contínuo (não verificado).

### Cited Findings
- `pixelArray 4080x3072`, `physicalSizeMm 5.22x3.93`, capability RAW (3) presente, feature `camera.capability.raw`; maior saída YUV/PRIVATE 2560×1920 — [Inventário do projeto](https://github.com/vitorsantana1574/Vision/blob/main/RESULTADOS/inventario_camera_sanitizado.json)
- Sensor físico tem pixel de 0,64 µm (50 MP) — [GSMArena](https://m.gsmarena.com/xiaomi_redmi_15c_4g-14005.php)

### Inferences
- 1,28 µm = 2×0,64 µm confirma que o array visível ao Android é o modo binned; o modo "50 MP" provavelmente só existe via app da Xiaomi/HAL privado.
- Gravar em 1280×720 vs 1920×1080 vem do mesmo readout; 720p tem menos ruído *por pixel* só porque o downscale do ISP faz média de mais pixels — não há ganho de SNR de cena. Escolher 720p reduz carga do encoder/CPU/thermal.
- Testar RAW: criar sessão com `ImageReader(RAW_SENSOR)` no tamanho de `getOutputSizes(RAW_SENSOR)` e checar `getOutputMinFrameDuration`; se ≤ 41,7 ms, RAW em ~24 fps seria possível (mas com banda de memória alta para o Helio G81). Também logar `REQUEST_AVAILABLE_CAPABILITIES` RAW + `SENSOR_INFO_BINNING_FACTOR`/`ULTRA_HIGH_RESOLUTION_SENSOR` (Android 12+) para confirmar ausência de modo full‑res.

### Gaps
- Tamanhos e frame duration mínimo de RAW_SENSOR/RAW10 neste aparelho: não logados; nenhuma fonte pública encontrada.

## 4. LED do celular como lanterna contínua (TORCH) durante gravação

### Takeaway
Durante a gravação, use `CaptureRequest.FLASH_MODE = TORCH` (com AE ON ou OFF). Controle de intensidade em captura é `CaptureRequest.FLASH_STRENGTH_LEVEL` (Android 15+), válido só se `FLASH_TORCH_STRENGTH_MAX_LEVEL > 1`; `CameraManager.turnOnTorchWithStrengthLevel` **não** serve com a câmera aberta (lança CAMERA_IN_USE).

### Cited Findings
- `FLASH_STRENGTH_LEVEL` ("android.flash.strengthLevel"): nível de flash em modo SINGLE ou TORCH; suporte se `FLASH_SINGLE_STRENGTH_MAX_LEVEL` e `FLASH_TORCH_STRENGTH_MAX_LEVEL` > 1; em TORCH o valor deve estar em [1, torchStrengthMaxLevel]; se não setado, usa `FLASH_TORCH_STRENGTH_DEFAULT_LEVEL`; ignorado se AE mode for ON_AUTO_FLASH/ON_ALWAYS_FLASH/REDEYE/EXTERNAL_FLASH — [CaptureRequest.java (AOSP)](https://raw.githubusercontent.com/aosp-mirror/platform_frameworks_base/main/core/java/android/hardware/camera2/CaptureRequest.java)
- `CONTROL_AE_MODE`: para TORCH, aeMode deve ser ON ou OFF e flash.mode = TORCH — [CaptureRequest.java (AOSP)](https://raw.githubusercontent.com/aosp-mirror/platform_frameworks_base/main/core/java/android/hardware/camera2/CaptureRequest.java)
- Engenheiro do Google (fórum CameraX, jun/2024): Android 15 adiciona controle de potência de flash durante operação da câmera via FLASH_STRENGTH_LEVEL — [CameraX developers group](https://groups.google.com/a/android.com/g/camerax-developers/c/I-JjZww6BB8)
- `turnOnTorchWithStrengthLevel(cameraId, level)`: nível 1..`FLASH_INFO_STRENGTH_MAXIMUM_LEVEL`; lança `CameraAccessException.CAMERA_IN_USE` se a câmera estiver em uso — [CameraManager.java (AOSP)](https://raw.githubusercontent.com/aosp-mirror/platform_frameworks_base/main/core/java/android/hardware/camera2/CameraManager.java)
- Controle multinível de lanterna surgiu no Android 13; antes só liga/desliga — [AOSP torch strength control (via resultado de busca; página não acessível nesta sessão)](https://source.android.com/docs/core/camera/torch-strength-control)

### Inferences
- O LED fica ~1 cm da lente, iluminação frontal e de curto alcance (poucos metros); queda com 1/d² — objetos a 2 m recebem ¼ da luz de 1 m. Útil para chão/obstáculos próximos, não para cena distante.
- Com torch, o AE pode baixar ISO/exposição → menos borrão; combinar torch + exposição curta (≤ 20 ms) é provavelmente a melhor melhoria isolada barata.
- Verificar no aparelho se `FLASH_TORCH_STRENGTH_MAX_LEVEL` > 1 (MediaTek de entrada frequentemente reporta 1 = sem controle). Se for 1, o torch é liga/desliga.
- Térmico/bateria: monitorar `PowerManager.getCurrentThermalStatus()`/`addThermalStatusListener` (o inventário já captura `thermalStatusAtExport`) e desligar/reduzir torch em THERMAL_STATUS_MODERATE+. Muitos HALs desligam o LED sozinhos por proteção térmica (comportamento de fabricante, não documentado).

### Gaps
- Corrente/lúmens do LED do Redmi 15C, tempo máximo contínuo e política térmica do HAL: sem fonte pública.

## 5. Iluminação externa: LED visível, IR 850 vs 940 nm, filtro IR‑cut, segurança

### Takeaway
A câmera traseira do celular quase certamente tem filtro IR‑cut, então iluminadores IR (850/940 nm) rendem muito pouco nela — IR só faz sentido com uma câmera externa sem IR‑cut (ou dual‑bandpass). Para a câmera do celular, a iluminação útil é **luz visível** (lanterna de cabeça/LED de clipe). 850 nm dá mais alcance e sensibilidade mas brilho vermelho visível; 940 nm é quase invisível mas o sensor responde bem menos.

### Cited Findings
- Módulos de câmera de celular normalmente têm filtro IR‑cut que bloqueia a maior parte do IR; ainda passa um pouco de NIR; muitas câmeras frontais têm pouco ou nenhum filtro IR — [androidexperto](https://androidexperto.com/?p=126132); [Sony support](https://www.sony.ca/en/electronics/support/televisions-projectors-home-cinema-projectors/articles/00025283)
- 850 nm mostra brilho vermelho fraco; 940 nm quase não, mas alcance menor — [Reolink support](https://support.reolink.com/hc/en-us/articles/360011452574-What-s-IR-Illumination); [Reolink blog](https://reolink.com/blog/infrarot-led-850nm-und-940nm-im-vergleich/)
- Sensibilidade de CMOS cai rapidamente de 850 para 940 nm — [Digi-Key forum](https://forum.digikey.com/t/escaping-the-red-glow-of-ir-infrared-leds/18926)
- Fontes acima são majoritariamente de fabricantes (viés comercial).

### Inferences
- Teste rápido no aparelho: apontar um controle remoto (940 nm, às vezes 850) para a câmera traseira e frontal; se a traseira mal vê, IR externo não ajudará a câmera principal.
- Segurança ocular: IR é invisível, então não há reflexo de piscar/aversão; iluminadores IR de alta potência perto dos olhos podem ultrapassar limites de exposição. Escolher produtos que declarem classificação de grupo de risco pela IEC 62471 ("Exempt"/"RG0" ou "RG1") e nunca olhar/apontar de perto para olhos.

### Gaps
- Não consegui acessar o texto/resumos da IEC 62471 (limites de irradiância IR‑A para córnea/retina, grupos de risco) — item não verificado nesta sessão.
- Curva de transmissão do IR‑cut do Redmi 15C: desconhecida.

## 6. Câmeras USB UVC (inclusive IR / "starlight") no Android 16 sem root

### Takeaway
O Redmi 15C tem USB‑C 2.0 com OTG, mas o inventário não mostra `android.hardware.camera.external`, então webcams UVC **não** aparecem no Camera2; o caminho realista é uma biblioteca userspace via USB Host API (libuvc/libusb), como AUSBC (AndroidUSBCamera), sem root. Módulos UVC com Sony STARVIS IMX462/IMX307/IMX291 e filtro dual‑band (visível + 940 nm) ou sem IR‑cut são a opção mais eficaz de "visão noturna" real — combinados com iluminador IR.

### Cited Findings
- Android suporta webcams UVC via Camera2/HAL externo (ExternalCameraProvider, V4L2), nível de hardware `EXTERNAL` desde API 28; requer `android.hardware.usb.host`, kernel `CONFIG_USB_VIDEO_CLASS=y` e integração pelo fabricante (manifest `external/0`, SELinux, `external_camera_config.xml` com limites de tamanho/FPS); não visa substituir a câmera interna para alto desempenho/controle manual — [AOSP External USB cameras (via resultado de busca; página inacessível nesta sessão)](https://source.android.com/docs/core/camera/external-usb-cameras)
- Features do Redmi 15C listadas pelo app não incluem `android.hardware.camera.external` — [Inventário do projeto](https://github.com/vitorsantana1574/Vision/blob/main/RESULTADOS/inventario_camera_sanitizado.json)
- AUSBC (jiangdongguo/AndroidUSBCamera): engine UVC em Kotlin, Apache‑2.0, Android 4.4+, **sem permissões de sistema/root** (precisa OTG), preview MJPEG (recomendado) ou YUYV, 480p/720p/1080p, grava MP4/H.264, multicâmera; ~492 issues; blog do autor marca "update stopped" — [GitHub AUSBC](https://github.com/jiangdongguo/AndroidUSBCamera)
- Issues de compatibilidade recentes no AUSBC: #667 "Android 14 API 34 崩溃", #722 PendingIntent mutável no Android 14, #678 tela preta ao trocar resolução no Android 14, #680 erro ao gravar em diretório privado no Android 14, #732 "Android 14, 15… display blank, fps 1"; PRs #647/#668/#730 corrigem crash e permissões — [Issues AUSBC](https://github.com/jiangdongguo/AndroidUSBCamera/issues?q=android+14)
- saki4510t/UVCCamera: base libuvc/libusb clássica, sem root, frames NV21/YUV420SP via callback, gravação com MediaCodec; última atualização ~2017, ~499 issues abertas (não mantida) — [GitHub UVCCamera](https://github.com/saki4510t/UVCCamera)
- Arducam 2MP IMX462 Day/Night USB: UVC, USB 2.0, filtro dual‑bandpass visível + 940 nm, 6 LEDs IR 940 nm; "compatível com Android" é alegação do fabricante — [The Pi Hut / Arducam](https://thepihut.com/products/arducam-2mp-imx462-day-and-ir-night-vision-usb-camera-with-metal-case); [Arducam](https://www.arducam.com/product/arducam-2mp-imx462-day-and-ir-night-vision-usb-camera-with-metal-case/)
- Outro módulo Arducam IMX462 USB 3.0 tem IR‑cut integral (só visível) — atenção ao escolher — [Arducam USB3 IMX462](https://www.arducam.com/arducam-2mp-sony-starvis-imx462-ultra-low-light-manual-focus-usb-3-0-camera-module-without-enclosure.html)
- e‑con See3CAM_CU27 (IMX462, UVC USB 3.1); para Android o fabricante exige SDK próprio — [e‑con Systems](https://www.e-consystems.com/usb-cameras/sony-starvis-imx462-ultra-low-light-camera.asp)
- IMX462 ≈ 2× a sensibilidade NIR (850/940 nm) de IMX290/IMX327 (valores relativos); IMX327 e IMX462 superam IMX290 em sensibilidade G — [e‑con blog](https://www.e-consystems.com/blog/camera/tag/imx290/amp/)
- Medição de fornecedor: IMX462 ≈ 2,0× a sensibilidade G do IMX290 a 1/30 s (10741 vs 5486 digits, cor) e resposta NIR mais alta e plana — [Kurokesu](https://www.kurokesu.com/main/2025/05/28/imx462-in-c3-family-details/)
- Usuários relatam que o desempenho do IMX462 em baixa luz depende muito da abertura da lente e do modo HCG — [Luxonis forum](https://discuss.luxonis.com/d/2519-imx462-low-light-is-not-good-at-low-light/16)

### Inferences
- Para o app: adicionar um "backend UVC" via AUSBC (ou fork mantido) com `<uses-feature android:name="android.hardware.usb.host" android:required="false">`, intent‑filter `USB_DEVICE_ATTACHED` e device_filter; preferir MJPEG 1280×720@30 (USB 2.0 não tem banda para YUY2 1080p30: 1920×1080×2 B×30 ≈ 124 MB/s > ~35–40 MB/s úteis do USB 2.0 HS; YUY2 720p ≈ 55 MB/s também excede, então YUY2 cai para ~10 fps em 720p — cálculo próprio).
- Esperar retrabalho para Android 14+ (PendingIntent imutável/`FLAG_MUTABLE` explícito, receivers com `RECEIVER_NOT_EXPORTED`) conforme issues listadas.
- Sensores STARVIS 1/2,8" com pixel 2,9 µm (IMX462/IMX307/IMX327) têm área de pixel ~5× a do pixel binned de 1,28 µm do celular — vantagem física real, sobretudo com IR ativo (o sensor do celular está atrás de IR‑cut). Tamanho de pixel 2,9 µm é conhecimento geral de datasheet, não verificado nesta sessão.
- Alimentação: o módulo + LEDs IR são alimentados pela bateria do celular via OTG; LEDs IR de 6 unidades podem consumir centenas de mA (não verificado) — aumenta drenagem e aquecimento.

### Gaps
- Testes públicos (YouTube) de câmeras UVC IR em Redmi/Helio G81 não verificados nesta sessão.
- Corrente máxima que o Redmi 15C fornece no OTG: não encontrada.
- Datasheets Sony (mV, QE) não acessíveis; IMX291/IMX307 sem números diretos encontrados.

## 7. Térmico e bateria em gravações de 5–15 min

### Takeaway
Não encontrei fontes específicas para o Redmi 15C; a recomendação é instrumentar: monitorar status térmico do Android, gravar em 720p com encoder de hardware, evitar processamento pesado por quadro na CPU e limitar torch.

### Cited Findings
- O aparelho tem bateria de 6000 mAh — [Mi.com specs](https://www.mi.com/global/product/redmi-15c/specs)
- Encoders de hardware `c2.mtk.avc.encoder`/`c2.mtk.hevc.encoder` suportam 720p/1080p a 30 fps; o app já registra `thermalStatusAtExport` (0 = NONE no momento do export) — [Inventário do projeto](https://github.com/vitorsantana1574/Vision/blob/main/RESULTADOS/inventario_camera_sanitizado.json)

### Inferences
- Fontes de calor: câmera+ISP, encoder, tela (120 Hz → limitar a 60 Hz durante gravação), processamento por quadro (denoise temporal em GPU via OpenGL ES 3.2/Vulkan é mais eficiente que em CPU), LED torch e alimentação OTG de câmera externa.
- Registrar a cada 5–10 s: `getCurrentThermalStatus`, `getThermalHeadroom(10)`, temperatura da bateria (`BatteryManager EXTRA_TEMPERATURE`) e % de bateria; reduzir FPS/torch/denoise automaticamente em MODERATE.

### Gaps
- Nenhum benchmark público de throttling do Helio G81 em gravação contínua encontrado; precisa ser medido com o protocolo do projeto.
