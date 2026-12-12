package com.fanson.ime.voice

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast

class MicrophoneActivity : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        title = "中文离线语音输入"
        if (state == null) requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, permissions, results)
        if (results.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, "请回到输入框，长按空格上滑开始听写", Toast.LENGTH_LONG).show()
        } else if (!shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)) {
            android.app.AlertDialog.Builder(this).setMessage("语音输入需要麦克风权限。可以在应用设置中开启。")
                .setPositiveButton("应用设置") { _, _ ->
                    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
                }.setNegativeButton("取消", null).setOnDismissListener { finish() }.show()
            return
        }
        finish()
    }
}
