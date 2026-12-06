package com.mizan.screenguard.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun StrictLockDialog(
    description: String,
    friendName: String,
    reason: String,
    code: String,
    status: String,
    codeRequested: Boolean,
    onReasonChange: (String) -> Unit,
    onCodeChange: (String) -> Unit,
    onRequestCode: () -> Unit,
    onVerifyCode: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                "تعديل محمي بموافقة الصديق",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                Modifier
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(description, color = Color(0xFFE2E8F0))
                Spacer(Modifier.height(10.dp))
                Text(
                    "سيصل كود الموافقة إلى $friendName عبر Telegram. لا يمكن تطبيق التعديل قبل إرسال الكود والتحقق منه.",
                    color = Color(0xFF94A3B8),
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(14.dp))
                if (!codeRequested) {
                    OutlinedTextField(
                        value = reason,
                        onValueChange = onReasonChange,
                        label = { Text("سبب طلب التعديل (3 أحرف على الأقل)") },
                        modifier = Modifier,
                        singleLine = false,
                        minLines = 2
                    )
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = onRequestCode,
                        enabled = reason.trim().length >= 3,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981)),
                        modifier = Modifier
                    ) {
                        Text("أرسل طلب الموافقة إلى $friendName")
                    }
                } else {
                    if (status.isNotBlank()) {
                        Text(status, color = Color(0xFFF59E0B), fontSize = 13.sp)
                        Spacer(Modifier.height(10.dp))
                    }
                    OutlinedTextField(
                        value = code,
                        onValueChange = { onCodeChange(it.filter(Char::isDigit).take(6)) },
                        label = { Text("كود الموافقة المكوّن من 6 أرقام") },
                        singleLine = true
                    )
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = onVerifyCode,
                        enabled = code.length == 6,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981))
                    ) {
                        Text("تحقق وطبّق التعديل")
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    "لا توجد فترة تأجيل ولا تجاوز سريع. كل تخفيف يحتاج موافقة صديقك.",
                    color = Color(0xFF64748B),
                    fontSize = 11.sp
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("إغلاق", color = MaterialTheme.colorScheme.onSurface)
            }
        }
    )
}
