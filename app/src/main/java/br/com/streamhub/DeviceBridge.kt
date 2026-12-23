package br.com.streamhub

import android.accessibilityservice.AccessibilityService
import android.app.Activity
import android.os.Build
import android.view.accessibility.AccessibilityEvent

/** Modo Sono: apaga a tela quando o serviço de acessibilidade está ligado (Android 9 ou mais novo). */
class DeviceBridge(private val activity: Activity) {
    fun dormirDispositivo() {
        SleepAccessibilityService.instance?.apagarTela()
    }
}

class SleepAccessibilityService : AccessibilityService() {
    override fun onServiceConnected() { instance = this }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}
    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    fun apagarTela() {
        if (Build.VERSION.SDK_INT >= 28) performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
    }

    companion object {
        @Volatile var instance: SleepAccessibilityService? = null
    }
}
