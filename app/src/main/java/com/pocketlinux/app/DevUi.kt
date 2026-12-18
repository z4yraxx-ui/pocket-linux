package com.pocketlinux.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Cartão do protótipo de programação: compila e roda um exemplo em C++ no Debian. */
@Composable
internal fun DevCard(
    state: DevState,
    onRun: () -> Unit,
    onRunGraphics: () -> Unit,
    onCopyLog: () -> Unit,
    onDismiss: () -> Unit
) {
    Surface(
        color = Panel,
        shape = RoundedCornerShape(22.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("PROGRAMAR", color = Mint, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                Spacer(Modifier.weight(1f))
                StatusPill(
                    when (state) {
                        is DevState.Idle -> "Pronto"
                        is DevState.Running -> "Rodando"
                        is DevState.Done -> "Concluído"
                        is DevState.Failed -> "Erro"
                    }
                )
            }
            Text("C++ no Debian", fontSize = 21.sp, fontWeight = FontWeight.SemiBold)

            when (state) {
                is DevState.Idle -> {
                    Text(
                        "Protótipo: cria um projeto em ~/projetos/ola, compila com o CMake e roda. " +
                            "Na primeira vez instala o g++ e o cmake (precisa de internet).",
                        color = Muted,
                        fontSize = 13.sp
                    )
                    Button(onClick = onRun, modifier = Modifier.fillMaxWidth()) { Text("Compilar e rodar exemplo") }
                    OutlinedButton(onClick = onRunGraphics, modifier = Modifier.fillMaxWidth()) {
                        Text("Teste gráfico (triângulo)")
                    }
                }

                is DevState.Running -> {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Text(
                        state.line,
                        color = Muted,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace
                    )
                    Text(
                        "Pode sair do app: continua em segundo plano.",
                        color = Muted,
                        fontSize = 12.sp
                    )
                }

                is DevState.Done -> {
                    Text("Saída do programa:", color = Muted, fontSize = 13.sp)
                    Surface(color = Color(0xFF141B29), shape = RoundedCornerShape(12.dp)) {
                        Text(
                            state.output,
                            color = Mint,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 200.dp)
                                .verticalScroll(rememberScrollState())
                                .padding(12.dp)
                        )
                    }
                    Button(onClick = onRun, modifier = Modifier.fillMaxWidth()) { Text("Rodar exemplo de novo") }
                    OutlinedButton(onClick = onRunGraphics, modifier = Modifier.fillMaxWidth()) {
                        Text("Teste gráfico (triângulo)")
                    }
                    OutlinedButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text("Fechar resultado") }
                }

                is DevState.Failed -> {
                    Text(
                        state.message,
                        color = Color(0xFFFF8A80),
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace
                    )
                    Button(onClick = onRun, modifier = Modifier.fillMaxWidth()) { Text("Tentar de novo") }
                    OutlinedButton(onClick = onRunGraphics, modifier = Modifier.fillMaxWidth()) {
                        Text("Teste gráfico (triângulo)")
                    }
                    TextButton(onClick = onCopyLog) { Text("Copiar log completo", color = Mint) }
                    TextButton(onClick = onDismiss) { Text("Fechar aviso", color = Muted) }
                }
            }
        }
    }
}
