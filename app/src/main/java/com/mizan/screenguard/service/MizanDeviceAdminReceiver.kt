package com.mizan.screenguard.service

import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent
import com.mizan.screenguard.MizanApplication
import com.mizan.screenguard.data.OutboxEntity
import com.mizan.screenguard.data.Settings
import com.mizan.screenguard.worker.OutboxWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MizanDeviceAdminReceiver : DeviceAdminReceiver() {
    override fun onDisableRequested(context: Context, intent: Intent): CharSequence {
        if (Settings(context).armed) {
            CoroutineScope(Dispatchers.IO).launch {
                val dao = (context.applicationContext as MizanApplication).database.dao()
                dao.recordTamperAttempt(java.time.LocalDate.now().toString())
                dao.enqueue(
                    OutboxEntity(message = "⚠️ محاولة تعطيل صلاحية مسؤول الجهاز في ميزان")
                )
                OutboxWorker.schedule(context)
            }
        }
        return "تعطيل هذه الصلاحية يضعف حماية ميزان."
    }
}
