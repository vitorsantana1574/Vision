# Vision Lab 0.5 | ESC01 e ESC02: filmagem com e sem iluminação auxiliar

**Data do ensaio:** 06/12/2026 (horário local dos arquivos). **Aparelho:** Redmi 15C, Android 16, Camera2 traseira ID 0. **Objetivo:** investigar a capacidade de enxergar em espaço muito escuro, inclusive no uso com movimentação, sem confundir amplificação artificial de brilho com detalhes reais. Repositório público: **somente análises e números**, sem MP4, JPEG, áudio, frames, imagens ampliadas, miniaturas, localização ou horários de captura.

## Mapeamento comprovado

- **ESC01 / sem iluminação auxiliar:** gravação `175724.mp4` (primeira sequência registrada no JSON).
- **ESC02 / iluminação adicional:** gravação `175725.mp4` (segunda sequência). Houve variações importantes de enquadramento e entrada de iluminação durante a tomada; a potência da luz e a iluminação ambiente não foram medidas.
- Fontes: os dois MP4 originais, JSON de diagnóstico do **Vision Lab 0.5.0** e CSV de leitura do sensor. Os arquivos foram lidos para análise; **não foram enviados nem copiados como mídia para o repositório**.

## Integridade da gravação

| Medida | ESC01 sem luz adicional | ESC02 com mais luz |
|---|---:|---:|
| Resolução | 1280×720 | 1280×720 |
| Codec / áudio | H.264 / sem áudio | H.264 / sem áudio |
| FPS solicitado | 24 | 24 |
| FPS médio do MP4 | **23,9526** | **23,9477** |
| Duração do MP4 | **24,2980 s** | **29,2303 s** |
| Quadros codificados e decodificados | **582** | **700** |
| Bitrate de vídeo | **6,019 Mbps** | **5,994 Mbps** |
| Intervalo mediano PTS | **41,744 ms** | **41,744 ms** |
| Maior intervalo entre quadros | **41,856 ms** | **50,034 ms** |
| Intervalos >1,5 × mediana | **0** | **0** |
| Estado térmico início/fim | **0/0** | **0/0** |
| Erros de gravação nos eventos | **nenhum** | **nenhum** |

Todos os **1.282 quadros** foram decodificados sem erro. A comparação dos quadros reduzidos a 96×54 mostrou **zero pares consecutivos exatamente idênticos**. Em ESC01 houve **267/581 pares muito similares** (diferença média <0,1/255), versus **2/699 em ESC02**. Esse fenômeno é fortemente influenciado pelos quadros quase totalmente pretos e **não demonstra perda ou duplicação no sensor**.

## Controle de captura Camera2: praticamente igual entre os testes

| Leitura | ESC01 | ESC02 |
|---|---:|---:|
| Amostras durante vídeo | 118 | 142 |
| ISO mediano | **7025** | **7025** |
| Exposição mediana | **41,668 ms** | **41,668 ms** |
| ISO dominante | 7025 (117/118) | 7025 (137/142) |
| Estado de exposição AE=4 | 118/118 | 139/142 |
| AF focado passivamente (=2) | 27/118 (**22,9%**) | 78/142 (**54,9%**) |
| AF procurando (=1) | 45/118 (**38,1%**) | 33/142 (**23,2%**) |
| AF sem foco encontrado (=6) | 46/118 (**39,0%**) | 31/142 (**21,8%**) |

O mesmo ISO/exposição e FPS em ambas as tomadas tornam mais plausível que o aumento de visibilidade de ESC02 venha de **luz efetivamente disponível na cena**, não de captura com exposição mais longa. Os enquadramentos, movimentos e luz incidente **não foram controlados de forma idêntica**, portanto o ensaio **não quantifica ganho de sensibilidade do sensor nem intensidade mínima de iluminação em lux**.

O estado `AE=4` é `CONTROL_AE_STATE_FLASH_REQUIRED` para exposição fotográfica, usado aqui como indício de baixa iluminação, não como requisito de ligar flash em vídeo. Estados de AF não representam percentuais de quadros visivelmente nítidos; em ESC01 a falta de contraste dificulta encontrar foco.

## Comparação de qualidade visual (quadros originais decodificados em memória)

Amostragem aproximadamente a cada **0,5 s**, com redução a 256×144 e escala de cinza OpenCV. Não é medição física de lux e não serve como comparação de qualidade óptica absoluta.

| Métrica dos quadros amostrados | ESC01 | ESC02 |
|---|---:|---:|
| Quantidade de amostras | **49** | **59** |
| Média de luminância cinza (0–255) | **3,754** | **22,098** |
| Mediana do brilho médio por quadro | **3,464** | **20,159** |
| Percentual médio de pixels cinza <10 | **98,633%** | **35,600%** |
| Percentual médio de pixels cinza <20 | **99,948%** | **60,153%** |
| Mediana da variância Laplaciana | **2,562** | **9,656** |

A média dos níveis de cinza foi **~5,89 vezes maior** no vídeo com mais iluminação. **Esse fator é uma razão entre valores digitais de quadros de cenas diferentes, e não uma multiplicação da luz disponível nem uma medida de desempenho de algoritmo.**

- **ESC01:** quase todo o vídeo é preto ou azul-escuro, com variações muito pequenas; em alguns instantes existem contornos fracos. **Não chamar de "zero fótons" medido**: não temos luxímetro e o sinal digital de fundo não discrimina perfeitamente ruído de luz residual.
- **ESC02:** em vários trechos aparecem contornos, formas e padrões reais de objetos, enquanto partes mais escuras continuam perdendo textura. A informação visual adicional é substancial e não é resultado de filtro do Vision, que ainda não possui processamento noturno próprio.
- A iluminação em ESC02 **não ficou uniforme**: por volta de 5–6 s e 13–16 s o nível digital volta a ~7–11/255, com pouca textura. Em alguns trechos mais claros por volta de 18–19 s e no final, a câmera recebe muito mais luz. **Evitar declarar que uma única intensidade de LED produziu todo esse resultado.**
- Em ESC01 os quadros quase pretos geram baixa diferença entre frames; em ESC02 há mudanças maiores de conteúdo. Variação de imagem e textura também dependem de enquadramento e movimento; não é possível isolar o efeito da luz sobre nitidez por essas métricas.

## Movimento: resultados que afetam a comparação

| Leitura | ESC01 | ESC02 |
|---|---:|---:|
| Amostras de rotação virtual | 233 | 280 |
| Mediana mudança angular por leitura (~100 ms) | 1,688° | 0,958° |
| P95 mudança angular por leitura | 10,286° | 9,011° |
| Máximo registrado | 17,482° | 28,051° |
| Amostras acelerômetro | 239 | 283 |

O sensor de rotação é virtual, sem giroscópio físico anunciado. Esses valores medem **passos angulares entre leituras**, não qualidade de estabilização nem rotação absoluta calibrada. Os movimentos diferiram, então parte das mudanças de foco e nitidez pode decorrer disso.

## A conclusão que podemos defender

1. **O experimento confirma a limitação prática de um gravador passivo:** em ambiente extremamente escuro, a câmera não encontra sinal suficiente para revelar detalhes úteis.
2. **A iluminação adicional fornece informação real ao sensor:** ESC02 mostrou mais elementos reconhecíveis e menos pixels próximos do preto, mesmo com ISO e exposição praticamente inalterados.
3. **Não foi comprovado o nível mínimo de iluminação necessário**, porque a luz e o enquadramento variaram; para quantificar esse limite, seriam necessários níveis graduais e medição de lux, em cenário semelhante.
4. **Software sozinho não produz visão fiel em ausência de iluminação detectável.** Processamento temporal/denoise pode ajudar quando há sinal; não transforma ruído escuro em objetos confiáveis. Qualquer uso de IA deve sinalizar detalhes inferidos ou fabricados.
5. **Não foi testado infravermelho** nem a sensibilidade real do Redmi 15C à iluminação IR. Para visão em escuridão sem luz visível, testar uma câmera/iluminador IR compatível como linha separada de desenvolvimento.

## Próximas decisões de arquitetura

- **Modo baixa luminosidade (sensor atual):** protótipo Camera2 YUV com realce local limitado, redução espacial/temporal de ruído **sensível ao movimento**, controle de cor, comparação original/processado com gravação íntegra e medição de FPS/latência/temperatura.
- **Modo sinal insuficiente:** detector de baixo sinal (histograma + ruído + ausência de textura) e aviso sem prometer visão que não existe.
- **Modo iluminação ativa opcional:** avaliação de LED suave e controle térmico; para luz invisível, caminho experimental de câmera USB UVC sensível a IR e iluminador adequado, condicionado a compatibilidade física/USB do aparelho. A câmera traseira do Redmi 15C **não tem sensibilidade útil a IR validada**.
- **Validação futura apenas se necessário:** comparação de 3 níveis de iluminação aproximadamente constantes com percurso móvel repetido. Se for um teste próximo ao corpo/tecido, manter eletrônica e fontes de calor afastadas da pele, ventiladas e sem obstruir a lente.

## Dados técnicos sanitizados preservados

- [260 amostras Camera2 durante ESC01/ESC02](ESC01_ESC02_camera2_amostras.csv).
- [1.035 amostras de movimento (**522 de acelerômetro + 513 de rotação**)](ESC01_ESC02_movimento_amostras.csv).
- [55 medidas de luminância por segundo](ESC01_ESC02_luminancia_por_segundo.csv).

Os dados usam **somente tempos relativos e IDs ESC01/ESC02**, sem horários absolutos, fingerprint Android, nome do arquivo completo ou mídia privada. Somente os vídeos originais anexados à conversa poderiam permitir novo processamento/inspeção pixel a pixel; o GitHub guarda apenas resultados derivados e a análise.
