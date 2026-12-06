package com.mizan.screenguard.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mizan.screenguard.data.AppCategory
import com.mizan.screenguard.data.AppRuleEntity
import com.mizan.screenguard.ui.theme.MizanCard
import com.mizan.screenguard.ui.theme.MizanEmerald
import com.mizan.screenguard.ui.theme.MizanGold
import com.mizan.screenguard.ui.theme.MizanMuted
import com.mizan.screenguard.ui.theme.MizanSurface
import com.mizan.screenguard.ui.theme.MizanText

@Composable
fun AppsScreen(
    rules: List<AppRuleEntity>,
    onCategoryChange: (AppRuleEntity, AppCategory) -> Unit,
    onRefresh: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf<AppCategory?>(null) }
    val filtered = rules.filter { rule ->
        val matchesQuery = query.isBlank() ||
            rule.appName.contains(query, ignoreCase = true) ||
            rule.packageName.contains(query, ignoreCase = true)
        val matchesFilter = filter == null || rule.category == filter
        matchesQuery && matchesFilter
    }

    Column(Modifier.fillMaxSize()) {
        Text(
            "التطبيقات المشتّتة تشارك نفس الرصيد اليومي. التطبيقات المفيدة والمحايدة لا تُحظر.",
            color = MizanMuted,
            fontSize = 12.sp
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("ابحث بالاسم أو الحزمة") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CategoryChip("الكل", filter == null, MizanEmerald) { filter = null }
            AppCategory.values().forEach { category ->
                CategoryChip(
                    label = "${category.emoji()} ${category.label()}",
                    selected = filter == category,
                    accent = category.color()
                ) { filter = category }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("${filtered.size} تطبيق", color = MizanMuted, fontSize = 12.sp)
            TextButton(onClick = onRefresh) { Text("مزامنة المثبّتة", color = MizanEmerald) }
        }
        Spacer(Modifier.height(6.dp))
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f)
        ) {
            items(filtered, key = { it.packageName }) { rule ->
                AppRow(rule, onCategoryChange)
            }
            if (filtered.isEmpty()) {
                item { EmptyState("لا توجد نتائج. اضغط مزامنة المثبّتة.", "🔍") }
            }
        }
    }
}

@Composable
private fun AppRow(rule: AppRuleEntity, onCategoryChange: (AppRuleEntity, AppCategory) -> Unit) {
    MizanCard(containerColor = MizanSurface) {
        Column(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                AppIcon(rule.packageName, 44.dp)
                Spacer(Modifier.size(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        rule.appName,
                        color = MizanText,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(rule.packageName, color = MizanMuted, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (rule.isSystemProtected) {
                        Text("أساسي — لا يُحظر", color = MizanEmerald, fontSize = 11.sp)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AppCategory.values().forEach { category ->
                    CategoryChip(
                        label = "${category.emoji()} ${category.label()}",
                        selected = rule.category == category,
                        accent = category.color(),
                        enabled = !rule.isSystemProtected && rule.category != category
                    ) {
                        if (!rule.isSystemProtected) onCategoryChange(rule, category)
                    }
                }
            }
        }
    }
}
