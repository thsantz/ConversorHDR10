package br.com.conversorhdr10

import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = Color(0xFF080D18)
                ) {
                    ConverterScreen()
                }
            }
        }
    }
}

private enum class ConversionMode(val description: String) {
    SDR_TO_HDR("Expansão de SDR para saída HDR10"),
    HDR_TO_SDR("Tone mapping para telas SDR")
}

private data class VideoInfo(
    val name: String,
    val width: String,
    val height: String,
    val duration: String,
    val mime: String,
    val trackDetails: List<String>,
    val compatibilityDetails: List<String>
)

@Composable
private fun ConverterScreen() {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var isReadingVideo by remember { mutableStateOf(false) }
    var mode by remember { mutableStateOf(ConversionMode.SDR_TO_HDR) }
    var videoInfo by remember { mutableStateOf<VideoInfo?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var codecReport by remember { mutableStateOf<CodecReport?>(null) }
    var codecScanFailed by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val result = runCatching { withContext(Dispatchers.IO) { CodecInspector.inspect() } }
        codecReport = result.getOrNull()
        codecScanFailed = result.isFailure
    }

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            error = null
            isReadingVideo = true
            coroutineScope.launch {
                val result = runCatching {
                    withContext(Dispatchers.IO) { readVideoInfo(context, uri) }
                }
                result.onSuccess { videoInfo = it }
                    .onFailure {
                        videoInfo = null
                        error = "Não foi possível ler os dados desse vídeo."
                    }
                isReadingVideo = false
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF080D18))
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp, vertical = 28.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Text(
            text = "VIDEO LAB",
            color = Color(0xFF61D9FF),
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 3.sp
        )
        Text(
            text = "Conversor HDR10",
            color = Color.White,
            fontSize = 29.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Controle de conversão de vídeo em 10 bits",
            color = Color(0xFF9EACC2),
            fontSize = 14.sp
        )

        Card(
            colors = CardDefaults.cardColors(containerColor = Color(0xFF121D30)),
            shape = RoundedCornerShape(20.dp)
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("MODO DE CONVERSÃO", color = Color(0xFF9EACC2), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ModeButton(
                        text = "SDR → HDR10",
                        selected = mode == ConversionMode.SDR_TO_HDR,
                        modifier = Modifier.weight(1f)
                    ) { mode = ConversionMode.SDR_TO_HDR }
                    ModeButton(
                        text = "HDR10 → SDR",
                        selected = mode == ConversionMode.HDR_TO_SDR,
                        modifier = Modifier.weight(1f)
                    ) { mode = ConversionMode.HDR_TO_SDR }
                }
                Text(mode.description, color = Color.White, fontSize = 13.sp)
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = Color(0xFF121D30)),
            shape = RoundedCornerShape(20.dp)
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("ARQUIVO DE VÍDEO", color = Color(0xFF9EACC2), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Text(
                    text = if (isReadingVideo) "Analisando vídeo…" else videoInfo?.name ?: "Nenhum vídeo selecionado",
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold
                )
                videoInfo?.let {
                    Text(
                        text = "${it.width} × ${it.height}  •  ${it.duration}  •  ${it.mime}",
                        color = Color(0xFF9EACC2),
                        fontSize = 12.sp
                    )
                    it.trackDetails.forEach { detail ->
                        Text(detail, color = Color(0xFFD5DEEA), fontSize = 12.sp)
                    }
                    it.compatibilityDetails.forEach { detail ->
                        Text(detail, color = Color(0xFF9EACC2), fontSize = 12.sp)
                    }
                }
                OutlinedButton(
                    enabled = !isReadingVideo,
                    onClick = { picker.launch(arrayOf("video/*")) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (isReadingVideo) "Analisando…" else "Selecionar vídeo")
                }
                if (error != null) {
                    Text(error.orEmpty(), color = Color(0xFFFF8A80), fontSize = 12.sp)
                }
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = Color(0xFF121D30)),
            shape = RoundedCornerShape(20.dp)
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text("DIAGNÓSTICO DO APARELHO", color = Color(0xFF61D9FF), fontWeight = FontWeight.Bold)
                when {
                    codecReport != null -> {
                        val report = codecReport!!
                        CapabilityLine(
                            title = "Codificação HEVC Main 10",
                            value = if (report.canEncodeMain10) "Compatível" else "Não detectada"
                        )
                        CapabilityLine(
                            title = "Decodificação HEVC",
                            value = if (report.canDecodeHevc) "Disponível" else "Não detectada"
                        )
                        CapabilityLine(
                            title = "Decodificação HEVC Main 10",
                            value = if (report.canDecodeMain10) "Detectada" else "Não detectada"
                        )
                        CapabilityLine(
                            title = "Entrada P010 no encoder",
                            value = if (report.canProcessP010OnEncoder) "Detectada" else "Não detectada"
                        )
                        Text(
                            "Encoders Main 10: ${report.hevcMain10EncoderNames.size} • Decoders Main 10: ${report.hevcMain10DecoderNames.size}",
                            color = Color(0xFF9EACC2),
                            fontSize = 11.sp
                        )
                        Text(
                            "O suporte Main 10 e P010 é apenas uma triagem. O app ainda precisa validar resolução, taxa de quadros, buffers e gravação de metadados HDR10 no aparelho.",
                            color = Color(0xFF9EACC2),
                            fontSize = 11.sp
                        )
                    }
                    codecScanFailed -> Text(
                        "Não foi possível consultar os codecs deste aparelho.",
                        color = Color(0xFFFF8A80),
                        fontSize = 12.sp
                    )
                    else -> Text("Analisando codecs e perfis de vídeo…", color = Color(0xFFD5DEEA), fontSize = 13.sp)
                }
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = Color(0xFF18263B)),
            shape = RoundedCornerShape(20.dp)
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("PIPELINE DE CONVERSÃO", color = Color(0xFF61D9FF), fontWeight = FontWeight.Bold)
                Text(
                    "Análise de faixas ativa: o app consulta codec, perfil, dimensões, sinalização de cor e transferência PQ/HLG/SDR. A codificação com tone mapping real ainda está em desenvolvimento.",
                    color = Color(0xFFD5DEEA),
                    fontSize = 13.sp
                )
                Text("Conversão ainda não disponível nesta versão.", color = Color(0xFFFFD180), fontSize = 12.sp)
            }
        }

        Spacer(Modifier.height(2.dp))
        Button(
            onClick = { },
            enabled = false,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Iniciar conversão")
        }
        Text(
            "Versão 0.6.0 • Base de processamento de cor",
            color = Color(0xFF71819A),
            fontSize = 11.sp
        )
    }
}

private fun readVideoInfo(context: android.content.Context, uri: Uri): VideoInfo {
    val name = context.contentResolver.query(
        uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null
    )?.use { cursor ->
        if (cursor.moveToFirst()) {
            cursor.getString(cursor.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME))
        } else null
    } ?: "Vídeo selecionado"

    val retriever = MediaMetadataRetriever()
    try {
        retriever.setDataSource(context, uri)
        val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH) ?: "?"
        val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT) ?: "?"
        val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        val totalSeconds = durationMs / 1000
        val duration = String.format(
            Locale.getDefault(), "%02d:%02d:%02d",
            totalSeconds / 3600, (totalSeconds % 3600) / 60, totalSeconds % 60
        )
        val mime = context.contentResolver.getType(uri) ?: "vídeo"
        val inspectedTracks = runCatching {
            VideoTrackInspector.inspect(context, uri)
        }.getOrDefault(emptyList())
        val trackDetails = runCatching {
            inspectedTracks.mapIndexed { index, track ->
            val dimensions = if (track.width != null && track.height != null)
                "${track.width} × ${track.height}" else "dimensões não informadas"
            val frameRate = track.frameRate?.let { " • ${it} fps" } ?: ""
            val profile = if (track.isHevcMain10) "HEVC Main10 confirmado" else
                if (track.profile != null) "perfil ${track.profile}" else "perfil não informado"
            val hdrMetadata = if (track.hasHdrStaticInfo) "metadados estáticos HDR presentes" else
                "metadados estáticos HDR não encontrados"
            "Faixa ${index + 1}: ${track.mime} • ${dimensions}${frameRate}\n" +
                "${track.hdrAssessment}\nCor: ${track.standardLabel} • ${track.transferLabel}\n" +
                "${profile} • ${hdrMetadata}"
            }
        }.getOrElse {
            listOf("Não foi possível analisar as faixas de cor/HDR deste arquivo; os metadados básicos foram lidos.")
        }
        val videoWidth = width.toIntOrNull() ?: 0
        val videoHeight = height.toIntOrNull() ?: 0
        val compatibilityDetails = if (videoWidth > 0 && videoHeight > 0) {
            runCatching {
                val compatibility = CodecInspector.inspectForVideo(
                    videoWidth,
                    videoHeight,
                    inspectedTracks.firstOrNull()?.frameRate
                )
                listOf(
                    "Compatibilidade para ${videoWidth} × ${videoHeight}:",
                    "Decoder HEVC Main10 nesta resolução/FPS: " +
                        if (compatibility.canDecodeMain10Input) "encontrado" else "não confirmado",
                    "Encoder HEVC Main10 nesta resolução/FPS: " +
                        if (compatibility.canEncodeHdr10Output) "encontrado" else "não confirmado",
                    "Decoder AVC para entrada SDR: " +
                        if (compatibility.canDecodeAvcInput) "encontrado" else "não confirmado",
                    "Encoder AVC para saída SDR nesta resolução/FPS: " +
                        if (compatibility.canEncodeSdrOutput) "encontrado" else "não confirmado",
                    "A consulta de capacidade não substitui um teste real de codificação."
                )
            }.getOrElse {
                listOf("Não foi possível validar a resolução e a taxa de quadros nos codecs.")
            }
        } else {
            listOf("Compatibilidade por resolução não consultada: dimensões indisponíveis.")
        }
        return VideoInfo(name, width, height, duration, mime, trackDetails, compatibilityDetails)
    } finally {
        retriever.release()
    }
}

@Composable
private fun CapabilityLine(title: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(title, color = Color(0xFFD5DEEA), fontSize = 12.sp)
        Text(value, color = Color(0xFF9EACC2), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun ModeButton(
    text: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val background = if (selected) Color(0xFF075C83) else Color(0xFF202D42)
    Button(
        onClick = onClick,
        modifier = modifier.height(48.dp),
        shape = RoundedCornerShape(12.dp),
        colors = androidx.compose.material3.ButtonDefaults.buttonColors(
            containerColor = background,
            contentColor = Color.White
        )
    ) {
        Text(text, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}
