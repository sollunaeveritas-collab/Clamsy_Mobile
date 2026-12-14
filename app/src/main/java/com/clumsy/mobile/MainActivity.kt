package com.clumsy.mobile

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import java.util.Locale
import kotlin.math.roundToInt

private val Bg = Color(0xFF090D18)
private val Panel = Color(0xFF151D2E)
private val Accent = Color(0xFF638BFF)
private val Accent2 = Color(0xFF9A72FF)
private val Muted = Color(0xFF9AA8C0)
private val Green = Color(0xFF42D6A4)
private val Red = Color(0xFFFF647C)

class MainActivity : ComponentActivity() {
    private val vpnPermission = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            ContextCompat.startForegroundService(
                this,
                Intent(this, ClumsyVpnService::class.java).setAction(ClumsyVpnService.ACTION_START)
            )
        } else {
            RuntimeState.setStatus(VpnStatus.ERROR, "Разрешение VPN не предоставлено")
        }
    }

    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        SettingsStore.init(this)
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }

        setContent {
            MaterialTheme(colorScheme = darkColorScheme(
                primary = Accent,
                secondary = Accent2,
                background = Bg,
                surface = Panel,
                onBackground = Color.White,
                onSurface = Color.White
            )) {
                ClumsyApp(
                    onStart = {
                        val permissionIntent = VpnService.prepare(this)
                        if (permissionIntent != null) vpnPermission.launch(permissionIntent)
                        else ContextCompat.startForegroundService(
                            this,
                            Intent(this, ClumsyVpnService::class.java).setAction(ClumsyVpnService.ACTION_START)
                        )
                    },
                    onStop = {
                        startService(Intent(this, ClumsyVpnService::class.java).setAction(ClumsyVpnService.ACTION_STOP))
                    }
                )
            }
        }
    }
}

private enum class AppTab { HOME, APPS, STATS, SETTINGS }

@Composable
private fun ClumsyApp(onStart: () -> Unit, onStop: () -> Unit) {
    var tab by remember { mutableStateOf(AppTab.HOME) }
    val status by RuntimeState.status.collectAsState()
    val message by RuntimeState.message.collectAsState()

    Scaffold(
        containerColor = Bg,
        bottomBar = {
            NavigationBar(containerColor = Panel, contentColor = Muted) {
                NavigationBarItem(
                    selected = tab == AppTab.HOME, onClick = { tab = AppTab.HOME },
                    icon = { Icon(Icons.Default.Tune, null) }, label = { Text("Главная") }
                )
                NavigationBarItem(
                    selected = tab == AppTab.APPS, onClick = { tab = AppTab.APPS },
                    icon = { Icon(Icons.Default.Apps, null) }, label = { Text("Приложения") }
                )
                NavigationBarItem(
                    selected = tab == AppTab.STATS, onClick = { tab = AppTab.STATS },
                    icon = { Icon(Icons.Default.BarChart, null) }, label = { Text("Статистика") }
                )
                NavigationBarItem(
                    selected = tab == AppTab.SETTINGS, onClick = { tab = AppTab.SETTINGS },
                    icon = { Icon(Icons.Default.Settings, null) }, label = { Text("Настройки") }
                )
            }
        }
    ) { padding ->
        Box(
            Modifier.fillMaxSize()
                .background(Brush.verticalGradient(listOf(Color(0xFF111B32), Bg)))
                .padding(padding)
        ) {
            when (tab) {
                AppTab.HOME -> HomeScreen(status, message, onStart, onStop)
                AppTab.APPS -> AppsScreen()
                AppTab.STATS -> StatsScreen(status, message)
                AppTab.SETTINGS -> SettingsScreen()
            }
        }
    }
}

@Composable
private fun ScreenColumn(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 16.dp),
        content = content
    )
}

@Composable
private fun BrandHeader(status: VpnStatus) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("CLUMSY", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Black, letterSpacing = 2.sp)
            Text("MOBILE  /  NETWORK LAB", color = Muted, fontSize = 10.sp, letterSpacing = 2.sp)
        }
        val active = status == VpnStatus.RUNNING
        val starting = status == VpnStatus.STARTING
        Surface(
            color = when { active -> Color(0xFF123D35); starting -> Color(0xFF3A3153); else -> Color(0xFF263148) },
            shape = RoundedCornerShape(50)
        ) {
            Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(7.dp).background(
                    when { active -> Green; starting -> Accent2; else -> Muted }, CircleShape
                ))
                Spacer(Modifier.width(7.dp))
                Text(
                    when { active -> "АКТИВЕН"; starting -> "ЗАПУСК"; status == VpnStatus.ERROR -> "ОШИБКА"; else -> "ОТКЛЮЧЁН" },
                    color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun HomeScreen(status: VpnStatus, message: String, onStart: () -> Unit, onStop: () -> Unit) {
    var settings by remember { mutableStateOf(SettingsStore.load()) }
    val active = status == VpnStatus.RUNNING || status == VpnStatus.STARTING

    ScreenColumn {
        BrandHeader(status)
        Spacer(Modifier.height(22.dp))
        PanelCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("СЕТЕВОЙ ПРОФИЛЬ", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
                    Spacer(Modifier.height(9.dp))
                    Text("Настрой своё
подключение", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Bold, lineHeight = 29.sp)
                    Text("Локальная имитация сетевых условий.", color = Muted, fontSize = 12.sp)
                }
                Surface(color = Color(0xFF202C47), shape = RoundedCornerShape(18.dp)) {
                    Icon(Icons.Default.NetworkCheck, null, tint = Accent, modifier = Modifier.padding(16.dp).size(28.dp))
                }
            }
            Spacer(Modifier.height(17.dp))
            Button(
                onClick = { if (active) onStop() else onStart() },
                modifier = Modifier.fillMaxWidth().height(55.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = if (active) Color(0xFFB83F57) else Accent)
            ) {
                Icon(if (active) Icons.Default.Stop else Icons.Default.PlayArrow, null)
                Spacer(Modifier.width(8.dp))
                Text(if (active) "ОСТАНОВИТЬ VPN" else "ЗАПУСТИТЬ VPN", fontWeight = FontWeight.Bold)
            }
            Text(message, color = if (status == VpnStatus.ERROR) Red else Muted, fontSize = 11.sp)
        }

        Spacer(Modifier.height(17.dp))
        Text("ПАРАМЕТРЫ ИМИТАЦИИ", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
        Spacer(Modifier.height(8.dp))
        PanelCard {
            SliderSetting("Lag", "Искусственная задержка", settings.lagMs, "мс", 0..2000) {
                settings = settings.copy(lagMs = it); SettingsStore.update { settings }
            }
            ThinDivider()
            SliderSetting("Jitter", "Разброс задержки", settings.jitterMs, "мс", 0..500) {
                settings = settings.copy(jitterMs = it); SettingsStore.update { settings }
            }
            ThinDivider()
            SliderSetting("Packet Loss", "Потеря UDP-пакетов", settings.packetLossPercent, "%", 0..100) {
                settings = settings.copy(packetLossPercent = it); SettingsStore.update { settings }
            }
            ThinDivider()
            SliderSetting("Duplicate", "Дублирование UDP-пакетов", settings.duplicatePercent, "%", 0..100) {
                settings = settings.copy(duplicatePercent = it); SettingsStore.update { settings }
            }
            ThinDivider()
            SliderSetting("Out of Order", "Перестановка UDP-пакетов", settings.reorderPercent, "%", 0..100) {
                settings = settings.copy(reorderPercent = it); SettingsStore.update { settings }
            }
            ThinDivider()
            SliderSetting(
                "Throttle", "Ограничение скорости (0 — без лимита)",
                settings.throttleKbps, if (settings.throttleKbps >= 1000) "Мбит/с × 0.001" else "Кбит/с",
                0..20_000
            ) {
                settings = settings.copy(throttleKbps = it); SettingsStore.update { settings }
            }
        }

        Spacer(Modifier.height(15.dp))
        InfoBanner(
            title = "Как работает имитация",
            body = "UDP: задержка, jitter, потеря, дублирование и перестановка датаграмм. TCP: задержка и ограничение скорости; событие потери имитируется паузой retransmission, чтобы не повреждать поток данных."
        )
        Spacer(Modifier.height(12.dp))
        InfoBanner(
            title = "Без удалённого VPN-сервера",
            body = "Приложение использует локальный Android VPN-интерфейс и собственный сетевой мост. Интернет-трафик выходит через текущую сеть телефона."
        )
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun AppsScreen() {
    val context = LocalContext.current
    var settings by remember { mutableStateOf(SettingsStore.load()) }
    var query by remember { mutableStateOf("") }

    val apps = remember {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        @Suppress("DEPRECATION")
        context.packageManager.queryIntentActivities(intent, 0)
            .mapNotNull { info ->
                val packageName = info.activityInfo?.packageName ?: return@mapNotNull null
                if (packageName == context.packageName) return@mapNotNull null
                val label = info.loadLabel(context.packageManager)?.toString() ?: packageName
                packageName to label
            }
            .distinctBy { it.first }
            .sortedBy { it.second.lowercase(Locale.getDefault()) }
    }
    val visible = apps.filter { it.second.contains(query, ignoreCase = true) || it.first.contains(query, ignoreCase = true) }

    ScreenColumn {
        Text("ПРИЛОЖЕНИЯ", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
        Text("Выбор трафика", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        PanelCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Только выбранные приложения", color = Color.White, fontWeight = FontWeight.SemiBold)
                    Text("Когда выключено — обрабатывается весь трафик телефона, кроме самого Clumsy Mobile.", color = Muted, fontSize = 11.sp, lineHeight = 16.sp)
                }
                Switch(
                    checked = settings.selectedOnly,
                    onCheckedChange = { checked ->
                        settings = settings.copy(selectedOnly = checked)
                        SettingsStore.update { settings }
                    }
                )
            }
            if (settings.selectedOnly && settings.selectedApps.isEmpty()) {
                Text("Выбери хотя бы одно приложение ниже.", color = Red, fontSize = 12.sp)
            }
            Text("Отмечено: ${settings.selectedApps.size}", color = Accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = query, onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Поиск приложения…", color = Muted) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                focusedBorderColor = Accent, unfocusedBorderColor = Color(0xFF36445F)
            )
        )
        Spacer(Modifier.height(10.dp))
        visible.forEach { (packageName, label) ->
            val checked = packageName in settings.selectedApps
            Surface(color = Panel, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 7.dp)) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 13.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(color = Color(0xFF243451), shape = RoundedCornerShape(10.dp)) {
                        Text(label.take(1).uppercase(), modifier = Modifier.padding(10.dp), color = Accent, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.width(11.dp))
                    Column(Modifier.weight(1f)) {
                        Text(label, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text(packageName, color = Muted, fontSize = 9.sp, maxLines = 1)
                    }
                    Checkbox(
                        checked = checked,
                        onCheckedChange = { value ->
                            val updated = if (value) settings.selectedApps + packageName else settings.selectedApps - packageName
                            settings = settings.copy(selectedApps = updated)
                            SettingsStore.update { settings }
                        }
                    )
                }
            }
        }
        if (visible.isEmpty()) Text("Приложения не найдены.", color = Muted, modifier = Modifier.padding(18.dp))
        Spacer(Modifier.height(15.dp))
        InfoBanner(
            title = "Важно",
            body = "Режим выбора ограничивает VPN указанными приложениями средствами Android. Clumsy Mobile исключён из туннеля, чтобы локальный мост не зацикливал собственный трафик."
        )
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun StatsScreen(status: VpnStatus, message: String) {
    val stats by RuntimeState.stats.collectAsState()
    ScreenColumn {
        Text("СТАТИСТИКА", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
        Text("Сетевой монитор", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        PanelCard {
            Text("СОСТОЯНИЕ", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(5.dp))
            Text(
                when (status) { VpnStatus.RUNNING -> "VPN работает"; VpnStatus.STARTING -> "Запуск…"; VpnStatus.ERROR -> "Ошибка"; VpnStatus.STOPPED -> "Отключено" },
                color = if (status == VpnStatus.RUNNING) Green else if (status == VpnStatus.ERROR) Red else Color.White,
                fontSize = 20.sp, fontWeight = FontWeight.Bold
            )
            Text(message, color = Muted, fontSize = 12.sp)
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("Отправлено", formatBytes(stats.txBytes), Modifier.weight(1f))
            StatTile("Получено", formatBytes(stats.rxBytes), Modifier.weight(1f))
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("Всего", formatBytes(stats.totalBytes), Modifier.weight(1f))
            StatTile("Передач данных", "${stats.txChunks + stats.rxChunks}", Modifier.weight(1f))
        }
        Spacer(Modifier.height(12.dp))
        PanelCard {
            Text("СЕТЕВЫЕ СОБЫТИЯ", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            StatLine("Потеряно UDP-датаграмм", stats.droppedUdp.toString())
            StatLine("Имитировано TCP-пауз", stats.simulatedTcpLoss.toString())
            StatLine("Дубликаты UDP", stats.duplicatedUdp.toString())
            StatLine("Перестановки UDP", stats.reorderedUdp.toString())
        }
        Spacer(Modifier.height(12.dp))
        InfoBanner(
            title = "О показателях",
            body = "Статистика учитывает данные, прошедшие через локальный SOCKS-мост. Она не является точным счётчиком IP-пакетов Android или ping до игрового сервера."
        )
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun SettingsScreen() {
    var settings by remember { mutableStateOf(SettingsStore.load()) }
    ScreenColumn {
        Text("НАСТРОЙКИ", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
        Text("Поведение приложения", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
        PanelCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Режим выбора приложений", color = Color.White, fontWeight = FontWeight.SemiBold)
                    Text("Обрабатывать только выбранные приложения", color = Muted, fontSize = 11.sp)
                }
                Switch(
                    checked = settings.selectedOnly,
                    onCheckedChange = {
                        settings = settings.copy(selectedOnly = it)
                        SettingsStore.update { settings }
                    }
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        PanelCard {
            Text("ПРОТОКОЛЫ", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            Text(
                "UDP: эффекты задержки, jitter, потери, дублирования и перестановки применяются к отдельным датаграммам.\n\nTCP: поток остаётся упорядоченным; потеря имитируется дополнительной паузой, а дублирование/перестановка TCP-байтов не выполняются, чтобы не портить содержимое соединения.",
                color = Color.White, fontSize = 12.sp, lineHeight = 19.sp
            )
        }
        Spacer(Modifier.height(12.dp))
        PanelCard {
            Text("СБРОС ПАРАМЕТРОВ", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = {
                    SettingsStore.update { NetworkSettings() }
                    settings = SettingsStore.load()
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp)
            ) { Text("Вернуть значения по умолчанию") }
        }
        Spacer(Modifier.height(12.dp))
        InfoBanner(
            title = "Приватность",
            body = "Трафик не отправляется на сторонний VPN-сервер. Приложение создаёт локальный VPN-интерфейс и устанавливает прямые защищённые от VPN-самоперехвата соединения к адресатам."
        )
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun PanelCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(color = Panel, shape = RoundedCornerShape(21.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(17.dp), content = content)
    }
}

@Composable
private fun SliderSetting(title: String, subtitle: String, value: Int, unit: String, range: IntRange, onChange: (Int) -> Unit) {
    Column(Modifier.padding(vertical = 7.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                Text(subtitle, color = Muted, fontSize = 11.sp)
            }
            Text("$value $unit", color = Accent, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        }
        Slider(
            value = value.toFloat(),
            onValueChange = { onChange(it.roundToInt()) },
            valueRange = range.first.toFloat()..range.last.toFloat()
        )
    }
}

@Composable
private fun StatTile(title: String, value: String, modifier: Modifier = Modifier) {
    Surface(color = Panel, shape = RoundedCornerShape(17.dp), modifier = modifier) {
        Column(Modifier.padding(15.dp)) {
            Text(title, color = Muted, fontSize = 11.sp)
            Spacer(Modifier.height(5.dp))
            Text(value, color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun StatLine(title: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = Color.White, fontSize = 12.sp, modifier = Modifier.weight(1f))
        Text(value, color = Accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun InfoBanner(title: String, body: String) {
    Surface(color = Color(0xFF17243B), shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.Top) {
            Icon(Icons.Default.Info, null, tint = Accent, modifier = Modifier.size(19.dp))
            Spacer(Modifier.width(10.dp))
            Column {
                Text(title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text(body, color = Muted, fontSize = 11.sp, lineHeight = 17.sp)
            }
        }
    }
}

@Composable private fun ThinDivider() { HorizontalDivider(color = Color(0xFF29344A)) }

private fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024) return String.format(Locale.US, "%.1f MB", mb)
    return String.format(Locale.US, "%.2f GB", mb / 1024.0)
}
