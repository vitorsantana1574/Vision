# Primeiro teste físico do Vision 0.6 (22/12/2026)

Material analisado: um MP4 gravado pelo Vision 0.6 (21 s) e o relatório técnico JSON exportado pelo app. **Nenhuma imagem, quadro ou vídeo foi publicado aqui**; só medições.

## Aparelho
Redmi 15C `25078RA3EL`, Android 17 (SDK 37), HyperOS `OS4.0.8.0`, MediaTek `mt6768`, OpenGL ES 3.2. App `appVersion 0.6.0`.

## Medições
| Item | Valor |
|---|---|
| Duração / quadros no MP4 | 21,1 s / 248 quadros |
| FPS médio do arquivo | 11,7 (pedido: 24) |
| Quadros por segundo, segundo a segundo | 9, 8, 9, 7, 8, 8, 7, 8, 8, 7, 8, 8, 9, **24, 23, 24, 24, 21**, 9, 10, 9 |
| Trecho a 24 FPS | coincide com o filtro **Desligado** (eventos `level 0`, ~5 s) |
| Tempo de processamento médio | **98,9 ms/quadro** (orçamento a 24 FPS: 41,7 ms) |
| Filtro Forte | caiu automaticamente para Normal a **7,2 FPS** (`auto_level`) |
| Intervalo entre quadros com filtro | 120–167 ms frequentes |
| Ganho digital médio | 3,5× |
| Luz | 61% do tempo "pouca luz", 0% "sem luz" |
| Temperatura | `thermal 0` no início e no fim |
| Orientação do MP4 | correta (rotação 90° no contêiner, imagem em pé) |
| Codificação | H.264 1280×720, ~7,9 Mbps |

## Observações visuais (descritas, sem publicar imagem)
- Com filtro e ~8 FPS: movimento aos saltos e **rastro duplo** em objeto fino (cabo) durante o balanço.
- Mesmo com filtro **Desligado** (24 FPS) há **borrão de movimento** forte: é o tempo de exposição longo da câmera em pouca luz, anterior a qualquer filtro.

## Conclusões
1. O pipeline 0.6 é **~2,4× mais lento** que o necessário na GPU Mali-G52 do Redmi.
2. O borrão não vem do filtro: vem da exposição automática longa (~42 ms). Exige controlar a exposição conforme o movimento.
3. Rotação, gravação, finalização do MP4, lanterna (não usada) e estabilidade térmica em 21 s funcionaram.

Correções aplicadas na versão 0.7: ver [docs/VISION_0_6_NOTURNO.md](../../docs/VISION_0_6_NOTURNO.md), seção "0.7".
