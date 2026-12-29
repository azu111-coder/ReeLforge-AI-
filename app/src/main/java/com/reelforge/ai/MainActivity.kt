package com.reelforge.ai

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Ink = Color(0xFF101216)
private val Panel = Color(0xFF1A1E25)
private val Muted = Color(0xFF9BA3AF)
private val Accent = Color(0xFFFF684A)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { ReelForgeApp() }
    }
}

@Composable
private fun ReelForgeApp() {
    var idea by remember { mutableStateOf("") }
    var duration by remember { mutableStateOf("60 сек") }
    var format by remember { mutableStateOf("Документальный") }
    var status by remember { mutableStateOf("Опиши идею — режиссёр подготовит проект ролика.") }
    val durations = listOf("40 сек", "60 сек", "2 мин", "5 мин")
    MaterialTheme(colorScheme = darkColorScheme(
        background = Ink, surface = Panel, primary = Accent,
        onBackground = Color.White, onSurface = Color.White
    )) {
        Surface(Modifier.fillMaxSize(), color = Ink) {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.size(42.dp).background(Brush.linearGradient(listOf(Accent, Color(0xFFFFA36F))), RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Movie, null, tint = Color.White)
                    }
                    Column(Modifier.weight(1f)) {
                        Text("REELFORGE", fontSize = 19.sp, fontWeight = FontWeight.Black, letterSpacing = 2.sp)
                        Text("AI REELS STUDIO", color = Muted, fontSize = 10.sp, letterSpacing = 2.sp)
                    }
                    Icon(Icons.Default.Tune, null, tint = Muted)
                }

                Box(Modifier.fillMaxWidth().height(190.dp).background(
                    Brush.linearGradient(listOf(Color(0xFF352C43), Color(0xFF172D3B), Color(0xFF111820))),
                    RoundedCornerShape(26.dp)
                ).border(1.dp, Color.White.copy(alpha = .09f), RoundedCornerShape(26.dp)).padding(20.dp)) {
                    Column(Modifier.align(Alignment.BottomStart)) {
                        Text("ОТ ИДЕИ ДО REELS", color = Color(0xFFFFB49F), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                        Spacer(Modifier.height(8.dp))
                        Text("Твоя личная
AI-киностудия", fontSize = 29.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold)
                        Text("Сценарий. Кадры. Голос. Монтаж.", color = Color.White.copy(alpha = .72f), fontSize = 12.sp)
                    }
                    Icon(Icons.Default.AutoAwesome, null, tint = Color(0xFFFFB49F), modifier = Modifier.align(Alignment.TopEnd).size(28.dp))
                }

                Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    Text("ЧТО СОЗДАЁМ?", fontSize = 11.sp, color = Muted, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
                    OutlinedTextField(
                        value = idea, onValueChange = { idea = it },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 125.dp),
                        placeholder = { Text("Например: что скрывается подо льдом Европы — спутника Юпитера?") },
                        shape = RoundedCornerShape(18.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Accent, unfocusedBorderColor = Color(0xFF343B45),
                            focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                            cursorColor = Accent, focusedPlaceholderColor = Muted, unfocusedPlaceholderColor = Muted
                        )
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    Text("ДЛИТЕЛЬНОСТЬ", fontSize = 11.sp, color = Muted, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        durations.forEach { item ->
                            FilterChip(selected = duration == item, onClick = { duration = item }, label = { Text(item, fontSize = 12.sp) })
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    Text("СТИЛЬ РОЛИКА", fontSize = 11.sp, color = Muted, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Документальный", "История", "Фантастика").forEach { item ->
                            FilterChip(selected = format == item, onClick = { format = item }, label = { Text(item, fontSize = 11.sp) })
                        }
                    }
                }

                Button(
                    onClick = {
                        status = if (idea.isBlank()) "Сначала напиши тему будущего Reels." else
                            "Идея принята. Следующий этап — подключение сценариста и сборка раскадровки."
                    },
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                    shape = RoundedCornerShape(17.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Accent)
                ) {
                    Icon(Icons.Default.AutoAwesome, null)
                    Spacer(Modifier.width(9.dp))
                    Text("СОЗДАТЬ REELS", fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                }
                Text(status, color = Muted, fontSize = 12.sp)

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FeatureCard("TREND RADAR", "Поиск идей и трендов", Icons.Default.TrendingUp, Modifier.weight(1f))
                    FeatureCard("МОИ ПРОЕКТЫ", "Сценарии и ролики", Icons.Default.Movie, Modifier.weight(1f))
                }
                Text("REELFORGE AI  •  РАННЯЯ ВЕРСИЯ 0.1.0", color = Color(0xFF68717D), fontSize = 9.sp, letterSpacing = 1.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
            }
        }
    }
}

@Composable
private fun FeatureCard(title: String, subtitle: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier = Modifier) {
    Column(modifier.background(Panel, RoundedCornerShape(17.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(icon, null, tint = Accent)
        Text(title, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        Text(subtitle, color = Muted, fontSize = 10.sp)
    }
}
