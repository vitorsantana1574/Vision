# Vision 0.7 | Gravador noturno para Redmi 15C

Aplicativo pessoal, **offline**, para **gravar vídeo no escuro com o celular na mão e em movimento**. Sem internet, sem microfone, sem localização.

## Como usar (versão 0.7)

1. Abra o **Vision**. A imagem da câmera ocupa a tela.
2. Toque no **botão vermelho** para gravar; toque de novo para parar. O vídeo vai para a Galeria, em **Movies/Vision**.
3. **Filtro noturno**: *Normal* (padrão) clareia e limpa o chuvisco; *Forte* limpa mais, para lugares muito escuros; *Desligado* grava sem processamento.
4. **Segure o dedo na imagem** para ver como ela seria sem o filtro.
5. **Lanterna**: no escuro total nenhum filtro cria imagem; o aviso vermelho "Luz insuficiente" indica quando ligar.
6. **Movimento rápido**: grava a 30 quadros/s (mais nítido ao virar rápido, porém mais escuro). Desligado = 24 quadros/s, o melhor equilíbrio medido nos testes.
7. Menu **⋮**: *Como usar*, *Exportar relatório técnico (JSON)* e *Modo laboratório* (o diagnóstico antigo 0.5, mantido como referência e plano B).

## O que o app faz (implementado no código)

Processamento em tempo real na GPU (OpenGL ES 3, anunciado como 3.2 no Redmi 15C), aplicado à prévia **e ao MP4**:

- **Redução de ruído temporal com compensação de movimento**: junta vários quadros seguidos; o deslocamento da mão é medido a cada quadro e o histórico é realinhado antes da média. Onde algo se move de verdade, o filtro usa o quadro atual (sem rastro/fantasma).
- **Redução de ruído espacial** que preserva bordas, mais forte nas áreas em movimento; limpeza extra das manchas coloridas.
- **Ganho digital automático e suave** (até 4× no Normal, 8× no Forte), nível de preto e compressão de luzes fortes.
- **Indicador de luz** baseado nos limites medidos nos testes ESC01/ESC02.
- Câmera em **24 FPS automáticos** (exposição ~41,7 ms medida no Lab 0.4/0.5), foco contínuo de vídeo, lanterna opcional; gravação **H.264 720p, 8 Mbps, sem áudio**.
- Proteções: se o celular esquentar, o filtro Forte cai para Normal e, em temperatura crítica, a gravação é encerrada e salva; se o celular não acompanhar o Forte, o app muda sozinho para Normal; MP4 com falha é descartado, nunca fica corrompido na Galeria.

Detalhes técnicos, simulação e plano de teste: [**docs/VISION_0_6_NOTURNO.md**](docs/VISION_0_6_NOTURNO.md).

- **Exposição que acompanha o movimento (0.7):** quando o celular balança, o tempo de exposição encurta para a imagem sair nítida (o ISO sobe e o filtro limpa o ruído); parado, volta a captar mais luz.

**Situação:** a 0.6 foi testada no Redmi em 22/12 ([resultado](RESULTADOS/RODADA_2026-12-22/TESTE_VISION_0_6.md)): funcionou, mas ficou lenta (~8 FPS com filtro) e com borrão de movimento. A **0.7** corrige os dois pontos no código; **ainda precisa de teste no aparelho**.

**Não faz:** enxergar sem nenhuma luz chegando ao sensor, IA que "inventa" detalhes, estabilização de imagem, áudio, gravação em segundo plano, infravermelho.

## Documentação para Claude e continuidade do projeto

1. [**PROJETO_VISION_PARA_CLAUDE.md**](docs/PROJETO_VISION_PARA_CLAUDE.md) — finalidade, histórico, experimentos, limitações, regras de privacidade.
2. [**ARQUITETURA_VISION.md**](docs/ARQUITETURA_VISION.md) — arquitetura de captura, desenho do processamento noturno, riscos e marcos.
3. [**VISION_0_6_NOTURNO.md**](docs/VISION_0_6_NOTURNO.md) — o que a 0.6 implementa, como foi verificado e como testar no aparelho.

## Modo laboratório (Lab 0.5, mantido dentro do app)

- Câmera **traseira** via Camera2, prévia e captura JPEG.
- MP4 **sem áudio** com seletor **720p / 1080p**, **H.264 / HEVC**, **10 / 15 / 20 / 24 / 30 FPS**; perfis **Automático** e **Manual** (ISO/exposição).
- Telemetria por vídeo (ISO, exposição, FPS do sensor, AE/AF/AWB, foco, movimento, estado térmico) exportável em JSON/CSV.
- Fotos e vídeos em `Pictures/VisionLab` e `Movies/VisionLab`.

## Registros permanentes de testes

- [**RELATÓRIO CONSOLIDADO: vídeo, fotos, conclusões e limitações**](RESULTADOS/RELATORIO_CONSOLIDADO.md)
- [**Status dos testes: concluídos e pendentes**](RESULTADOS/STATUS_TESTES.md)
- [Medições por vídeo, CSV](RESULTADOS/videos_medicoes.csv)
- [Medições por fotografia, CSV](RESULTADOS/fotos_medicoes.csv)
- [Amostras da câmera Camera2 com tempo relativo, CSV](RESULTADOS/amostras_camera_sanitizadas.csv)
- [Inventário técnico Camera2/codec sanitizado, JSON](RESULTADOS/inventario_camera_sanitizado.json)

O GitHub é **público**: os MP4/JPEG originais não são enviados e não devem ser publicados aqui. Os registros preservam medições e observações técnicas, mas não substituem o material original para reprocessamento futuro.

## Rodadas de resultados já registradas

- [**Rodada 24/11: três gravações automáticas a 30 FPS e um JPEG**](RESULTADOS/RODADA_2026-11-24/RELATORIO.md)
- [**Medições relativas de 456 amostras Camera2**](RESULTADOS/RODADA_2026-11-24/amostras_sensor_relativas.csv)
- [**Histórico consolidado de todas as rodadas**](RESULTADOS/RELATORIO_CONSOLIDADO.md)
- [**Tabela de acompanhamento dos próximos testes**](RESULTADOS/STATUS_TESTES.md)

O GitHub é **público**. Somente medições e análise são registradas aqui. Não enviar vídeos, fotos, frames extraídos ou timestamps absolutos.

## Resultados da comparação FPS (Lab 0.4)

- [**RELATÓRIO: A01/A02/A04 + vídeo extra + fotografia**](RESULTADOS/RODADA_2026-11-24/RELATORIO_COMPARACAO_FPS_LAB04.md)
- [**Dados Camera2 sanitizados (488 amostras)**](RESULTADOS/RODADA_2026-11-24/amostras_fps_0_4_sanitizadas.csv)
- [**Status da matriz de testes**](RESULTADOS/STATUS_TESTES.md)

**Resultado provisório:** 24 e 15 FPS automáticos entregaram a mesma exposição de ~41,7 ms e ISO 7025, enquanto 30 FPS entregou 33,3 ms/ISO 8200. 24 FPS será investigado como bom equilíbrio para movimento. A telemetria de foco exige cautela em cenas extremamente escuras. A versão 0.5 foi testada fisicamente com vídeos e diagnósticos no Redmi 15C; o processamento noturno ainda não foi construído.

## Protocolo de testes
O documento **[PROTOCOLO_DE_TESTES.md](PROTOCOLO_DE_TESTES.md)** lista **todos os ensaios, configurações e critérios**: variação de FPS, ISO, exposição, resolução, codec, mudanças bruscas de luminosidade, foco, movimento, durabilidade e comparação com câmera Xiaomi.

Os testes anteriores confirmaram captura manual de **ISO 6400/exposição 66 ms/15 FPS** e gravações automáticas a 20/24/30 FPS. O Lab 0.5 foi testado no aparelho, mas combinações ainda não ensaiadas (especialmente processamento em tempo real) não devem ser tratadas como garantidas.

## Obter e instalar o APK

1. Abra [Releases do Vision](https://github.com/vitorsantana1574/Vision/releases) e baixe o APK mais recente no celular (ou, em [Actions](https://github.com/vitorsantana1574/Vision/actions), **Vision Lab - build APK > Artifacts > VisionLab-debug-APK**, e extraia `app-debug.apk`).
2. Toque no arquivo baixado e permita instalar. O ícone se chama **Vision**; no relatório JSON confira `appVersion: 0.6.0`.
3. **Limpar versões antigas:** em [Actions](https://github.com/vitorsantana1574/Vision/actions) → **Limpar versões antigas** → *Run workflow*. Com *simular* ela só lista o que apagaria; com *apagar* remove as releases, tags e arquivos de compilação antigos e mantém só a versão atual. Vídeos, fotos e código não são tocados.
4. **Caso a instalação como atualização falhe:** cada build de teste pode ter uma assinatura diferente. Exporte relatórios que queira guardar, desinstale somente o app antigo e instale o novo. Os vídeos e fotos na Galeria continuam guardados.

**Android:** mínimo API 35, compilado com Android SDK 35, Java 17, Gradle 8.9; testado em CI com compilação e Android Lint, **sem teste instrumentado no Redmi 15C**.

## Referências técnicas
- https://developer.android.com/reference/android/hardware/camera2/CameraCharacteristics
- https://developer.android.com/reference/android/hardware/camera2/CaptureRequest
- https://developer.android.com/reference/android/media/MediaRecorder

**Aviso:** nenhum software recupera detalhes reais de regiões onde o sensor não registrou luz suficiente.
