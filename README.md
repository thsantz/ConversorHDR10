# Conversor HDR10

Aplicativo Android para preparar e converter vídeos entre SDR e HDR10 (10 bits).

> **Estado atual:** fundação do aplicativo. A seleção de vídeo e a leitura básica de metadados estão implementadas. A conversão ainda não está implementada; não há APK de produção nesta etapa.

## Objetivo

- SDR → HDR10: gerar uma saída HEVC Main 10 com sinalização HDR10 quando o dispositivo e o pipeline permitirem.
- HDR10 → SDR: aplicar tone mapping para uma saída SDR compatível.
- Preservar áudio quando possível, informar limitações do dispositivo e não sobrescrever o arquivo original.

## Decisões técnicas

O projeto começa sem FFmpegKit. O FFmpegKit original foi descontinuado e não será tratado como dependência confiável sem auditoria de manutenção, artefatos, licenças e compatibilidade.

A implementação será avaliada em etapas:
1. Inspecionar codecs, perfis, capacidades HDR e suporte a HEVC Main 10 via Android MediaCodec.
2. Construir um pipeline de transcodificação com MediaExtractor/MediaCodec e muxagem MP4.
3. Implementar tone mapping HDR→SDR e uma transformação SDR→HDR10 explicitamente identificada como expansão/estilização, não recuperação de HDR original.
4. Validar sinalização de primárias, transferência, matriz, profundidade de bits e metadados HDR10 no arquivo final.
5. Testar em aparelhos reais; suporte varia conforme fabricante, SoC e Android.

## Requisitos

- Android Studio recente
- JDK 17
- Android SDK Platform 35
- Gradle 8.11.1

## Compilar

Abra a pasta no Android Studio e execute a tarefa `assembleDebug`, ou use Gradle 8.11.1 instalado:

```bash
gradle assembleDebug
```

## Honestidade sobre SDR→HDR

Converter SDR para um contêiner sinalizado como HDR10 não recupera detalhes de brilho, cor ou faixa dinâmica que não existem na fonte. O aplicativo deverá distinguir uma expansão visual SDR→HDR10 de uma conversão HDR genuína.

## Licença

A definir antes da distribuição pública.
