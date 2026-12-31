# IRAN DRIVE: ULTIMATE (0.2 — Graphics & Engine Upgrade)

Native Android (Kotlin, OpenGL ES 3.0, Gradle, Java 17) driving game — **not** migrated to Unity or Unreal Engine.

## What Was Implemented in This Repository

### OpenGL ES 3.0 Rendering Engine (`Shaders.kt`, `GameRenderer.kt`, `ProceduralTextures.kt`)
- Cook-Torrance GGX PBR shader (`#version 300 es`) with metallic-roughness workflow.
- Derivative-based tangent-space **normal mapping** (works with or without precomputed tangents).
- Directional sunlight **shadow mapping** FBO (`GL_DEPTH_COMPONENT24`) with configurable PCF (off / 1-tap / 3x3 9-tap soft shadows).
- Analytical sky/horizon/sun reflection approximation (fast on mobile GPUs).
- ACES Filmic tone mapping + gamma correction.
- Exponential atmospheric height fog synced to time of day & weather.
- Dynamic **headlight spotlights** (2 beams) and up to 4 nearest **streetlight point lights**.
- Procedural mipmapped PBR textures (albedo + normal + roughness/metallic) with optional anisotropic filtering for: Asphalt (worn tracks + Persian highway markings), Desert Sand, Grass/Moss, Sidewalk, Animated Water, Persian Brick, and Isfahan Turquoise Tile.
- Procedural Sky Dome shader (gradient sky, sun/moon disk, animated fBM clouds, twinkling night stars).

### 8 Distinctive Iranian Environments (`EnvironmentSystem.kt`)
Chunk-streamed around the car with distance culling and LOD:
1. **Tehran** (high-rises, blue Persian highway gantry signs, Milad-inspired distant tower, Alborz silhouette, sidewalks, streetlights)
2. **Northern Iran** (lush foothills, Caspian pitched-roof villas, trees)
3. **Hyrcanian Forest** (dense canopy corridor)
4. **Mountain Road** (guardrails, layered cliffs)
5. **Central Desert** (dunes, rocky mesas)
6. **Isfahan Historic** (buff-brick arcades, turquoise domes & minarets, cypress trees)
7. **Shiraz Gardens** (limestone walls, garden pavilions, cypress groves)
8. **Coastal Highway** (animated shimmering water plane, seawall, palms)

### Time of Day & Weather (`WeatherSystem.kt`, `EffectsSystem.kt`)
- Times: Morning (`صبح`), Noon (`ظهر`), Sunset (`غروب`), Night (`شب`).
- Weather: Clear (`صاف`), Cloudy (`ابری`), Rain (`بارانی`), Fog (`مه‌آلود`).
- Effects: wet darkened asphalt with puddle roughness variation, pooled rain streaks, off-road dust trails (sand/dirt), drift/handbrake tire smoke, exhaust puffs, ring-buffered skid marks, auto headlights & streetlights at sunset/night/rain/fog.

### Functional Graphics Settings (`GraphicsConfig.kt`)
- **LOW (`کم`)**: shadows off, normal maps off, Blinn-Phong fallback, no tire marks, 96 particles max, 420m draw distance, 256px textures, 1x anisotropy.
- **MEDIUM (`متوسط`)**: 512px shadow map (1-tap), PBR + normal maps + reflections + ACES tone mapping, 280 particles, 180 tire marks, 780m draw distance, 512px textures, 4x anisotropy.
- **HIGH (`بالا`)**: 1024px shadow map (9-tap PCF soft shadows), full PBR/reflections/tone mapping, 640 particles, 400 tire marks, 1250m draw distance, 512px textures, 8x anisotropy.
- Persisted via `SharedPreferences`.

### 51-Vehicle Catalog & Binary GLB Loader (`VehicleCatalog.kt`, `GltfLoader.kt`, `assets/vehicles_manifest.json`)
- Registers all **30 Iranian** and **21 International** vehicles with realistic dimensions, physics tuning, paint palette, rim styles, spoiler/body-kit toggles, and a pure-Kotlin binary **glTF 2.0 (.glb)** loader.
- **Honest Asset Status**: No licensed `.glb` 3D vehicle models were bundled in the original archive, and no placeholder cubes are substituted for real cars. All 51 entries are honestly marked `MISSING` until you place licensed `.glb` files in `app/src/main/assets/models/vehicles/<id>.glb`.

### Preserved Gameplay & Persian UI (`MainActivity.kt`, `Physics.kt`)
- Preserves all Phase 1 touch controls (`◀`, `▶`, `گاز`, `ترمز / عقب`, `دستی`), Arcade/Simulation toggle, off-road grip, reverse, and handbrake braking.
- Adds speed + gear HUD, FPS counter, vehicle GLB status indicator, and scrollable Persian controls for Camera (`داخل`, `کاپوت`, `تعقیب`, `دور`), Biome, Time, Weather, Graphics Quality, Headlights, and Garage (51 vehicles + paint/rim/spoiler/bodykit customization).

## Build & Testing Status
- **Environment limitation**: This project was upgraded in an offline environment without Android SDK, Gradle, or `kotlinc`. Therefore `gradle testDebugUnitTest assembleDebug` could **not** be executed here, and no APK binary was compiled.
- **Static verification performed**: Valid XML (`AndroidManifest.xml`), valid synchronized JSON (`vehicles_manifest.json`), balanced delimiters across all 16 Kotlin files, valid `#version 300 es` headers & delimiter checks across all 10 GLSL shaders, and 100% uniform name cross-check between `Shaders.kt` and `GameRenderer.kt` / `EffectsSystem.kt`.
- **GitHub Actions CI**: `.github/workflows/android.yml` is already configured to run `gradle testDebugUnitTest assembleDebug --stacktrace` and upload `IRAN-DRIVE-ULTIMATE.apk`.

## Still Missing / Requires Next Steps
- Licensed `.glb` 3D vehicle models (all 51).
- AI traffic vehicles, racing opponents, collision physics, audio engine, local multiplayer, and full-world save state.
- On-device verification of shader compilation, shadow depth precision (`GL_DEPTH_COMPONENT24`), FPS, thermals, and battery consumption across real Android GPUs (Adreno, Mali, PowerVR).
