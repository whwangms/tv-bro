package com.phlox.tvwebbrowser.remote

import android.content.Context
import android.content.DialogInterface
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.phlox.tvwebbrowser.R
import com.phlox.tvwebbrowser.send.QrBitmap
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * TV dialog displaying the QR code and LAN URL for pairing a phone H5 trackpad & remote.
 * Closing this dialog does NOT stop the remote control server, so the phone stays connected.
 */
object RemoteControlDialog {
    fun show(context: Context, owner: LifecycleOwner, remote: RemoteControlController) {
        val density = context.resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(24), dp(20), dp(24), dp(12))
        }

        val qrView = ImageView(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(190), dp(190)).apply {
                marginEnd = dp(24)
            }
            setBackgroundColor(Color.WHITE)
            setPadding(dp(6), dp(6), dp(6), dp(6))
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        root.addView(qrView)

        val info = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val desc = TextView(context).apply {
            text = "手机扫码即可打开免安装遥控台（支持滑动模拟鼠标、双指滚轮、远程输入网址与中文打字）。关闭此弹窗后遥控连接继续保持。"
            textSize = 14f
            setPadding(0, 0, 0, dp(12))
        }
        info.addView(desc)

        val urlText = TextView(context).apply {
            textSize = 14f
            typeface = Typeface.MONOSPACE
            setPadding(0, 0, 0, dp(8))
        }
        info.addView(urlText)

        val statusText = TextView(context).apply {
            textSize = 13f
        }
        info.addView(statusText)

        root.addView(info)

        val dialog = AlertDialog.Builder(context)
            .setTitle(R.string.remote_control_title)
            .setView(root)
            .setPositiveButton(android.R.string.ok, null)
            .setNeutralButton("刷新密钥", null)
            .setNegativeButton(if (remote.running.value) "关闭服务" else "开启服务", null)
            .create()

        var collectJob: Job? = null

        fun refreshUi() {
            val urls = remote.remoteUrls()
            val primary = urls.firstOrNull()
            if (remote.running.value && primary != null) {
                urlText.text = primary
                qrView.setImageBitmap(QrBitmap.of(primary, moduleSize = 6))
                statusText.text = "服务运行中 · 已连接手机：${remote.clientCount.value} 台"
            } else if (!remote.running.value) {
                urlText.text = "服务已停止"
                qrView.setImageDrawable(null)
                statusText.text = "点击“开启服务”后扫码连接"
            } else {
                urlText.text = "未检测到局域网 IPv4 地址"
                qrView.setImageDrawable(null)
                statusText.text = "请确认电视与手机处于同一 Wi-Fi / 局域网"
            }
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.text =
                if (remote.running.value) "关闭服务" else "开启服务"
        }

        dialog.setOnShowListener {
            refreshUi()
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL)?.setOnClickListener {
                remote.rotateToken()
                refreshUi()
            }
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.setOnClickListener {
                remote.setEnabled(!remote.running.value)
                refreshUi()
            }
            collectJob = owner.lifecycleScope.launch {
                combine(remote.running, remote.port, remote.clientCount) { r, p, c -> Triple(r, p, c) }
                    .collect { refreshUi() }
            }
        }
        dialog.setOnDismissListener {
            collectJob?.cancel()
            collectJob = null
        }
        dialog.show()
    }
}
