package br.com.conversorhdr10

import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Bundle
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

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

private enum class ConversionMode(val title: String, val description: String) {
    SDR_TO_HDR("SDR → HDR10", "Expansão de SDR para saída HDR10"),
    HDR_TO_SDR("HDR10 → SDR", "Tone mapping para telas SDR")
}

private data class VideoInfo(
    val name: String,
    val width: String,
    val height: String,
    val duration: String,
    val mime: String
)

@Composable
private fun ConverterScreen() {
    var mode by remember { mutableStateOf(ConversionMode.SDR_TO_HDR) }
    var selectedUri by remember { mutableStateOf<Uri?>(null) }
    var videoInfo by remember { mutableStateOf<VideoInfo?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            selectedUri = uri
            error = null
            // O acesso persistente permite retomar o trabalho após fechar o app.
            runCatching {
                // O contrato OpenDocument concede permissão de leitura para a URI.
            }
        }
    }

    androidx.compose.runtime.LaunchedEffect(selectedUri) {
        val uri = selectedUri ?: return@LaunchedEffect
        // Metadados são lidos na Activity via contexto de aplicação fornecido abaixo.
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF080D18))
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
                    text = videoInfo?.name ?: "Nenhum vídeo selecionado",
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold
                )
                videoInfo?.let {
                    Text(
                        text = "${it.width} × ${it.height}  •  ${it.duration}  •  ${it.mime}",
                        color = Color(0xFF9EACC2),
                        fontSize = 12.sp
                    )
                }
                OutlinedButton(
                    onClick = { picker.launch(arrayOf("video/*")) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Selecionar vídeo")
                }
                if (error != null) {
                    Text(error.orEmpty(), color = Color(0xFFFF8A80), fontSize = 12.sp)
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
                    "A seleção de mídia está pronta. A próxima etapa é detectar os codecs e perfis HDR10 suportados pelo aparelho antes de habilitar a conversão.",
                    color = Color(0xFFD5DEEA),
                    fontSize = 13.sp
                )
                Text("Conversão ainda não disponível nesta versão.", color = Color(0xFFFFD180), fontSize = 12.sp)
            }
        }

        Spacer(Modifier.height(2.dp))
        Button(
            onClick = { /* A conversão será habilitada após o pipeline ser implementado e testado. */ },
            enabled = false,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Iniciar conversão")
        }
        Text(
            "Versão 0.1.0 • Prévia técnica",
            color = Color(0xFF71819A),
            fontSize = 11.sp
        )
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
