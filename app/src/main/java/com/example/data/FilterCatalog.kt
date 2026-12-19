package com.example.data

import com.example.model.FilterProfile

object FilterCatalog {

    val all: List<FilterProfile> = listOf(
        FilterProfile(
            id = "natural",
            name = "Natural",
            shortName = "NAT",
            category = "True",
            swatchHex = 0xFFD2D5DC,
            contrast = 1.02f,
            saturation = 1.0f,
            sharpness = 0.18f
        ),
        FilterProfile(
            id = "lmc_vivid",
            name = "LMC Vivid",
            shortName = "LMC",
            category = "Leica",
            swatchHex = 0xFFF5A623,
            contrast = 1.18f,
            saturation = 1.24f,
            brightness = -0.02f,
            temperature = 0.08f,
            highlightsRoll = 0.18f,
            sharpness = 0.42f,
            vignette = 0.24f
        ),
        FilterProfile(
            id = "hassel_natural",
            name = "Hassel",
            shortName = "HSL",
            category = "Medium",
            swatchHex = 0xFF9EA8B8,
            contrast = 1.10f,
            saturation = 1.08f,
            brightness = 0.01f,
            temperature = -0.04f,
            highlightsRoll = 0.26f,
            sharpness = 0.34f,
            vignette = 0.14f
        ),
        FilterProfile(
            id = "cine_teal",
            name = "Cine Teal",
            shortName = "CINE",
            category = "Cinema",
            swatchHex = 0xFF2FA4B8,
            contrast = 1.16f,
            saturation = 1.12f,
            brightness = -0.01f,
            temperature = -0.05f,
            shadowsLift = 0.05f,
            highlightsRoll = 0.20f,
            tealOrange = 0.72f,
            sharpness = 0.28f,
            vignette = 0.26f
        ),
        FilterProfile(
            id = "portra_400",
            name = "Portra 400",
            shortName = "PRT",
            category = "Film",
            swatchHex = 0xFFE6B68A,
            contrast = 1.04f,
            saturation = 0.96f,
            brightness = 0.04f,
            temperature = 0.24f,
            tint = 0.08f,
            shadowsLift = 0.08f,
            highlightsRoll = 0.28f,
            sharpness = 0.16f,
            vignette = 0.12f,
            grain = 0.10f
        ),
        FilterProfile(
            id = "ektar_100",
            name = "Ektar 100",
            shortName = "EKT",
            category = "Film",
            swatchHex = 0xFFE66C44,
            contrast = 1.22f,
            saturation = 1.32f,
            temperature = 0.16f,
            tint = 0.04f,
            highlightsRoll = 0.15f,
            sharpness = 0.32f,
            vignette = 0.18f,
            grain = 0.06f
        ),
        FilterProfile(
            id = "fuji_velvia",
            name = "Velvia",
            shortName = "VLV",
            category = "Film",
            swatchHex = 0xFF2EA86F,
            contrast = 1.20f,
            saturation = 1.38f,
            brightness = -0.02f,
            temperature = -0.06f,
            tint = 0.10f,
            highlightsRoll = 0.12f,
            sharpness = 0.36f,
            vignette = 0.20f
        ),
        FilterProfile(
            id = "golden_hour",
            name = "Golden",
            shortName = "GLD",
            category = "Mood",
            swatchHex = 0xFFFFB74D,
            contrast = 1.12f,
            saturation = 1.18f,
            brightness = 0.02f,
            temperature = 0.45f,
            tint = 0.06f,
            shadowsLift = 0.06f,
            highlightsRoll = 0.24f,
            sharpness = 0.24f,
            vignette = 0.22f
        ),
        FilterProfile(
            id = "night_cyber",
            name = "Cyber",
            shortName = "CYB",
            category = "Night",
            swatchHex = 0xFF7B61FF,
            contrast = 1.24f,
            saturation = 1.22f,
            brightness = -0.03f,
            temperature = -0.34f,
            tint = 0.28f,
            tealOrange = 0.45f,
            sharpness = 0.38f,
            vignette = 0.30f
        ),
        FilterProfile(
            id = "moon_crisp",
            name = "Moon Crisp",
            shortName = "MOON",
            category = "Astro",
            swatchHex = 0xFF64D2FF,
            contrast = 1.34f,
            saturation = 0.42f,
            brightness = -0.04f,
            temperature = -0.10f,
            highlightsRoll = 0.32f,
            sharpness = 0.72f,
            vignette = 0.16f
        ),
        FilterProfile(
            id = "noir_bw",
            name = "Noir B&W",
            shortName = "NOIR",
            category = "Mono",
            swatchHex = 0xFF6E737D,
            contrast = 1.32f,
            saturation = 0.0f,
            brightness = -0.02f,
            highlightsRoll = 0.22f,
            sharpness = 0.40f,
            vignette = 0.34f,
            grain = 0.14f,
            grayscale = 1.0f
        ),
        FilterProfile(
            id = "fade_matte",
            name = "Matte",
            shortName = "MTT",
            category = "Analog",
            swatchHex = 0xFFA59C8C,
            contrast = 0.94f,
            saturation = 0.80f,
            brightness = 0.03f,
            temperature = 0.14f,
            shadowsLift = 0.16f,
            highlightsRoll = 0.20f,
            sharpness = 0.14f,
            vignette = 0.18f,
            grain = 0.16f
        )
    )

    fun byId(id: String): FilterProfile =
        all.firstOrNull { it.id == id } ?: all[1] // Default to signature LMC Vivid
}
