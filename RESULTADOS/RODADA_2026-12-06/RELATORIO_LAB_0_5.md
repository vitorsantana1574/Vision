# Vision Lab 0.5 | Diagnóstico dinâmico Redmi 15C | 2026-12-06

**Objetivo:** avaliar gravação noturna **com o celular na mão e em movimento**, determinando exposição, FPS, foco, rotação e qualidade útil. Somente resultados e medições técnicas são preservados neste repositório **público**. **Não foram enviados MP4, JPEG, quadros, fotografias, miniaturas ou áudio.**

## Fontes e rastreabilidade

- Arquivos originais analisados na conversa, **não armazenados neste repositório**: `175713.mp4`, `175714.mp4`, `175715.mp4`; diagnóstico JSON e CSV exportados pelo Lab 0.5.0.
- Mapeamento **confirmado pelos eventos de gravação**: `175713` = **A03 / 20 FPS**; `175714` = **D03 / 24 FPS**; `175715` = **D04 / 30 FPS**. São perfis `Automático (referência)` com H.264 e 720p.
- [534 amostras Camera2 sanitizadas, com tempos relativos](camera2_amostras_relativas.csv).
- [2.073 amostras de aceleração/rotação sanitizadas, com tempos relativos](movimento_amostras_relativas.csv).
- [Histórico geral de medições de vídeo](../videos_medicoes.csv).
- Análise instrumental: **ffprobe/FFmpeg** para codec, frames e PTS; **OpenCV** para decodificação completa, estatística de luminância Y, mudanças entre quadros e inspeção visual sem salvar frames. O exame das imagens foi apenas para análise e não gera mídia para o repositório.

## Ambiente e validade do diagnóstico

O JSON confirma `appVersion=0.5.0`, dispositivo Xiaomi `25078RA3EL` (Redmi 15C), Android 16, câmera traseira Camera2 ID 0. Todos os três vídeos são **1280×720, H.264, yuv420p, bitrate de vídeo ~6 Mbps, sem áudio**.

O sensor anunciou giroscópio **indisponível**, acelerômetro **disponível** e sensor virtual de vetor de rotação **disponível**. Na prática, o APK registrou **1.031 amostras `rotation_step_deg` e 1.042 `accel_m_s2`**, comprovação de que essa instrumentação funciona nesta unidade. A precisão angular absoluta do sensor virtual não foi calibrada.

**Nota sobre campos pedidos:** a interface guardou `isoRequested=1600`, `exposureMsRequested=50`, mas o perfil escolhido foi **Automático**, então esses números NÃO foram aplicados como controle manual. Usar o ISO e exposição medidos em `captureSamples`.

**Temperatura:** `thermal=0` antes e depois de cada gravação (estado térmico sem limitação naquele instante). Não comprova estabilidade por muitos minutos. Nenhum erro de sessão, gravação ou exportação apareceu nos 18 eventos registrados.

## Resultados dos arquivos MP4 (medições reais)

| Teste | MP4 | FPS pedido | FPS MP4 real | Duração MP4 | Quadros decodificados | Bitrate vídeo | Amostras Camera2 |
|---|---|---:|---:|---:|---:|---:|---:|
| **A03** | 175713 | 20 | **20,0234** | **36,607 s** | **733** | **6,006 Mbps** | 149 |
| **D03** | 175714 | 24 | **23,9529** | **36,363 s** | **871** | **5,994 Mbps** | 176 |
| **D04** | 175715 | 30 | **29,9501** | **34,624 s** | **1.037** | **5,992 Mbps** | 209 |

**Soma: 2.641 quadros decodificados**, sem erro de decodificação nos três arquivos.

- Tempo entre quadros no MP4: **A03 ~49,944 ms**, **D03 ~41,744 ms**, **D04 ~33,389 ms**.
- Máximo intervalo observado, respectivamente: **50,045 / 41,856 / 33,389 ms**. Nenhum intervalo ultrapassou 1,5× a mediana correspondente.
- Nenhum par de quadros consecutivos foi **exatamente idêntico** após redução a 96×54 em escala de cinza. Em A03, cinco pares tiveram diferença visual média inferior a 0,1/255; isso **não prova** duplicação no sensor, podendo representar quase imobilidade/escurecimento. PTS regular também não garante ausência de todos os quadros repetidos ou perdas antes do codificador.
- Eventos do Lab reportaram `sensorFrames=742/879/1045` versus `733/871/1037` codificados. A diferença pode ocorrer nas bordas do início/parada da gravação: **não converter essa diferença automaticamente em contagem de perdas**.

## ISO, exposição e estados da câmera

| Teste | ISO mediano | Exposição mediana | Intervalo por quadro mediano | AF=2 focado | AF=1 procurando | AF=6 sem foco |
|---|---:|---:|---:|---:|---:|---:|
| **A03 20 FPS** | **7.025** | **41,668 ms** | 50,025 ms | 73/149 = **49,0%** | 33/149 = 22,1% | 43/149 = **28,9%** |
| **D03 24 FPS** | **7.025** | **41,668 ms** | 41,6875 ms | 120/176 = **68,2%** | 34/176 = 19,3% | 22/176 = **12,5%** |
| **D04 30 FPS** | **8.200** | **33,299 ms** | 33,35 ms | 158/209 = **75,6%** | 33/209 = 15,8% | 18/209 = **8,6%** |

- A03 20 FPS: 147/149 amostras ISO 7025; D03 24 FPS: 175/176 ISO 7025; D04 30 FPS: 208/209 ISO 8200. Valores extremos isolados no início são **transições**.
- Exposição mediana de **20 e 24 FPS foi exatamente a mesma**, apesar de 20 FPS admitir um tempo por quadro maior. Reduzir 24 para 20 **não entregou maior tempo de exposição** no modo automático nesta rodada.
- A 24 FPS o tempo de exposição foi aproximadamente **25,1% maior** que a 30 FPS (41,668 ms versus 33,299 ms), enquanto o ISO foi menor. Isso não comprova 25% mais nitidez nem brilho perceptível, pois exposição óptica, ganho e enquadramento interagem.
- O estado `AE=4` apareceu em 148/149, 176/176 e 209/209 amostras respectivamente: é sinal da Camera2 de iluminação insuficiente para exposição fotográfica ideal sem flash; não obriga flash durante vídeo.
- **AF=6** é estado reportado pelo algoritmo de foco, não prova de que 28,9% dos quadros gravados estejam desfocados. O vídeo 20 FPS apresenta mais falhas de AF nas amostras, mas **não podemos atribuir isso causalmente ao FPS**: movimento, distância e contraste mudaram.
- `focusDistanceDiopters` apresentou valores fisicamente inconsistentes/negativos em alguns momentos neste HAL; não converter esse campo diretamente em metros nem usar sozinho para controlar foco.
- AWB (balanço de branco) alternou entre estados 1 e 2; observe coloração predominantemente **azulada** dos vídeos. Não assumir que isso seja erro exclusivo do app: pode vir da cor da fonte luminosa, câmera e balanço automático.

## Movimento medido pelo Lab 0.5 (novidade validada)

| Teste | Amostras de rotação | Mediana entre amostras de ~100 ms | P95 do passo | Máximo observado | Amostras acelerômetro |
|---|---:|---:|---:|---:|---:|
| **A03 20 FPS** | 350 | **0,833°** | **4,443°** | 7,846° | 355 |
| **D03 24 FPS** | 346 | **0,761°** | **4,609°** | 8,730° | 350 |
| **D04 30 FPS** | 335 | **0,884°** | **5,221°** | 15,166° | 337 |

- O teste D04 teve **giros mais intensos** que os outros em parte da gravação, especialmente no pico. Isso dificulta comparação direta de borrão/qualidade com A03 e D03.
- A métrica `rotation_step_deg` é **módulo da mudança de orientação entre duas leituras**, não registra direção, não é ângulo de giro acumulado calibrado nem velocidade angular absoluta validada; baseia-se no vetor de rotação virtual do Android.
- Magnitudes médias do acelerômetro ~**9,55–9,60 m/s²**, com contribuição dominante da gravidade. Magnitude isolada não é velocidade de deslocamento e não mede diretamente shake ótico.
- Registro completo das 2.073 leituras derivadas consta no CSV sanitizado. Não salvar valores de sensor em timestamps absolutos.

## Avaliação visual quantitativa (não confundir com lux nem pontuação objetiva)

Todos os **2.641 quadros foram decodificados**. Os valores abaixo vêm do canal Y de frames reduzidos a 256×144 e, portanto, descrevem somente estas cenas:

| Teste | Luminância média Y (0–255) | Mediana do brilho médio por quadro | Pixels Y < 10 (média) | Mediana variância Laplaciana |
|---|---:|---:|---:|---:|
| **A03 20 FPS** | **25,30** | 25,71 | **19,88%** | 13,54 |
| **D03 24 FPS** | **23,57** | 23,81 | **24,12%** | 12,68 |
| **D04 30 FPS** | **15,66** | 13,84 | **39,47%** | 8,42 |

**Leitura visual:** os três vídeos mostram ambiente interno com objetos parcialmente legíveis sob iluminação fraca, tonalidade azulada intensa, manchas escuras, ruído e perda de textura durante giros. Paredes, móveis e tecido ficam visíveis nos trechos relativamente iluminados, mas detalhes desaparecem em áreas quase pretas. O vídeo D04 incluiu enquadramentos mais escuros e movimentos mais intensos, razão pela qual seu valor Y foi menor.

**Limitação importante:** NÃO concluir que 20 FPS ilumina mais que 24 FPS nem que 30 FPS produz nitidez inferior com base nessa tabela; o percurso, a direção da câmera e a quantidade de áreas pretas não foram perfeitamente controlados. A variância do Laplaciano varia também com ruído, textura e composição: NÃO serve de ranking de nitidez entre esses arquivos.

## Comparação com as rodadas anteriores

- Lab 0.4: 24 e 15 FPS automáticos tiveram ISO ~7025 e exposição ~41,668 ms; a atual rodada acrescentou **20 FPS com os mesmos valores**. Logo, 15/20/24 FPS não ofereceram exposição mediana diferente nos cenários automáticos testados.
- 30 FPS manteve ~33,299 ms e ISO ~8200 em várias rodadas. Há alguma estabilidade do comportamento de autoexposição da câmera no escuro, mas **não** comprovação de melhor performance visual.
- Dados antigos indicaram perda de foco em cenas escuras. A nova rodada reforça que o AF falha/varre em parte dos movimentos, inclusive a 20 FPS, e que devemos investigar o foco separadamente da redução de ruído.

## Status do laboratório e arquitetura

**Confirmado na unidade:** captura Camera2, controles de FPS 20/24/30, MP4 íntegros, ISO e exposição reportados, estados AF/AE/AWB, acelerômetro, sensor virtual de rotação relativo, exportação JSON/CSV; `thermal=0` no início e fim das gravações curtas. **Não confirmado:** robustez após vários minutos, gravação 1080p/HEVC, estabilização digital, realce noturno/denoise temporal em GPU, perda por compressão comparada ao app Xiaomi, adaptação dinâmica de FPS sem interromper sessão.

**Decisão provisória:** manter **24 FPS / 720p / H.264 Automático** como baseline do protótipo com movimento, **não** como vencedor científico definitivo. Comparar com 30 FPS e o app nativo nas mesmas condições. **20 FPS não apresentou vantagem de exposição sobre 24 FPS**; evitar elegê-lo por supor que FPS menor significa necessariamente imagem mais clara.

## Próximos testes úteis sem repetição excessiva

1. **B07: Manual 24 FPS / ISO 6400 / 41 ms / 720p / H.264**, gravar 20–30 s com celular na mão, percurso seguro e iluminação constante.
2. **B09: Manual 30 FPS / ISO 6400 / 33 ms / 720p / H.264**, repetir percurso para mensurar blur versus ganho manual.
3. **F02: câmera nativa Xiaomi com FPS automático ativado**, preferencialmente 1080p e configuração usual, repetindo deslocamentos para um benchmark de qualidade real.
4. **E01/E02** e **C02/C05** (longa duração, 1080p/HEVC) ficam para a etapa seguinte depois que o baseline se mostrar estável.

O Lab 0.5 ainda **não possui redução temporal própria, realce noturno, filtro de IA nem estabilização**. Seu projeto Vision final precisa validar esses recursos via teste A/B e não pode criar detalhes reais na ausência de luz.

## Segurança e privacidade

Os dados públicos foram sanitizados: sem horário absoluto, localização, fotos, vídeos, frames, miniaturas, áudio ou fingerprint completo do sistema. Os originais permaneceram apenas como anexos do chat e foram lidos para análise; o repositório **não tem cópias dessas mídias**. Remover anexos ou excluir a conversa depende das ações do usuário; o GitHub preserva apenas métricas e conclusões. Descartar os originais impedirá novas análises de pixels com algoritmos futuros.
