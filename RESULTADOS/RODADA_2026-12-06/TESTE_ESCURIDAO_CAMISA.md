# Vision | Teste de escuridão extrema sob tecido | 06/12/2026

## Objetivo
Usuário deseja filmar com o Xiaomi Redmi 15C enquanto a câmera está dentro de uma camisa/tecido, em iluminação percebida como zero, e conseguir distinguir objetos no vídeo. Analisar os sinais efetivamente gravados sem confundir amplificação de ruído, alucinação por IA e informação óptica verdadeira. **Não publicar vídeos, fotos, quadros, imagens aprimoradas nem áudio** (repositório público).

## Materiais analisados
- Quatro MP4 originais examinados sem copiar o arquivo ou salvar quadros: `175718.mp4`, `175719.mp4`, `175722.mp4`, `175723.mp4`.
- `Vision_diagnostico_1796609514242.json` (Vision Lab 0.5) e CSV correspondente; relatório inclui também sessões anteriores. Esta rodada concerne apenas dois últimos vídeos registrados no Lab e dois vídeos da câmera Xiaomi.
- **O JSON vincula especificamente 175718 à sessão 24 FPS, 175719 à sessão 30 FPS; não contém eventos para 175722/175723.** Estes últimos possuem metadados do gravador da Xiaomi (HEVC, vídeo com trilha de áudio), não são capturas diagnosticadas pelo Vision Lab; sem ISO e tempo de exposição confiáveis para esses dois MP4.
- Vídeos e áudio foram lidos para análise de estrutura/imagem; nenhum deles foi carregado para o GitHub. Todos os resultados visuais numéricos vieram de quadros analisados temporariamente **em memória**.

## Metadados de vídeo verificados por ffprobe e decodificação

| Arquivo | Origem provável/verificada | Formato | Duração de vídeo | Quadros | FPS efetivo médio | Bitrate vídeo |
|---|---|---|---:|---:|---:|---:|
| `175718` | Vision Lab 0.5 (log confirma) | 1280×720 H.264 sem áudio | 40,778 s | 977 | 23,959 | 5,985 Mb/s |
| `175719` | Vision Lab 0.5 (log confirma) | 1280×720 H.264 sem áudio | 38,965 s | 1167 | 29,950 | 5,991 Mb/s |
| `175722` | Gravador Xiaomi (metadados Xiaomi, não consta no Lab) | 1920×1080 HEVC com áudio | 39,009 s | 958 | ~24,56 (VFR) | 15,364 Mb/s |
| `175723` | Gravador Xiaomi (metadados Xiaomi, não consta no Lab) | 1920×1080 HEVC com áudio | 10,062 s | 241 | ~23,95 | 15,398 Mb/s |

**FPS e temporização:** 175718 mediana PTS entre quadros ~41,744 ms, 175719 ~33,389 ms, 175722 ~41,744 ms e 175723 ~41,756 ms. Nenhum intervalo >1,5× a mediana em nenhum arquivo, embora 175722 tenha intervalos variáveis e taxa média ligeiramente acima da mediana. Isso não elimina quadros duplicados nem prova que a câmera captou informação útil em cada quadro.

**Atenção ao modo de gravação:** os vídeos `175718` e `175719` tinham no log `mode=Automático (referência)`. Os campos `isoRequested=6400` e `exposureMsRequested=41/33 ms` estavam apenas preenchidos na interface; **não foram aplicados como controle MANUAL**. Portanto NÃO marcar B07 ou B09 como testados manualmente. Este achado é importante para o próximo protocolo.

## Leitura do Camera2 para 175718 e 175719

| Vídeo | Amostras Camera2 durante gravação | ISO mediana REAL | Exposição mediana REAL | AF=2 (focou) | AF=1 (buscando) | AF=6 (sem foco passivo) |
|---|---:|---:|---:|---:|---:|---:|
| `175718` Auto 24 FPS | 197 | 7025 | 41,668 ms | 177/197 (89,8%) | 15/197 (7,6%) | 5/197 (2,5%) |
| `175719` Auto 30 FPS | 235 | 8200 | 33,299 ms | 172/235 (73,2%) | 51/235 (21,7%) | 12/235 (5,1%) |

Sensores de movimento: `175718` registrou 392 passos virtuais de rotação (mediana ~1,560° por amostra; P95 ~6,148°) e 393 amostras acelerômetro; `175719` registrou 377 passos de rotação (mediana ~1,738°; P95 ~5,220°) e 381 amostras acelerômetro. São magnitudes de variação de orientação; não foram calibradas para medir movimentação óptica absoluta.

Não comparar diretamente os dois como prova de superioridade 24/30 FPS por causa dos percursos e luminosidades distintos.

## Estatísticas visuais dos MP4 (amostra de 2 quadros/s, redução 160×90)

Escala Y luminância aproximada 0 a 255 (não lux). Pixels abaixo de 10 são quase pretos. Os dados descrevem apenas as cenas filmadas.

| Arquivo | Luminância média nas amostras | Média de pixels Y<10 por quadro | Trecho mais escuro medido |
|---|---:|---:|---|
| `175718` | 46,10 | 11,78% | t≈24 s, Y≈14,85 |
| `175719` | 39,29 | 18,50% | t≈36,5 s, Y≈6,06 |
| `175722` | 35,13 | 20,24% | t≈27,5 s, Y≈9,91 |
| `175723` | 30,12 no clipe INTEIRO (mistura cenas iluminadas/sem luz) | 42,37% no clipe inteiro | t≈5–6,5 s, Y≈5 |

A média do arquivo inteiro `175723` **não descreve o interior da camisa**, porque o clipe começa e termina em cenas mais iluminadas.

## Estudo dirigido do interior da camisa (175723)

A partir da inspeção visual em memória e da leitura de quadros integrais 1920×1080:

| Posição temporal | Luminância média Y | Percentual de pixels Y<10 | Desvio-padrão espacial Y |
|---|---:|---:|---:|
| 3,0 s (fora da escuridão máxima) | 61,36 | 0,0% | 9,71 |
| 4,0 s (transição) | 15,68 | 69,2% | 19,13 |
| **5,0 s** | **5,35** | **98,6%** | **2,07** |
| **5,5 s** | **5,14** | **98,3%** | **2,11** |
| **6,0 s** | **5,08** | **98,9%** | **2,13** |
| **6,5 s** | **5,00** | **98,8%** | **2,05** |
| 7,0 s (saída parcial) | 17,19 | 69,5% | 21,10 |

**Interpretação:** o clipe passou por um intervalo de praticamente **nenhum sinal visual útil**. Cerca de 99% dos pixels estão confinados aos níveis mais baixos; resta pequena variação de cor/luminância. Um teste puramente matemático de expansão/gamma, feito **apenas em memória**, revelou predominantemente textura espúria/ruído/compressão, não objetos identificáveis. Não há evidência para afirmar que o software possa recuperar objetos verdadeiros desse trecho. O quadro ter Y≈5/255 em vez de Y=0 NÃO demonstra existência de iluminação suficiente: pipelines de vídeo têm offset, ruído e compressão.

O Xiaomi também registra vídeo HEVC 1080p de qualidade de compressão maior, mas **codec, bitrate e resolução não fornecem fótons ao sensor**. Não inferir que câmera externa/IR da Xiaomi tem funcionamento aprovado; o sensor informado não anuncia modo Night nem Low Light Boost na Camera2.

**Limite físico:** câmera passiva (normal do celular) requer luz refletida; se não houver luz visível ou IR detectável chegando ao sensor, nenhuma configuração ISO, fps, IA, denoise ou brilho recupera detalhes reais. Em condições de **pouca luz** pode haver sinal aproveitável. Sob tecido escuro fechado, pode não haver. **Não confundir enxergar dentro do tecido com atravessar tecido opaco.**

## Viabilidade de projeto e arquitetura recomendada

### Eixo 1. Visão passiva aprimorada, sem hardware novo
- Captura Camera2 (720p/1080p, 24/30 FPS; tempo ISO/exposição com limites efetivos).
- Prévia YUV e pipeline GPU compute/shader: expansão suave de sombras, denoise espacial/temporal com **detecção de movimento** para evitar rastros e congelamentos, correção de cor, preservação de textura. Salvar vídeo com e sem algoritmo para A/B.
- Detectar por histograma, ruído e confiança quando a cena tem sinal insuficiente; mostrar **"Sinal luminoso insuficiente"**, sem fabricar detalhes nem alegar visão real.
- Em movimento preferir exposições que não causem borrão excessivo. O protótipo atual Lab 0.5 NÃO possui este processamento.

### Eixo 2. Iluminação ativa para escuridão extrema
- Para **visível**, uma luz LED fraca e difusa no mesmo espaço da câmera pode produzir informação que software então melhora. Se usar dentro da roupa, evitar superaquecimento e contato direto de fonte quente com pele; não apontar fontes intensas para olhos.
- Para **infravermelho discreto**, experimentar iluminador infravermelho próximo com **câmera sensível a IR**. Sensores comuns de celular frequentemente possuem filtro IR-cut. **Não está comprovado que a câmera traseira do Redmi 15C registre IR suficiente**, logo não prometer resultado ao conectar apenas um LED IR.
- Se a câmera interna não permitir, avaliar câmera externa USB UVC/OTG com suporte a IR e iluminador próprio. Android suporta essa classe em princípio, mas a enumeração e gravação no Redmi 15C dependerão de teste físico e compatibilidade USB host/Camera HAL.
- Uma câmera **térmica** mede emissão térmica e é outra tecnologia; não a tratar como equivalente a uma câmera IR comum.

### Próximo experimento discriminante, sem novas rodadas massivas
1. **Sem luz**: filmar 8–10 s o interior de uma caixa/tecido escuro, fora do corpo, com câmera imóvel apenas nesta *calibração de sinal* (não aprova movimento). Registrar histograma sem publicar a imagem. Se preferir, filmar em movimento conforme uso habitual.
2. **Com luz difusa muito fraca** (ou abrir uma pequena passagem de luz), gravar no MESMO enquadramento e com os mesmos FPS. Se reaparecerem contornos, prova limitação de fótons e testa o limite de iluminação de que precisamos.
3. Testar uma **fonte IR simples segura** contra câmera frontal e traseira apenas como ensaio de detecção de IR, sem prometer iluminação de cena. A luz pontual de controle remoto não ilumina um ambiente; a ausência de detecção também não testa todos os comprimentos de onda.
4. Se o objetivo exigir **visão sem luz visível**, validar o caminho UVC+IR antes de desenvolver software de câmera externa.

### Regras de privacidade
Este arquivo contém só dados derivados e documentação de engenharia. Não salvar vídeos, fotos, frames, miniaturas, trilhas de áudio, horários absolutos, fingerprints, dados de localização ou conteúdo de cena pessoal. Se o usuário excluir a conversa, o relatório permanece para consulta e os originais deixam de estar disponíveis para algoritmos futuros.

## Referências externas (apenas suporte de princípios, não testes do aparelho)
- https://support.zivid.com/en/v2.4/reference-articles/detectable-light-intensity-in-a-camera-capture.html
- https://source.android.com/docs/core/camera/external-usb-cameras
- https://developer.android.com/reference/android/hardware/camera2/CaptureRequest
