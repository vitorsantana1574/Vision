## Teste de iluminação auxiliar ESC01 e ESC02 | 06/12/2026

Dois novos MP4 foram examinados sem armazenar mídia no repositório público: ESC01 (`175724`, câmera no escuro sem luz adicional) e ESC02 (`175725`, iluminação adicional variável). Em **24 FPS, ISO mediano 7025 e exposição mediana 41,668 ms nos dois**, a luminância média amostrada passou de **3,754/255** para **22,098/255**, com redução dos pixels abaixo de nível 10 de **98,633%** para **35,600%**. Em ESC02 objetos e texturas ficaram identificáveis em parte do vídeo. **Não é medida de lux nem melhoria de software:** luz e enquadramentos variaram, e o Vision Lab ainda não processa noite.

**Integridade:** 582 quadros/24,298 s e 700 quadros/29,230 s; MP4 720p H.264 íntegros, 23,953 e 23,948 FPS, sem grandes lacunas de timestamp. O AF focado foi reportado em 27/118 e 78/142 amostras, respectivamente; não equivale a precisão visual medida.

O teste sustenta duas frentes: (1) realce/denoise de sinais fracos, sensível ao movimento e validado com vídeo original/processado; (2) iluminação ativa e eventual sensor IR externo para ausência de luz visível. O sensor traseiro Redmi 15C **não está validado como câmera IR noturna**. Não é possível estimar a quantidade mínima de luz necessária a partir de ESC01/ESC02, porque iluminação e perspectiva variaram.

- [**Relatório ESC01/ESC02 com ressalvas, movimentos e decisão técnica**](RODADA_2026-12-06/RELATORIO_ESC01_ESC02_LUZ_AUXILIAR.md)
- [**260 leituras Camera2 sanitizadas**](RODADA_2026-12-06/ESC01_ESC02_camera2_amostras.csv)
- [**1.035 leituras de movimento sanitizadas**](RODADA_2026-12-06/ESC01_ESC02_movimento_amostras.csv)
- [**55 métricas de luminosidade por segundo**](RODADA_2026-12-06/ESC01_ESC02_luminancia_por_segundo.csv)
- [**Estado do protocolo de ensaios**](STATUS_TESTES.md)

**Privacidade:** zero vídeos, fotos, frames, áudio, miniaturas ou dados de localização publicados no GitHub.

## Teste de escuridão extrema sob tecido | 06/12/2026

O novo conjunto `175718`, `175719`, `175722` e `175723` foi analisado. O arquivo **175723** contém a condição-limite: no intervalo aproximado de **5–6,5 s**, a luminância média foi apenas **~5/255** e **98–99% dos pixels estavam abaixo de Y=10**. A expansão matemática de brilho amplificou predominantemente ruído/manchas sem revelar objetos identificáveis de modo confiável. **Não é viável prometer visão real em ausência de fótons chegando ao sensor**; luz ativa ou câmera IR compatível é indispensável para escuridão total.

**Correção importante:** os vídeos 175718 e 175719 foram filmados em modo `Automático`, embora os campos de ISO e exposição manual estivessem preenchidos. Os perfis manuais B07/B09 continuam pendentes como tal. 175722 e 175723 são MP4 HEVC 1080p identificados como Xiaomi, sem telemetria Camera2 do Vision Lab para os dois.

- [**Relatório integral, medidas de vídeo e estudo do trecho sob a camisa**](RODADA_2026-12-06/TESTE_ESCURIDAO_CAMISA.md)
- [**Tabela de vídeos com as novas quatro entradas**](videos_medicoes.csv)
- [**Estado corrigido da matriz de testes**](STATUS_TESTES.md)

**Privacidade:** nenhuma mídia, quadro, áudio ou miniatura foi enviado ao GitHub. Somente análise textual e medidas derivadas foram salvas.

## Atualização Vision Lab 0.5 | 06/12/2026

A nova rodada de vídeos confirmados pelo diagnóstico 0.5.0 foi adicionada ao histórico: **A03 (20 FPS, 175713)**, **D03 (24 FPS, 175714)** e **D04 (30 FPS, 175715)**. Os três MP4 decodificaram inteiramente: **2.641 quadros**. 20 e 24 FPS utilizaram ISO mediano **7025** e exposição **41,668 ms**; 30 FPS utilizou ISO mediano **8200** e **33,299 ms**. A filmagem a 30 FPS apresentou giros mais fortes e regiões mais escuras, impedindo ranking direto de qualidade apenas por brilho.

**Novo diagnóstico validado:** o aparelho, apesar de não anunciar giroscópio, registrou **1.031 passos de rotação por sensor virtual** e 1.042 amostras do acelerômetro. Também foram preservadas 534 amostras Camera2 com foco, exposição e FPS. **Nenhum arquivo de mídia foi enviado ao GitHub.**

- [**Relatório integral desta rodada**](RODADA_2026-12-06/RELATORIO_LAB_0_5.md)
- [**534 amostras Camera2 com tempos relativos**](RODADA_2026-12-06/camera2_amostras_relativas.csv)
- [**2.073 amostras de movimento com tempos relativos**](RODADA_2026-12-06/movimento_amostras_relativas.csv)
- [**Tabela de resultados por vídeo**](videos_medicoes.csv)
- [**Progresso dos ensaios e próximos testes**](STATUS_TESTES.md)

**Decisão:** manter 24 FPS como **candidato de baseline** para vídeo noturno em movimento; 20 FPS não aumentou tempo de exposição diante dos 24 FPS, e 30 FPS é a alternativa quando se exige mais fluidez/menor borrão. Não declarar vencedor sem comparação controlada de objetos texturizados em movimento. O Vision Lab 0.5 ainda não tem processamento noturno próprio.

## Atualização: comparação Lab 0.4 (segunda rodada de 24/11/2026)

O usuário realizou A01 (30 FPS, 167264), A02 (24 FPS, 167265), A04 (15 FPS, 167266), mais um vídeo extra muito escuro a 30 FPS (167268) e uma cópia de JPEG (167267). O JSON confirmou **Lab 0.4.0** no Redmi 15C.

**Fato medido:** 24 FPS e 15 FPS tiveram **ISO mediana 7025, exposição mediana 41,668 ms**; 30 FPS teve ISO mediana 8200, exposição 33,299 ms. Logo, 24 FPS é uma hipótese melhor de equilíbrio entre luminosidade e fluidez do que 15 FPS **nesta captura automática**, sem prova definitiva de qualidade visual superior devido a cenas e movimentos variáveis.

Em A04, **20/81 amostras de AF** indicaram que o foco passivo não foi encontrado, contra **2/120 em A02**. O quarto vídeo a 30 FPS também teve estados AF inconsistentes (24/128), mostrando que o problema pode estar ligado ao enquadramento e baixa iluminação e **não apenas ao FPS**.

O sensor **não anuncia giroscópio**, mas oferece acelerômetro e vetor de rotação. **Lab 0.5** foi preparado para tentar medir deslocamentos angulares relativos; esse recurso ainda precisa de validação em aparelho. Nenhuma mídia foi enviada ao GitHub.

- [**RELATÓRIO DETALHADO COMPARATIVO LAB 0.4**](RODADA_2026-11-24/RELATORIO_COMPARACAO_FPS_LAB04.md)
- [**488 amostras Camera2 sanitizadas e temporizadas relativamente**](RODADA_2026-11-24/amostras_fps_0_4_sanitizadas.csv)
- [**Atualização do progresso dos testes A01, A02 e A04**](STATUS_TESTES.md)
- [**Tabela dos vídeos com valores reais de FPS/ISO/exposição**](videos_medicoes.csv)

## Nova rodada: 24/11/2026

Foram analisados três vídeos adicionais (P07–P09, todos automáticos a ~29,95 FPS, 720p/H.264) e uma cópia JPEG (FOTO-P04). Os três MP4 são íntegros, sem lacunas evidentes de timestamp, mas contêm regiões muito escuras; todas as amostras estáveis de vídeo ficaram próximas de ISO 8200 e exposição de 33,3 ms. O arquivo JPEG recebido é muito comprimido em relação ao original indicado no diagnóstico; suas métricas devem ser interpretadas como **cópia compartilhada**, não como qualidade original do sensor.

Os números foram adicionados em [videos_medicoes.csv](videos_medicoes.csv) e [fotos_medicoes.csv](fotos_medicoes.csv), e as 456 novas amostras foram guardadas somente como **dados de sensor relativos** em [RODADA_2026-11-24/amostras_sensor_relativas.csv](RODADA_2026-11-24/amostras_sensor_relativas.csv).

**[Ler análise detalhada com ressalvas, comparação visual e plano de diagnóstico](RODADA_2026-11-24/RELATORIO.md).**

O APK utilizado nesta rodada não confirma as informações de versão/metadados de sessão esperadas no Lab 0.3. A versão 0.4 do laboratório incluirá versão explícita, estados AE/AF, distância de foco e leitura dos sensores de movimento quando disponíveis; seu funcionamento precisa ser comprovado no telefone.

# Vision: registro permanente de ensaios de câmera (Redmi 15C)

**Atualizado em 23/11/2026.** Projeto pessoal Vision; foco em **vídeo noturno segurando o celular em movimento**. Informações derivadas dos arquivos enviados na conversa e de inspeção instrumental (ffprobe/OpenCV e JSON Camera2).

> **Privacidade:** repositório GitHub **público**. Este histórico não contém imagens, vídeos, áudio, localização, fingerprint completo do Android, tempos absolutos das capturas nem dados biométricos. Conservar somente medições e observações técnicas públicas. Os arquivos originais não estão armazenados no GitHub.

## Fonte de verdade para o desenvolvimento

- [Métricas por vídeo: 7 arquivos](videos_medicoes.csv)
- [Métricas por fotografia: 4 arquivos](fotos_medicoes.csv)
- [877 amostras de câmera, com tempos relativos e sem identificadores pessoais](amostras_camera_sanitizadas.csv)
- [Inventário Camera2 e codecs sem fingerprint nem dados de sessão](inventario_camera_sanitizado.json)
- [Plano dos próximos testes em movimento](../PROTOCOLO_DE_TESTES.md)
- [Estado das rodadas](STATUS_TESTES.md)

### Interpretação correta das medições

**FPS de MP4** calculado por `ffprobe` (número de quadros e duração do stream). **ISO, exposição e FPS do sensor** extraídos das amostras de `captureSamples` entre eventos `video_started` e `video_saved`; normalmente são amostrados a cada ~5 quadros, e podem conter alguns quadros de transição entre condições. **Brilho em cinza** e **variância do Laplaciano** foram medidos em quadros amostrados e reduzidos a 256×144, usando a mediana por vídeo. Estes dois últimos valores **não medem qualidade ótica absoluta, nem autorizam ranking entre cenas ou movimentos diferentes**. A unidade de brilho é nível de cinza de 0 a 255, não lux.

## Vídeos já examinados

| Código | MP4 recebido | Modo | FPS pedido/real | ISO mediana | Exposição mediana | Duração | Quadros |
|---|---|---|---|---:|---:|---:|---:|
| P00 | 165894.mp4 | Auto | 30 / 29,95 | 8.200 | 33,299 ms | 10,184 s | 305 |
| P01 | 165899.mp4 | Auto | 30 / 29,95 | 8.200 | 33,299 ms | 10,851 s | 325 |
| P02 | 165900.mp4 | Auto | 15 / 15,018 | 7.025 | 41,668 ms | 12,652 s | 190 |
| P03 | 165901.mp4 | Auto | 10 / 10,011 | 7.025 | 41,668 ms | 11,887 s | 119 |
| P04 | 165902.mp4 | Manual | 15 / 15,018 | 3.200 | 66,000 ms | 11,986 s | 180 |
| P05 | 165903.mp4 | Manual | 15 / 15,018 | 6.400 | 66,000 ms | 10,588 s | 159 |
| P06 | 165904.mp4 | Manual com movimento | 15 / 15,018 | 6.400 | 66,000 ms | 11,653 s | 175 |

Todos os sete MP4 são **1280×720, H.264/AVC, sem áudio**, aproximadamente 6 Mbps. Em todos os arquivos a codificação foi aproximadamente compatível com o FPS solicitado, sem comprovação de ausência total de quadros duplicados.

**P00:** primeira execução do Lab: quatro eventos de foto salva, um vídeo salvo, erro inicial de combinação de stream JPEG 2560×1920 (HAL -38) e falha `ConcurrentModificationException` na primeira tentativa de exportação. O usuário conseguiu fornecer arquivos de diagnóstico; não declarar esta execução completamente livre de falhas.

**P01:** referência automática 30 FPS. Nas amostras mais escuras o sensor se aproximou de ISO 8200 e 33,3 ms por quadro.

**P02:** automático 15 FPS. Mediana de exposição real de 41,7 ms, **não** 66 ms, apesar do intervalo disponível para o FPS.

**P03:** automático 10 FPS. Mediana de exposição continuou em 41,7 ms (com máximo amostrado 66,659 ms), portanto reduzir FPS por si só não garantiu mais luz que P02 na mediana.

**P04:** manual 15 FPS, ISO mediano 3200 e 66 ms. Há algumas amostras transitórias com ISO maior; priorizar a mediana por gravação.

**P05:** manual 15 FPS, ISO mediano 6400, 66 ms; ruído e textura continuam dependentes da cena.

**P06:** ensaio extra com movimento do celular, manual 15 FPS, ISO 6400, 66 ms. Contornos identificáveis em parte do percurso, mas **borrão perceptível em deslocamentos e giros**, com perda severa de informação nas partes quase pretas. Não basta clarear o vídeo; preservar textura em movimento é prioridade.

**Comparabilidade:** a iluminação e o enquadramento não foram perfeitamente constantes. Não existe ainda vencedor definitivo em qualidade noturna. Evitar declarar que P02 é melhor que P01 usando apenas brilho médio ou nitidez matemática entre cenas diferentes.

## Quatro fotografias recebidas

| Arquivo | Dimensões | Brilho médio aproximado (0–255) | Observação |
|---|---|---:|---|
| 165889.jpg | 1152×1536 | 29,41 | objetos pouco visíveis; ruído |
| 165890.jpg | 1152×1536 | 32,72 | baixo contraste e granulação |
| 165891.jpg | 1152×1536 | 6,39 | quase preto; pouco sinal |
| 165892.jpg | 1152×1536 | 70,31 | mais claro; ruído ainda evidente |

As cópias examinadas não contêm EXIF útil para atribuir ISO/exposição a cada foto. Não inferir parâmetros individuais sem metadados originais. Não há fotos armazenadas neste repositório.

## Aparelho e capacidades confirmadas pelo JSON

- Modelo **Redmi 15C / 25078RA3EL**, HyperOS 3.0.307.0, Android 16.
- Câmera traseira selecionada: Camera2 ID `0`, `hardwareLevel=3` (**LEVEL_3**), matriz anunciada 4080×3072, sensor físico 5,22×3,93 mm, abertura anunciada f/1.8.
- ISO anunciado: **50–16000**; exposição anunciada: **0,1–400 ms**. Isso não implica vídeo a 400 ms com FPS elevado.
- Intervalos AE FPS da traseira: **10–10, 15–15, 15–20, 20–20, 24–24, 5–30, 15–30, 30–30**.
- Sem Low Light Boost AE declarado (`false`), sem extensão Night anunciada; modos de estabilização padrão somente `0` (desligado), OIS somente `0`. **Não pressupor estabilização real pela API pública**.
- Codificadores de hardware MediaTek para AVC/H.264 e HEVC/H.265 anunciam suporte a 720p e 1080p em 15/30 FPS. **Gravação real 1080p e HEVC ainda pendentes**.
- OpenGL ES 3.2 anunciado; possibilidade de processamento na GPU, não comprovação de desempenho em vídeo.
- Estado térmico `0` no instante da exportação: não comprova gravação longa livre de aquecimento.

O inventário vinculado contém a lista completa de recursos publicamente reportáveis pela API Camera2 e os nomes das chaves de controles MediaTek. A existência de uma chave não certifica seu funcionamento.

## Status de defeitos

| ID | Problema | Estado |
|---|---|---|
| BUG-01 | Criação de saída JPEG 2560×1920 junto com prévia falhou no Lab inicial | Mitigação implementada: reduzir JPEG; teste real posterior gerou streams 1920×1440 |
| BUG-02 | `ConcurrentModificationException` ao exportar diagnóstico no primeiro Lab | Correção no código (snapshot protegido); relatório de segunda bateria recebido sem evento de erro |
| BUG-03 | Falta de configuração 20/24 FPS para comparar vídeo em movimento | Implementada no Lab 0.3; execução física ainda pendente |
| GAP-01 | Não há processamento noturno próprio (denoise temporal, clareamento local, IA) | Não implementado; dependerá dos testes |
| GAP-02 | Sem estabilização própria e sem áudio | Intencional no Lab de diagnóstico; planejar para aplicativo final |
| GAP-03 | Sem ensaio longo, térmico, foco dinâmico ou 1080p/HEVC real | Pendente |

## Regra para o futuro

**Cada teste novo deve entrar no GitHub antes de os MP4/fotos originais serem descartados.** Atualizar:
1. Uma linha em `videos_medicoes.csv` ou `fotos_medicoes.csv` com parâmetros pedidos, medidos, duração e resultados.
2. As amostras de sensor pertinentes em `amostras_camera_sanitizadas.csv` (ou arquivo separado por rodada), sempre convertendo timestamp absoluto para deslocamento relativo.
3. `STATUS_TESTES.md`, incluindo sucesso/falha, observações, comparações e lacunas.
4. Este relatório com decisões técnicas, limitações e justificativas para mudar o Vision.

Os resultados preservam diagnóstico, **não substituem o vídeo original** se quisermos reprocessar frames por algoritmos futuros. O próximo conjunto está especificado em `PROTOCOLO_DE_TESTES.md`.

## Política de privacidade e exclusão

Sem mídia privada no GitHub público. Não registrar locais exatos, horários absolutos, geolocalização, pessoas filmadas ou fingerprint completo do Android. Excluir os vídeos da conversa ou do dispositivo **não apaga** estes dados técnicos do GitHub automaticamente. Para pedir que o ChatGPT evite mencionar um assunto ou revisar seu resumo de memória, isso é um controle separado nas configurações de personalização.
