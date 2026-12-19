package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.AspectRatioMode
import com.example.model.CameraSettingsState
import com.example.model.GridMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.opticaDataStore by preferencesDataStore(name = "optica_camera_prefs")

class CameraPreferencesRepository(private val context: Context) {

    private object Keys {
        val ASPECT_RATIO = stringPreferencesKey("aspect_ratio")
        val GRID_MODE = stringPreferencesKey("grid_mode")
        val SHOW_LEVEL = booleanPreferencesKey("show_level")
        val SHOW_HISTOGRAM = booleanPreferencesKey("show_histogram")
        val HDR_MULTI_FRAME = booleanPreferencesKey("hdr_multi_frame")
        val SUPER_RES_ZOOM = booleanPreferencesKey("super_res_zoom")
        val AUTO_MOON = booleanPreferencesKey("auto_moon")
        val MOON_BIAS = floatPreferencesKey("moon_bias")
        val HAPTICS = booleanPreferencesKey("haptics")
        val MIRROR_FRONT = booleanPreferencesKey("mirror_front")
        val HEVC = booleanPreferencesKey("hevc")
        val WATERMARK = booleanPreferencesKey("watermark")
        val LAST_FILTER = stringPreferencesKey("last_filter")
    }

    val settings: Flow<CameraSettingsState> = context.opticaDataStore.data.map { prefs ->
        CameraSettingsState(
            aspectRatio = prefs[Keys.ASPECT_RATIO]
                ?.let { name -> AspectRatioMode.entries.firstOrNull { it.name == name } }
                ?: AspectRatioMode.RATIO_4_3,
            gridMode = prefs[Keys.GRID_MODE]
                ?.let { name -> GridMode.entries.firstOrNull { it.name == name } }
                ?: GridMode.RULE_OF_THIRDS,
            showLevel = prefs[Keys.SHOW_LEVEL] ?: true,
            showHistogram = prefs[Keys.SHOW_HISTOGRAM] ?: true,
            hdrMultiFrameFusion = prefs[Keys.HDR_MULTI_FRAME] ?: true,
            superResZoom = prefs[Keys.SUPER_RES_ZOOM] ?: true,
            autoMoonDetection = prefs[Keys.AUTO_MOON] ?: true,
            moonExposureBias = prefs[Keys.MOON_BIAS] ?: 0f,
            hapticsEnabled = prefs[Keys.HAPTICS] ?: true,
            mirrorFrontCamera = prefs[Keys.MIRROR_FRONT] ?: true,
            hevcEncoding = prefs[Keys.HEVC] ?: false,
            watermarkStamp = prefs[Keys.WATERMARK] ?: false,
            lastFilterId = prefs[Keys.LAST_FILTER] ?: "lmc_vivid"
        )
    }

    suspend fun update(transform: (CameraSettingsState) -> CameraSettingsState) {
        context.opticaDataStore.edit { prefs ->
            val current = CameraSettingsState(
                aspectRatio = prefs[Keys.ASPECT_RATIO]
                    ?.let { n -> AspectRatioMode.entries.firstOrNull { it.name == n } }
                    ?: AspectRatioMode.RATIO_4_3,
                gridMode = prefs[Keys.GRID_MODE]
                    ?.let { n -> GridMode.entries.firstOrNull { it.name == n } }
                    ?: GridMode.RULE_OF_THIRDS,
                showLevel = prefs[Keys.SHOW_LEVEL] ?: true,
                showHistogram = prefs[Keys.SHOW_HISTOGRAM] ?: true,
                hdrMultiFrameFusion = prefs[Keys.HDR_MULTI_FRAME] ?: true,
                superResZoom = prefs[Keys.SUPER_RES_ZOOM] ?: true,
                autoMoonDetection = prefs[Keys.AUTO_MOON] ?: true,
                moonExposureBias = prefs[Keys.MOON_BIAS] ?: 0f,
                hapticsEnabled = prefs[Keys.HAPTICS] ?: true,
                mirrorFrontCamera = prefs[Keys.MIRROR_FRONT] ?: true,
                hevcEncoding = prefs[Keys.HEVC] ?: false,
                watermarkStamp = prefs[Keys.WATERMARK] ?: false,
                lastFilterId = prefs[Keys.LAST_FILTER] ?: "lmc_vivid"
            )
            val next = transform(current)
            prefs[Keys.ASPECT_RATIO] = next.aspectRatio.name
            prefs[Keys.GRID_MODE] = next.gridMode.name
            prefs[Keys.SHOW_LEVEL] = next.showLevel
            prefs[Keys.SHOW_HISTOGRAM] = next.showHistogram
            prefs[Keys.HDR_MULTI_FRAME] = next.hdrMultiFrameFusion
            prefs[Keys.SUPER_RES_ZOOM] = next.superResZoom
            prefs[Keys.AUTO_MOON] = next.autoMoonDetection
            prefs[Keys.MOON_BIAS] = next.moonExposureBias
            prefs[Keys.HAPTICS] = next.hapticsEnabled
            prefs[Keys.MIRROR_FRONT] = next.mirrorFrontCamera
            prefs[Keys.HEVC] = next.hevcEncoding
            prefs[Keys.WATERMARK] = next.watermarkStamp
            prefs[Keys.LAST_FILTER] = next.lastFilterId
        }
    }
}
