# Guía de Assets Anatómicos de Ejercicios (WebP / GIF / Lottie)

Guía oficial para integrar animaciones anatómicas de máxima nitidez en **Gym Core** (`app/src/main/assets/exercises_media/`) sin modificar código, manteniendo un único catálogo (`app/src/main/assets/exercises_catalog.json`).

## Prioridad del Reproductor Universal (`ExerciseGuideBottomSheet`)

1. **`<motionType>.webp` o `<motionType>.gif` (Alta resolución, prioritario):** Se carga con **Glide** a resolución original (`Target.SIZE_ORIGINAL`, `DiskCacheStrategy.NONE`, `fitCenter`, sin compresión destructiva y en bucle fluido; los WebP animados se promueven automáticamente a `AnimatedImageDrawable` en API 28+).
2. **`<motionType>.json` (Lottie vectorial opcional):** Solo si agregas manualmente un Lottie profesional, se reproduce con `LottieAnimationView` (`RenderMode.HARDWARE`) en bucle infinito.
3. **Respaldo vectorial temporal (`ExerciseVectorMotionView`):** Si aún no hay archivo externo en `assets/exercises_media/`, el motor `Canvas` acelerado por hardware dibuja la silueta orgánica con curvas de Bézier, sombreado volumétrico y músculo activo en rojo/coral (`#EF4444` / `#F87171`).

*Nota:* El cargador ignora mayúsculas/minúsculas al buscar en `assets/exercises_media/` y acepta tanto `<motionType>` (prioritario) como `<id>` del catálogo. No agregues `.json` geométricos en `assets/animations/`.

## Recomendaciones de Exportación

- **WebP animado / GIF:** `1080×1080 px` sin pérdida (*lossless* o calidad 95–100), fondo transparente o blanco limpio estilo FitCron, músculo activo resaltado en rojo/coral (`#EF4444` / `#F87171`).
- **Lottie JSON (opcional):** 60 fps, formas vectoriales puras (sin PNG incrustados), bucle perfecto.

## Generador Automático (`scripts/build_exercise_gifs.py`)

El proyecto incluye el script [build_exercise_gifs.py](file:///c:/Users/naimv/Downloads/Gym%20Core/scripts/build_exercise_gifs.py) junto con el mapa preparado de los 56 ejercicios en [exercise_media_map.json](file:///c:/Users/naimv/Downloads/Gym%20Core/scripts/exercise_media_map.json).

1. Instala Pillow: `pip install pillow`
2. Descarga tus pares de imágenes `start`/`peak` (por ejemplo de `RepDB/exercise-dataset`) en `tools/repdb/` y completa `startImage` / `peakImage` en `scripts/exercise_media_map.json` (o nómbralos `<motionType>_start.png` / `<motionType>_peak.png`).
3. Ejecuta:
   - `python scripts/build_exercise_gifs.py --format webp --size 720`
   - `python scripts/build_exercise_gifs.py --format gif --size 720`
   - `python scripts/build_exercise_gifs.py --validate-only`
4. Si usas imágenes de RepDB, la atribución requerida (`"Exercise data by RepDB (repdb.co)"`) ya está integrada en la pestaña **Pro**.

## Mapa Muscular Anatómico Opcional (Frente y Espalda)

`BodyMuscleMapView` renderiza por defecto siluetas humanas orgánicas con curvas Bézier suaves y sombreado sutil, manteniendo interactivos los **15 grupos musculares**. Si deseas sustituir las siluetas por renders 3D fotorrealistas, coloca 2 imágenes base de alta resolución en `app/src/main/assets/exercises_media/`:

- `muscle_map_front.webp` (vista frontal, proporción recomendada `1080×1920`, fondo transparente o limpio).
- `muscle_map_back.webp` (vista posterior, proporción recomendada `1080×1920`, fondo transparente o limpio).

Cuando existan, el mapa muscular las dibujará automáticamente como base y aplicará el mapa de calor interactivo sobre los 15 grupos musculares.

## Tabla Completa de los 56 Ejercicios Esperados

| # | Nombre (ES) | Name (EN) | motionType | Archivos exactos esperados |
|---|-------------|-----------|--------------|----------------------------|
| 1 | Press de banca plano | Flat Barbell Bench Press | `BENCH_PRESS_FLAT` | `bench_press_flat.webp`, `bench_press_flat.gif` (o `.json` opcional) |
| 2 | Press de banca con mancuernas | Flat Dumbbell Bench Press | `DUMBBELL_BENCH_PRESS` | `dumbbell_bench_press.webp`, `dumbbell_bench_press.gif` (o `.json` opcional) |
| 3 | Floor press con mancuernas | Dumbbell Floor Press | `FLOOR_PRESS` | `floor_press.webp`, `floor_press.gif` (o `.json` opcional) |
| 4 | Press de pecho en máquina | Chest Press Machine | `MACHINE_CHEST_PRESS` | `machine_chest_press.webp`, `machine_chest_press.gif` (o `.json` opcional) |
| 5 | Press inclinado con mancuernas | Incline Dumbbell Press | `DUMBBELL_INCLINE_PRESS` | `dumbbell_incline_press.webp`, `dumbbell_incline_press.gif` (o `.json` opcional) |
| 6 | Press inclinado con barra | Incline Barbell Bench Press | `BARBELL_INCLINE_PRESS` | `barbell_incline_press.webp`, `barbell_incline_press.gif` (o `.json` opcional) |
| 7 | Cruces en polea alta | Cable Chest Fly | `CABLE_CROSSOVER_FLY` | `cable_crossover_fly.webp`, `cable_crossover_fly.gif` (o `.json` opcional) |
| 8 | Aperturas con mancuernas en banco | Flat Dumbbell Chest Fly | `DUMBBELL_CHEST_FLY` | `dumbbell_chest_fly.webp`, `dumbbell_chest_fly.gif` (o `.json` opcional) |
| 9 | Aperturas en máquina (Pec Deck) | Pec Deck Machine Fly | `PEC_DECK_FLY` | `pec_deck_fly.webp`, `pec_deck_fly.gif` (o `.json` opcional) |
| 10 | Fondos en paralelas | Parallel Bar Dips | `DIPS` | `dips.webp`, `dips.gif` (o `.json` opcional) |
| 11 | Flexiones de pecho | Push-Ups | `PUSH_UP` | `push_up.webp`, `push_up.gif` (o `.json` opcional) |
| 12 | Elevaciones laterales con mancuernas | Dumbbell Lateral Raises | `DUMBBELL_LATERAL_RAISE` | `dumbbell_lateral_raise.webp`, `dumbbell_lateral_raise.gif` (o `.json` opcional) |
| 13 | Elevaciones laterales en polea | Cable Lateral Raises | `CABLE_LATERAL_RAISE` | `cable_lateral_raise.webp`, `cable_lateral_raise.gif` (o `.json` opcional) |
| 14 | Press militar de pie | Standing Overhead Press | `BARBELL_OVERHEAD_PRESS` | `barbell_overhead_press.webp`, `barbell_overhead_press.gif` (o `.json` opcional) |
| 15 | Press militar con mancuernas | Seated Dumbbell Shoulder Press | `DUMBBELL_OVERHEAD_PRESS` | `dumbbell_overhead_press.webp`, `dumbbell_overhead_press.gif` (o `.json` opcional) |
| 16 | Press Arnold con mancuernas | Arnold Dumbbell Press | `ARNOLD_PRESS` | `arnold_press.webp`, `arnold_press.gif` (o `.json` opcional) |
| 17 | Face pull en polea | Cable Face Pull | `FACE_PULL` | `face_pull.webp`, `face_pull.gif` (o `.json` opcional) |
| 18 | Pájaros / Aperturas posteriores | Rear Delt Fly | `REAR_DELT_FLY` | `rear_delt_fly.webp`, `rear_delt_fly.gif` (o `.json` opcional) |
| 19 | Dominadas pronas / Jalón al pecho | Pull-Ups / Lat Pulldown | `PULL_UP` | `pull_up.webp`, `pull_up.gif` (o `.json` opcional) |
| 20 | Dominadas lastradas | Weighted Pull-Ups | `WEIGHTED_PULL_UP` | `weighted_pull_up.webp`, `weighted_pull_up.gif` (o `.json` opcional) |
| 21 | Jalón al pecho en polea | Lat Pulldown | `LAT_PULLDOWN` | `lat_pulldown.webp`, `lat_pulldown.gif` (o `.json` opcional) |
| 22 | Remo con barra | Barbell Bent-Over Row | `BARBELL_BENT_ROW` | `barbell_bent_row.webp`, `barbell_bent_row.gif` (o `.json` opcional) |
| 23 | Remo inclinado con mancuernas | Bent-Over Dumbbell Row | `DUMBBELL_BENT_ROW` | `dumbbell_bent_row.webp`, `dumbbell_bent_row.gif` (o `.json` opcional) |
| 24 | Remo Pendlay con barra | Pendlay Barbell Row | `PENDLAY_ROW` | `pendlay_row.webp`, `pendlay_row.gif` (o `.json` opcional) |
| 25 | Remo con mancuerna a un brazo | Single-Arm Dumbbell Row | `ONE_ARM_DUMBBELL_ROW` | `one_arm_dumbbell_row.webp`, `one_arm_dumbbell_row.gif` (o `.json` opcional) |
| 26 | Remo apoyo en pecho | Chest-Supported Dumbbell Row | `CHEST_SUPPORTED_ROW` | `chest_supported_row.webp`, `chest_supported_row.gif` (o `.json` opcional) |
| 27 | Remo sentado en polea baja | Seated Cable Row | `SEATED_CABLE_ROW` | `seated_cable_row.webp`, `seated_cable_row.gif` (o `.json` opcional) |
| 28 | Curl de bíceps con barra | EZ-Bar / Barbell Bicep Curl | `BARBELL_BICEP_CURL` | `barbell_bicep_curl.webp`, `barbell_bicep_curl.gif` (o `.json` opcional) |
| 29 | Curl de bíceps con mancuernas | Standing Dumbbell Bicep Curl | `DUMBBELL_BICEP_CURL` | `dumbbell_bicep_curl.webp`, `dumbbell_bicep_curl.gif` (o `.json` opcional) |
| 30 | Curl inclinado con mancuernas | Incline Dumbbell Curl | `INCLINE_DUMBBELL_CURL` | `incline_dumbbell_curl.webp`, `incline_dumbbell_curl.gif` (o `.json` opcional) |
| 31 | Curl martillo con mancuernas | Dumbbell Hammer Curl | `HAMMER_CURL` | `hammer_curl.webp`, `hammer_curl.gif` (o `.json` opcional) |
| 32 | Curl predicador en banco Scott | Preacher Curl | `PREACHER_CURL` | `preacher_curl.webp`, `preacher_curl.gif` (o `.json` opcional) |
| 33 | Extensión de tríceps en polea | Cable Tricep Pushdown | `TRICEP_PUSHDOWN` | `tricep_pushdown.webp`, `tricep_pushdown.gif` (o `.json` opcional) |
| 34 | Extensión de tríceps tras nuca | Overhead Dumbbell Tricep Extension | `OVERHEAD_TRICEP_EXTENSION` | `overhead_tricep_extension.webp`, `overhead_tricep_extension.gif` (o `.json` opcional) |
| 35 | Press francés / Rompecráneos | EZ-Bar Skullcrusher | `SKULLCRUSHER` | `skullcrusher.webp`, `skullcrusher.gif` (o `.json` opcional) |
| 36 | Sentadilla trasera con barra | Barbell Back Squat | `BACK_SQUAT` | `back_squat.webp`, `back_squat.gif` (o `.json` opcional) |
| 37 | Sentadilla frontal / Hack Squat | Front Squat / Hack Squat | `FRONT_SQUAT` | `front_squat.webp`, `front_squat.gif` (o `.json` opcional) |
| 38 | Sentadilla goblet con mancuerna | Dumbbell Goblet Squat | `GOBLET_SQUAT` | `goblet_squat.webp`, `goblet_squat.gif` (o `.json` opcional) |
| 39 | Prensa inclinada de pierna | 45-Degree Leg Press | `LEG_PRESS` | `leg_press.webp`, `leg_press.gif` (o `.json` opcional) |
| 40 | Zancada búlgara con mancuernas | Bulgarian Split Squat | `BULGARIAN_SPLIT_SQUAT` | `bulgarian_split_squat.webp`, `bulgarian_split_squat.gif` (o `.json` opcional) |
| 41 | Zancadas alternas / Desplantes | Alternating Dumbbell Lunges | `WALKING_LUNGE` | `walking_lunge.webp`, `walking_lunge.gif` (o `.json` opcional) |
| 42 | Extensión de cuádriceps | Leg Extension | `LEG_EXTENSION` | `leg_extension.webp`, `leg_extension.gif` (o `.json` opcional) |
| 43 | Peso muerto rumano con barra (RDL) | Barbell Romanian Deadlift (RDL) | `ROMANIAN_DEADLIFT` | `romanian_deadlift.webp`, `romanian_deadlift.gif` (o `.json` opcional) |
| 44 | Peso muerto rumano con mancuernas | Dumbbell Romanian Deadlift | `DUMBBELL_ROMANIAN_DEADLIFT` | `dumbbell_romanian_deadlift.webp`, `dumbbell_romanian_deadlift.gif` (o `.json` opcional) |
| 45 | Peso muerto convencional | Conventional Deadlift | `CONVENTIONAL_DEADLIFT` | `conventional_deadlift.webp`, `conventional_deadlift.gif` (o `.json` opcional) |
| 46 | Peso muerto sumo | Sumo Deadlift | `SUMO_DEADLIFT` | `sumo_deadlift.webp`, `sumo_deadlift.gif` (o `.json` opcional) |
| 47 | Curl femoral tumbado | Lying Leg Curl | `LEG_CURL` | `leg_curl.webp`, `leg_curl.gif` (o `.json` opcional) |
| 48 | Curl femoral sentado | Seated Leg Curl | `SEATED_LEG_CURL` | `seated_leg_curl.webp`, `seated_leg_curl.gif` (o `.json` opcional) |
| 49 | Hip thrust con barra | Barbell Hip Thrust | `HIP_THRUST` | `hip_thrust.webp`, `hip_thrust.gif` (o `.json` opcional) |
| 50 | Puente de glúteo | Glute Bridge | `GLUTE_BRIDGE` | `glute_bridge.webp`, `glute_bridge.gif` (o `.json` opcional) |
| 51 | Elevación de gemelos de pie | Standing Calf Raise | `CALF_RAISE` | `calf_raise.webp`, `calf_raise.gif` (o `.json` opcional) |
| 52 | Elevación de gemelos sentado | Seated Calf Raise | `SEATED_CALF_RAISE` | `seated_calf_raise.webp`, `seated_calf_raise.gif` (o `.json` opcional) |
| 53 | Plancha abdominal | Forearm Plank | `CORE_PLANK` | `core_plank.webp`, `core_plank.gif` (o `.json` opcional) |
| 54 | Crunch en polea alta | Cable Crunch | `CABLE_CRUNCH` | `cable_crunch.webp`, `cable_crunch.gif` (o `.json` opcional) |
| 55 | Elevaciones de piernas colgado | Hanging Leg Raises | `HANGING_LEG_RAISE` | `hanging_leg_raise.webp`, `hanging_leg_raise.gif` (o `.json` opcional) |
| 56 | Crunch abdominal / Rueda abdominal | Floor Crunch / Ab Wheel | `CRUNCH_LEG_RAISE` | `crunch_leg_raise.webp`, `crunch_leg_raise.gif` (o `.json` opcional) |
