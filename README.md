# Conversor HDR10

Aplicativo Android para analisar e futuramente converter vídeos entre SDR e HDR10 de 10 bits.

> **Estado atual — versão 0.6.0 em desenvolvimento:** seleção de vídeos, leitura de metadados básicos, inspeção de faixas de vídeo e diagnóstico preliminar de codecs HEVC Main 10/P010. A conversão de vídeo ainda não está implementada.

## O que já funciona

- Seleção de vídeo pelo seletor nativo do Android.
- Leitura assíncrona de nome, dimensões, duração e tipo de mídia.
- Inspeção das faixas com MediaExtractor.
- Leitura de codec, dimensões, frame rate, perfil, padrão de cor, transferência PQ/HLG/SDR e presença de metadados estáticos HDR.
- Diagnóstico de encoders HEVC Main 10, decoders HEVC Main 10 e indicação de entrada P010 em encoders compatíveis.
- Pré-verificação por resolução e FPS para decodificadores AVC/HEVC e codificadores AVC/HEVC Main 10.
- Retenção da permissão de leitura do vídeo selecionado, quando o provedor de arquivos permite.
- Núcleo matemático inicial de cor: PQ/ST 2084, transferência BT.709, matrizes Rec.709/Rec.2020 e tone mapping Reinhard básico.
- Shader OpenGL ES para HDR10 PQ/Rec.2020 → SDR BT.709, com compilação/linkagem em runtime.
- Renderer de um quadro sobre textura externa OES, com matriz de textura SurfaceTexture e parâmetros de luminância.
- Base EGL para superfície de entrada do MediaCodec encoder, com timestamp de apresentação e troca de buffers; seleção opcional de configuração RGB de 10 bits/alpha de 2 bits, verificando os tamanhos reais dos componentes retornados pelo EGL. O padrão continua sendo 8 bits. Essa seleção isolada não configura dataspace PQ/BT.2020 e não representa uma saída HDR10 completa. A opção PQ exige que o dispositivo anuncie EGL_KHR_gl_colorspace e EGL_EXT_gl_colorspace_bt2020_pq, e solicita o colorspace BT.2020 PQ na criação da superfície; isso ainda precisa ser validado em aparelhos reais.
- Formato de saída AVC SDR com sinalização BT.709, entrada por superfície, bitrate e FPS configuráveis.
- Construtor inicial de formato HEVC Main 10 com solicitação de perfil Main10 e sinalização BT.2020/ST 2084 PQ/faixa limitada; ainda depende de encoder compatível e validação de saída real.
- Wrapper inicial de encoder HEVC Main 10 com seleção por perfil, entrada Surface e suporte anunciado a resolução/FPS; ainda não está conectado ao pipeline de quadros/muxagem.
- Wrapper inicial de encoder AVC SDR: seleção de encoder por suporte a superfície/resolução/FPS, criação da superfície de entrada, drenagem de buffers de saída e sinalização de EOS.
- Sessão inicial de muxagem MP4 com registro de faixas, início controlado do contêiner, escrita de amostras com validação de limites e finalização/liberação segura.
- Alimentador inicial de amostras comprimidas: transfere um pacote por chamada do MediaExtractor para buffers de entrada do decoder, sinaliza EOS uma única vez e permite alternar alimentação com drenagem de saída.
- Drenador inicial de saída do decoder: libera um buffer por chamada diretamente para a Surface, informa timestamp, mudanças de formato e EOS sem copiar pixels para a CPU.
- Ponte de superfície de decoder para textura OES, com captura de timestamp e matriz de transformação.
- Leitura diagnóstica do dataspace da SurfaceTexture em Android 13+ (API 33), para ajudar a validar o espaço de cor efetivamente entregue pelo decoder. Esse valor não garante preservação da codificação RGB original.
- Ponte de quadro que coordena latch da textura, shader, timestamp de apresentação e envio do quadro à superfície EGL do encoder.
- Testes unitários das funções de cor executados pelo GitHub Actions antes da geração do APK.

## O que ainda não funciona

- SDR → HDR10: ainda não existe processamento de pixels nem codificação de saída.
- HDR10 → SDR: ainda não existe tone mapping.
- Exportação de arquivo, muxagem de áudio, progresso e cancelamento ainda não foram implementados. O alimentador e o drenador do decoder, wrapper AVC, ponte gráfica e sessão MP4 ainda não estão ligados por uma orquestração de transcodificação.

As funções matemáticas de cor são uma base isolada e ainda não estão conectadas ao processamento dos quadros. Não existe conversão funcional nesta versão. A identificação de um perfil ou metadado não prova que o dispositivo consiga executar todo o pipeline. A pré-verificação atual consulta suporte anunciado para resolução e frame rate, mas ainda não valida buffers, formato de cor efetivamente negociado, estabilidade térmica ou muxagem em uma conversão completa.

## Objetivo técnico

- SDR → HDR10: expansão visual real, com processamento de imagem e saída HEVC Main 10 sinalizada corretamente. Isso não recupera detalhes HDR ausentes na fonte.
- HDR10 → SDR: tone mapping real para faixa dinâmica SDR.
- Preservar áudio quando possível e nunca sobrescrever o original.
- Validar primárias, transferência, matriz, faixa de cor, profundidade de bits e metadados HDR10 no arquivo final.

## Arquitetura planejada

1. Inspeção de codecs e formatos de cor via Android MediaCodec.
2. Pipeline de leitura/decodificação com MediaExtractor e MediaCodec.
3. Processamento de cor e tone mapping em GPU/CPU conforme suporte validado. Já existe uma ponte de quadro que liga textura OES, renderer e superfície EGL do encoder, além de um alimentador e drenador iniciais do decoder, um wrapper inicial de encoder AVC SDR e uma sessão de muxagem MP4. Ainda falta conectar os componentes, orquestrar os ciclos de entrada/saída, sincronizar áudio e vídeo, produzir o arquivo e validar o resultado.
4. Codificação HEVC Main 10 ou SDR e muxagem com MediaMuxer.
5. Verificação dos metadados do arquivo gerado e testes em aparelhos reais.

O projeto não depende de FFmpegKit neste momento. Qualquer dependência externa futura deverá passar por avaliação de manutenção, licença, artefatos e compatibilidade.

## Requisitos de desenvolvimento

- JDK 17
- Android SDK Platform 35
- Gradle 8.11.1
- Android Studio recente

Compilar com:

```bash
gradle assembleDebug
```

## Aviso sobre SDR → HDR

Apenas sinalizar um arquivo SDR como HDR10 não o converte. A implementação deverá transformar os pixels, converter corretamente o espaço de cor e produzir sinalização HDR coerente. O app deverá identificar claramente qualquer expansão estética em vez de apresentá-la como recuperação de HDR original.

## Licença

A definir antes da distribuição pública.
