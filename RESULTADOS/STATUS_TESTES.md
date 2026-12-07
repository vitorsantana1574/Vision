## Testes ESC01/ESC02 concluídos | 06/12/2026

**Arquivos analisados, sem armazenamento de mídia:** ESC01 = 175724.mp4 (sem iluminação auxiliar) e ESC02 = 175725.mp4 (com mais iluminação, variando durante o vídeo). **Ambos concluídos como comparação exploratória, não como medição calibrada de lux ou mesmo enquadramento.**

- **ESC01:** 582 quadros, 24,298 s, 23,953 FPS real, ISO mediano 7025, exposição 41,668 ms, cinza médio 3,754/255, 98,633% dos pixels abaixo de 10.
- **ESC02:** 700 quadros, 29,230 s, 23,948 FPS real, ISO mediano 7025, exposição 41,668 ms, cinza médio 22,098/255, 35,600% dos pixels abaixo de 10.
- **Captura:** FPS, ISO e exposição praticamente iguais; a maior visibilidade em ESC02 não pode ser atribuída ao ajuste de ISO ou exposição. **A luz e o enquadramento variaram** e não sabemos o número de lux.
- **Foco AF=2:** 27/118 amostras em ESC01 (22,9%); 78/142 em ESC02 (54,9%). Estados Camera2, não porcentagens de frames comprovadamente nítidos.
- **Telemetria:** 260 amostras Camera2, 1.035 amostras de movimento, 55 métricas por segundo foram preservadas no GitHub, com tempos relativos e sem fotos/vídeos/frames.
- **Próximo desenvolvimento:** prova de conceito de realce e redução de ruído em baixa luz; tratar escuridão sem sinal como limite físico e avaliar iluminação ativa e eventual câmera IR externa compatível separadamente.
- [**Relatório técnico integral ESC01/ESC02**](RODADA_2026-12-06/RELATORIO_ESC01_ESC02_LUZ_AUXILIAR.md) | [Dados Camera2](RODADA_2026-12-06/ESC01_ESC02_camera2_amostras.csv) | [Movimento](RODADA_2026-12-06/ESC01_ESC02_movimento_amostras.csv) | [Luminância por segundo](RODADA_2026-12-06/ESC01_ESC02_luminancia_por_segundo.csv)

## Nova rodada: escuridão extrema em tecido | 06/12/2026

[**Relatório de teste sob tecido, incluindo limites físicos da câmera e caminho para visão noturna ativa**](RODADA_2026-12-06/TESTE_ESCURIDAO_CAMISA.md).

- 175718 (24 FPS, Lab AUTO), 175719 (30 FPS, Lab AUTO): analisados; **NÃO representam medições manuais de ISO apesar dos valores digitados**. B07 e B09 continuam pendentes como MANUAL.
- 175722 e 175723: gravações do Xiaomi, HEVC 1080p, com trilha de áudio; os logs do Vision Lab não fornecem ISO ou exposição desses MP4.
- **Trecho crítico 175723 de 5–6,5 s**: luminância média ~5/255 e ~98–99% dos pixels abaixo de 10/255. Amplificação matemática mostra principalmente ruído/manchas, não permite recuperar objetos verdadeiros com confiança.
- Sem iluminação que chegue ao sensor (visível ou IR detectável), software não gera informação óptica real. Próxima direção do Vision: dois modos distintos, `pouca luz / denoise temporal` e `escuridão total / iluminação ativa compatível`; necessidade de testar câmera USB IR ou luz controlada, caso o próprio sensor falhe.
- **Nenhum MP4, JPEG, áudio ou frame foi publicado no repositório público.**

# Vision | Status de ensaios

**Registro de avanço do laboratório.** Os vídeos antigos P00–P06 estão examinados em [RELATORIO_CONSOLIDADO.md](RELATORIO_CONSOLIDADO.md). As quatro imagens iniciais estão em [fotos_medicoes.csv](fotos_medicoes.csv). Os testes abaixo ainda não foram entregues nem examinados; NÃO marcar como aprovados sem receber e verificar os arquivos correspondentes.

## Rodadas concluídas anteriormente

| ID | Mídia | Verificação |
|---|---|---|
| P00 | 165894.mp4 | Vídeo piloto 30 FPS, arquivo válido, erro antigo na exportação |
| P01 | 165899.mp4 | Automático 30 FPS, analisado |
| P02 | 165900.mp4 | Automático 15 FPS, analisado |
| P03 | 165901.mp4 | Automático 10 FPS, analisado |
| P04 | 165902.mp4 | Manual 15 FPS, mediana ISO 3200, analisado |
| P05 | 165903.mp4 | Manual 15 FPS, mediana ISO 6400, analisado |
| P06 | 165904.mp4 | Manual 15 FPS, ISO 6400, movimentação, analisado |
| FOTO-P00–P03 | 165889.jpg–165892.jpg | Cópias analisadas, EXIF indisponível |

## Rodada examinada em 24/11/2026

Resultados completos: [Relatório da rodada](RODADA_2026-11-24/RELATORIO.md) e [amostras relativas](RODADA_2026-11-24/amostras_sensor_relativas.csv). **Sem MP4/JPEG armazenados neste repositório.**

| ID | Material | Diagnóstico |
|---|---|---|
| P07 | 167251.mp4 | Auto 30 FPS, 17,56 s; giros e trechos quase pretos, analisado |
| P08 | 167252.mp4 | Auto 30 FPS, 19,50 s; movimentação e escurecimento intenso, analisado |
| P09 | 167254.mp4 | Auto 30 FPS, 7,58 s; enquadramento mais constante, analisado |
| FOTO-P04 | 167253.jpg | Cópia comprimida; original 207588 bytes segundo app; quase preta, analisada com ressalva |

## Primeira comparação FPS concluída no Lab 0.4 (24/11/2026)

[**Resultados técnicos detalhados: 30/24/15 FPS, extra 30 FPS, foto, foco e movimento**](RODADA_2026-11-24/RELATORIO_COMPARACAO_FPS_LAB04.md).

[**488 amostras do sensor durante os quatro MP4, sem tempos absolutos nem mídia**](RODADA_2026-11-24/amostras_fps_0_4_sanitizadas.csv).

- A01 167264 MP4 30 FPS: **analisado**, 26,210 s, sensor ISO 8200 / 33,299 ms.
- A02 167265 MP4 24 FPS: **analisado**, 24,715 s, sensor ISO 7025 / 41,668 ms.
- A04 167266 MP4 15 FPS: **analisado**, 26,502 s, sensor ISO 7025 / 41,668 ms.
- EXTRA30 167268 MP4 30 FPS: **analisado como cenário muito escuro**, 20,968 s; não é parte do trio comparativo.
- F01 167267 JPG: **apenas parcial**, cópia recebida muito menor que a capturada segundo app.
- **Importante:** A02 tem a mesma mediana de ISO/exposição de A04 e maior FPS. A diferença em AF e luminosidade não prova causalidade por FPS, pois o percurso não foi perfeitamente igual.
- Android 16: sem giroscópio anunciado, com acelerômetro e vetor de rotação disponíveis. Rotação relativa não é coletada pelo Lab 0.4; lacuna para próxima etapa.

## Rodada Vision Lab 0.5 | 06/12/2026

[Relatório técnico completo: três vídeos 20/24/30 FPS, foco, movimento, luminância e limitações](RODADA_2026-12-06/RELATORIO_LAB_0_5.md).

- **A03 20 FPS (175713)**: 36,607 s, 733 quadros, 20,023 FPS, ISO 7025 / exposição 41,668 ms, analisado.
- **D03 24 FPS (175714)**: 36,363 s, 871 quadros, 23,953 FPS, ISO 7025 / 41,668 ms; o movimento e AF foram registrados, mas o foco perto/longe não foi calibrado.
- **D04 30 FPS (175715)**: 34,624 s, 1037 quadros, 29,950 FPS, ISO 8200 / 33,299 ms; giros mais intensos, comparação de qualidade não controlada.
- **Telemetria nova validada**: 534 amostras Camera2 e 2073 amostras de movimento, incluindo 1031 passos de rotação virtual; ambos CSVs estão na pasta da rodada com tempos relativos e sem mídia.
- **Conclusão provisória**: 20 FPS não aumentou exposição frente aos 24 FPS. O candidato de baseline continua 24 FPS, com necessidade de comparação manual e câmera nativa.

## Testes da próxima fase

| ID | Objetivo | FPS pedido | Perfil | Resolução | Codec | Status |
|---|---|---:|---|---|---|---|
| A01 | FPS automatico | 30 | automatico | 720p | H264 | **analisado no Lab 0.4** (167264, 785 quadros; 29.950 FPS) |
| A02 | FPS automatico | 24 | automatico | 720p | H264 | **analisado no Lab 0.4** (167265, 592 quadros; 23.953 FPS) |
| A03 | FPS automatico | 20 | automatico | 720p | H264 | **analisado Lab 0.5** (175713, 733 quadros, 20.023 FPS) |
| A04 | FPS automatico | 15 | automatico | 720p | H264 | **analisado no Lab 0.4** (167266, 398 quadros; 15.018 FPS) |
| A05 | FPS automatico | 10 | automatico | 720p | H264 | pendente |
| B01 | ISO exposicao | 15 | manual_ISO3200_E66ms | 720p | H264 | pendente |
| B02 | ISO exposicao | 15 | manual_ISO6400_E66ms | 720p | H264 | pendente |
| B03 | ISO exposicao | 15 | manual_ISO8000_E66ms | 720p | H264 | pendente |
| B04 | ISO exposicao | 20 | manual_ISO3200_E49ms | 720p | H264 | pendente |
| B05 | ISO exposicao | 20 | manual_ISO6400_E49ms | 720p | H264 | pendente |
| B06 | ISO exposicao | 24 | manual_ISO3200_E41ms | 720p | H264 | pendente |
| B07 | ISO exposicao | 24 | manual_ISO6400_E41ms | 720p | H264 | **pendente como MANUAL** (175718 recebido em AUTO; apenas referência) |
| B08 | ISO exposicao | 30 | manual_ISO3200_E33ms | 720p | H264 | pendente |
| B09 | ISO exposicao | 30 | manual_ISO6400_E33ms | 720p | H264 | **pendente como MANUAL** (175719 recebido em AUTO; apenas referência) |
| B10 | ISO exposicao | 30 | manual_ISO8000_E33ms | 720p | H264 | pendente |
| C01 | Resolucao codec | 15 | automatico | 1080p | H264 | pendente |
| C02 | Resolucao codec | 24 | automatico | 1080p | H264 | pendente |
| C03 | Resolucao codec | 30 | automatico | 1080p | H264 | pendente |
| C04 | Resolucao codec | 24 | automatico | 720p | HEVC | pendente |
| C05 | Resolucao codec | 24 | automatico | 1080p | HEVC | pendente |
| D01 | transicao_luz | 24 | automatico | 720p | H264 | pendente |
| D02 | transicao_luz | 30 | automatico | 720p | H264 | pendente |
| D03 | foco_aproxima | 24 | automatico | 720p | H264 | **parcial Lab 0.5** (175714: movimento e AF medidos; percurso de distância não padronizado) |
| D04 | foco_aproxima | 30 | automatico | 720p | H264 | **parcial Lab 0.5** (175715: movimento mais intenso e AF medidos; distância não padronizada) |
| E01 | Estabilidade 5min | 24 | automatico | 720p | H264 | pendente |
| E02 | Estabilidade 5min | 24 | automatico | 1080p | H264 | pendente |
| E03 | Home durante gravacao | 24 | automatico | 720p | H264 | pendente |
| F01 | Foto referencia | na | automatico | JPEG | na | **parcial** (167267 cópia reduzida, não JPEG original; 9 KB versus 239 KB reportados) |
| F02 | Camera nativa | 30 | camera_Xiaomi | 1080p | nativo | **parcial** (175722/175723 HEVC 1080p Xiaomi; condição de comparação diferente) |

**Totais:** 29 ensaios planejados. **A01, A02, A03 e A04 analisados em Lab 0.4/0.5**; D03/D04 com medições de movimento e AF, mas comparação controlada de distância ainda parcial. F01 parcial por não ser JPEG original; 22 outros IDs continuam pendentes.

## Procedimento para atualizar sem perder dados

- **A cada novo envio**, fazer análise dos MP4/JPEG originais, calcular FPS real e intervalos, cruzar ISO/exposição do JSON/CSV e adicionar uma linha às tabelas de resultados.
- Descrever **nitidez em movimento** com observação qualitativa independente das métricas de brilho, que variam com o enquadramento.
- Salvar amostras de sensor **sem timestamps absolutos**, erro do aplicativo e recomendações técnicas.
- Alterar o status pendente para `analisado` apenas após os resultados relevantes entrarem no repositório e uma leitura de verificação confirmar o commit.
- Se um teste falhar, registrar `falhou`, mensagem exata e versão do APK, sem inventar medição ausente.
- **Não publicar os arquivos de vídeo/foto** no repositório público. Os vídeos podem ser apagados da conversa depois da confirmação explícita de que as medidas e observações necessárias foram persistidas; apagá-los elimina a possibilidade de nova análise dos pixels.
- Fonte do roteiro completo: [PROTOCOLO_DE_TESTES.md](../PROTOCOLO_DE_TESTES.md).

**Limite do registro:** persistimos o que foi medido e observado, não todos os pixels dos vídeos. Reprocessamento futuro exigirá os originais ou novas gravações.
