package com.mizan.screenguard.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mizan.screenguard.data.FocusScheduleEntity
import com.mizan.screenguard.ui.theme.MizanCard
import com.mizan.screenguard.ui.theme.MizanEmerald
import com.mizan.screenguard.ui.theme.MizanGold
import com.mizan.screenguard.ui.theme.MizanMuted
import com.mizan.screenguard.ui.theme.MizanText

@Composable
fun FocusScreen(
    schedules: List<FocusScheduleEntity>,
    onAdd: (FocusScheduleEntity) -> Unit,
    onToggle: (FocusScheduleEntity, FocusScheduleEntity) -> Unit,
    onDelete: (FocusScheduleEntity) -> Unit
) {
    var label by remember { mutableStateOf("") }
    var startText by remember { mutableStateOf("23:00") }
    var endText by remember { mutableStateOf("06:00") }
    var daysMask by remember { mutableIntStateOf(127) }
    var error by remember { mutableStateOf("") }

    Column(Modifier.fillMaxSize()) {
        Text(
            "أضف فترة يمنع فيها ميزان فتح أي تطبيق مشتّت، حتى لو بقي رصيد اليوم.",
            color = MizanMuted,
            fontSize = 12.sp
        )
        Spacer(Modifier.height(10.dp))
        MizanCard(containerColor = MizanCard) {
            Column(Modifier.fillMaxWidth()) {
                SectionHeader(title = "فترة تركيز جديدة", emoji = "🧠")
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    label, { label = it },
                    label = { Text("الاسم") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        startText, { startText = it },
                        label = { Text("من (ساعة:دقيقة)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        endText, { endText = it },
                        label = { Text("إلى") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    listOf("ن", "ث", "ر", "خ", "ج", "س", "ح").forEachIndexed { index, day ->
                        val bit = 1 shl index
                        Column(horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
                            Text(day, color = MizanMuted, fontSize = 11.sp)
                            CategoryChip(
                                label = if (daysMask and bit != 0) "✓" else "·",
                                selected = daysMask and bit != 0,
                                accent = MizanEmerald
                            ) { daysMask = daysMask xor bit }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = {
                        val start = parseMinuteOfDay(startText)
                        val end = parseMinuteOfDay(endText)
                        if (label.isBlank() || start == null || end == null || daysMask == 0) {
                            error = "أدخل اسمًا ووقتين صالحين واختر يومًا واحدًا على الأقل."
                        } else {
                            onAdd(
                                FocusScheduleEntity(
                                    label = label.trim(),
                                    startMinuteOfDay = start,
                                    endMinuteOfDay = end,
                                    daysOfWeekMask = daysMask
                                )
                            )
                            error = ""
                            label = ""
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MizanEmerald),
                    modifier = Modifier.fillMaxWidth()
                ) { Text("إضافة وقت تركيز") }
                if (error.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(error, color = MizanGold, fontSize = 12.sp)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f)
        ) {
            items(schedules, key = { it.id }) { schedule ->
                MizanCard(containerColor = MizanCard) {
                    Column(Modifier.fillMaxWidth()) {
                        Text(schedule.label, color = MizanText, fontWeight = FontWeight.Bold)
                        Text(
                            "${formatMinuteOfDay(schedule.startMinuteOfDay)} – ${formatMinuteOfDay(schedule.endMinuteOfDay)} · ${daysLabel(schedule.daysOfWeekMask)}",
                            color = MizanMuted
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            TextButton(onClick = { onToggle(schedule, schedule.copy(enabled = !schedule.enabled)) }) {
                                Text(if (schedule.enabled) "إيقاف" else "تفعيل", color = if (schedule.enabled) MizanGold else MizanEmerald)
                            }
                            Row {
                                Text(if (schedule.enabled) "مفعّل" else "متوقف", color = MizanMuted, modifier = Modifier.padding(12.dp))
                                TextButton(onClick = { onDelete(schedule) }) { Text("حذف", color = MizanGold) }
                            }
                        }
                    }
                }
            }
            if (schedules.isEmpty()) item { EmptyState("لا توجد أوقات تركيز.", "⏰") }
        }
    }
}

private fun parseMinuteOfDay(value: String): Int? {
    val parts = value.trim().split(":")
    if (parts.size != 2) return null
    val hour = parts[0].toIntOrNull() ?: return null
    val minute = parts[1].toIntOrNull() ?: return null
    if (hour !in 0..23 || minute !in 0..59) return null
    return hour * 60 + minute
}

fun formatMinuteOfDay(value: Int): String =
    "%02d:%02d".format(value / 60, value % 60)

fun daysLabel(mask: Int): String {
    val days = listOf("ن", "ث", "ر", "خ", "ج", "س", "ح")
    return days.filterIndexed { index, _ -> mask and (1 shl index) != 0 }.joinToString(" ")
}
