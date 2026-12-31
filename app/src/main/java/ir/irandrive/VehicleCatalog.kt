package ir.irandrive

enum class VehicleCategory(val displayFa: String) {
    IRANIAN("ایرانی"),
    INTERNATIONAL("بین‌المللی")
}

enum class AssetStatus(val displayFa: String) {
    MISSING("نیازمند مدل GLB"),
    READY("مدل GLB آماده")
}

data class PaintOption(val nameFa: String, val r: Float, val g: Float, val b: Float, val metallic: Float, val roughness: Float)

data class VehicleSpec(
    val id: String,
    val name: String,
    val brand: String,
    val category: VehicleCategory,
    val lengthM: Float,
    val widthM: Float,
    val heightM: Float,
    val wheelbaseM: Float,
    val wheelRadiusM: Float,
    val powerScale: Float,
    val gripScale: Float,
    val maxSpeedKmh: Int,
    val assetPath: String = "models/vehicles/$id.glb",
    val defaultStatus: AssetStatus = AssetStatus.MISSING
)

data class VehicleCustomization(
    val paintIndex: Int = 0,
    val rimIndex: Int = 0,
    val spoilerEnabled: Boolean = false,
    val bodyKitEnabled: Boolean = false
)

object VehicleCatalog {
    val paintPalette = listOf(
        PaintOption("سفید یخچالی", 0.93f, 0.93f, 0.91f, 0.15f, 0.24f),
        PaintOption("مشکی متالیک", 0.06f, 0.06f, 0.07f, 0.65f, 0.20f),
        PaintOption("نقره‌ای", 0.72f, 0.74f, 0.76f, 0.82f, 0.22f),
        PaintOption("خاکستری سربی", 0.30f, 0.32f, 0.35f, 0.70f, 0.25f),
        PaintOption("آبی کاربنی", 0.08f, 0.20f, 0.56f, 0.62f, 0.22f),
        PaintOption("قرمز متالیک", 0.68f, 0.08f, 0.10f, 0.58f, 0.22f),
        PaintOption("بژ / شامپاینی", 0.72f, 0.65f, 0.52f, 0.55f, 0.26f),
        PaintOption("سبز یشمی", 0.08f, 0.32f, 0.22f, 0.60f, 0.24f),
        PaintOption("زرد مسابقه‌ای", 0.92f, 0.74f, 0.08f, 0.25f, 0.22f),
        PaintOption("نارنجی غروب", 0.88f, 0.34f, 0.06f, 0.45f, 0.22f)
    )

    val rimStylesFa = listOf("فابریک", "اسپرت مشکی", "کروم ۵ پره", "برنز مسابقه‌ای")

    val allVehicles: List<VehicleSpec> = listOf(
        // --- Iranian vehicles (30) ---
        VehicleSpec("peugeot_405", "Peugeot 405", "IKCO", VehicleCategory.IRANIAN, 4.41f, 1.72f, 1.41f, 2.67f, 0.32f, 0.95f, 0.96f, 190),
        VehicleSpec("peugeot_pars", "Peugeot Pars", "IKCO", VehicleCategory.IRANIAN, 4.50f, 1.72f, 1.41f, 2.67f, 0.32f, 1.00f, 1.00f, 195),
        VehicleSpec("peugeot_206", "Peugeot 206", "IKCO", VehicleCategory.IRANIAN, 3.84f, 1.65f, 1.43f, 2.44f, 0.30f, 0.94f, 1.04f, 188),
        VehicleSpec("peugeot_207", "Peugeot 207", "IKCO", VehicleCategory.IRANIAN, 3.87f, 1.67f, 1.44f, 2.44f, 0.31f, 0.98f, 1.06f, 192),
        VehicleSpec("samand", "Samand", "IKCO", VehicleCategory.IRANIAN, 4.41f, 1.72f, 1.46f, 2.67f, 0.32f, 0.98f, 0.98f, 192),
        VehicleSpec("soren", "Soren", "IKCO", VehicleCategory.IRANIAN, 4.53f, 1.72f, 1.46f, 2.67f, 0.32f, 1.06f, 1.02f, 200),
        VehicleSpec("dena", "Dena", "IKCO", VehicleCategory.IRANIAN, 4.56f, 1.72f, 1.46f, 2.67f, 0.33f, 1.05f, 1.04f, 200),
        VehicleSpec("dena_plus", "Dena Plus Turbo", "IKCO", VehicleCategory.IRANIAN, 4.56f, 1.72f, 1.46f, 2.67f, 0.33f, 1.18f, 1.08f, 212),
        VehicleSpec("tara", "Tara", "IKCO", VehicleCategory.IRANIAN, 4.52f, 1.75f, 1.47f, 2.65f, 0.33f, 1.06f, 1.06f, 200),
        VehicleSpec("runna", "Runna", "IKCO", VehicleCategory.IRANIAN, 4.29f, 1.68f, 1.46f, 2.44f, 0.31f, 0.95f, 1.00f, 185),
        VehicleSpec("paykan", "Paykan", "Iran National", VehicleCategory.IRANIAN, 4.25f, 1.61f, 1.43f, 2.50f, 0.31f, 0.72f, 0.80f, 150),
        VehicleSpec("pride", "Pride 131", "Saipa", VehicleCategory.IRANIAN, 3.94f, 1.61f, 1.46f, 2.35f, 0.28f, 0.74f, 0.82f, 155),
        VehicleSpec("tiba", "Tiba", "Saipa", VehicleCategory.IRANIAN, 4.11f, 1.64f, 1.48f, 2.41f, 0.29f, 0.84f, 0.88f, 170),
        VehicleSpec("quick", "Quick", "Saipa", VehicleCategory.IRANIAN, 4.01f, 1.68f, 1.53f, 2.41f, 0.30f, 0.86f, 0.92f, 172),
        VehicleSpec("shahin", "Shahin", "Saipa", VehicleCategory.IRANIAN, 4.45f, 1.77f, 1.49f, 2.65f, 0.32f, 1.04f, 1.04f, 195),
        VehicleSpec("aria", "Aria", "Saipa", VehicleCategory.IRANIAN, 4.30f, 1.78f, 1.61f, 2.65f, 0.35f, 1.06f, 1.00f, 192),
        VehicleSpec("atlas", "Atlas", "Saipa", VehicleCategory.IRANIAN, 4.01f, 1.68f, 1.53f, 2.41f, 0.30f, 0.88f, 0.94f, 175),
        VehicleSpec("tondar_90", "Tondar 90 (L90)", "Renault/IKCO", VehicleCategory.IRANIAN, 4.25f, 1.74f, 1.53f, 2.63f, 0.31f, 0.98f, 0.98f, 185),
        VehicleSpec("sandero", "Sandero", "Renault/Pars Khodro", VehicleCategory.IRANIAN, 4.02f, 1.75f, 1.53f, 2.59f, 0.31f, 0.98f, 1.02f, 185),
        VehicleSpec("megane", "Megane", "Renault/Pars Khodro", VehicleCategory.IRANIAN, 4.50f, 1.78f, 1.46f, 2.69f, 0.33f, 1.12f, 1.10f, 205),
        VehicleSpec("nissan_zamyad", "Nissan Zamyad", "Zamyad", VehicleCategory.IRANIAN, 4.70f, 1.72f, 1.78f, 2.85f, 0.37f, 0.82f, 0.78f, 145),
        VehicleSpec("nissan_patrol", "Nissan Patrol", "Pars Khodro", VehicleCategory.IRANIAN, 4.82f, 1.93f, 1.85f, 2.97f, 0.42f, 1.10f, 0.95f, 180),
        VehicleSpec("arisun", "Arisun", "IKCO", VehicleCategory.IRANIAN, 4.68f, 1.72f, 1.47f, 2.75f, 0.32f, 0.88f, 0.86f, 165),
        VehicleSpec("kmc_j7", "KMC J7", "Kerman Motor", VehicleCategory.IRANIAN, 4.77f, 1.82f, 1.49f, 2.76f, 0.34f, 1.24f, 1.12f, 215),
        VehicleSpec("kmc_t8", "KMC T8", "Kerman Motor", VehicleCategory.IRANIAN, 5.33f, 1.88f, 1.83f, 3.09f, 0.40f, 1.12f, 0.96f, 180),
        VehicleSpec("kmc_k7", "KMC K7", "Kerman Motor", VehicleCategory.IRANIAN, 4.77f, 1.90f, 1.70f, 2.75f, 0.37f, 1.20f, 1.04f, 202),
        VehicleSpec("mazda_3", "Mazda 3", "Bahman", VehicleCategory.IRANIAN, 4.58f, 1.76f, 1.47f, 2.64f, 0.33f, 1.16f, 1.14f, 212),
        VehicleSpec("capra", "Capra", "Bahman", VehicleCategory.IRANIAN, 5.20f, 1.82f, 1.74f, 3.02f, 0.39f, 0.96f, 0.90f, 168),
        VehicleSpec("fidelity", "Fidelity", "Bahman", VehicleCategory.IRANIAN, 4.74f, 1.90f, 1.71f, 2.75f, 0.37f, 1.14f, 1.02f, 198),
        VehicleSpec("dignity", "Dignity", "Bahman", VehicleCategory.IRANIAN, 4.69f, 1.87f, 1.65f, 2.78f, 0.36f, 1.18f, 1.05f, 205),

        // --- International vehicles (21) ---
        VehicleSpec("bmw_m2", "BMW M2", "BMW", VehicleCategory.INTERNATIONAL, 4.58f, 1.89f, 1.40f, 2.75f, 0.34f, 1.68f, 1.32f, 285),
        VehicleSpec("bmw_m3", "BMW M3", "BMW", VehicleCategory.INTERNATIONAL, 4.80f, 1.90f, 1.43f, 2.86f, 0.35f, 1.78f, 1.36f, 290),
        VehicleSpec("bmw_m4", "BMW M4", "BMW", VehicleCategory.INTERNATIONAL, 4.80f, 1.89f, 1.39f, 2.86f, 0.35f, 1.82f, 1.38f, 292),
        VehicleSpec("bmw_m5", "BMW M5", "BMW", VehicleCategory.INTERNATIONAL, 4.98f, 1.90f, 1.47f, 2.98f, 0.36f, 1.92f, 1.40f, 305),
        VehicleSpec("bmw_m8", "BMW M8", "BMW", VehicleCategory.INTERNATIONAL, 4.87f, 1.91f, 1.36f, 2.83f, 0.35f, 1.94f, 1.40f, 305),
        VehicleSpec("mercedes_amg", "Mercedes-AMG GT", "Mercedes-AMG", VehicleCategory.INTERNATIONAL, 4.55f, 1.94f, 1.29f, 2.63f, 0.35f, 1.95f, 1.42f, 312),
        VehicleSpec("lamborghini_aventador", "Lamborghini Aventador", "Lamborghini", VehicleCategory.INTERNATIONAL, 4.80f, 2.03f, 1.14f, 2.70f, 0.36f, 2.25f, 1.50f, 350),
        VehicleSpec("lamborghini_huracan", "Lamborghini Huracan", "Lamborghini", VehicleCategory.INTERNATIONAL, 4.52f, 1.93f, 1.17f, 2.62f, 0.35f, 2.15f, 1.52f, 325),
        VehicleSpec("ferrari_488", "Ferrari 488", "Ferrari", VehicleCategory.INTERNATIONAL, 4.57f, 1.95f, 1.21f, 2.65f, 0.35f, 2.18f, 1.52f, 330),
        VehicleSpec("ferrari_f8", "Ferrari F8 Tributo", "Ferrari", VehicleCategory.INTERNATIONAL, 4.61f, 1.98f, 1.21f, 2.65f, 0.35f, 2.24f, 1.55f, 340),
        VehicleSpec("porsche_911_gt3_rs", "Porsche 911 GT3 RS", "Porsche", VehicleCategory.INTERNATIONAL, 4.57f, 1.90f, 1.32f, 2.46f, 0.35f, 2.12f, 1.65f, 296),
        VehicleSpec("nissan_gtr", "Nissan GT-R", "Nissan", VehicleCategory.INTERNATIONAL, 4.71f, 1.90f, 1.37f, 2.78f, 0.35f, 2.02f, 1.48f, 315),
        VehicleSpec("toyota_supra", "Toyota Supra", "Toyota", VehicleCategory.INTERNATIONAL, 4.38f, 1.85f, 1.29f, 2.47f, 0.34f, 1.72f, 1.34f, 275),
        VehicleSpec("toyota_land_cruiser", "Toyota Land Cruiser", "Toyota", VehicleCategory.INTERNATIONAL, 4.98f, 1.98f, 1.95f, 2.85f, 0.43f, 1.38f, 1.06f, 210),
        VehicleSpec("ford_mustang", "Ford Mustang", "Ford", VehicleCategory.INTERNATIONAL, 4.79f, 1.92f, 1.38f, 2.72f, 0.35f, 1.78f, 1.24f, 285),
        VehicleSpec("chevrolet_camaro", "Chevrolet Camaro", "Chevrolet", VehicleCategory.INTERNATIONAL, 4.78f, 1.90f, 1.35f, 2.81f, 0.35f, 1.82f, 1.28f, 290),
        VehicleSpec("dodge_challenger", "Dodge Challenger", "Dodge", VehicleCategory.INTERNATIONAL, 5.02f, 1.92f, 1.45f, 2.95f, 0.36f, 1.92f, 1.20f, 315),
        VehicleSpec("audi_rs7", "Audi RS7", "Audi", VehicleCategory.INTERNATIONAL, 5.01f, 1.95f, 1.42f, 2.93f, 0.36f, 1.96f, 1.46f, 305),
        VehicleSpec("mclaren_720s", "McLaren 720S", "McLaren", VehicleCategory.INTERNATIONAL, 4.54f, 1.93f, 1.20f, 2.67f, 0.35f, 2.26f, 1.56f, 341),
        VehicleSpec("bugatti_chiron", "Bugatti Chiron", "Bugatti", VehicleCategory.INTERNATIONAL, 4.54f, 2.04f, 1.21f, 2.71f, 0.37f, 2.48f, 1.62f, 420),
        VehicleSpec("koenigsegg_jesko", "Koenigsegg Jesko", "Koenigsegg", VehicleCategory.INTERNATIONAL, 4.61f, 2.03f, 1.21f, 2.70f, 0.36f, 2.50f, 1.66f, 440)
    )

    fun byId(id: String): VehicleSpec = allVehicles.firstOrNull { it.id == id } ?: allVehicles.first()

    fun iranianVehicles(): List<VehicleSpec> = allVehicles.filter { it.category == VehicleCategory.IRANIAN }

    fun internationalVehicles(): List<VehicleSpec> = allVehicles.filter { it.category == VehicleCategory.INTERNATIONAL }
}
