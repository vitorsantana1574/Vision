# Algoritmos de realce e redução de ruído para vídeo noturno em tempo real (Redmi 15C, Helio G81 / Mali-G52 MC2, 720p ~24 FPS, câmera na mão)

Contexto do aparelho (dados do próprio repositório, não de fonte externa): o inventário Camera2 sanitizado (`RESULTADOS/inventario_camera_sanitizado.json`) mostra Xiaomi modelo 25078RA3EL, hardware `mt6768`, Android 16 (SDK 36), câmera traseira id 0 com `hardwareLevel` 3 (LEVEL_3), capacidades que incluem RAW (3), ISO 50–16000, exposição até 400 ms, faixas AE de FPS incluindo `24-24`, `noiseReductionModes` [0..4] (inclui OFF, FAST, HIGH_QUALITY, MINIMAL, ZSL), estabilização óptica/vídeo ausente (`stabilizationModes` [0], `opticalStabilizationModes` [0]). O README registra que a 24 FPS automático a exposição já fica em ~41,7 ms (= 1/24 s) com ISO ~7025, ou seja, **o sensor já está no limite de tempo de exposição por quadro**; ganho adicional só vem de fusão temporal ou de ganho digital (que amplifica ruído).

Orçamento de computação de referência (usado nas inferências abaixo): 720p = 921.600 px; a 24 FPS são ~22,1 Mpx/s de luma (+50% de amostras de croma em YUV 4:2:0), ~41,7 ms por quadro no total para captura+processamento+codificação.

## 1. GPU-alvo: quanto cabe no Mali-G52 MC2

### Takeaway
O Mali-G52 MC2 do Helio G81 tem pico teórico de ~52–79 GFLOPS FP32 (~105–157 GFLOPS FP16) — ordens de grandeza abaixo das GPUs onde as redes de vídeo foram medidas. Isso basta para filtros clássicos de poucos taps por pixel e fluxo óptico grosseiro, mas não para redes de vídeo de denoise em 720p a 24 FPS.

### Cited Findings
- O Helio G81 usa GPU Arm Mali-G52 MC2 com frequência máxima de 820 MHz segundo a página da MediaTek (citado via resultado de busca; a página da MediaTek não pôde ser aberta diretamente); a Notebookcheck indica até 950 MHz — conflito de clock não resolvido — [MediaTek Helio G81](https://www.mediatek.com/products/smartphones/mediatek-helio-g81); [Notebookcheck Helio G81](https://www.notebookcheck.net/Mediatek-Helio-G81-Processor-Benchmarks-and-Specs.976930.0.html)
- Tabela da Arm: Mali-G52 faz 32/48 operações FP32 por clock por núcleo (2/3 "execution engines") e 64/96 operações FP16 por clock; o G52 dobrou as lanes por engine de 4 para 8 — [Arm documentation](https://documentation-service.arm.com/static/620e22c90ca305732a3a5dd0); [AnandTech, lançamento G52/G31](https://anandtech.com/show/12501)
- A Wikipedia lista 27,2 (2 EE) e 40,8 (3 EE) GFLOPS por núcleo a 850 MHz, consistente com 32/48 FLOPs/clock FP32 — [Wikipedia Mali](https://www.wikipedia.org/wiki/Mali-T) (obtido via resumo de busca)
- O desafio Mobile AI 2021 de denoise de imagem usou o Exynos 2100 com Mali-G78 MP14 (14 núcleos); as melhores soluções processavam imagens 480p (720×480) em ~40–80 ms — [Ignatov et al., MAI 2021 Denoising Report, arXiv 2105.08629](https://arxiv.org/abs/2105.08629)

### Inferences
- Cálculo próprio: 2 núcleos × 32–48 FLOPs/clock × 0,82 GHz ≈ 52–79 GFLOPS FP32; FP16 ≈ 2× isso. Não se sabe quantos execution engines a MediaTek configurou no MT6768 (2 ou 3) — por isso a faixa.
- Dividido por 24 FPS, o pico teórico é ~2–3 GFLOP FP32 (~4–6,5 GFLOP FP16) por quadro para TODO o pipeline. Eficiência real de shaders/delegates em Mali costuma ficar bem abaixo do pico (memória/banda é o gargalo típico em filtros de imagem); orçar ~20–40% do pico é prudente (estimativa, não medida).
- Se o Mali-G78 MP14 (7× mais núcleos, arquitetura Valhall mais nova) precisou de 40–80 ms para uma imagem 480p com as melhores redes de denoise do MAI 2021, uma rede equivalente no G52 MC2 em 720p (2,1× mais pixels) ficaria na casa de segundos por quadro — **não viável** para 24 FPS.
- Para filtros clássicos: um filtro 5×5 separável (10 taps) em luma 720p custa ~9 M leituras de textura por quadro — trivial. Um bilateral 5×5 não separável (25 taps + exp) ou NLM 7×7/3×3 (≈441 comparações) é de 2 a 40× mais caro; NLM completo é o limite superior provável.

### Gaps
- Não foi possível abrir as páginas da MediaTek, CPU-Monkey nem developer.arm.com (rede restrita) para confirmar clock, número de engines e banda de memória (LPDDR4X?) do MT6768.
- Nenhum benchmark publicado de TFLite GPU delegate ou NNAPI especificamente no Mali-G52 MC2 / Helio G81 em 720p foi encontrado. Medir no aparelho é obrigatório.

## 2. Denoisers espaciais clássicos em shader (YUV)

### Takeaway
Para o G52, a ordem prática é: (1) filtro guiado / box-filter em resolução reduzida e bilateral de poucos taps no luma, (2) denoise mais forte no croma (subamostrado, onde o ruído colorido de baixa frequência domina), (3) NLM/BM3D só em versões muito reduzidas ou não usar. Denoise espacial sozinho apaga textura; deve ser complemento da fusão temporal, não o principal.

### Cited Findings
- O filtro guiado é edge-aware, rápido e já usado em apps de imagem de celular; pode ser acelerado de O(N) para O(N/s²) calculando os coeficientes em resolução subamostrada por fator s, com ganho >10× "quase sem degradação visível" — [He & Sun, Fast Guided Filter, arXiv 1505.00996](https://arxiv.org/abs/1505.00996)
- HDRNet (grade bilateral + transformações afins locais previstas em baixa resolução e aplicadas por "slicing" em resolução cheia) processa imagens de alta resolução em milissegundos em smartphone e fornece viewfinder em tempo real a 1080p — [Gharbi et al., Deep Bilateral Learning, arXiv 1707.02880](https://arxiv.org/abs/1707.02880)
- Métodos clássicos por patches (BM3D, VBM4D) são eficazes para ruído estacionário moderado, mas "lutam" com ruído real de vídeo e não são úteis para denoise em tempo real — [Morris et al., PocketDVDNet, arXiv 2601.16780](https://arxiv.org/abs/2601.16780)
- Patch-based (BM3D, NLB) têm desempenho limitado a formas específicas de prior e custo alto — [Tassano et al., FastDVDnet, arXiv 1907.01361](https://arxiv.org/abs/1907.01361)

### Inferences
- Ranking sugerido para o G52 (custo por pixel crescente; qualidade/risco):
  1. **Box/Gauss separável no croma (U/V) em 1/2 resolução** — custo mínimo; remove manchas coloridas ("chroma blotches") que são o artefato mais feio em ISO alto. Risco: sangramento de cor em bordas finas.
  2. **Filtro guiado rápido (coeficientes em 1/2–1/4 de resolução, guia = luma)** — custo ~constante por pixel independente do raio; bom para croma guiado pelo luma e para luma com ε ajustado ao nível de ruído.
  3. **Bilateral 3×3/5×5 no luma com sigma_range proporcional ao desvio de ruído estimado** (noise-aware) — barato; risco de "efeito aquarela/plástico" se forte.
  4. **Encolhimento em pirâmide/wavelet (Haar/Laplaciana, 2–3 níveis) com limiar suave dependente do ruído** — custo moderado (algumas passadas de render-to-texture), bom controle por frequência; o próprio EMVD (seção 4) usa transformada tipo YUV+wavelet aprendida, o que sugere que esse domínio funciona bem.
  5. **NLM reduzido (janela de busca 5×5, patch 3×3)** — ~225 operações/pixel; talvez viável só em luma a 1/2 resolução; medir.
  6. **BM3D** — não viável em tempo real no G52 (busca de blocos + transformadas 3D).
- Separar luma e croma no YUV_420_888 é natural: o croma já vem em 1/4 de amostras, então denoise forte de croma é barato.

### Gaps
- Não encontrei medições publicadas de custo de bilateral/guiado/NLM em Mali-G52 especificamente; os números de taps acima são contagem própria.

## 3. Redução temporal de ruído (TNR) com movimento

### Takeaway
A técnica mais adequada é um **filtro recursivo (IIR) com compensação de movimento global + máscara de movimento local por pixel/tile e peso dependente do ruído**, no estilo do merge robusto do HDR+/Night Sight. Alinhamento por fluxo grosseiro (Lucas-Kanade piramidal/DIS em baixa resolução, ou homografia/translação global) é viável; fluxo denso por rede neural não é. Sem giroscópio físico, o movimento deve vir principalmente da imagem.

### Cited Findings
- Night Sight (Pixel) captura, alinha e funde 6–13 quadros; usa "motion metering" para escolher número de quadros e exposição minimizando ruído e borrão de movimento; funciona até ~0,3 lux; processamento < 2 s — [Liba et al., Handheld Mobile Photography in Very Low Light, arXiv 1910.11336](https://arxiv.org/abs/1910.11336)
- No Night Sight, o alinhamento é por tiles cujo tamanho cresce com o ruído (16, 32 ou 64 px; 64 px no escuro); depois tiles 16×16 são fundidos por média ponderada no domínio de frequência (herdado de Hasinoff et al. 2016), e um parâmetro de "força temporal" c troca denoise por robustez a movimento/erro de alinhamento (c→∞ equivale a média simples sem robustez, que gera ghosting) — [Liba et al., arXiv 1910.11336](https://arxiv.org/abs/1910.11336)
- Night Sight usa medições de taxa angular do giroscópio para melhorar a predição de movimento — [Liba et al., arXiv 1910.11336](https://arxiv.org/abs/1910.11336)
- Comparação de estimadores de magnitude de movimento em 256×192 com ruído alto (CPU Xeon, single-thread): Lucas-Kanade não iterativo 6,25 ms (MAE 0,89 px), LK iterativo 9,45 ms, LK piramidal 3 níveis 17,0 ms (MAE 0,81), "Bounded Flow" do Google 3,11 ms (MAE 0,62), FlowNet 451 ms; a medição só é válida onde o gradiente é alto relativo ao ruído (máscara baseada no modelo de ruído), e o resultado é reduzido a 16×12 com percentil 90 por célula — [Liba et al., arXiv 1910.11336](https://arxiv.org/abs/1910.11336)
- DIS (Dense Inverse Search) calcula fluxo óptico denso a 300–600 Hz em um único núcleo de CPU, ordens de magnitude mais rápido que métodos de acurácia similar (está no OpenCV) — [Kroeger et al., Fast Optical Flow using DIS, arXiv 1603.03590](https://arxiv.org/abs/1603.03590)
- EMVD faz a fusão temporal por combinação recursiva de todos os quadros passados (custo constante por quadro), seguida de denoise espacial e refinamento — [Maggioni et al., EMVD, arXiv 2103.05407](https://arxiv.org/abs/2103.05407)
- FastDVDnet evita etapa explícita de compensação de movimento (custosa) usando janela de 5 quadros em duas U-Nets — [Tassano et al., arXiv 1907.01361](https://arxiv.org/abs/1907.01361)
- Google publicou "Real-Time Video Denoising on Mobile Phones" (algoritmo de denoise de vídeo em tempo real em plataformas móveis) — [Google Research](https://research.google/pubs/real-time-video-denoising-on-mobile-phones) (apenas título/resumo via busca; página bloqueada na rede desta sessão)
- Video Boost (Pixel 8 Pro+) faz processamento em tempo real no aparelho (Live HDR+, estabilização, parte do denoise) e depois envia uma cópia para a nuvem onde rodam redução de grão, deblur, estabilização e correção de cor "muito pesados"; leva minutos a horas — [Google Store, Video Boost](https://store.google.com/magazine/video-boost/); [Google Blog, dicas Video Boost](https://blog.google/products/pixel/how-to-use-video-boost-pixel-8-pro/) (fontes de marketing do próprio Google)

### Inferences
- **Pipeline TNR recomendado para o G52 (ordem de prioridade):**
  1. Estimar movimento global (translação ou afim/homografia) em luma reduzido (ex.: 160×90 ou 320×180) por LK piramidal em poucos pontos ou correlação de fase; custo baixo; pode rodar em CPU em paralelo à GPU.
  2. Warp do acumulador (quadro filtrado anterior) para o quadro atual na GPU (amostragem bilinear — custo de 1 leitura de textura).
  3. Peso de mistura por pixel/tile: `alpha = f(|atual − acumulador_alinhado| / sigma_ruido(nível))` — se a diferença é compatível com ruído, misturar forte (alpha pequeno); se excede k·sigma, confiar no quadro atual (alpha→1). Isso é o análogo barato da "força temporal" c do Night Sight.
  4. Opcional: refinamento local com fluxo grosseiro (DIS ou LK em grade 16×16/32×32) para objetos que se movem diferentemente da câmera.
- **Matemática do IIR (derivação própria):** para `y_t = a·x_t + (1−a)·y_{t−1}` em região estática com ruído i.i.d., a variância em regime cai para a/(2−a) da original; equivale a média de N_eff = (2−a)/a quadros. a = 0,25 → N_eff = 7 (SNR ~2,6×); a = 0,5 → N_eff = 3 (SNR ~1,7×). A "memória" efetiva cresce com N_eff, então quanto mais forte o TNR, mais longo o rastro se a detecção de movimento falhar.
- **Sem giroscópio:** o Night Sight usa giroscópio só para *predizer* movimento; o alinhamento em si é por imagem. O `TYPE_ROTATION_VECTOR` virtual do Redmi 15C (fusão acelerômetro+magnetômetro, sem gyro) tende a ser lento/ruidoso; deve servir no máximo como pista de baixa confiança (o próprio projeto já registra isso em `docs/ARQUITETURA_VISION.md`).
- **Câmera andando + giro rápido:** com 41,7 ms de exposição cada quadro já tem borrão de movimento; TNR não remove borrão — apenas evita somar ruído. Em pan rápido o peso temporal deve cair quase a zero (fallback espacial).
- O que do HDR+/Night Sight traduz para tempo real no G52: alinhamento por tiles grosseiros, peso robusto dependente de ruído, e "motion metering" (decidir força temporal pela magnitude de movimento). O que NÃO traduz: merge em domínio de frequência de 13 quadros RAW por quadro de saída e qualquer etapa de nuvem do Video Boost.

### Gaps
- Não consegui o texto completo do paper Google "Real-Time Video Denoising on Mobile Phones" (Ehmann et al.) nem do HDR+ (Hasinoff et al. 2016, SIGGRAPH Asia), que não estão no arXiv; os detalhes HDR+ citados vêm do texto do Night Sight.
- Não há dados públicos sobre o TNR do ISP MediaTek do MT6768 (o que o modo `NOISE_REDUCTION_MODE_HIGH_QUALITY` do HAL faz em vídeo é desconhecido); recomenda-se A/B entre NR OFF/FAST/HIGH_QUALITY do HAL antes de empilhar TNR próprio, para não duplicar filtragem.
- Nada encontrado sobre TNR de ISPs Apple/Qualcomm com detalhes técnicos verificáveis (somente marketing); não incluído.
- Não encontrei benchmark de DIS/LK em GPU Mali.

## 4. Redes neurais leves para vídeo com pouca luz

### Takeaway
Nenhuma rede de **denoise de vídeo** publicada (FastDVDnet, BSVD, RViDeNet, PocketDVDNet) é viável em 720p/24 FPS no Mali-G52; EMVD é a mais próxima em custo mas exige RAW e treino próprio, e ainda assim excede o orçamento provável. Redes de **curva de brilho** (Zero-DCE++, SCI) são baratas o suficiente, mas só ajustam brilho — amplificam ruído e não denoisam.

### Cited Findings
- **EMVD**: 5,38 GFLOPs por quadro 1080p RAW (sensor IMX385, dataset CRVD), contra 1965,04 GFLOPs da RViDeNet; supera o estado da arte quando a complexidade é < 100 GFLOPs; autores afirmam que permite denoise em tempo real "em SoC comercial de dispositivos móveis" — [Maggioni et al., EMVD, CVPR 2021, arXiv 2103.05407](https://arxiv.org/abs/2103.05407)
- **RViDeNet**: rede de denoise de vídeo RAW (Bayer empacotado RGBG), dataset CRVD com ISO 1600–25600 — [Yue et al., arXiv 2003.14013](https://arxiv.org/abs/2003.14013); custo 1965 GFLOPs — [EMVD, arXiv 2103.05407](https://arxiv.org/abs/2103.05407)
- **FastDVDnet**: 2.482.336 parâmetros; 0,024 s por quadro 480p em NVIDIA RTX 4090 — [Morris et al., PocketDVDNet, arXiv 2601.16780](https://arxiv.org/abs/2601.16780); janela de 5 quadros com duas U-Nets, custo por saída ≈ 4× uma U-Net — [Qi et al., BSVD, arXiv 2207.06937](https://arxiv.org/abs/2207.06937)
- **BSVD**: streaming bidirecional com buffers, memória constante; BSVD-64 leva 33,7 ms por quadro 960×540 (GPU RTX 3090); BSVD-32 reduz >50% do tempo vs FastDVDnet — [Qi et al., arXiv 2207.06937](https://arxiv.org/abs/2207.06937)
- **PocketDVDNet** (2026): FastDVDnet podada/destilada para 648.096 parâmetros (−74%), 30% mais rápida que FastDVDnet e com PSNR maior em ruído realista; "tempo real" medido em RTX 4090 — [Morris et al., arXiv 2601.16780](https://arxiv.org/abs/2601.16780)
- **Zero-DCE / Zero-DCE++**: estimam curvas de brilho por pixel sem dados pareados; Zero-DCE 79 K parâmetros; Zero-DCE++ 10 K parâmetros e 0,115 GFLOPs (1200×900), 1000 FPS em GPU 2080Ti / 11 FPS em CPU; os mapas de parâmetros de curva podem ser estimados em baixa resolução e redimensionados — [Li et al., arXiv 2103.00860](https://arxiv.org/abs/2103.00860)
- **SCI**: 0,0003 M parâmetros, 0,0619 GFLOPs, 0,0017 s (TITAN X); Zero-DCE na mesma tabela: 0,0789 M, 5,21 GFLOPs; RetinexNet 136 GFLOPs; KinD 29 GFLOPs — [Ma et al., SCI, CVPR 2022, arXiv 2204.10137](https://arxiv.org/abs/2204.10137)
- No MAI 2021, os modelos eram submetidos como TFLite e avaliados com delegates (NNAPI, TFLite GPU, Eden etc.); uma solução de VSR não foi parseada corretamente pelo delegate TFLite GPU — [Ignatov et al., arXiv 2105.08629](https://arxiv.org/abs/2105.08629); [Ignatov et al., Real-Time VSR MAI 2021, arXiv 2105.08826](https://arxiv.org/abs/2105.08826)
- No MAI 2021 de VSR, soluções chegaram a HD a até 80 FPS — mas em Snapdragon 865 / Adreno 650 — [arXiv 2105.08826](https://arxiv.org/abs/2105.08826)

### Inferences
- Escalonando EMVD para 720p (0,44× os pixels de 1080p): ~2,4 GFLOPs/quadro → ~57 GFLOPS sustentados a 24 FPS, próximo ou acima do pico FP32 do G52 MC2 e muito acima do sustentado realista. **Classificação: não viável em 24 FPS a 720p; talvez viável a ~360p ou só no preview, com FP16 e implementação manual — exige medição.** Além disso, EMVD foi treinado em RAW de sensor específico; usar em YUV do ISP exige re-treino e o projeto não tem pares limpos/ruidosos.
- FastDVDnet / BSVD / PocketDVDNet: medidas em GPUs desktop de centenas de TFLOPS; mesmo 24–34 ms lá implicam segundos por quadro no G52. **Não viáveis.** RViDeNet: **não viável** (≈2 TFLOP/quadro).
- Zero-DCE++ e SCI: custo cabe (SCI ~0,06 GFLOP; Zero-DCE++ ~0,1 GFLOP, ainda menor se a curva for estimada em baixa resolução). Porém são **apenas mapeamento de brilho**, equivalentes a uma curva de tom adaptativa aprendida; não reduzem ruído e, ao clarear sombras, amplificam o ruído delas. Benefício sobre uma curva clássica noise-aware é incerto; risco de instabilidade temporal (flicker) por serem de quadro único.
- NPU: o Helio G81 não é anunciado com APU dedicada forte (não verificado); qualquer coisa que dependa de NPU flagship deve ser marcada como **não viável**. NNAPI está obsoleto nas versões recentes do Android (conhecimento geral, não verificado nesta pesquisa) — preferir TFLite/LiteRT GPU delegate ou shaders próprios.
- **Abordagens generativas** (difusão, GAN, super-resolução "alucinante", e o processamento em nuvem do Video Boost com "deblur") são **inaceitáveis** para captura fiel: inventam textura/detalhe. Mesmo redes discriminativas de denoise (CNN) podem "pintar" textura plausível em ISO muito alto; por isso, no Vision, preferir filtros clássicos com comportamento previsível e auditável.

### Gaps
- EMVD não divulga no texto principal o SoC, FPS e resolução da demonstração "em tempo real em SoC móvel" (pode estar no material suplementar, não acessado).
- Nenhuma medição pública de Zero-DCE++/SCI em Mali-G52 com TFLite GPU delegate foi encontrada.
- Não verifiquei se o MT6768 expõe APU/NeuroPilot utilizável.

## 5. Tom (shadow lifting), brilho e cor sem amplificar ruído

### Takeaway
O realce deve ser aplicado **depois** do denoise (especialmente do temporal), com curva monotônica limitada e ganho dependente do ruído; o Night Sight deliberadamente mantém aparência de noite (contraste maior, sombras esmagadas para preto) em vez de "transformar em dia".

### Cited Findings
- No Night Sight, o tone mapping é inspirado em pintura ilusionista: aumenta contraste, esmaga sombras para preto e cerca a cena de escuridão, para não parecer foto diurna; o AWB é aprendido para cores corretas em pouca luz — [Liba et al., arXiv 1910.11336](https://arxiv.org/abs/1910.11336)
- Night Sight funde quadros em espaço linear (antes do tone mapping), o que permite modelar a variância de ruído por pixel — [Liba et al., arXiv 1910.11336](https://arxiv.org/abs/1910.11336)
- Zero-DCE formula realce como curva por pixel monotônica e diferenciável, respeitando o intervalo de valores — [Li et al., arXiv 2001.06826](https://arxiv.org/abs/2001.06826)
- HDRNet: coeficientes afins locais em grade bilateral de baixa resolução aplicados em resolução cheia, tempo real 1080p em smartphone — [Gharbi et al., arXiv 1707.02880](https://arxiv.org/abs/1707.02880)

### Inferences
- Ordem recomendada no YUV: (1) subtrair/clipar nível de preto (o YUV do ISP já vem com black level aplicado; usar um "pedestal" pequeno estimado pelo histograma dos 0,5–1% mais escuros para não levantar o véu de ruído); (2) TNR; (3) denoise espacial (croma forte, luma leve); (4) curva de tom global monotônica (gama/log ou curva tipo Zero-DCE paramétrica com poucos coeficientes) com ganho máximo limitado; (5) contraste local leve (CLAHE com clip baixo ou base/detalhe via filtro guiado) — com o detalhe atenuado onde a variância local ≈ variância de ruído; (6) saturação controlada (saturar croma ruidoso realça manchas).
- "Noise-aware gain": limitar o ganho local onde o SNR estimado é baixo (ex.: gain_max decrescente com sigma_ruido/sinal). CLAHE e Retinex/LIME sem esse limite amplificam ruído nas sombras — é o modo de falha clássico.
- Estabilidade temporal: estatísticas para curvas (histograma, ponto preto, ganho) devem ser suavizadas no tempo (EMA) para evitar "pulsação" de brilho.
- Exposure fusion de um quadro (gerar exposições sintéticas e fundir) custa várias pirâmides Laplacianas por quadro; viável em resolução reduzida, mas o benefício vs curva global+guiado é incerto.

### Gaps
- Não busquei fontes primárias para CLAHE, LIME (Guo et al. 2017) e exposure fusion (Mertens et al. 2007); citações e custos para esses métodos ficam por verificar.

## 6. Métricas sem referência para testes A/B

### Takeaway
Para A/B sem ground truth, as medidas mais confiáveis e baratas são: desvio de ruído estimado em regiões planas, energia de diferença temporal em regiões estáticas (flicker/ruído residual), e detectores de ghosting por diferença após alinhamento; NIQE/BRISQUE são complementares e pouco confiáveis em vídeo noturno.

### Cited Findings
- Night Sight usa um modelo de ruído para mascarar regiões onde o gradiente é alto relativo ao ruído, só ali confiando em medições de movimento — ideia reutilizável para separar textura de ruído em métricas — [Liba et al., arXiv 1910.11336](https://arxiv.org/abs/1910.11336)
- Modelo de ruído shot+read: variância ≈ σ_s·y + σ_r² (dependente do sinal y), parâmetros calibráveis por ISO — [Yue et al., RViDeNet, arXiv 2003.14013](https://arxiv.org/abs/2003.14013); BSVD usa pares (a, b) de shot/read noise por ISO — [Qi et al., arXiv 2207.06937](https://arxiv.org/abs/2207.06937)

### Inferences
- Métricas propostas (todas computáveis no aparelho, sem salvar quadros): (a) σ de ruído por MAD do Laplaciano em blocos de menor gradiente, por faixa de brilho (curva ruído×nível); (b) "temporal noise" = mediana de |y_t − warp(y_{t−1})| em pixels com movimento baixo; (c) taxa de pixels onde o peso temporal caiu (proxy de risco de ghosting/ruído reaparecendo); (d) nitidez por energia de gradiente em regiões de alto SNR (para detectar perda de detalhe); (e) latência p50/p95 e FPS real.
- Um teste de ghosting útil: cena com objeto escuro passando diante de luz; inspecionar rastros nos quadros seguintes.

### Gaps
- Não obtive fontes primárias de NIQE (Mittal et al. 2013) e BRISQUE (Mittal et al. 2012) nem de métricas de flicker temporal; não verificados nesta sessão.

## 7. Limites físicos: ruído de fóton e ganho por média temporal

### Takeaway
Média de N quadros com ruído independente melhora o SNR no máximo √N; com câmera andando, o N efetivo é limitado pela confiabilidade do alinhamento, então ganhos realistas em vídeo são ~1,5–2,5× em SNR (≈ 3,5–8 dB) em áreas estáticas, e ~1× em áreas com movimento.

### Cited Findings
- Os limites físicos em pouca luz são ruído de leitura e ruído de fóton (shot noise); celulares têm sensores pequenos, aberturas pequenas e não podem ser resfriados — [Liba et al., arXiv 1910.11336](https://arxiv.org/abs/1910.11336)
- Night Sight usa até 13 quadros e exposições de até ~1/3 s por quadro em foto (tripé/estático), ajustando por movimento detectado — [Liba et al., arXiv 1910.11336](https://arxiv.org/abs/1910.11336)
- Video Boost/Night Sight Video do Google depende de processamento em nuvem para a fusão pesada — [Google Store, Night Sight Video](https://store.google.com/intl/en/ideas/articles/night-sight-video/)

### Inferences
- Shot noise: desvio ∝ √(fótons); a única forma de melhorar fielmente o SNR é integrar mais luz (exposição maior ou mais quadros). A 24 FPS o sensor já está em 41,7 ms/quadro (dados do projeto), então o resto é fusão temporal.
- √N: N=2 → 1,41× (3 dB); N=4 → 2× (6 dB); N=8 → 2,83× (9 dB); N=16 → 4× (12 dB). O IIR com a=0,25 dá N_eff≈7 (≈8,5 dB) em regiões estáticas e bem alinhadas.
- Com movimento: pixels com desalinhamento/oclusão devem ter N_eff→1; logo a imagem final terá ruído espacialmente variável (mais ruído em quem se move). Isso é honesto e preferível a borrar/inventar.
- Aumentar ISO digitalmente depois não ajuda SNR; clarear com curva apenas torna visível o ruído existente.

### Gaps
- Sem medição do ruído real do Redmi 15C por ISO (σ_s, σ_r); recomenda-se calibrar com cartão cinza/cena estática para alimentar os pesos noise-aware.

## 8. Ranking final de viabilidade (síntese para o Mali-G52 MC2, 720p/24 FPS)

### Takeaway
Viáveis: TNR recursivo com alinhamento global e máscara de movimento noise-aware + denoise de croma + filtro guiado/bilateral leve no luma + curva de tom monotônica limitada. Duvidoso/medir: NLM reduzido, wavelet multinível, EMVD em resolução reduzida, Zero-DCE++/SCI. Inviável: FastDVDnet, BSVD, RViDeNet, PocketDVDNet, BM3D/VBM4D, qualquer modelo generativo ou que exija NPU flagship/nuvem.

### Cited Findings
- Custos de referência: SCI 0,06 GFLOPs; Zero-DCE++ 0,115 GFLOPs; Zero-DCE 5,2 GFLOPs; EMVD 5,38 GFLOPs @1080p; RViDeNet 1965 GFLOPs; FastDVDnet 2,48 M params, 24 ms @480p em RTX 4090; BSVD-64 33,7 ms @960×540 em RTX 3090 — [SCI](https://arxiv.org/abs/2204.10137); [Zero-DCE++](https://arxiv.org/abs/2103.00860); [EMVD](https://arxiv.org/abs/2103.05407); [PocketDVDNet](https://arxiv.org/abs/2601.16780); [BSVD](https://arxiv.org/abs/2207.06937)
- Estimadores de movimento leves: Bounded Flow 3,1 ms, LK 6–17 ms em 256×192 (CPU desktop single-thread); DIS 300–600 Hz em CPU — [Night Sight](https://arxiv.org/abs/1910.11336); [DIS](https://arxiv.org/abs/1603.03590)

### Inferences
| Pos. | Técnica | Viabilidade G52 720p/24 | Ganho esperado | Riscos principais |
|---|---|---|---|---|
| 1 | TNR IIR + alinhamento global (LK/fase em baixa res.) + peso por |diferença|/σ | Alta | Maior (até ~2–2,8× SNR estático) | Ghosting/rastros, "smear" em pan, ruído voltando em movimento |
| 2 | Denoise de croma (guiado pelo luma, 1/2 res.) | Alta | Grande perceptual | Sangramento de cor |
| 3 | Curva de tom monotônica com ganho limitado + ponto preto suavizado no tempo | Alta | Visibilidade | Amplificar ruído, flicker de brilho |
| 4 | Bilateral/guiado leve no luma, noise-aware | Alta | Moderado | Aspecto plástico, perda de textura |
| 5 | Fluxo local grosseiro (DIS/LK em grade) para objetos móveis | Média (medir) | Menos ghosting | Erros de fluxo em ruído alto → artefatos |
| 6 | Wavelet/pirâmide com limiar suave | Média (medir) | Moderado | Halos, blocos |
| 7 | NLM reduzido | Baixa–média | Moderado | Custo, borrão |
| 8 | Zero-DCE++/SCI (só brilho) | Média | Pequeno vs curva clássica | Amplifica ruído, flicker; não denoisa |
| 9 | EMVD (RAW, re-treino) | Baixa (talvez em 360p) | Alto em tese | Exige RAW streaming, treino, dados |
| — | FastDVDnet, BSVD, PocketDVDNet, RViDeNet, BM3D/VBM4D | Inviável | — | — |
| — | Generativos / nuvem (difusão, GAN, Video Boost) | Inaceitável (inventa detalhe) | — | Alucinação |

### Gaps
- Todos os custos "viáveis" acima são estimativas por contagem de operações; nenhuma foi medida no Redmi 15C. Pontos a medir primeiro: tempo GPU por passada (render-to-texture 720p) no Mali-G52, banda de memória, sobrecarga de cópia YUV `ImageReader`→textura (ou `SurfaceTexture`/`HardwareBuffer` zero-copy), e estrangulamento térmico em 5 min.
- Fontes não acessíveis nesta sessão: mediatek.com, cpu-monkey.com, research.google, developer.arm.com (via busca só), páginas do HDR+ 2016.
