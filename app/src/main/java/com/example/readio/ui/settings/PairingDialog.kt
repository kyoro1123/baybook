package com.example.readio.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions

/**
 * Connecting to the server, in the order the reader can actually do it: find the
 * machine first, then prove you are standing next to it.
 *
 * The address is discovered rather than typed because a phone keyboard is a bad place
 * for one, and the token is never typed at all — six digits from the server's own
 * terminal buys it. Reading a forty-eight character secret off a screen and into a
 * phone is the step people get wrong.
 */
@Composable
fun PairingDialog(
    state: PairingState,
    onScan: () -> Unit,
    onPair: (baseUrl: String, code: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var chosen by remember { mutableStateOf<String?>(null) }
    var code by remember { mutableStateOf("") }

    LaunchedEffect(Unit) { onScan() }
    // One server is the ordinary case; choosing between two is not worth a step.
    LaunchedEffect(state.found) { if (state.found.size == 1) chosen = state.found.single() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (chosen == null) "查找朗读服务器" else "输入配对码") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when {
                    state.scanning -> Row2("正在扫描局域网…")

                    chosen != null -> {
                        Text("在服务器的终端里找到这六位数字，它在启动时打印，五分钟内有效。")
                        OutlinedTextField(
                            value = code,
                            onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) code = it },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            textStyle = MaterialTheme.typography.headlineSmall.copy(
                                fontFamily = FontFamily.Monospace,
                                textAlign = TextAlign.Center,
                            ),
                            singleLine = true,
                            enabled = !state.pairing,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            chosen.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    state.found.isEmpty() && state.searched -> Text(
                        "这个网络上没有找到朗读服务器。确认服务器正在运行、和手机连着同一个 Wi-Fi，" +
                            "并且路由器没有开启客户端隔离。也可以直接手动填写地址。"
                    )

                    else -> state.found.forEach { url ->
                        ListItem(
                            headlineContent = { Text(url) },
                            modifier = Modifier.clickable { chosen = url },
                        )
                    }
                }
                state.error?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            when {
                chosen != null -> TextButton(
                    onClick = { onPair(chosen.orEmpty(), code) },
                    enabled = code.length == 6 && !state.pairing,
                ) { Text("配对") }

                state.searched && !state.scanning -> TextButton(onClick = onScan) { Text("重新扫描") }
                else -> Unit
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
private fun Row2(text: String) {
    androidx.compose.foundation.layout.Row(
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
        Text(text)
    }
}
