# Vision 0.6 / 0.7 — gravador noturno com processamento em GPU

> **21/12/2026.** Primeira versão com processamento noturno próprio. Classificação de cada afirmação, conforme a regra do projeto: **implementado no código**, **verificado fora do aparelho** (compilação, testes, simulação) ou **não testado no Redmi 15C**. Nada aqui foi ainda validado fisicamente no aparelho.

## 1. O que mudou

| Antes (Lab 0.5) | Agora (0.6) |
|---|---|
| Tela de diagnóstico com muitos campos | Tela única: prévia em tela cheia, botão de gravar, filtro, lanterna, movimento rápido |
| `MediaRecorder` grava o que o sensor entrega | Quadros passam pela GPU, são processados e só então codificados (`MediaCodec` + `MediaMuxer`) |
| Sem processamento de imagem | Redução de ruído temporal com compensação de movimento, espacial, ganho e tom |
| — | Lab 0.5 mantido inteiro como **Modo laboratório** (menu ⋮), sem alteração de comportamento |

Pacote e `applicationId` mantidos (`com.nightcapture.lab`); `versionName 0.6.0`, `versionCode 6`.

## 2. Arquitetura implementada

```text
Camera2 (traseira, TEMPLATE_RECORD, AE auto, 24 ou 30 FPS fixos, AF vídeo contínuo, lanterna opcional)
   │  uma única saída: SurfaceTexture 1280x720 (sessão não muda ao gravar)
   ▼
NightRenderer (thread "vision-gl", EGL + OpenGL ES 3)
   1. INPUT     OES -> RGB linear em textura RGBA16F (meia precisão)
   2. ANALYSIS  -> imagem de luma 1/8 (90x160) lida pela CPU
        FrameAnalyzer (Java puro, testado):
          · estatística de brilho -> indicador de luz (sem sinal / pouca / ok)
          · deslocamento global entre quadros (busca grossa em 1/16 + refino em 1/8 + subpixel)
          · ganho digital e nível de preto suavizados
   3. TEMPORAL  histórico realinhado pelo deslocamento; média recursiva com peso por pixel:
                diferença de luma/cor acima do ruído esperado => movimento real => usa o quadro atual
   4. FINISH    filtro bilateral (preserva bordas, mais forte onde há pouco histórico),
                limpeza de cor, ganho, preto, compressão de altas luzes, saturação menor no escuro
   5. OUTPUT    tela (ajuste sem corte) e codificador H.264 1280x720 8 Mbps, rotação 90° no MP4
   ▼
MediaStore Movies/Vision, IS_PENDING até finalizar; falha => arquivo apagado
```

Arquivos: `MainActivity` (interface e ciclo de vida), `NightCamera`, `NightRenderer`, `NightShaders`, `FrameAnalyzer`, `ProcessedVideoEncoder`, `EglCore`; `LabActivity` + `Diagnostic` = Lab 0.5.

### Parâmetros por nível

| | Normal | Forte |
|---|---|---|
| Peso mínimo do quadro novo (≈ quadros somados) | 0,25 (≈4–7) | 0,125 (≈8–15) |
| Tolerância de ruído antes de considerar movimento | 0,030 | 0,040 |
| Força do filtro espacial | 1,0 | 1,6 |
| Ganho digital máximo | 4× | 8× |

**Desligado** grava o quadro da câmera sem processamento, pelo mesmo caminho (GPU → codificador).

### Por que estas escolhas

- **24 FPS automáticos por padrão:** nas rodadas do Lab 0.4/0.5, 24 FPS deu exposição de ~41,7 ms e ISO ~7025, igual a 15/20 FPS e mais fluido; 30 FPS dá ~33,3 ms. Fica como opção "Movimento rápido".
- **GPU e não CPU/YUV:** o Helio G81 tem CPU fraca para 720p em tempo real; a GPU Mali recebe o quadro sem cópia (`SurfaceTexture`) e o mesmo resultado vai para a tela e o codificador.
- **Sem IA generativa:** a regra do projeto proíbe inventar detalhes. Tudo aqui só soma luz que a câmera realmente captou em quadros vizinhos.
- **Sem gravação dupla (original + processado):** evita risco de banda/calor. A comparação é feita segurando a tela ou gravando com o filtro Desligado.
- **Câmera nunca reconfigura ao gravar:** o Lab 0.5 recriava a sessão ao iniciar o vídeo; agora gravar só liga o codificador, o que elimina uma fonte de travamento.

## 3. Verificação feita (fora do aparelho)

| Verificação | Resultado |
|---|---|
| `assembleDebug` com SDK 35 / build-tools 35 | APK gerado |
| `testDebugUnitTest` (`FrameAnalyzerTest`, 8 testes) | 8/8: deslocamento inteiro e subpixel, cena parada, ruído puro rejeitado, mudança de exposição não vira movimento, classificação de luz com os valores ESC01/ESC02, ganho suave e limitado |
| `lintDebug` | 0 erros (avisos de estilo/orientação, iguais ao código anterior) |
| Compilação dos 6 shaders GLSL ES 3.00 | OK (WebGL2/ANGLE no Chromium) |
| Simulação do pipeline completo (mesmos shaders + mesma lógica, 40 quadros 360×640, cena escura com ruído de sensor, panorâmica de 5 px/quadro) | PSNR em relação à cena sem ruído, mesmo ganho: |

| Situação | Sem filtro | Normal | Forte |
|---|---:|---:|---:|
| Câmera parada | 25,8 dB | 38,3 dB | 38,0 dB |
| Durante a panorâmica | 23,6 dB | 36,7 dB | 36,9 dB |
| Logo após parar | 23,4 dB | 34,9 dB | 35,2 dB |

Cerca de **+11 a +13 dB** (ruído ~4× menor) inclusive em movimento, sem rastro visível nas letras e bordas na inspeção das imagens. **A simulação não substitui o aparelho:** o ruído real do Redmi, o processamento interno do HAL MediaTek e o desempenho da GPU Mali-G52 podem mudar os números.

Limitação conhecida da estimativa de movimento: com deslocamentos fracionários, cada quadro pode errar até ~±0,3 px da imagem de análise (≈±2,4 px no vídeo); a média é correta e o detector por pixel absorve o erro nas bordas.

## 4. Riscos ainda não medidos no Redmi 15C

1. **Desempenho da GPU:** se a 720p não sustentar 24 FPS no Forte, o app cai para Normal sozinho. O HUD mostra `fps` e `ms/quadro`.
2. **Orientação do vídeo:** a rotação é deduzida da matriz da `SurfaceTexture`; confirmar que o MP4 abre em pé na Galeria.
3. **Lanterna:** o HAL precisa aceitar `FLASH_MODE_TORCH` na sessão de vídeo.
4. **Calor/bateria** em gravações de 5–10 min.
5. **Cores/níveis do codificador** (faixa limitada BT.601): comparar com o Lab.

## 5. Primeiro teste físico recomendado (curto)

1. Instalar a 0.6 e abrir. Conferir prévia em pé, sem tela preta.
2. No quarto com pouca luz: gravar ~20 s com **Normal**, ~20 s com **Forte** e ~20 s com **Desligado**, mesmo percurso, girando o celular devagar e depois rápido.
3. Repetir uma vez com a **Lanterna**.
4. Conferir na Galeria (Movies/Vision): vídeos em pé, fluidos, sem travadas ou rastros.
5. Menu ⋮ → **Exportar relatório técnico (JSON)** e enviar junto com os MP4 originais. O relatório traz, por vídeo: FPS médio, ms por quadro, ganho, fração de tempo sem luz, temperatura no início e no fim.

## 6. Versão 0.7 (22/12/2026) — correções após o primeiro teste físico

O [teste da 0.6](../RESULTADOS/RODADA_2026-12-22/TESTE_VISION_0_6.md) mostrou ~99 ms por quadro (≈8 FPS com filtro) e borrão de movimento causado pela exposição longa. Mudanças (**implementado no código; não testado no Redmi**):

**Nitidez — exposição própria que acompanha o movimento (`ExposurePlanner`, `NightCamera`):**
- A exposição automática da câmera mede a cena por ~20 quadros; depois o app assume em modo manual.
- Mantém a mesma luz total (exposição × ISO), mas limita o tempo de exposição para que o borrão fique em até **3 px** (ou **1,5 px** com "Movimento rápido"). Ex.: girar a 20°/s ≈ 380 px/s → exposição ~8 ms com ISO maior.
- Velocidade medida pelo **sensor de rotação** (sem atraso, funciona no escuro) e pelo **deslocamento da imagem**; usa o maior. Encurta na hora e alonga devagar.
- Tempos múltiplos de 8,33 ms (rede 60 Hz; 10 ms se a câmera detectar 50 Hz) para lâmpadas não piscarem em faixas.
- ISO limitado a 12800; o que faltar de brilho vira ganho digital, e o filtro temporal remove o ruído extra onde a imagem está parada.
- Sem controle manual oferecido pela câmera, volta para a exposição automática.

**Velocidade:**
- Shaders em meia precisão (mediump) e sem `exp()` por amostra; filtro espacial com 4 vizinhos em vez de 8.
- Quadro da câmera guardado em 8 bits (como chega) em vez de 16; só o histórico continua em 16 bits.
- Prévia desenhada a 720 px de largura (antes, resolução cheia da tela, ~2,8× mais pixels) e ampliada pelo hardware de vídeo.
- Rebaixamento automático em 2,5 s: Forte → Normal → **Normal leve** (sem filtro espacial). O HUD mostra "leve".

**Rastros:**
- Teste de movimento sem suavização, que detecta objetos finos (cabos, bordas).
- Se o alinhamento não for confiável ou o salto for grande, o filtro passa a confiar mais no quadro atual.

**Relatório:** por gravação, agora também exposição média, ISO médio, velocidade média de movimento, se a exposição manual estava ativa, se entrou no modo leve e a fração do tempo abaixo do FPS pedido.

**Verificação:** 14 testes (8 `FrameAnalyzer` + 6 `ExposurePlanner`), lint 0 erros, shaders compilados; simulação com os shaders novos: 38,1 dB parado / 36,5 dB em movimento no Normal (0.6: 38,3 / 36,7), ou seja, mesma qualidade com bem menos trabalho de GPU. **O ganho real de FPS só pode ser medido no Redmi.**
