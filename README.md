# Gym Core (`com.gymcore.app`)

**Versión actual:** `2.29` (`versionCode: 29`)  
**Plataforma:** Android Nativo (Java 11 · `minSdk 24` · `compileSdk 37` · `targetSdk 37`)  
**Arquitectura:** Offline-First · MVVM · Room (`gym_core.db`, esquema `v13`) · Material Components  

---

## 1. Resumen General

**Gym Core** es una aplicación Android nativa con arquitectura **Offline-First** para el seguimiento integral de entrenamiento de fuerza e hipertrofia, distribución muscular, nutrición diaria y medidas corporales. Toda la experiencia central —rutinas con configuración de **peso objetivo, series, reps y descanso**, sesiones en vivo con minibarra persistente, editor total de sesiones históricas con sincronización de Inicio/Duración/Fin vía `NumberPicker` y recálculo automático de PRs, temporizador de descanso en segundo plano, **56 demostraciones multimedia remasterizadas (`exercises_media/*.webp`, 18 frames)** con botón **Pausar/Reanudar**, **Ampliar** y respaldo vectorial despejado, vista de **Análisis** con cuadrículas limpias de 2 columnas (sin punto medio `·`) en **Resumen de últimos 7 días** y **Series efectivas**, mapa anatómico Frente/Espalda + lista estilizada con badges y barras de progreso, escáner dual de comida on-device sin internet ni claves de API, planificador semanal, medidas bilaterales con cálculo automático de % de grasa (Navy SEAL y Deurenberg) y exportación ejecutiva— opera localmente sobre SQLite/Room (`gym_core.db`), complementada con copias de seguridad locales idempotentes y sincronización incremental opcional en Cloud Firestore.

---

## 2. Módulos y Funcionalidades Completas

### Entrenar, Sesión en Vivo y Editor de Historial (`WorkoutFragment`, `WorkoutActivity`, `WorkoutExerciseListController`, `WorkoutTimerController`, `LiveRoutineEditorDialog`, `EditPastSessionBottomSheet`, `PastSessionEditorEngine`, `ActiveWorkoutDraftStore`, `RestTimerService`, `ExploreRoutinesActivity`)
- **Gestión CRUD de rutinas con categorías, fecha/hora y configuración por ejercicio (`RoutineExerciseConfig`):**
  - Crear, editar, renombrar, reordenar y eliminar rutinas con clasificación (`RoutineCategory`: *Fuerza*, *Hipertrofia*, *Push/Pull/Legs*, *Full Body*, *Cardio*, *Casa*), chips de filtro y fecha/hora editable (`dd MMM yyyy · HH:mm` mediante `DateTimeFormatHelper`).
  - Tarjetas limpias en la pantalla de inicio (nombre + compartir, categoría + fecha/hora, resumen compacto de ejercicios y botones **Iniciar**, **Editar**, **Eliminar**). El diálogo **Crear rutina** mantiene el formulario despejado; en **Editar rutina** cada ejercicio permite configurar **Peso objetivo (`kg`/`lb`, almacenado en `kg` base en `exercise_configs_json`)**, **Series**, **Reps** y **Descanso (`mm:ss`)**, con nombre completo en 2 líneas y botones uniformes de `32dp` (`💪`, `↑`, `↓`, `✕`).
  - Encabezado superior unificado y simétrico en la pantalla de inicio (logo + **Gym Core** a la izquierda; píldoras `ES`/`EN` y **Salir** de `36dp` a la derecha).
- **Catálogo de rutinas precargadas (`ExploreRoutinesActivity`):** Explora **11 rutinas** en **5 categorías** (`assets/preset_routines.json`) con clonación a tu biblioteca local en un toque.
- **Sesiones en vivo, encabezado desplegable y conversión `kg/lb` siempre accesible (`WorkoutActivity`, `WorkoutExerciseListController`):**
  - Sesiones guiadas por rutina (precargando peso objetivo convertido a la unidad activa, series, reps y descanso) o sesiones libres, con edición de metadatos (`WorkoutSessionMetadataDialog`) y drag & drop de ejercicios y series.
  - **Encabezado desplegable sin saltos de teclado:** Al deslizar hacia abajo en `NestedScrollView`, el encabezado grande se recorre suavemente hacia una barra compacta fija con nombre, cronómetro en vivo, botón compacto **`kg`/`lb`** (`btnCompactUnit`) y botón **Terminar**; las transiciones se congelan mientras `WindowInsetsCompat.Type.ime()` está visible.
  - **Selector global `kg`/`lb` contextual:** Retirado de la pantalla inicial y ubicado exactamente donde hay cargas: barra superior expandida y barra compacta fija de `WorkoutActivity`, encabezados tocables `kg`/`lb` de cada tarjeta de ejercicio, calculadora de discos (`PlateCalculator`), diálogo **Editar rutina** y encabezado fijo de `EditPastSessionBottomSheet`.
  - **Alineación exacta (`SetColumnSpec`):** Encabezados (`Serie`, `Ant.`, `kg/lb`, `Reps`, `✓`) y filas de series comparten pesos, márgenes y paddings idénticos con auto-ajuste uniforme (`8sp–11sp`) apto para fuentes grandes (`1.3x`).
- **Edición de rutina en vivo sin pérdida de datos (`LiveRoutineEditorDialog`):** Permite renombrar la sesión y ejercicios, añadir, quitar y reordenar (`↑`/`↓`) durante el entrenamiento preservando bloques por `blockId` sin perder series registradas en Room ni valores escritos sin marcar. Solicita confirmación antes de quitar ejercicios con series registradas y, al finalizar, pregunta si actualizar la rutina base o guardar solo la sesión actual.
- **Editor Total de Sesiones Históricas (`EditPastSessionBottomSheet`, `PastSessionEditorEngine`):**
  - Accesible desde el historial en **Entrenar** (`WorkoutFragment`) y desde **Análisis** (`AnalyticsFragment`).
  - Permite corregir nombre, categoría, fecha/hora de inicio, duración y hora de fin con sincronización mediante **`NumberPicker`** (`horas`, `minutos`, `segundos`), renombrar/reordenar/eliminar/añadir ejercicios y editar/agregar/quitar series (peso en `KG`/`LB` preservando `exactWeightKg`, repeticiones, tipo de serie, estado completado `✓` y notas).
  - Barra de título y selector **`kg`/`lb`** fijos en la parte superior fuera del scroll; al guardar recalcula automáticamente los récords personales (`PrCalculator`) y refresca las gráficas, el mapa muscular y el resumen semanal.
- **Minibarra persistente y supervivencia ante cierre o reinicio (`ActiveWorkoutDraftStore`, `MainActivity`):**
  - El botón **Atrás** minimiza la sesión activa sin terminarla ni descartarla (**Terminar** y **Descartar** permanecen como acciones explícitas separadas).
  - La minibarra se muestra sobre `BottomNavigationView` en las 4 pestañas principales con nombre de sesión, cronómetro en vivo, botón **Pausar / Continuar** y regreso directo con un toque.
  - El borrador persistente guarda estado de pausa, anclas `SystemClock.elapsedRealtime()` + reloj de pared (re-anclándose automáticamente tras un reinicio del dispositivo), ejercicios, descansos y valores sin marcar.
- **Descanso en formato `mm:ss` y servicio en segundo plano (`WorkoutTimerController`, `WorkoutDialogsHelper`, `RestTimerService`):**
  - Campo editable en formato `mm:ss` (ej. `1:30`) más selector rápido `min : seg` con accesos directos (`0:45`, `1:00`, `1:30`, `2:00`, `3:00`).
  - `RestTimerService` continúa avisando en segundo plano con notificación persistente, alarma/vibración personalizable y retorno directo al borrador activo.
- **Tipos de serie, músculos personalizados, PRs y utilidades:** Series `NORMAL`, `WARMUP`, `FAILURE` y `DROPSET`; selector de grupo muscular para ejercicios personalizados (`CustomExerciseMusclePickerDialog`, `CustomExerciseMuscleStore`, `ExerciseMuscleResolver`); detección automática de PRs (`PrCalculator` con celebración Lottie y háptica); comparativa anterior (`ANT.`) y calculadora de discos (`PlateCalculator`) con selector integrado `kg`/`lb`.

### Guías de Ejercicios y Multimedia 56/56 (`ExerciseGuideBottomSheet`, `ExerciseMediaLoader`, `ExerciseFullscreenDialogFragment`, `ZoomableFrameLayout`, `ExerciseVectorMotionView`, `ExerciseBiomechanicsRenderer`)
- **Catálogo bilingüe offline (`assets/exercises_catalog.json`, `v5`):** **56 ejercicios fundamentales** normalizados en **15 grupos musculares canónicos** (`MuscleGroup`), con búsqueda tolerante a acentos y alias (`ExerciseCatalogMatcher`), pasos numerados de ejecución y consejos anti-lesiones.
- **56/56 WebPs embebidos en `app/src/main/assets/exercises_media/` (`13.81 MB`):** **55 WebPs animados de 18 frames** (generados desde `tools/repdb/images/flat/` con normalización de escala compartida y anclaje inferior fijo para evitar efecto zoom/salto, transición *ease-in-out* con doble *smoothstep* anti-ghosting y verificación/elevación vertical de pila de pesas en poleas como `face_pull`, `seated_cable_row` y `cable_crunch`) + **1 WebP estático alineado** (`core_plank.webp`).
- **Reproductor universal (`ExerciseGuideBottomSheet` + `ExerciseMediaLoader`):**
  1. Prioriza `<motionType>.webp` / `<motionType>.gif` (y `<id>`) cargados con **Glide** en resolución original (`Target.SIZE_ORIGINAL`, `DiskCacheStrategy.NONE`, `dontTransform()`, `fitCenter` y promoción `ImageDecoder` para WebP animado en API 28+).
  2. `<motionType>.json` (Lottie opcional) solo si existe.
  3. Respaldo vectorial **`ExerciseVectorMotionView`** con siluetas orgánicas de Bézier, sombreado estilo 3D (`floorShadowShader`, `padVolumeShader`, `barMetallicShader`, `plateBevelShader`, `jointSphereShader`), músculo activo en degradado rojo/coral (`#FCA5A5` → `#EF4444` → `#B91C1C`) y **carriles de trayectoria despejados** (`MOTION_LANE_RIGHT`, `MOTION_LANE_TOP`) para que ninguna flecha se encime sobre el cuerpo o equipo.
- **Controles de reproducción y visor táctil a pantalla completa (`ExerciseFullscreenDialogFragment`, `ZoomableFrameLayout`):** Contenedor redondeado (`16dp`) con botón **Pausar / Reanudar** (`btnTogglePlayExerciseMedia`) y botón **Ampliar**, zoom por pellizco (`1.0x–4.0x`), doble toque (`1.0x ↔ 2.5x`), paneo acotado y `resetZoom()`.
- **Pipeline de assets y atribución:** Incluye `scripts/build_exercise_gifs.py` (Python 3 + `Pillow`, soporte `--frames 18`, `--size 720`, `--quality 90`), `scripts/exercise_media_map.json` (mapeo exacto 56/56) y `docs/EXERCISE_MEDIA_GUIDE.md`. La atribución requerida **`"Exercise data by RepDB (repdb.co)"`** se muestra de forma discreta al pie de la pestaña **Pro**.

### Análisis, Mapa Anatómico y Medidas Corporales (`AnalyticsFragment`, `WeeklySummaryDetailBottomSheet`, `MuscleAnalysisSectionController`, `BodyMuscleMapView`, `MuscleDetailBottomSheet`, `BodyMeasurementsSectionController`, `BodyMeasurementDetailActivity`, `BodyMeasurementEditorActivity`, `WeeklyCrossSummaryEngine`)
- **Resumen semanal cruzado en cuadrícula de 2 columnas + hoja interactiva (`WeeklyCrossSummaryEngine`, `WeeklySummaryDetailBottomSheet`):**
  - La tarjeta **Resumen de últimos 7 días** organiza automáticamente las métricas disponibles en una **cuadrícula limpia de 2 columnas** (`layoutWeeklyMetricsGrid`, sin punto medio `·` amontonado): **Peso actual**, **Prom. 7d**, **Cintura**, **Volumen 7d**, **Calorías / día** y **Proteína / día**, con el aviso compacto de hallazgo o variables faltantes debajo y el botón **Ver detalle** arriba a la derecha.
  - Al tocar la tarjeta o **Ver detalle**, abre `WeeklySummaryDetailBottomSheet` (estilo redondeado con drag handle fijo y `DialogInsetsHelper`) con la lista completa y ordenada de **Variables comparadas** y **Datos faltantes**, sin inventar tendencias ni dar diagnósticos.
- **Músculos trabajados: Mapa anatómico + Lista estructurada (`BodyMuscleMapView`, `MuscleVolumeCalculator`, `MuscleAnalysisSectionController`, `MuscleDetailBottomSheet`):**
  - **15 grupos musculares normalizados (`MuscleGroup`):** subtítulo **Series efectivas** seguido de una **cuadrícula ordenada de 2 columnas** (sin `·`): **Primario** (`1.0`), **Secundario** (`0.5`) y **Calentamiento** (`0`), adaptable a Modo Claro, Modo Oscuro y fuente grande (`1.3x`).
  - **Chips de periodo sin recortes:** `7D`, `30D`, `3M` y `Todo` distribuidos equidistantemente en una sola fila (`LinearLayout` con `weightSum="4"`).
  - **Distribución adaptable (2 columnas en pantallas `>= 560dp` / pila compacta en móvil):**
    - *Mapa anatómico Frente/Espalda (`BodyMuscleMapView`):* siluetas orgánicas con curvas Bézier, escala cromática semántica de 3 niveles (verde esmeralda `#10B981` primario/alto, ámbar `#F59E0B` secundario/medio, índigo/gris bajo/inactivo) y soporte opcional para `muscle_map_front.webp` / `muscle_map_back.webp`.
    - *Lista vertical estilizada (`layoutMuscleRankedList`):* ordenada de mayor a menor volumen efectivo con badge circular semántico, nombre del músculo, subtítulo (`X series · Y%`), píldora de nivel (**Primario** / **Secundario** / **Bajo**) y barra de progreso horizontal redondeada. Tocar cualquier músculo del mapa o cualquier fila abre `MuscleDetailBottomSheet` con ejercicios y curva de evolución.
- **Analítica de entrenamiento e historial editable (`MPAndroidChart`):** Gráficas de volumen por sesión (`BarChart`), peso máximo y 1RM estimado (`LineChart`), filtros (`DAY`, `WEEK`, `MONTH`, `YEAR`), historial de PRs y acceso directo al editor completo de sesiones pasadas.
- **Medidas corporales bilaterales y % de grasa (`BodyMeasurementEntity`, `BodyMeasurementDao`, `BodyFatCalculator`, `AnthropometricProfileStore`):**
  - Registro, edición y borrado en pantallas dedicadas (`BodyMeasurementEditorActivity`, `BodyMeasurementDetailActivity`) de **peso**, **cuello**, **cintura**, **pecho**, **cadera**, extremidades bilaterales (**brazo izq./der.**, **antebrazo izq./der.**, **muslo izq./der.**, **pantorrilla izq./der.**), **% de grasa corporal** (manual y automático) y notas, con almacenamiento canónico en **kg** y **cm** (`KG`/`LB` y `CM`/`IN`).
  - Cálculo en vivo mediante dos fórmulas explícitas (`BodyFatCalculator`): **U.S. Navy / Navy SEAL (`log10`)** y **Clásica (Deurenberg)** usando el perfil antropométrico editable (`AnthropometricProfileStore`).
  - Gráfica interactiva (`LineChart`) de **Peso** (diario + **promedio móvil real de 7 días calendario**), comparativa bilateral Izquierda vs. Derecha (`Δ`) y evolución de **% Grasa** (Navy SEAL, Clásica y Manual), siempre fuera del candado Pro.

### Nutrición, Escáner Dual On-Device y Planificador Semanal (`NutritionFragment`, `FoodVisionRouter`, `GeminiNanoEngine`, `LabelingEngine`, `FoodScanBottomSheet`, `WeeklyMealPlanBottomSheet`)
- **Grupos de comidas personalizables sincronizados (`MealGroupEntity`, `MealGroupDao`):** Grupos base (*Desayuno*, *Comida*, *Cena*, *Snack*) más creación, edición y eliminación segura con respaldo en Cloud Firestore.
- **Registro con fecha/hora editable y etiquetas (`MealLogEntity`, `MealTag`):** Selector de fecha/hora y etiquetas (*Alta en proteína*, *Pre-entreno*, *Post-entreno*, *Ligera*, *Libre*) con filtro horizontal.
- **Gráfico anillo vectorial (`MacroRingView`):** Distribución animada de calorías, proteína, carbohidratos y grasas contra metas diarias configurables.
- **Arquitectura híbrida de visión local sin internet ni claves de API (`FoodVisionEngine`, `FoodVisionRouter`, `FoodPhotoAnalyzer`):**
  - **`GeminiNanoEngine` (API 26+, AICore):** ML Kit GenAI Prompt API (`1.0.0`, `GenerativeModelFutures`) aislado tras `@RequiresApi(26)` para mantener `minSdk 24`. Solicita JSON compacto para hasta **4 alimentos por foto** dentro de `maxOutputTokens = 256` sin inventar macros, con timeout de `9 s`, validación estricta, 1 reintento, bloqueo de concurrencia y diagnóstico en debug (`GeminiNanoDiagnosticDialog`).
  - **`LabelingEngine` (respaldo automático API 24+):** ML Kit Image Labeling (`17.0.9`) + perfilado de color **HSV** (`FoodColorProfile`) con puerta estricta de confianza (`≥ 0.55f`).
  - Emparejamiento contra **390 platillos e ingredientes bilingües** (`assets/foods_nutrition_db.json`) con gramos editables en vivo, alternativas y estado de incertidumbre sin macros precargados.
- **Planificador Semanal de Comidas (`WeeklyMealPlanBottomSheet`, `WeeklyMealPlanCatalog`, `WeeklyMealPlanStore`):** Planes prearmados (*Déficit / Definición*, *Mantenimiento*, *Volumen Limpio*) y plantillas guardadas aplicables a cualquier fecha.

### Compartir por Enlace, Exportación Ejecutiva, Pro y Nube (`ShareLinkCodec`, `SharePreviewBottomSheet`, `ReportExportManager`, `ProFragment`, `BillingManager`, `BackupManager`, `FirebaseSyncManager`)
- **Enlaces interactivos y reportes nativos:** Enlaces `https://gymcore.app/s?d=...` / `gymcore://share?d=...` con importación directa y generación offline de reportes **PDF vectoriales** (incluyendo columna de **Peso objetivo** actualizada en rutinas) y **Excel multipestaña (`.xlsx`)**.
- **Pro y copias de seguridad locales (`BillingManager`, `BackupManager` esquema `v5`):** Google Play Billing (`7.1.1`) y respaldo/restauración JSON idempotente con lenguaje claro para el usuario (rutinas, sesiones, series, comidas, grupos, medidas bilaterales y `customExerciseMuscles`, retrocompatible con `v1`–`v4`).
- **Sincronización incremental en Cloud Firestore (`FirebaseSyncManager`):** **6 colecciones aisladas por usuario** (`users/{userId}/routines`, `sessions`, `set_logs`, `meals`, `meal_groups`, `body_measurements`) con resolución *Last-Write-Wins* (`updatedAt`) y cursor autoritativo `serverUpdatedAt: FieldValue.serverTimestamp()`.

### Identidad Visual y Multi-idioma
- **Soporte bilingüe en tiempo real (`LocaleHelper`):** Español e Inglés con **716 claves** en `values/strings.xml`, `values-es/strings.xml` y `values-en/strings.xml` (Tipo oración).
- **Temas adaptativos Claro / Oscuro**, navegación `ViewPager2` + `BottomNavigationView`, `WindowInsets` seguros en diálogos y hojas inferiores (`DialogInsetsHelper`) y retroalimentación háptica global (`HapticFeedbackHelper`).

---

## 3. Stack Tecnológico y Estructura del Proyecto

### Stack Principal
| Capa | Tecnología / Librería |
| :--- | :--- |
| Lenguaje y Build | Java 11 · Android SDK (`minSdk 24` · `compileSdk 37` · `targetSdk 37`) · Gradle `9.6.0` · AGP `9.4.1` |
| Persistencia Local | Room `2.6.1` (`gym_core.db`, versión `13`, 6 entidades/DAOs, migraciones aditivas `3 → 13`) |
| Arquitectura | MVVM (`ViewModel`, `LiveData`, repositorio local + sincronización incremental) |
| Nube y Pagos | Firebase BoM `35.3.0` (Auth + Cloud Firestore) · Google Services `4.6.0` · Google Play Billing `7.1.1` |
| IA y Visión On-Device | ML Kit GenAI Prompt API (`1.0.0`, Guava `33.3.1-android`, API 26+) · ML Kit Image Labeling (`17.0.9`) · Perfilado HSV |
| UI, Gráficas y Multimedia | Material Components `1.10.0` · `ViewPager2` · `MPAndroidChart` (`v3.1.0`) · Lottie (`6.4.0`) · Glide (`4.16.0`) · Canvas 60 fps |
| Scripts y Pruebas | Python 3 + `Pillow` (generador WebP/GIF) · JUnit `4.13.2` · `org.json:20240303` · `sqlite-jdbc:3.46.1.3` |

### Árbol Actualizado de Carpetas y Recursos
```text
├── docs/
│   └── EXERCISE_MEDIA_GUIDE.md      # Guía exacta de los 56 assets, script y renders opcionales del mapa muscular
├── scripts/
│   ├── build_exercise_gifs.py       # Generador Python/Pillow de WebPs/GIFs remasterizados (18 frames, anti-zoom, poleas)
│   └── exercise_media_map.json      # Mapa exacto 56/56 vinculado a pares RepDB (-start/-peak/-main)
└── app/src/main/
    ├── assets/
    │   ├── animations/              # 12 animaciones Lottie (PR, escáner, patrones y estados vacíos)
    │   ├── exercises_media/         # 56 WebPs (55 animados de 18 frames + core_plank.webp, 13.81 MB)
    │   ├── exercises_catalog.json   # v5: 56 ejercicios bilingües con 15 grupos normalizados y 56 motionTypes 1-a-1
    │   ├── foods_nutrition_db.json  # 390 alimentos/platillos bilingües con colorProfile HSV
    │   └── preset_routines.json     # 11 rutinas precargadas en 5 categorías
    ├── java/com/gymcore/app/
    │   ├── MainActivity.java / WorkoutActivity.java / ExploreRoutinesActivity.java
    │   ├── MainViewModel.java / WorkoutViewModel.java / NutritionViewModel.java / AnalyticsViewModel.java
    │   ├── billing/ (BillingManager, EntitlementsManager)
    │   ├── data/local/ (AppDatabase v13, Migrations 3→13, 6 entidades/DAOs)
    │   ├── data/repository/ (GymRepository, FirebaseSyncManager, MealGroupFirestoreMapper, BodyMeasurementFirestoreMapper)
    │   ├── export/ (ReportExportManager)
    │   ├── models/ (AnalyticsData, ExerciseGuide, ExerciseProgress, MuscleGroup, NutritionGoals, PeriodStats, PresetRoutine, Routine, RoutineExerciseConfig, SetLog)
    │   ├── nutrition/ (FoodVisionEngine, FoodVisionRouter, FoodVisionEngineFactory, GeminiNanoEngine, LabelingEngine, FoodVisionJsonValidator, FoodCatalogResolver, OfflineFoodMatcher, FoodPhotoAnalyzer, WeeklyMealPlanCatalog, WeeklyMealPlanStore, ...)
    │   ├── service/ (RestTimerService)
    │   ├── share/ (ShareLinkCodec)
    │   ├── ui/
    │   │   ├── analytics/ (BodyMeasurementsSectionController, BodyMeasurementDetailActivity, BodyMeasurementEditorActivity, BodyMeasurementEditorDialog, MuscleAnalysisSectionController, MuscleDetailBottomSheet, WeeklySummaryDetailBottomSheet)
    │   │   ├── workout/ (ActiveWorkoutDraftStore, CustomExerciseMusclePickerDialog, EditPastSessionBottomSheet, LiveRoutineEditorDialog, WorkoutExerciseListController, WorkoutSessionMetadataDialog)
    │   │   ├── view/ (BodyMuscleMapView, ExerciseVectorMotionView, ExerciseBiomechanicsRenderer, MacroRingView, ZoomableFrameLayout)
    │   │   └── WorkoutFragment, NutritionFragment, AnalyticsFragment, ProFragment,
    │   │       ExerciseGuideBottomSheet, ExerciseFullscreenDialogFragment, FoodScanBottomSheet,
    │   │       WeeklyMealPlanBottomSheet, ShareActionBottomSheet, SharePreviewBottomSheet,
    │   │       GeminiNanoDiagnosticDialog, WorkoutTimerController, WorkoutDialogsHelper, MainPagerAdapter
    │   ├── util/ (AnthropometricProfileStore, BackupManager, BodyFatCalculator, BodyMeasurementAnalytics,
    │   │          CustomExerciseMuscleStore, DateTimeFormatHelper, ExerciseCatalogMatcher, ExerciseMediaLoader,
    │   │          ExerciseMuscleResolver, MuscleVolumeCalculator, NutritionCalculator, PastSessionEditorEngine,
    │   │          PlateCalculator, PrCalculator, PresetRoutineLoader, WeeklyCrossSummaryEngine)
    │   └── utils/ (BottomNavigationHelper, DialogInsetsHelper, HapticFeedbackHelper, LocaleHelper, LottieThemeHelper, UiHelper, UnitConverter)
    └── res/
        ├── values/strings.xml       # 716 claves
        ├── values-es/strings.xml    # 716 claves
        └── values-en/strings.xml    # 716 claves
```

---

## 4. Compilación, Pruebas y Reglas de Persistencia

### Compilar pruebas unitarias y generar APK Release firmado
```powershell
.\gradlew.bat testDebugUnitTest assembleRelease --no-daemon
```

El proyecto ejecuta **27 suites de pruebas unitarias (105 pruebas)** con **0 fallos, 0 errores y 0 omitidas**:
- **`RoomMigrationTest` (2):** Valida sobre SQLite real (`sqlite-jdbc`) la cadena completa de migraciones aditivas `v3 → v13` (`MIGRATION_3_4` hasta `MIGRATION_12_13`) con cero `DROP TABLE`.
- **`RoutineExerciseConfigTest` (4) y `ExerciseMediaLoaderTest` (3):** Validan serialización retrocompatible de `targetWeightKg` (junto con `sets`, `reps` y `rest`), prioridad `.webp` → `.gif` → `.json` y detección de formato.
- **`ExerciseVectorMotionViewTest` (2) y `ExerciseCatalogMatcherTest` (5):** Validan biyección 1-a-1 de los 56 ejercicios y `MovementType`, grupos normalizados `v5` e invariantes de `solveTwoBoneIK`.
- **`PastSessionEditorEngineTest` (4):** Parseo/formato de duración (`hh:mm:ss`, `mm:ss`, minutos y hora de fin), diff atómico y recálculo automático de PRs excluyendo calentamiento (`WARMUP`).
- **`MuscleVolumeCalculatorTest` (2), `BodyFatCalculatorTest` (4), `BodyMeasurementAnalyticsTest` (5), `BodyMeasurementSyncTest` (2) y `WeeklyCrossSummaryEngineTest` (3).**
- **`ActiveWorkoutDraftStoreTest` (5), `WorkoutTimerControllerTest` (7), `BackupManagerTest` (4), `MealGroupSyncTest` (3), `ReportExportManagerTest` (5), `ShareLinkCodecTest` (5).**
- **`FoodVisionRouterTest` (8), `FoodPhotoAnalyzerParserTest` (6), `OfflineFoodMatcherTest` (8), `WeeklyMealPlanTest` (3), `PrCalculatorTest` (3), `PlateCalculatorTest` (4), `NutritionCalculatorTest` (3), `PresetRoutineLoaderTest` (1), `EntitlementsManagerTest` (3), `ExampleUnitTest` (1).**

### Despliegue de reglas de Firestore
```powershell
firebase deploy --only firestore:rules
```
`firestore.rules` protege las **6 colecciones** (`routines`, `sessions`, `set_logs`, `meals`, `meal_groups`, `body_measurements`) bajo `users/{userId}` restringiendo el acceso exclusivamente al propietario autenticado (`request.auth != null && request.auth.uid == userId`).

### Reglas de Persistencia y Seguridad
1. **`applicationId` fijo:** Mantener siempre `com.gymcore.app` para garantizar actualizaciones sin pérdida de datos.
2. **Firma Release desde `local.properties`:** La llave (`gymcore-key.jks`), alias y contraseñas se cargan únicamente desde `local.properties` y nunca se versionan.
3. **Migraciones Room estrictamente aditivas:** Toda evolución de esquema en `Migrations.java` usa únicamente `ALTER TABLE ... ADD COLUMN` o `CREATE TABLE IF NOT EXISTS`. Queda prohibido `DROP TABLE` o `fallbackToDestructiveMigration()`.
4. **Compatibilidad `minSdk 24` garantizada:** Las clases de ML Kit GenAI Prompt API (`@RequiresApi(26)`) se mantienen aisladas tras comprobaciones de `Build.VERSION.SDK_INT` y captura explícita de `Exception` y `LinkageError`.
