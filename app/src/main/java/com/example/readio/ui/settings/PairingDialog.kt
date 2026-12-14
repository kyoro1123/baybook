package com.example.readio.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.readio.ui.design.AlertAction
import com.example.readio.ui.design.AlertRole
import com.example.readio.ui.design.GlassAlert
import com.example.readio.ui.design.pressable
import com.example.readio.ui.theme.Palette

/**
 * Connecting to the server, in the order the reader can actually do it: find the
 * machine first, then prove you are standing next to it.
 *
 * The address is discovered rather than typed because a phone keyboard is a bad place
 * for one, and the token is never typed at all — six digits from the server's own
 * terminal buys it.
 */
@Composable
fun PairingDialog(
    state: PairingState,
    onScan: () -> Unit,
    onChoose: (baseUrl: String) -> Unit,
    onPair: (baseUrl: String, code: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var code by remember { mutableStateOf("") }
    val chosen = state.chosen

    LaunchedEffect(Unit) { onScan() }

    val actions = buildList {
        add(AlertAction("取消", AlertRole.Cancel, onClick = onDismiss))
        when {
            chosen != null -> add(
                AlertAction("配对", enabled = code.length == 6 && !state.pairing) { onPair(chosen, code) }
            )
            state.searched && !state.scanning -> add(AlertAction("重新扫描", onClick = onScan))
        }
    }

    GlassAlert(
        title = if (chosen == null) "查找朗读服务器" else "输入配对码",
        message = when {
            state.scanning -> null
            chosen != null -> "六位配对码已经显示在服务器的终端上。"
            state.found.isEmpty() && state.searched ->
                "这个网络上没有找到朗读服务器。确认它正在运行、和手机连着同一个 Wi‑Fi，" +
                    "并且路由器没有开启客户端隔离。也可以在「手动设置」里填写地址。"
            else -> "选择要连接的服务器。"
        },
        onDismiss = onDismiss,
        actions = actions,
    ) {
        when {
            state.scanning -> Row(
                Modifier.fillMaxWidth().padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = Palette.SecondaryLabel)
                Text(
                    "  正在扫描局域网…",
                    style = MaterialTheme.typography.bodySmall,
                    color = Palette.SecondaryLabel,
                )
            }

            chosen != null -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Palette.TertiaryFill),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicTextField(
                        value = code,
                        onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) code = it },
                        singleLine = true,
                        enabled = !state.pairing,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        cursorBrush = SolidColor(Palette.Accent),
                        textStyle = MaterialTheme.typography.headlineMedium.copy(
                            fontFamily = FontFamily.Monospace,
                            textAlign = TextAlign.Center,
                            letterSpacing = 8.sp,
                            color = Palette.Label,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Text(
                    chosen.removePrefix("http://"),
                    style = MaterialTheme.typography.labelMedium,
                    color = Palette.TertiaryLabel,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }

            else -> state.found.forEach { url ->
                Text(
                    url.removePrefix("http://"),
                    style = MaterialTheme.typography.bodyLarge,
                    color = Palette.Accent,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .pressable { onChoose(url) }
                        .padding(vertical = 10.dp),
                )
            }
        }
        state.error?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = Palette.Destructive,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
        }
    }
}
