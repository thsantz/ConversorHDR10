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
- Shader OpenGL ES para HDR10 PQ/Rec.2020 → SDR BT.709 e shader para SDR BT.709 → HDR10 PQ/Rec.2020, ambos com compilação/linkagem em runtime.
- Renderer de um quadro sobre textura externa OES, com matriz de textura SurfaceTexture e parâmetros de luminância.
- Base EGL para superfície de entrada do MediaCodec encoder, com timestamp de apresentação e troca de buffers; seleção opcional de configuração RGB de 10 bits/alpha de 2 bits, verificando os tamanhos reais dos componentes retornados pelo EGL. O padrão continua sendo 8 bits. Essa seleção isolada não configura dataspace PQ/BT.2020 e não representa uma saída HDR10 completa. A opção PQ exige que o dispositivo anuncie EGL_KHR_gl_colorspace e EGL_EXT_gl_colorspace_bt2020_pq, e solicita o colorspace BT.2020 PQ na criação da superfície; isso ainda precisa ser validado em aparelhos reais.
- Formato de saída AVC SDR com sinalização BT.709, entrada por superfície, bitrate e FPS configuráveis.
- Construtor inicial de formato HEVC Main 10 com solicitação de perfil Main10 e sinalização BT.2020/ST 2084 PQ/faixa limitada; ainda depende de encoder compatível e validação de saída real.
- Wrapper inicial de encoder HEVC Main 10 com seleção por perfil, entrada Surface e suporte anunciado a resolução/FPS; ainda não está conectado ao pipeline de quadros/muxagem.
- Wrapper inicial de encoder AVC SDR: seleção de encoder por suporte a superfície/resolução/FPS, criação da superfície de entrada, drenagem de buffers de saída e sinalização de EOS.
- Ponte inicial encoder AVC → muxer MP4: registra a faixa de áudio opcional antes do início, adiciona a faixa de vídeo ao receber INFO_OUTPUT_FORMAT_CHANGED, inicia o muxer quando ambas estiverem prontas e grava/libera cada buffer AVC em segurança. Ainda não está conectada à UI nem ao decoder/GPU; a cópia de áudio continua sendo conduzida separadamente pelo worker.
- Ponte inicial encoder HEVC Main 10 → muxer MP4: segue o mesmo ciclo de registro de faixas e drenagem segura de buffers, preservando o formato HEVC anunciado pelo encoder e permitindo registrar áudio opcional antes de iniciar o contêiner. Ainda não conecta a entrada EGL/GPU nem coordena a cópia de áudio em tempo real; a validade HDR10 do arquivo final precisa ser verificada.
- Sessão inicial de muxagem MP4 com registro de faixas, início controlado do contêiner, escrita de amostras com validação de limites e finalização/liberação segura.
- Gate de prontidão para início do muxer: aguarda o formato de saída do encoder de vídeo e, quando houver áudio, o formato da faixa de áudio antes de permitir o início. A máquina de estados é testada isoladamente; a coordenação real ainda precisa ser integrada ao worker de transcodificação. Aceita caminho de arquivo ou FileDescriptor, permitindo futura gravação em destinos escolhidos pelo usuário via Storage Access Framework (SAF).
- Copiador inicial de áudio comprimido para passthrough: transfere uma amostra por chamada de um MediaExtractor separado para uma faixa já registrada no muxer, preserva timestamps e rejeita amostras criptografadas/DRM. Exige que o muxer já esteja iniciado e ainda não está conectado à orquestração de vídeo.
- Alimentador inicial de amostras comprimidas: transfere um pacote por chamada do MediaExtractor para buffers de entrada do decoder, sinaliza EOS uma única vez e permite alternar alimentação com drenagem de saída.
- Drenador inicial de saída do decoder: libera um buffer por chamada diretamente para a Surface, informa timestamp, mudanças de formato e EOS sem copiar pixels para a CPU.
- Ponte de superfície de decoder para textura OES, com captura de timestamp e matriz de transformação.
- Leitura diagnóstica do dataspace da SurfaceTexture em Android 13+ (API 33), para ajudar a validar o espaço de cor efetivamente entregue pelo decoder. Esse valor não garante preservação da codificação RGB original.
- Ponte de quadro HDR10 → SDR e ponte de quadro SDR → HDR10 que coordenam latch da textura OES, processamento GPU, timestamp de apresentação e envio à superfície EGL do encoder.
- Testes unitários das funções de cor executados pelo GitHub Actions antes da geração do APK.

## O que ainda não funciona

- Ainda não existe transcodificação completa de ponta a ponta para nenhuma direção. Os shaders e as pontes GPU de um quadro foram adicionados, mas não estão integrados à orquestração de leitura, decoder, encoder e muxer.
- A exportação de arquivo de ponta a ponta, sincronização de áudio/vídeo, progresso e cancelamento ainda não foram implementados. Existem componentes isolados de passthrough de áudio e muxagem, mas ainda não estão conectados à orquestração de transcodificação.

As funções matemáticas de cor e os shaders GPU agora formam etapas separadas de processamento por quadro. A ponte SDR → HDR10 decodifica BT.709, converte primárias Rec.709 para Rec.2020, atribui branco de referência SDR em nits e codifica ST 2084 PQ. Ela não cria detalhes HDR inexistentes na fonte. A ponte HDR10 → SDR aplica uma curva de tone mapping básica. Nenhuma das duas pontes, isoladamente, produz um arquivo convertido: a orquestração completa ainda não existe. A identificação de um perfil ou metadado não prova que o dispositivo consiga executar todo o pipeline. A pré-verificação atual consulta suporte anunciado para resolução e frame rate, mas ainda não valida buffers, formato de cor efetivamente negociado, estabilidade térmica ou muxagem em uma conversão completa.

## Objetivo técnico

- SDR → HDR10: expansão visual real, com processamento de imagem e saída HEVC Main 10 sinalizada corretamente. Isso não recupera detalhes HDR ausentes na fonte.
- HDR10 → SDR: tone mapping real para faixa dinâmica SDR.
- Preservar áudio quando possível e nunca sobrescrever o original.
- Validar primárias, transferência, matriz, faixa de cor, profundidade de bits e metadados HDR10 no arquivo final.

## Arquitetura planejada

1. Inspeção de codecs e formatos de cor via Android MediaCodec.
2. Pipeline de leitura/decodificação com MediaExtractor e MediaCodec.
3. Processamento GPU por quadro: existem shaders e pontes OES/EGL para SDR → HDR10 e HDR10 → SDR. O caminho SDR → HDR10 aplica BT.709 → linear → Rec.2020 → luminância absoluta → PQ. Ainda é necessário validar o dataspace e os valores RGB reais entregues pelo decoder em cada aparelho.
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
