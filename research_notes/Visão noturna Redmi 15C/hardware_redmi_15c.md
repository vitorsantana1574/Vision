# Hardware do Xiaomi Redmi 15C (25078RA3EL, codinome "dew", Android 16 / HyperOS 3) — ficha para captura de vídeo em baixa luz e processamento em tempo real

Pesquisa feita em dezembro de 2026. Limitações de rede: gsmarena.com, mi.com, deviceinfohw.ru e notebookcheck.net (página completa) estavam **bloqueados** para leitura direta. Os dados desses sites vieram só dos trechos dos buscadores. Uma árvore de dispositivo pública do "dew" (GitHub) foi clonada e lida diretamente. A fonte mais forte para o aparelho testado continua sendo o inventário Camera2 do próprio projeto: `RESULTADOS/inventario_camera_sanitizado.json` (model 25078RA3EL, device/product `dew`/`dew_global`, hardware `mt6768`, SDK 36, build `OS3.0.307.0.WBNMIXM`).

Variantes: **25078RA3EL e 25078RA3EA são o Redmi 15C 4G** (Helio G81-Ultra). O **Redmi 15C 5G** é outro aparelho (Dimensity 6300). Quando uma fonte trata do 5G, isso é dito abaixo.

## 1. SoC, CPU, GPU, RAM e NPU do 25078RA3EL

### Takeaway
O 25078RA3EL é o Redmi 15C **4G**, com **MediaTek Helio G81-Ultra** (plataforma MT6768/MT6769, 12 nm). A CPU tem 2× Cortex-A75 a 2,0 GHz e 6× Cortex-A55. A GPU é uma **Mali-G52 MC2**, com OpenGL ES 3.2 e Vulkan. O aparelho **não tem NPU/APU dedicada** que se possa usar de forma relevante. A RAM é LPDDR4X (largura de 2×16 bits), e o armazenamento é eMMC. Não é o Dimensity 6300: esse chip fica só no 15C 5G.

### Cited Findings
- A GSMArena lista **25078RA3EA e 25078RA3EL** como os números de modelo do **Redmi 15C 4G**, com chipset **Mediatek Helio G81 Ultra (12 nm)**, CPU octa-core e GPU **Mali-G52 MC2** (dados do trecho de busca; a página estava bloqueada) — [GSMArena Redmi 15C 4G](https://m.gsmarena.com/xiaomi_redmi_15c_4g-14005.php)
- O inventário do projeto informa `hardware: mt6768`, `device: dew`, `product: dew_global`, `sdk: 36`, `release: 16` — `RESULTADOS/inventario_camera_sanitizado.json` (medição própria)
- A árvore de dispositivo pública "dew" (Redmi 15C/Poco C85) descreve o chipset como "MediaTek MT6768 Helio G81-Ultra (12 nm)", a CPU como "2x2.0 GHz Cortex-A75 & 6x1.8 GHz Cortex-A55", a GPU como Mali-G52 MC2 e a RAM como 4/6/8 GB. Ela usa `TARGET_CPU_VARIANT := cortex-a75` e expõe o nó da GPU em `/sys/devices/platform/13040000.mali`. **Atenção:** o README do repositório também lista "5160 mAh / 18W", o que não bate com os 6000 mAh / 33W oficiais; o texto do README foi provavelmente copiado de outro aparelho, então trate-o como fonte secundária — [plrine/android_device_xiaomi_dew](https://github.com/plrine/android_device_xiaomi_dew) (commit ed71371, nov/2026)
- Segundo a Notebookcheck, o G81 Ultra é um chip de 8 núcleos (Cortex-A75 + Cortex-A55), com A75 a 2 GHz e GPU Mali-G52 MP2. Uma página de comparação do mesmo site mostra "Mali-G57 MP2" para o Ultra, o que parece erro — [Notebookcheck G81 Ultra](https://www.notebookcheck.net/Mediatek-Helio-G81-Ultra-Processor-Benchmarks-and-Specs.927302.0.html); [comparação conflitante](https://www.notebookcheck.net/Helio-G81-Ultra-vs-Dimensity-6300-vs-Helio-G81_18631_18001_19578.247596.0.html)
- A página oficial da MediaTek para o Helio G81 (não o Ultra) indica 2× A75 a 2 GHz + A55, e Mali-G52 a até **820 MHz** (dado do trecho de busca) — [MediaTek Helio G81](https://www.mediatek.com/products/smartphones/mediatek-helio-g81)
- Memória: LPDDR4X em **2 canais de 16 bits a 1800 MHz**, com armazenamento eMMC 5.1 — [TioMovil G81 Ultra](https://www.tiomovil.com/procesadores/mediatek/helio-g81-ultra/). A Notebookcheck confirma eMMC no Redmi 15C 4G ("rather long loading times") — [Notebookcheck review 15C 4G](https://www.notebookcheck.net/Xiaomi-Redmi-15C-4G-smartphone-review-Ideal-second-phone-with-120-Hz-display-amp-audio-jack.1147375.0.html)
- O postmarketOS agrupa o G81/Ultra na família MT6769 (sufixos J/L/S); G85 = MT6769Z e G88 = MT6769H. Mas a própria tabela é inconsistente e marca o G81 Ultra como MT6768 — [postmarketOS wiki](https://wiki.postmarketos.org/wiki/MediaTek_Helio_G81_Ultra). O Android do aparelho se identifica como `mt6768` (inventário do projeto e árvore "dew").
- Mali-G52 MC2 a **1 GHz** (configuração do Helio G85): 96 GFLOPS (FP32) — [91mobiles Helio G85](https://www.91mobiles.com/processor/mediatek-helio-g85-pdp); a MediaTek indica GPU máx. de 1 GHz no G85 — [MediaTek Helio G85](https://www.mediatek.com/products/smartphones/mediatek-helio-g85)
- APIs gráficas medidas no aparelho: `openGlEsVersion: 3.2`, com as features `android.hardware.vulkan.version`, `vulkan.level`, `vulkan.compute`, `vulkan.deqp.level` — inventário do projeto. A árvore "dew" declara `ro.hardware.vulkan=mali`, `ro.opengles.version=196610` (= 3.2), Vulkan 1.3 / level 1 / compute 0, e traz `vendor/lib64/libOpenCL.so` como biblioteca pública do vendor (`configs/public.libraries.txt`) — [árvore dew](https://github.com/plrine/android_device_xiaomi_dew)

### Inferences
- Escalando linearmente os 96 GFLOPS a 1 GHz, a Mali-G52 MC2 a 820 MHz daria **≈79 GFLOPS FP32** (cálculo meu). Isso só vale se o G81-Ultra usar mesmo 820 MHz, e o clock do Ultra não foi confirmado. FP16 tende a ser cerca de 2× nessa arquitetura (Bifrost), mas sem fonte.
- Largura de banda teórica da RAM: 2×16 bits × 3600 MT/s (LPDDR4X "1800 MHz" DDR) ≈ **14,4 GB/s** de pico (cálculo meu), compartilhados entre CPU, GPU, ISP e codec. Um quadro YUV 1080p ocupa cerca de 3 MB. Denoise temporal com 3 a 5 quadros de referência a 30 fps cabe com folga em banda. O gargalo provável é o ALU da GPU e o custo de cópia CPU↔GPU, não a DRAM.
- O `libOpenCL.so` aparece na lista de bibliotecas públicas do vendor, e o algoritmo noturno da Xiaomi tem cache OpenCL (`anc_night_ocl_cache`). Portanto **OpenCL provavelmente funciona** para apps. Ainda assim, recomenda-se **Vulkan compute ou GLES 3.2 compute shaders** como caminho portátil. A versão exata de OpenCL (a Mali-G52 costuma expor 2.0/2.1) não foi verificada.
- O Helio G81-Ultra não tem APU/NPU anunciada. Redes neurais rodariam em GPU (TFLite GPU delegate/NNAPI → GPU) ou em CPU.

### Gaps
- Clock exato da GPU no G81-Ultra (820 MHz vs. 1 GHz) e clock do cluster A55 (1,7 vs. 1,8 GHz): as fontes divergem. Para confirmar, ler `/sys/devices/platform/13040000.mali/` ou `/proc/gpufreq*` no aparelho (requer adb/root).
- Versões exatas de Vulkan e OpenCL no firmware stock: o inventário registra que as features existem, mas não os números. Medir com `vulkaninfo` ou `clinfo`, ou consultando `PackageManager.FEATURE_VULKAN_HARDWARE_VERSION`.
- Não foram encontrados scores de GFXBench nem de Geekbench específicos do 25078RA3EL; a página da Notebookcheck estava bloqueada.

## 2. Câmera traseira: sensor, pixel, binning, abertura, lente e lente auxiliar

### Takeaway
A câmera principal tem **50 MP, f/1.8, 28 mm, 1/2.76", pixels de 0,64 µm**, PDAF e lente 5P. Ela entrega **12,5 MP por binning 4-em-1** (pixel efetivo de 1,28 µm). O Redmi 15C 4G usa **sensores de fornecedores alternativos**: o firmware tem tuning para **Samsung S5KJNS** (família ISOCELL JN), **Sony IMX852** e **SmartSens SC5000**. A geometria medida pelo projeto (área de 5,22 × 3,93 mm, array de 4080×3072) bate exatamente com o Samsung JN (0,64 µm × 8160×6144). Logo, **o aparelho testado quase certamente usa o Samsung S5KJNS**. A "segunda câmera" é uma lente auxiliar ("AI"). Um relatório de hardware aponta um sensor YUV minúsculo, `sc080cs_yuv` (SmartSens, cerca de 0,08 MP), sem utilidade para imagem.

### Cited Findings
- Câmera principal: 50 MP, f/1.8, 28 mm (wide), **1/2.76", 0.64 µm**, PDAF, mais "Auxiliary lens"; vídeo traseiro até **1080p@30fps** — trechos de [GSMArena 15C 4G](https://m.gsmarena.com/xiaomi_redmi_15c_4g-14005.php) e [wesolveall](https://wesolveall.com/phone-guides/xiaomi/redmi-15c/). A Xiaomi descreve "50MP main camera, 5P lens, f/1.8" e "AI dual camera system" (trecho) — [mi.com specs](https://www.mi.com/global/product/redmi-15c/specs)
- A lista de blobs proprietários da árvore "dew" tem arquivos de tuning do ISP para **três sensores principais**: `s5kjns_truly_main_i`, `imx852_ofilm_main_iii` e `sc5000_truly_main_ii`. Para a frontal há quatro: `sc820cs_truly_front_i`, `gc08a8_cxt_front_iii`, `ov08f_ofilm_front_ii` e `mt815_jk_front_iiii` (o `truly`/`ofilm`/`cxt`/`jk` é o fabricante do módulo) — [proprietary-files.txt da árvore dew](https://github.com/plrine/android_device_xiaomi_dew)
- Um relatório de hardware (Device Info HW) para o **25078RA3EA / dew_global** lista as câmeras `sc080cs_yuv`, `s5kjns_truly_main_i_mipiraw` e `sc820cs_truly_front_i_mipiraw`, com plataforma mt6768 e kernel 6.6.89. Outras variantes (dew_eea, dew_n_global) usam frontal diferente (gc6133c) com o mesmo s5kjns na traseira. Dados do trecho de busca; a página estava bloqueada — [Device Info HW 25078RA3EA](https://www.deviceinfohw.ru/devices/item.php?item=118439)
- O FAQ oficial do **15C 5G** lista os sensores traseiros 1/2.76" (Samsung **S5KJNS**), 1/2.93" (Sony **IMX852**) e 1/2.88" (GalaxyCore **GC50F6**) — [Xiaomi FAQ 15C 5G](https://www.mi.com/global/support/faq/details/KA-608161/). O FAQ do **15C (4G)** dá "Primary 1/2.76"; Secondary 1/2.5"; Tertiary 1/2.96"" sem nomear fornecedores — [Xiaomi FAQ 15C](https://www.mi.com/global/support/faq/details/KA-597672/)
- O NanoReview (15C 5G) lista o sensor principal como Samsung S5KJNS de 1/2.76"; outra fonte agregadora dá a frontal como SmartSens SC1320CS — [NanoReview 15C 5G](https://nanoreview.net/en/phone/xiaomi-redmi-15c-5g); [Neoteo](https://www.neoteo.com/en/xiaomi/redmi-15c)
- Família Samsung ISOCELL JN1 (o S5KJNS parece ser derivado, mas a ficha oficial do "JNS" não foi encontrada): 50 MP, pixel de **0,64 µm**, formato **1/2.76"**, **Tetrapixel** (4 pixels → 1 de 1,28 µm, 12,5 MP), **Smart-ISO** (ganho de conversão variável conforme a iluminação), 4K60 no sensor — [Samsung ISOCELL JN1](https://www.samsung.com/semiconductor/minisite/isocell/mobile-image-sensors/isocell-jn1.html); [GSMArena notícia JN1](https://www.gsmarena.com/samsung_brings_isocell_jn1_camera_sensor_with_064_um_pixels-news-49532.php)
- Medição do projeto, câmera ID 0: `pixelArray 4080x3072`, `physicalSizeMm 5.22x3.93`, `lensApertures [1.8]`, `focalLengths [3.96]` mm, `opticalStabilizationModes [0]` (sem OIS). Câmera ID 1 (frontal): 3264×2448, 3,65×2,74 mm, f/2.0, 2,78 mm, ISO 50–8000, AF fixo — inventário do projeto

### Inferences
- **O sensor do aparelho testado pode ser identificado pela geometria** (cálculo meu): 5,22 mm / 4080 = 1,279 µm e 3,93 mm / 3072 = 1,279 µm. Isso é exatamente 2 × 0,64 µm, ou seja, o modo binned de um sensor 8160×6144 de 0,64 µm, com diagonal de 6,54 mm (1/2.76"). Um IMX852 de 1/2.93" teria diagonal de cerca de 6,1 mm e pixel menor. Com isso, **a unidade testada usa o Samsung S5KJNS (quase certo)**. Para confirmar 100%, ler `ro.vendor.*camera*`/`/proc/driver/camera_info` ou o log do camerahalserver.
- O HAL expõe para apps de terceiros **somente o modo binned de 12,5 MP** (o array é 4080×3072). Não existe modo full-res de 50 MP via Camera2 (nem `ULTRA_HIGH_RESOLUTION_SENSOR`). Para baixa luz isso é bom: o binning 4-em-1 já é o modo mais sensível.
- A focal de 3,96 mm sobre a diagonal de 6,54 mm dá cerca de **28 mm equivalentes** (cálculo meu), o que confirma o "28 mm" da GSMArena.
- f/1.8 com pixel efetivo de 1,28 µm é pouca captação de luz para um sensor tão pequeno (área de cerca de 20,5 mm²). Em ISO 7025 com 1/24 s (o que o projeto mediu), o ruído será dominado por shot noise e ruído de leitura. Isso justifica denoise temporal.
- Filtro IR-cut: celulares comuns com Bayer RGB têm filtro IR-cut fixo no módulo. Não há indicação de módulo sem IR-cut nem de modo NoIR neste aparelho. Por isso iluminação IR de 850/940 nm será pouco ou nada captada pela câmera principal (inferência baseada na prática da indústria, sem fonte específica para este módulo).

### Gaps
- Nenhuma ficha oficial da Samsung para o "S5KJNS" foi encontrada (só JN1). Diferenças possíveis (variante de custo, PDAF diferente) não foram verificadas.
- Não foi possível confirmar qual dos três sensores (S5KJNS/IMX852/SC5000) vem em cada lote ou região, nem confirmar o mapeamento 1/2.5" e 1/2.96" do FAQ do 4G.
- Lente auxiliar: a identidade exata (`sc080cs_yuv`) vem de um trecho de busca do Device Info HW, sem confirmação de que esteja presente no 25078RA3EL. Ela não é exposta como câmera Camera2 (o inventário só lista IDs 0 e 1).
- Não há informação pública sobre o filtro IR-cut nem sobre a resposta espectral do módulo.

## 3. Suporte Camera2 / HAL (nível, RAW, YUV, FPS, estabilização, Night)

### Takeaway
O HAL MediaTek (camera provider 2.6, ISP "isp4t") deste aparelho **anuncia `INFO_SUPPORTED_HARDWARE_LEVEL_3`** (valor 3) na traseira e na frontal, com MANUAL_SENSOR, MANUAL_POST_PROCESSING, RAW, READ_SENSOR_SETTINGS, BURST e reprocessamento PRIVATE/YUV. O teto real para terceiros é **YUV/PRIVATE 2560×1920**, **≤30 fps** (com faixa AE "5-30"), **ISO 50–16000** e **exposição máxima de 400 ms**. Não há EIS nem OIS expostos (só OFF), nem Low Light Boost nem extensão Night. O modo noturno da Xiaomi existe, mas fica em bibliotecas proprietárias (ArcSoft "anc_night" + MFNR MediaTek) acessíveis só pelo app de câmera stock.

### Cited Findings
- Inventário do projeto, câmera 0: `hardwareLevel "3"` (= LEVEL_3); capabilities `[0,1,2,5,3,6,4,7]`, que correspondem a BACKWARD_COMPATIBLE, MANUAL_SENSOR, MANUAL_POST_PROCESSING, READ_SENSOR_SETTINGS, RAW, BURST_CAPTURE, PRIVATE_REPROCESSING e YUV_REPROCESSING. Features `camera.level.full`, `capability.raw`, `capability.manual_sensor` e `manual_post_processing` — `inventario_camera_sanitizado.json`
- Inventário do projeto, câmera 0: ISO `[50, 16000]`; exposição `[100000, 400000000]` ns (0,1 ms – **400 ms**); `maxFrameDuration 400 ms`; faixas AE `10-10, 15-15, 15-20, 20-20, 24-24, 5-30, 15-30, 30-30`; `stabilizationModes [0]`; `opticalStabilizationModes [0]`; `noiseReductionModes [0..4]` (inclui MINIMAL=3 e ZSL=4); `lowLightBoostAdvertised false`; `cameraExtensions []`; `nightExtensionAdvertised false` — inventário do projeto
- Inventário do projeto: os tamanhos máximos de saída YUV_420_888, PRIVATE, JPEG e vídeo na traseira são **2560×1920**, depois 2560×1440, 2340×1080 e 1920×1080. **Não aparece 4080×3072** para terceiros. A frontal (8 MP) expõe até 3264×2448 — inventário do projeto
- Chaves vendor MediaTek expostas no CaptureRequest: `com.mediatek.nrfeature.3dnrmode`, `com.mediatek.mfnrfeature.mfbmode`/`aismode`, `com.mediatek.3afeature.aeIsoSpeed`/`aePlineIndex`/`aeCustomPlineMode`, `com.mediatek.eisfeature.eismode`/`previeweis`, `com.mediatek.hdrfeature.hdrMode`, `com.mediatek.streamingfeature.hdr10`, entre outras — inventário do projeto (`rawRequestKeys`)
- Codecs: `c2.mtk.avc.encoder` e `c2.mtk.hevc.encoder` com aceleração por hardware, 1080p30 suportado; larguras de até 2560 (AVC) e 2400 (HEVC) — inventário do projeto. O `media_profiles` da árvore "dew" define CamcorderProfile "high"/"1080p" em 1920 de largura e 30 s de duração-padrão — [árvore dew, configs/media](https://github.com/plrine/android_device_xiaomi_dew)
- Bibliotecas proprietárias de câmera do firmware: `libanc_night.so`, `libanc_night_preview.so`, os modelos `vendor/etc/camera/anc_night_model`, `anc_night_ocl_cache` e `anc_night_params.json`, além de `libcamalgo.mfnr.so`, `libcamalgo.eis.so`, `libcamalgo.gyro.so`, `libfeature_eis.so`, `libmorpho_ImageRefiner.so` (com tunings "llhdr" = low-light HDR), `libmialgoengine.so` e o HAL `android.hardware.camera.provider@2.6-impl-mediatek.so` / `libcam.halsensor.hwintegration.isp4t.so` — [proprietary-files.txt da árvore dew](https://github.com/plrine/android_device_xiaomi_dew)

### Inferences
- LEVEL_3 + MANUAL_SENSOR + exposição de até 400 ms significam que, **em teoria**, é possível fazer captura manual de longa exposição e empilhamento (burst) de quadros YUV. Para **vídeo**, o limite prático é a duração do quadro: a 24 fps sobram cerca de 41,7 ms (exatamente o que o projeto mediu: 41,668 ms) e a 15 fps cerca de 66 ms. A faixa AE `5-30` deixa o AE automático cair até cerca de 200 ms por quadro (5 fps).
- "RAW" anunciado: o inventário não registrou os tamanhos de `RAW_SENSOR`. Como o array é 4080×3072, o RAW esperado é de 12,5 MP binned, mas falta confirmar. Para processamento em tempo real, RAW é caro demais nesse SoC. YUV 1280×720 ou 1920×1080 é o caminho realista.
- O EIS da MediaTek existe no HAL (chaves `eismode`/`previeweis` e `libcamalgo.eis`), mas o Camera2 padrão só anuncia `videoStabilizationModes [0]`. As chaves vendor podem funcionar ou não. Como o aparelho anuncia `TYPE_ROTATION_VECTOR` mas não giroscópio, o EIS por giroscópio provavelmente não funciona. Uma `libcamalgo.gyro.so` genérica da plataforma não prova que o sensor exista.
- O app stock tem modo Night por multi-frame (ArcSoft "anc_night", com rede neural e OpenCL), mas apenas para **foto**. Ele não fica exposto via Camera2 Extensions (lista vazia). O vídeo stock é 1080p30 sem modo noturno de vídeo conhecido.
- O `NOISE_REDUCTION_MODE_HIGH_QUALITY` e o 3DNR da MediaTek (`3dnrmode`) são as alavancas de denoise do ISP ao alcance de um app. Vale testar via chave vendor, mas sem garantia.

### Gaps
- As combinações de streams simultâneos garantidas (`getMandatoryStreamCombinations`) e os tamanhos RAW não foram exportados pelo inventário. Eles teriam de ser coletados no aparelho.
- O comportamento real das chaves vendor `com.mediatek.*` (3DNR, MFNR, EIS) com apps de terceiros não foi verificado.
- Não foi encontrado nenhum banco público de relatórios Camera2 (Camera2 Probe etc.) para o 25078RA3EL. Os sites que costumam ter esses relatórios estavam inacessíveis.

## 4. Avaliações de baixa luz (vídeo e modo Night stock)

### Takeaway
As reviews concordam que a câmera é **mediana para a faixa de preço**. O modo Night para foto clareia a cena e reduz ruído, mas perde detalhe. O **vídeo é limitado a 1080p30**, e o ruído aparece cedo quando a luz cai. Não há DXOMARK para o aparelho.

### Cited Findings
- Notebookcheck (15C **4G**): câmera "moderate", mas "in view of the price range... the sharpness in low light is quite okay"; câmeras dentro do padrão da classe; eMMC lento — [Notebookcheck review 15C 4G](https://www.notebookcheck.net/Xiaomi-Redmi-15C-4G-smartphone-review-Ideal-second-phone-with-120-Hz-display-amp-audio-jack.1147375.0.html)
- TechPP: a qualidade cai em baixa luz; o modo Night "helps a little"; recomenda não usar zoom com pouca luz — [TechPP](https://techpp.com/2026/01/04/redmi-15c-review/)
- Gadget Pilipinas: baixa luz boa para o preço, mas com ruído quando está realmente escuro e detalhes às vezes moles — [Gadget Pilipinas](https://www.gadgetpilipinas.net/2025/09/redmi-15c-review/)
- Outras reviews: o modo Night combina múltiplos quadros e reduz bastante o ruído; o vídeo fica em 1080p/30fps e "noise tends to creep in when the lights go low" — [GadgetMatch](https://www.gadgetmatch.com/redmi-15c-review-specs-price/); [UNGEEK](https://www.ungeek.ph/2025/09/redmi-15c-review-geek-lifestyle/); [Adobotech](https://www.adobotech.net/2025/09/redmi-15c-review.html)

### Inferences
- Como o vídeo stock não tem modo noturno, um pipeline próprio (ganho + denoise temporal com compensação de movimento) é o espaço onde o projeto pode superar o app stock, desde que limitado a 720p/1080p e ≤30 fps.

### Gaps
- Nenhuma medição objetiva (DXOMARK, teste de lux) foi encontrada. Os vídeos do YouTube não puderam ser assistidos neste ambiente.
- Não foi possível saber quais variantes (4G ou 5G) cada review de blog testou. A Notebookcheck é a única que identifica explicitamente o 4G.

## 5. Banda de memória e throttling térmico (Helio G81 / Mali-G52)

### Takeaway
Não foram encontrados testes públicos de throttling sustentado específicos do G81-Ultra ou do Redmi 15C. A configuração térmica do firmware mostra que a GPU tem limites (zona `mtktsAP`) a partir de **85 °C** (níveis de 85, 90, 100 e 117 °C). O SoC em 12 nm com 2 núcleos A75 tende a esquentar pouco, mas a GPU de 2 núcleos é o gargalo do processamento contínuo.

### Cited Findings
- `configs/thermal_info_config.json` da árvore "dew": sensor "GPU", tipo GPU, zona `mtktsAP`, HotThreshold `[NaN, NaN, NaN, 85.0, 90.0, 100.0, 117.0]` — [árvore dew](https://github.com/plrine/android_device_xiaomi_dew)
- A árvore inclui `init.mi_thermald.rc` (o daemon térmico da Xiaomi controla a mitigação) e o `powerhint.json` ajusta o DVFS da GPU (`/sys/devices/platform/13040000.mali/dvfs_period`) — [árvore dew](https://github.com/plrine/android_device_xiaomi_dew)
- LPDDR4X 2×16 bits a 1800 MHz — [TioMovil](https://www.tiomovil.com/procesadores/mediatek/helio-g81-ultra/)
- O inventário do projeto registrou `thermalStatusAtExport: 0` (THERMAL_STATUS_NONE) no momento da exportação, uma leitura pontual que não equivale a um teste sustentado — inventário do projeto

### Inferences
- Pico teórico de RAM de cerca de 14,4 GB/s (cálculo meu, ver seção 1), banda real provavelmente na faixa de 8–10 GB/s (estimativa sem fonte).
- O `mi_thermald` costuma limitar com base na temperatura da carcaça, bem antes dos 85 °C de junção. Gravar vídeo + GPU + tela por 10–30 min deve gerar redução de clock. O projeto precisa instrumentar `PowerManager.getThermalHeadroom()` e `getCurrentThermalStatus()` em testes longos.

### Gaps
- Nenhum dado público de stress test (3DMark Wild Life Stress, CPU throttling) do G81-Ultra foi encontrado. A Notebookcheck pode ter esses dados, mas estava bloqueada.

## Comparação com o que o projeto mediu (concordâncias e discrepâncias)

### Takeaway
As medições do projeto **batem com as fontes externas** em SoC/plataforma, f/1.8, 28 mm, 1/2.76", binning de 12,5 MP, vídeo de até 1080p30, ausência de OIS/EIS e ausência de extensão Night. Os pontos novos que este levantamento traz são: (a) a unidade testada é quase certamente o **Samsung S5KJNS**; (b) o HAL anuncia **LEVEL_3** (mais do que o "FULL" que se costuma supor), mas limita a saída para terceiros a **2560×1920**; (c) o modo Night stock existe (ArcSoft), só que fechado.

### Cited Findings
- Concorda: ISO 50–16000, f/1.8, focal de 3,96 mm, sem OIS, Low Light Boost = false, extensões = [] — inventário do projeto, coerente com o f/1.8 e o "sem OIS" da [GSMArena](https://m.gsmarena.com/xiaomi_redmi_15c_4g-14005.php)
- Concorda: plataforma `mt6768` / Helio G81-Ultra / Mali-G52 MC2 — [árvore dew](https://github.com/plrine/android_device_xiaomi_dew); [GSMArena](https://m.gsmarena.com/xiaomi_redmi_15c_4g-14005.php)
- Giroscópio: o protocolo do projeto registra que o aparelho anunciou `TYPE_ROTATION_VECTOR` mas **não giroscópio** (`PROTOCOLO_DE_TESTES.md`). A árvore "dew", de uma ROM customizada, copia a permissão genérica `android.hardware.sensor.gyroscope.xml`, o que não prova que o hardware exista — [árvore dew device.mk](https://github.com/plrine/android_device_xiaomi_dew)

### Inferences
- Nas fontes, a medição do projeto sobre o giroscópio vale mais que a árvore customizada. Redmi da linha "C" costuma omitir o giroscópio (não verificado por fonte para o 15C).
- Correção sugerida para a documentação do projeto: chamar o nível de hardware de "LEVEL_3 anunciado (feature `level.full` também presente)", não só "FULL".

### Gaps
- A lista oficial de sensores da Xiaomi (acelerômetro, bússola, proximidade virtual, giroscópio sim ou não) para o 25078RA3EL não pôde ser lida porque mi.com e gsmarena.com estavam bloqueados.
