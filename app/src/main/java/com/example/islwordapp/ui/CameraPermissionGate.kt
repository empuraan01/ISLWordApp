package com.example.islwordapp.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.view.View
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.example.islwordapp.R
import com.google.android.material.button.MaterialButton

/**
 * Camera permission flow over a full-screen overlay (view_camera_permission):
 *  1. explain why before the system dialog (rationale)
 *  2. if denied: explain again with Retry
 *  3. if denied permanently: Open Settings; re-checked in [check] (call from onResume)
 *
 * Must be constructed before the activity is STARTED (i.e. in onCreate),
 * because it registers an activity-result launcher.
 */
class CameraPermissionGate(
    private val activity: AppCompatActivity,
    private val overlay: View,
    private val onGranted: () -> Unit
) {
    private val body: TextView = overlay.findViewById(R.id.tvPermissionBody)
    private val action: MaterialButton = overlay.findViewById(R.id.btnPermissionAction)

    private var granted = false
    private var deniedForever = false

    private val launcher =
        activity.registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
            if (ok) {
                grant()
            } else {
                deniedForever = !ActivityCompat.shouldShowRequestPermissionRationale(
                    activity, Manifest.permission.CAMERA
                )
                showDenied()
            }
        }

    init {
        action.setOnClickListener {
            if (deniedForever) openAppSettings() else launcher.launch(Manifest.permission.CAMERA)
        }
    }

    /** Call from onCreate and onResume (the user may have changed it in Settings). */
    fun check() {
        when {
            hasPermission() -> grant()
            !granted && overlay.visibility != View.VISIBLE -> showRationale()
        }
    }

    private fun hasPermission() =
        ContextCompat.checkSelfPermission(activity, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED

    private fun grant() {
        overlay.visibility = View.GONE
        if (!granted) {
            granted = true
            onGranted()
        }
    }

    private fun showRationale() {
        overlay.visibility = View.VISIBLE
        body.setText(R.string.permission_body)
        action.setText(R.string.permission_allow)
    }

    private fun showDenied() {
        overlay.visibility = View.VISIBLE
        if (deniedForever) {
            body.setText(R.string.permission_denied_forever_body)
            action.setText(R.string.permission_open_settings)
        } else {
            body.setText(R.string.permission_denied_body)
            action.setText(R.string.permission_allow)
        }
    }

    private fun openAppSettings() {
        activity.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                .setData(Uri.fromParts("package", activity.packageName, null))
        )
    }
}
