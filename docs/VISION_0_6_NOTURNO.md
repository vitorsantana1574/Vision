# Vision 0.6 — gravador noturno com processamento em GPU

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
