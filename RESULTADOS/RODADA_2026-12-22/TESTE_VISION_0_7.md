# Teste físico do Vision 0.7 (22/12/2026)

Material: um MP4 (30 s) e o relatório JSON exportado. Nenhuma imagem publicada.

| Item | Valor |
|---|---|
| Quadros no MP4 | 240 em 29,9 s → **8,0 FPS** (pedido 24) |
| Quadros por segundo, segundo a segundo | 7–10 do início ao fim, **inclusive no trecho com filtro Desligado** (gravação iniciada com `level 0`) |
| Tempo por quadro no pipeline | 124 ms (inclui leitura síncrona da GPU e duas trocas de buffer) |
| Modo leve automático | ativado (`auto_lite`), sem recuperar o FPS |
| Exposição média | 8,33 ms (exposição própria ativa o tempo todo) |
| ISO médio | 3463 |
| "Velocidade de movimento" média | 1039 px/s com o celular quase parado → **medição inflada** (bússola do vetor de rotação comparada amostra a amostra) |
| Ganho digital | 1,0× (cena clara o bastante) |
| Temperatura | 0 → 0 |

## Conclusões
1. A imagem ficou **mais nítida** (exposição curta funcionou) e com menos granulado.
2. O FPS baixo **não depende do filtro**: todo o caminho por GPU + leitura de volta para a CPU numa única thread trava a câmera no Mali-G52. Ajustes finos não resolvem.
3. O filtro fez pouca diferença porque o movimento inflado manteve a exposição sempre mínima e o histórico curto.

Decisão: a 0.8 grava **direto da câmera para o codificador de hardware** (sem processar quadros no app). Ver [docs/VISION_0_8_GRAVADOR.md](../../docs/VISION_0_8_GRAVADOR.md).
