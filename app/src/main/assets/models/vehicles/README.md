# Vehicle 3D Assets (GLB / glTF 2.0)

Place licensed, optimized `.glb` vehicle models in this directory using the exact IDs listed in `app/src/main/assets/vehicles_manifest.json`.

Example:
- `peugeot_405.glb`
- `peugeot_pars.glb`
- `bmw_m4.glb`
- `lamborghini_aventador.glb`

Guidelines for mobile OpenGL ES 3.0:
- Forward axis: `+Z`, Up axis: `+Y`, Ground plane: `Y = 0`
- Real-world scale in meters (`1 unit = 1 m`)
- Target 15k–45k triangles per vehicle (LOD0)
- Embedded PNG/JPEG textures <= 1024x1024 (power-of-two recommended)
- Material naming hints recognized by `GameRenderer.kt`:
  - `body`, `paint`, `chassis` -> receives garage paint metallic/roughness override
  - `tail`, `brake` -> receives dynamic emissive boost on brake/night
  - `headlight`, `lamp` -> receives dynamic emissive glow when headlights are on

When a `.glb` file is missing, `GltfLoader.kt` returns `null` and the game reports `نیازمند مدل GLB` honestly without drawing fake placeholder cubes.
