package com.clumsy.mobile

import android.app.Activity
import android.content.Intent
import android.net.VpnService
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

private val Bg = Color(0xFF090D18)
private val Panel = Color(0xFF151D2E)
private val Accent = Color(0xFF5685FF)
private val Muted = Color(0xFF9AA8C0)

class MainActivity : ComponentActivity() {
    private val vpnPermission = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            startService(Intent(this, ClumsyVpnService::class.java).setAction(ClumsyVpnService.ACTION_START))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Accent, background = Bg, surface = Panel)) {
                ClumsyHome(
                    onStart = {
                        val permissionIntent = VpnService.prepare(this)
                        if (permissionIntent != null) vpnPermission.launch(permissionIntent)
                        else startService(Intent(this, ClumsyVpnService::class.java).setAction(ClumsyVpnService.ACTION_START))
                    },
                    onStop = { startService(Intent(this, ClumsyVpnService::class.java).setAction(ClumsyVpnService.ACTION_STOP)) }
                )
            }
        }
    }
}

@Composable
private fun ClumsyHome(onStart: () -> Unit, onStop: () -> Unit) {
    var running by remember { mutableStateOf(false) }
    var lag by remember { mutableFloatStateOf(100f) }
    var jitter by remember { mutableFloatStateOf(20f) }
    var loss by remember { mutableFloatStateOf(5f) }
    var duplicate by remember { mutableFloatStateOf(0f) }
    var throttle by remember { mutableFloatStateOf(1f) }
    var selectedTab by remember { mutableIntStateOf(0) }

    Column(
        Modifier.fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF111B32), Bg)))
            .verticalScroll(rememberScrollState()).padding(18.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("CLUMSY", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Black, letterSpacing = 2.sp)
                Text("MOBILE  •  NETWORK LAB", color = Muted, fontSize = 10.sp, letterSpacing = 2.sp)
            }
            Surface(color = if (running) Color(0xFF123D35) else Color(0xFF263148), shape = RoundedCornerShape(50)) {
                Text(if (running) "АКТИВЕН" else "ОТКЛЮЧЁН", Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.height(22.dp))
        PanelCard {
            Text("СЕТЕВОЙ ПРОФИЛЬ", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
            Spacer(Modifier.height(10.dp))
            Text("Настрой условия\nподключения", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold, lineHeight = 29.sp)
            Text("Управляй задержкой и потерями пакетов.", color = Muted, fontSize = 13.sp)
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = { if (running) { onStop(); running = false } else { onStart(); running = true } },
                modifier = Modifier.fillMaxWidth().height(54.dp),
                shape = RoundedCornerShape(15.dp),
                colors = ButtonDefaults.buttonColors(containerColor = if (running) Color(0xFFB83F57) else Accent)
            ) {
                Icon(if (running) Icons.Default.Stop else Icons.Default.PlayArrow, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(if (running) "ОСТАНОВИТЬ" else "ЗАПРОСИТЬ VPN", fontWeight = FontWeight.Bold)
            }
            Text("Android запросит системное разрешение VPN.", color = Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 8.dp))
        }
        Spacer(Modifier.height(17.dp))
        Text("ПАРАМЕТРЫ ИМИТАЦИИ", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
        Spacer(Modifier.height(8.dp))
        PanelCard {
            SliderSetting("Lag", "Задержка", lag, "мс", 0f..1000f) { lag = it }; ThinDivider()
            SliderSetting("Jitter", "Разброс задержки", jitter, "мс", 0f..500f) { jitter = it }; ThinDivider()
            SliderSetting("Packet Loss", "Потеря пакетов", loss, "%", 0f..100f) { loss = it }; ThinDivider()
            SliderSetting("Duplicate", "Дублирование", duplicate, "%", 0f..100f) { duplicate = it }; ThinDivider()
            SliderSetting("Throttle", "Лимит скорости", throttle, "Мбит/с", 0.1f..100f) { throttle = it }
        }
        Spacer(Modifier.height(15.dp))
        PanelCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Info, contentDescription = null, tint = Accent)
                Spacer(Modifier.width(10.dp))
                Column {
                    Text("Состояние разработки", color = Color.White, fontWeight = FontWeight.Bold)
                    Text(
                        "Это стартовая версия интерфейса и VPN-разрешения. Пересылка и изменение трафика ещё не подключены; приложение пока не изменяет интернет-пакеты.",
                        color = Muted, fontSize = 12.sp, lineHeight = 18.sp
                    )
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        NavigationBar(containerColor = Panel, contentColor = Muted) {
            NavigationBarItem(selected = selectedTab == 0, onClick = { selectedTab = 0 }, icon = { Icon(Icons.Default.Tune, null) }, label = { Text("Главная") })
            NavigationBarItem(selected = selectedTab == 1, onClick = { selectedTab = 1 }, icon = { Icon(Icons.Default.Apps, null) }, label = { Text("Приложения") })
            NavigationBarItem(selected = selectedTab == 2, onClick = { selectedTab = 2 }, icon = { Icon(Icons.Default.BarChart, null) }, label = { Text("Статистика") })
            NavigationBarItem(selected = selectedTab == 3, onClick = { selectedTab = 3 }, icon = { Icon(Icons.Default.Settings, null) }, label = { Text("Настройки") })
        }
        if (selectedTab != 0) {
            Text("Этот раздел будет реализован следующим этапом.", color = Muted, fontSize = 12.sp,
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(12.dp))
        }
    }
}

@Composable
private fun PanelCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(color = Panel, shape = RoundedCornerShape(21.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(17.dp), content = content)
    }
}

@Composable
private fun SliderSetting(title: String, subtitle: String, value: Float, unit: String,
                          range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Column(Modifier.padding(vertical = 7.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                Text(subtitle, color = Muted, fontSize = 11.sp)
            }
            Text("${String.format(Locale.US, "%.1f", value)} $unit", color = Accent, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        }
        Slider(value = value, onValueChange = onChange, valueRange = range)
    }
}

@Composable private fun ThinDivider() { HorizontalDivider(color = Color(0xFF29344A)) }
