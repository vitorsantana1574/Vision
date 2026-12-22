# Vision 0.8 — gravador direto pelo hardware (22/12/2026)

**Situação:** implementado e compilado; testes de unidade passam. **Não testado no Redmi 15C.** Tudo abaixo que depende do aparelho está marcado como hipótese até o teste.

## Por que mudou
Os testes da [0.6](../RESULTADOS/RODADA_2026-12-22/TESTE_VISION_0_6.md) e da [0.7](../RESULTADOS/RODADA_2026-12-22/TESTE_VISION_0_7.md) mostraram 7–9 FPS sempre que os quadros passam pela GPU do app. O caminho direto câmera → codificador (Lab 0.5, filtro Desligado da 0.6) deu 24 FPS estáveis. Gravadores em segundo plano funcionam assim: o app só liga e desliga a gravação.

## Arquitetura
```
Câmera (Camera2, TEMPLATE_RECORD)
 ├─► superfície do MediaRecorder ─► H.264 por hardware + AAC ─► MP4 (Movies/Vision, partes de ~1,5 GB)
 └─► SurfaceTexture da prévia ─► cópia simples para a tela (só quando visível; sempre drenada)
```
- `RecorderService`: serviço em primeiro plano tipo **camera|microphone**, iniciado com o app visível (exigência do Android 14+). Notificação com **Gravar/Parar** e **Desligar**. Wake lock parcial durante a gravação.
- `CaptureEngine`: câmera, sessão, MediaRecorder, troca de arquivo sem parar (`setNextOutputFile`), métricas.
- `PreviewBlitter`: prévia; nenhum processamento de imagem.
- `MainActivity`: tela simples.

## Funções
| Função | Como | Confirmado no aparelho? |
|---|---|---|
| Volume para baixo com o app aberto | `dispatchKeyEvent` consome a tecla | não testado |
| Tela preta | camada preta, brilho mínimo, barras escondidas; toque 2× ou Voltar | não testado |
| Modo **Pronto** | serviço e câmera ficam ativos fora do app | não testado |
| Volume fora do app / tela apagada | `MediaSession` com `VolumeProvider` remoto; cada tecla é registrada no relatório | **hipótese** (depende do HyperOS) |
| Vibração 1× ao começar, 2× ao parar | `Vibrator` | não testado |
| Clarear (leve/forte) | curva `TONEMAP_MODE_CONTRAST_CURVE` no chip da câmera (`BrightCurve`) | não testado |
| Limpeza do chip | `NOISE_REDUCTION_MODE_HIGH_QUALITY`; opção de teste com a chave MediaTek `com.mediatek.nrfeature.3dnrmode` (tipo não documentado: tenta int32/byte; resultado lido de volta) | **hipótese** |
| Nitidez em movimento | AE da câmera parado; em movimento limita a exposição a 16,7 ms / 8,3 ms e sobe o ISO na mesma proporção (`ExposureCap`); movimento por `ShakeMeter` (vetor de rotação comparado com 250 ms antes + acelerômetro), troca só ao mudar de nível | não testado |
| Proteções | para e salva com temperatura crítica ou espaço < 150 MB; não começa com < 400 MB | não testado |
| Relatório persistente | `ReportStore` em arquivo privado; sobrevive ao fechar o app | não testado |

## Relatório por gravação
FPS real da câmera, maior intervalo entre quadros, nº de "engasgos" (>1,5 quadro), FPS com a tela apagada, e — lendo o MP4 depois — quadros e FPS **do arquivo**. Também ISO/exposição médios, fração com exposição curta e com movimento, estado da curva e do 3DNR, quem iniciou (botão, volume no app, volume fora do app, notificação).

## Verificação feita fora do aparelho
- 26 testes de unidade (FrameAnalyzer 8, ExposurePlanner 6, ShakeMeter 4, BrightCurve 3, ExposureCap 5).
- Compilação e lint (0 erros).

## Ainda não feito
- "Melhorar vídeo" depois de gravar (processamento sem pressa do MP4 salvo).
- O filtro ao vivo da 0.6/0.7 ficou no menu como experimental.
