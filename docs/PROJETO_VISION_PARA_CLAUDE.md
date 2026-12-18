# Vision — visão geral, histórico e passagem de contexto para o Claude

> **Estado verificado no código e nos relatórios do GitHub em 06/12/2026.** Este documento é o ponto de entrada para outra LLM continuar o projeto. Leia junto com [ARQUITETURA_VISION.md](ARQUITETURA_VISION.md). Os relatórios técnicos são a fonte dos números; este arquivo não substitui os dados originais já analisados.

## 1. O que é o Vision

**Vision** é um aplicativo Android **pessoal, para uso de uma única pessoa**, planejado para melhorar **GRAVAÇÕES EM VÍDEO EM AMBIENTES MUITO ESCUROS, COM O CELULAR NA MÃO E EM MOVIMENTO**. A fotografia é secundária. O foco é obter detalhes reais, legibilidade e estabilidade enquanto o usuário anda, vira o celular, aproxima/afasta a câmera ou acompanha objetos. Não otimizar apenas para celular parado ou fotos com exposição longa.

Hardware-alvo já ensaiado: **Xiaomi Redmi 15C, modelo 25078RA3EL, Android 16, HyperOS 3**, processador MediaTek. O projeto não precisa atender aparelhos genéricos antes de funcionar bem nesse dispositivo. **Aplicativo offline, interface em português brasileiro**, sem conta, nuvem ou envio automático de conteúdo.

O Vision terá duas frentes claramente separadas:
1. **Pouca luz ainda detectável:** explorar exposição e processamento real do sinal, com redução de ruído espacial/temporal sensível ao movimento, realce cuidadoso de sombras e correção de cor, com foco em **vídeo em tempo real**.
2. **Sinal luminoso insuficiente/escuridão extrema:** indicar a limitação com transparência; para ver objetos reais é preciso adicionar iluminação detectável. Investigar *separadamente* iluminação visível fraca e, futuramente, câmera USB UVC sensível a infravermelho + emissor IR, condicionados a validação do hardware.

**Nunca afirmar que software sozinho consegue enxergar objetos sem luz chegando ao sensor**, nem que consegue atravessar tecido opaco. IA generativa pode criar detalhes plausíveis inexistentes; isso não constitui uma captura fiel e não deve ser apresentada como visão real.

## 2. O que JÁ foi construído (confirmado no repositório)

**Versão atual do código: Vision Lab 0.5.0, protótipo de diagnóstico, não o Vision noturno final.**

- Aplicativo Android nativo **Java 17 / Camera2**, um módulo `app`. Código em `app/src/main/java/com/nightcapture/lab/`.
- `MainActivity.java`: prévia `TextureView`, câmera traseira escolhida pelo maior array de pixels, controles de modo, resolução, codec, FPS, ISO/exposição; câmera JPEG auxiliar; captura/gravação e exportação.
- Gravação local MP4 via `MediaRecorder`, `H.264/AVC` ou `H.265/HEVC`, seletor `720p/1080p`, `10/15/20/24/30 FPS`; FPS solicitado **não é garantia de FPS real**.
- Controles **Automático** e **Manual ISO/exposição** via Camera2; o tempo de exposição de vídeo manual é limitado ao intervalo do quadro. **Os campos ISO/exposição são ignorados quando modo Automático está selecionado**, mesmo que preenchidos e registrados como solicitados.
- Botão para fotografia JPEG e persistência na Galeria via **MediaStore**, em `Pictures/VisionLab` e `Movies/VisionLab`.
- `Diagnostic.java`: inventário de câmeras, intervalos ISO/exposição, FPS, codecs, extensões, capacidades gráficas, sensores e versão. Capacidades **anunciadas pela Camera2 não comprovam funcionamento real**.
- Eventos e amostras de ISO, tempo de exposição, duração do frame, FPS do sensor, estados AE/AF/AWB, distância de foco reportada; sensores de movimento (acelerômetro, giroscópio se houver e mudanças angulares do `TYPE_ROTATION_VECTOR`), além de status térmico pontual. Exportação manual em **JSON** e **CSV**.
- `GitHub Actions` para **assembleDebug**, **testDebugUnitTest + lintDebug** e publicação experimental de APK 0.5 em Releases; os testes físicos e relatórios feitos no aparelho complementam o CI.
- Há histórico sanitizado e verificável em `RESULTADOS/`, com métricas por vídeo, relatórios de rodadas e estado dos testes.

**O que NÃO existe ainda:** algoritmo próprio de clareamento/denoise noturno em vídeo, pipeline YUV de processamento em tempo real, estabilizador digital próprio, gravação processada, IA de visão noturna, áudio, gravação em segundo plano, câmera externa UVC/IR, controle manual de foco na UI e validação longa de temperatura/bateria. Os perfis de interface `Detalhes` e `Movimento` **ainda não aplicam filtros de imagem diferentes**; não os anunciar como recursos prontos. O `Low Light Boost` não é anunciado pelo aparelho e o código faz fallback.

## 3. O que os testes descobriram

Os relatórios são cumulativos. Dados principais observados em vídeos **automáticos** na câmera traseira do Redmi:

| FPS solicitado | ISO mediano típico | Exposição mediana | Interpretação |
|---|---:|---:|---|
| 15 | 7.025 | ~41,668 ms | Baixa fluidez; não houve mais exposição que 24 FPS nas rodadas comparáveis |
| 20 | 7.025 | ~41,668 ms | Não aumentou exposição frente a 24 FPS |
| **24** | **7.025** | **~41,668 ms** | **Candidato provisório** de baseline por preservar exposição e fluidez |
| 30 | 8.200 | ~33,299 ms | Alternativa para movimento mais rápido; menos tempo de exposição por quadro |

Esses valores **não provam qualidade relativa por si sós**: as cenas, intensidade da luz, distância, giro e foco nem sempre foram idênticos. Estado AF=6 significa que o foco passivo não foi encontrado naquele instante, **não** porcentagem de quadros comprovadamente desfocados. O campo de distância focal reportado apresentou valores negativos/inconsistentes, que não podem virar metros sem validação.

**Movimentação:** o Redmi 15C analisado **não anuncia giroscópio físico**, mas anuncia acelerômetro e vetor de rotação virtual. O Lab 0.5 registrou diferenças angulares relativas `rotation_step_deg`; não tratá-las como velocidade angular calibrada nem como estabilização implementada.

**ESCURIDÃO EXTREMA SOB TECIDO:** em um teste da câmera Xiaomi `175723`, no trecho ~5–6,5 s, ~98–99% dos pixels tinham luminância <10/255, com média por quadro ~5/255. Realce matemático revelou predominantemente ruído, não objetos reais identificáveis com confiança. Não é medição física de zero fótons.

**ESC01 × ESC02 — comparação com e sem luz auxiliar, versão Lab 0.5:**
- **ESC01, arquivo analisado `175724`:** 582 quadros, 24,298 s, ~23,953 FPS, ISO mediano 7025, exposição 41,668 ms. Luminância cinza média amostrada **3,754/255**; **98,633%** dos pixels <10.
- **ESC02, arquivo analisado `175725`:** 700 quadros, 29,230 s, ~23,948 FPS, ISO mediano 7025, exposição 41,668 ms. Luminância média **22,098/255**; **35,600%** dos pixels <10.
- Em ESC02 ficaram visíveis contornos/texturas antes ilegíveis, mas **a luz e o enquadramento variaram**; não temos lux medido e o fator de brilho digital (~5,89×) **não é ganho de algoritmo nem sensibilidade física quantificada**.
- Dados da rodada: [relatório](../RESULTADOS/RODADA_2026-12-06/RELATORIO_ESC01_ESC02_LUZ_AUXILIAR.md), [260 amostras Camera2](../RESULTADOS/RODADA_2026-12-06/ESC01_ESC02_camera2_amostras.csv), [1.035 amostras de movimento](../RESULTADOS/RODADA_2026-12-06/ESC01_ESC02_movimento_amostras.csv), [55 medições por segundo](../RESULTADOS/RODADA_2026-12-06/ESC01_ESC02_luminancia_por_segundo.csv).

Leituras de capacidades da traseira: Camera2 ID `0`, ISO reportado `50–16000`, f/1.8 reportada, **Low Light Boost=false, extensão Night ausente e estabilização/OIS padrão anunciada apenas OFF**. API anunciada não equivale a sensor efetivo em todas as configurações.

## 4. Limitações, bugs e cuidados já conhecidos

- Problemas antigos de JPEG na combinação de streams e `ConcurrentModificationException` ao exportar foram tratados no laboratório; há relatórios das primeiras versões com os erros e das seguintes com exportação bem-sucedida.
- Os testes denominados **B07 e B09** inicialmente enviados tinham ISO/exposição digitados, porém **modo AUTO**: não os registrar como ensaios manuais concluídos. Consultar [STATUS_TESTES](../RESULTADOS/STATUS_TESTES.md).
- O código atual grava a partir de `MediaRecorder` e não possui `ImageReader` YUV de vídeo para filtros. Implementar processamento exige **nova arquitetura de fluxo de quadros**, não adicionar simplesmente um filtro após o MP4 já gravado.
- O laboratório encerra a gravação no `onPause()` e não grava com app em segundo plano. Não prometer gravação com tela apagada. Reprodução/estabilidade de arquivos longos não está validada.
- O estado térmico `0` registrado no início/fim de vídeos curtos **não prova** robustez após 5–15 min.
- O APK público é **debug**; assinaturas de debug podem variar entre runners do GitHub. Pensar em estratégia de assinatura de testes consistente, **sem incluir chaves privadas no repositório**.
- No CSV exportado pelo Lab existem **timestamps absolutos**, e no JSON eventos incluem nomes de gravações. **Sanitizar tudo antes de fazer commit público.** Nenhum dado pessoal/sensível, localização, caminho privado, mídia original, frame extraído, miniatura ou áudio deve ir ao GitHub.

## 5. Instruções explícitas ao Claude / qualquer próxima LLM

1. **Ler estes dois arquivos primeiro:** `docs/PROJETO_VISION_PARA_CLAUDE.md` e `docs/ARQUITETURA_VISION.md`.
2. **Ler o código real** em `MainActivity.java`, `Diagnostic.java`, o Manifest e os workflows. Não tratar arquitetura proposta como funcionalidade implementada.
3. **Consultar os testes antes de recomendar mudanças:** `RESULTADOS/RELATORIO_CONSOLIDADO.md`, `RESULTADOS/STATUS_TESTES.md`, `PROTOCOLO_DE_TESTES.md` e o estudo ESC01/ESC02.
4. **Não quebrar o motor de captura estável:** trabalhar incrementalmente, criar testes, preservar `MediaStore`, fallback para gravação sem processamento e os identificadores usados pelos relatórios. Para mudanças estruturais, usar branch própria/PR e preservar `main` funcionando.
5. **Não inflar escopo** com funções sociais, contas, servidores, design de marketing ou fotos sofisticadas. O produto será de uso pessoal; foco na **gravação noturna real durante movimento**.
6. **Não prometer física impossível:** sem luz detectável, sem imagem fiel. IR/UVC é trilha separada, exigindo hardware e testes de compatibilidade no Redmi.
7. Atualizar documentação e relatório de testes **somente com fatos verificados**. Não apagar históricos antigos para "enxugar" o repo; evitar arquivos duplicados inúteis.
8. **Regra essencial de privacidade:** o repositório é PÚBLICO e guarda **somente análise e medidas sanitizadas**, nunca MP4/JPEG/frames/áudio. O usuário pode apagar anexos da conversa após confirmar as métricas persistidas; isso perde a possibilidade de reprocessar pixels antigos.
9. Ao terminar cada fase, deixar **um resumo para o Claude e para o usuário** nos documentos, contendo alterações, limites, testes executados, falhas, próximos passos e referências aos commits. Não afirmar teste físico sem rodar no aparelho.

## 6. Próxima ação recomendada

**Começar a prova de conceito (PoC) de processamento noturno no próprio app**, em vez de solicitar dezenas de vídeos equivalentes.

Plano mínimo: (a) isolar a captura atual mantendo fallback; (b) criar pipeline de entrada de quadros YUV e prévia processada experimental; (c) aplicar realce de sombra conservador e denoise espacial simples; (d) instrumentar FPS/latência/temperatura; (e) avançar para denoise temporal **com detecção/mascara de movimento**, evitando rastro/ghosting; (f) depois gravar de fato o resultado processado em MP4, com integridade/avaliação A/B. **Nenhuma dessas etapas é entrega existente hoje.**

No primeiro protótipo, o objetivo não é uma imagem espetacular artificial: é **ganho verificável em detalhe útil** sem criar objetos e sem degradar movimento, FPS ou gravação. Usar os dados ESC01/ESC02 como referência histórica e executar novos testes A/B após instalar o algoritmo. Ver responsabilidades e riscos técnicos em [ARQUITETURA_VISION.md](ARQUITETURA_VISION.md).

## 6.1 Atualização após a pesquisa de dezembro/2026

- Pesquisa do aparelho e plano priorizado de 10 passos: [reports/Visão noturna Redmi 15C.md](../reports/Visão%20noturna%20Redmi%2015C.md). Achados principais: Redmi 15C **4G** com Helio G81-Ultra / Mali-G52 MC2; sensor provável Samsung S5KJNS (inferido, confirmar); saída Camera2 até 2560×1920; o novo M1 passa a ser gravação GL pass-through (PRIV → SurfaceTexture → GLES → MediaCodec/MediaMuxer).
- **Passo 1 (implementado, não testado no aparelho):** diagnóstico ampliado na versão 0.5.1. Detalhes e procedimento: [PASSO_01_DIAGNOSTICO_AMPLIADO.md](PASSO_01_DIAGNOSTICO_AMPLIADO.md).

## 7. Referências internas para retomada

- [README atual](../README.md)
- [Arquitetura e mapa de módulos](ARQUITETURA_VISION.md)
- [Protocolo de testes](../PROTOCOLO_DE_TESTES.md)
- [Histórico consolidado](../RESULTADOS/RELATORIO_CONSOLIDADO.md)
- [Status das etapas](../RESULTADOS/STATUS_TESTES.md)
- [Tabela de medidas por vídeo](../RESULTADOS/videos_medicoes.csv)
- [Inventário Camera2 sanitizado](../RESULTADOS/inventario_camera_sanitizado.json)
- [Relatório escuridão sob tecido](../RESULTADOS/RODADA_2026-12-06/TESTE_ESCURIDAO_CAMISA.md)
- [ESC01/ESC02, testes de iluminação adicional](../RESULTADOS/RODADA_2026-12-06/RELATORIO_ESC01_ESC02_LUZ_AUXILIAR.md)
- [GitHub Actions](../.github/workflows/android-apk.yml) / [Lint e testes](../.github/workflows/android-quality.yml)

**Regra de leitura:** este documento é a fotografia do estado do projeto em 06/12/2026. Toda mudança posterior deve atualizar o registro, citando o commit que a implementou.
