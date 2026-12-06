package com.mizan.screenguard.ui

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun StrictLockDialog(
    description: String,
    reason: String,
    code: String,
    status: String,
    codeRequested: Boolean,
    onReasonChange: (String) -> Unit,
    onCodeChange: (String) -> Unit,
    onRequestCode: () -> Unit,
    onVerifyCode: () -> Unit,
    onDelay: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("التعديل محمي") },
        text = {
            Column {
                Text(description)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = reason,
                    onValueChange = onReasonChange,
                    label = { Text("سبب طلب التعديل (3 أحرف على الأقل)") },
                    enabled = !codeRequested,
                    singleLine = true
                )
                if (codeRequested) {
                    Spacer(Modifier.height(8.dp))
                    Text(status)
                    OutlinedTextField(
                        value = code,
                        onValueChange = { onCodeChange(it.filter(Char::isDigit).take(6)) },
                        label = { Text("كود موافقة الصديق") },
                        singleLine = true
                    )
                    Button(onClick = onVerifyCode, enabled = code.length == 6) {
                        Text("التحقق وتطبيق التعديل")
                    }
                } else {
                    Button(onClick = onRequestCode, enabled = reason.trim().length >= 3) {
                        Text("طلب كود من صديقي")
                    }
                }
                Spacer(Modifier.height(4.dp))
                OutlinedButton(onClick = onDelay) {
                    Text("تأجيل محمي وإشعار صديقي")
                }
                if (status.isNotBlank()) Text(status)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("إغلاق") } }
    )
}
