package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.CameraPermissionState
import com.example.ui.CameraViewModel
import com.example.ui.screens.CameraScreen
import com.example.ui.screens.PermissionScreen
import com.example.ui.theme.OpticaTheme

class MainActivity : ComponentActivity() {

    private val viewModel: CameraViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        setContent {
            OpticaTheme {
                val state by viewModel.uiState.collectAsStateWithLifecycle()

                val permissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestMultiplePermissions()
                ) { results ->
                    val camGranted = results[Manifest.permission.CAMERA] == true ||
                        ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
                        PackageManager.PERMISSION_GRANTED
                    val permanentlyDenied = !camGranted &&
                        !ActivityCompat.shouldShowRequestPermissionRationale(this, Manifest.permission.CAMERA)
                    viewModel.onPermissionChanged(camGranted, permanentlyDenied)
                }

                LaunchedEffect(Unit) {
                    val camGranted = ContextCompat.checkSelfPermission(
                        this@MainActivity,
                        Manifest.permission.CAMERA
                    ) == PackageManager.PERMISSION_GRANTED
                    if (camGranted) {
                        viewModel.onPermissionChanged(true)
                    } else {
                        viewModel.onPermissionChanged(false, permanentlyDenied = false)
                    }
                }

                when (val perm = state.permissionState) {
                    is CameraPermissionState.Granted -> {
                        if (state.noCameraHardware) {
                            PermissionScreen(
                                permanentlyDenied = false,
                                noHardware = true,
                                onRequestPermission = {},
                                onOpenSettings = {}
                            )
                        } else {
                            CameraScreen(state = state, viewModel = viewModel)
                        }
                    }
                    is CameraPermissionState.Denied -> {
                        PermissionScreen(
                            permanentlyDenied = perm.permanentlyDenied,
                            noHardware = state.noCameraHardware,
                            onRequestPermission = {
                                permissionLauncher.launch(
                                    arrayOf(
                                        Manifest.permission.CAMERA,
                                        Manifest.permission.RECORD_AUDIO
                                    )
                                )
                            },
                            onOpenSettings = {
                                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                    data = Uri.fromParts("package", packageName, null)
                                }
                                runCatching { startActivity(intent) }
                            }
                        )
                    }
                    CameraPermissionState.Checking -> {
                        PermissionScreen(
                            permanentlyDenied = false,
                            noHardware = false,
                            onRequestPermission = {
                                permissionLauncher.launch(
                                    arrayOf(
                                        Manifest.permission.CAMERA,
                                        Manifest.permission.RECORD_AUDIO
                                    )
                                )
                            },
                            onOpenSettings = {}
                        )
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val camGranted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (camGranted) {
            viewModel.onPermissionChanged(true)
        }
        viewModel.onResume()
    }

    override fun onPause() {
        super.onPause()
        viewModel.onPause()
    }
}
