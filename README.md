# Gym Core

**Gym Core** (`com.gymcore.app`) es una aplicación Android nativa **Offline-First** para entrenamiento de fuerza, análisis biomecánico y muscular, medidas corporales y nutrición con **IA 100 % on-device**. Funciona íntegramente sin conexión sobre **Room / SQLite** (`gym_core.db`) con migraciones estrictamente aditivas y sincronización opcional en la nube mediante **Firebase Auth + Cloud Firestore**.

- **Versión actual:** `2.39` (`versionCode 39`)
- **ID de aplicación:** `com.gymcore.app`
- **Compatibilidad Android:** `minSdk 24` (Android 7.0) · `targetSdk 37` / `compileSdk 37`
- **Base de datos local:** Room `2.6.1` procesado con **KSP `2.3.6`** (`gym_core.db`, esquema **versión 14**, 7 entidades, migraciones aditivas `3 → 14` sin `DROP TABLE` ni `fallbackToDestructiveMigration()`)
- **Lenguajes e interfaz:** **100 % Kotlin `2.3.10` + Jetpack Compose** (BOM `2024.12.01`, Material 3) — **175 archivos `.kt`** en producción (`0` archivos `.java` restantes)
- **Pruebas unitarias verificadas:** **40 suites / 182 pruebas JVM** (`testDebugUnitTest`, 0 fallos, 0 errores)
- **Identidad visual:** Estética minimalista de alto contraste con acentos **Neón** por módulo, scroll 100 % nativo sin barras visibles, selector **Sistema / Oscuro / Claro** (`ThemePreferences`) e **ícono dinámico de la app** (`AppIconSwitcher`)
- **Idiomas soportados:** Español (`es`, por defecto) e Inglés (`en`) con cambio dinámico en tiempo real

---

## Stack tecnológico

| Capa | Tecnologías y versiones reales en disco |
| :--- | :--- |
| **Lenguajes y Build** | **100 % Kotlin `2.3.10`** (JVM 11), Android Gradle Plugin `9.4.1`, `org.jetbrains.kotlin.plugin.compose`, **KSP `2.3.6`** (`ksp libs.room.compiler`) |
| **UI Declarativa y Tema** | Jetpack Compose BOM `2024.12.01` (`ui`, `material3`, `runtime-livedata`, `ui-tooling`), `GymCoreTheme` + `LocalGymCoreAccents` + `SectionTextSelectionScope` sincronizados con `colors.xml` / `values-night/colors.xml`, `ThemePreferences`, `GymHaptics`, `GymOverflowMenu`, `GymBottomSheetHelper`, `DialogInsetsHelper` (`windowIsFloating="false"` + `SOFT_INPUT_ADJUST_RESIZE`), `GymDatePickerDialog`, `GymTimePickerDialog` (`PixelExactClockDial`) |
| **Ícono dinámico** | `AppIconSwitcher` + `<activity-alias>` (`.MainActivityDark` / `.MainActivityLight` hacia `.SplashActivity`) + íconos adaptativos `ic_launcher_dark` / `ic_launcher_light` con capa `<monochrome>` (Android 13+) |
| **Arquitectura** | MVVM (`MainViewModel`, `WorkoutViewModel`, `NutritionViewModel`, `AnalyticsViewModel`, `FoodScanViewModel`), patrón `UiState` inmutable + `Actions` + `ComposeHost` (`DisposeOnViewTreeLifecycleDestroyed`) |
| **Persistencia local** | Room `2.6.1` (`gym_core.db`, v14, KSP), `ActiveWorkoutDraftStore` (SharedPreferences JSON con re-anclaje tras reinicio), `BackupManager` (respaldos JSON y exportación CSV vía SAF) |
| **IA On-Device** | **Google AIY Vision Classifier Food V1** (`aiy_vision_classifier_food_V1.tflite`, 21.15 MB, 2,024 platillos) + vectorización espacial HSV 3×3/textura con similitud coseno (`FoodVectorClassifierEngine`) sobre **LiteRT `2.5.0`**, motor LLM dual (**MediaPipe Tasks GenAI `0.10.25`** para `.task` + **LiteRT-LM `0.21.0`** para `.litertlm`, con migración automática `gemma3_1b.litertlm` → `gemma3_1b.task`), ML Kit Image Labeling `17.0.9` como último respaldo y tabla determinista `nutrition_foods` en Room |
| **Nube y Seguridad** | Firebase BoM `35.3.0` (`firebase-auth`, `firebase-firestore`), cursor incremental autoritativo `serverUpdatedAt` (`FieldValue.serverTimestamp()`), reglas `firestore.rules`, `androidx.security:security-crypto:1.1.0-alpha06` |
| **App Links y Worker** | **Cloudflare Worker** (`cloudflare-worker/`, `gymcore-links` en `https://gymcore-links.gymcore-app.workers.dev`) sirviendo `/.well-known/assetlinks.json` (Android App Links con `autoVerify="true"`) y `/s?d=...` (OpenGraph + redirección a `gymcore://share?d=...`) |
| **Suscripciones y Pro** | **Google Play Billing `9.2.1`** (`gymcore_pro_monthly`, `gymcore_pro_yearly`, `BillingManager` con `enableAutoServiceReconnection()` y `QueryProductDetailsResult`) + `EntitlementsManager` con override remoto de solo lectura desde Firestore (`users/{uid}/account/entitlement`) |
| **Gráficas y Media** | `MPAndroidChart v3.1.0` (`LineChart`, `BarChart`, `RadarChart`), `BodyMuscleMapView`, `ExerciseVectorMotionView`, `Lottie 6.4.0`, `Glide 4.16.0` |
| **Exportación** | Reportes PDF vectoriales nativos (`PdfDocument`, Modo Claro y Modo Oscuro neón) con impresión directa (`PrintManager`), Excel `.xlsx` multi-hoja formal (OpenXML) para entrenamiento y nutrición (Día/Semana/Mes/Año) y tarjetas verticales PNG `1080×1920` (`StoryShareCardGenerator`) |

---

## Módulo de IA On-Device en Nutrición (Fases 2–7)

La arquitectura de análisis nutricional opera **100 % en el dispositivo** bajo el principio estricto de **cero alucinaciones nutricionales**: ningún modelo generativo inventa calorías ni macronutrientes; todo valor proviene de la tabla local en Room.

1. **Tabla nutricional determinista en Room (Fase 2 · migración `13 → 14`):**
   - `NutritionFoodEntity` + `NutritionFoodDao` (`nutrition_foods`) con **390 alimentos** (`foods_nutrition_db.json`, `version = 2`), índices en `normalizedName`, `category` y `lastUsedAt`.
   - Sembrado fuera del hilo principal (`AppDatabase.databaseWriteExecutor`) con control de versión de catálogo y preservación de `lastUsedAt` para recientes (`seedPreservingRecents`).
2. **Clasificador visual vectorial embebido (`FoodVectorClassifierEngine.kt` + AIY Food V1):**
   - Modelo real embebido `app/src/main/assets/models/aiy_vision_classifier_food_V1.tflite` (`21.15 MB`, 2,024 platillos) + `aiy_food_V1_labelmap.csv` ejecutado sobre **LiteRT `2.5.0`** (`CompiledModel`, GPU con respaldo automático a CPU) con **promedio multi-crop** (cuadro completo + recorte central al 78 %).
   - **Vectorización visual determinista sin IA** (histograma espacial HSV 3×3 + densidad de bordes/textura + proporciones de salsas roja/verde/crema/tortilla/café) comparada mediante **similitud coseno** para desempate fino de variantes mexicanas (p. ej. *Enchiladas rojas* vs *Enchiladas verdes* vs *Enmoladas*, evitando falsos positivos como sushi) y mapeo directo a los 390 alimentos de `nutrition_foods`.
   - Umbral estricto de no-comida/baja confianza (`No estoy seguro — búscalo en el catálogo`, `0 kcal`) y badge **`Visión vectorial local`** / **`Local vector vision`**; `LabelingEngine` (ML Kit + HSV) queda únicamente como último respaldo.
   - También se conserva `LiteRtMexicanFoodEngine.kt` y el pipeline reproducible `scripts/ml/train_mexican_food_classifier.py`.
3. **Escáner refactorizado a Jetpack Compose (Fase 4):**
   - `FoodScanUiState.kt`, `FoodScanViewModel.kt` y `FoodScanSheet.kt` (con host delgado `FoodScanBottomSheet.kt`, eliminando `bottom_sheet_food_scan.xml`).
   - Confirmación explícita obligatoria antes de guardar: candidatos sugeridos (`Top-3` con porcentaje), buscador en vivo sobre `NutritionFoodDao.searchSync(...)`, lista de recientes, presets de porción (`Pequeña 0.7×`, `Normal 1.0×`, `Grande 1.4×`), slider y gramos exactos, badge de trazabilidad **`Tabla nutricional local · Room`**, y CTA **Confirmar y guardar** deshabilitado si no hay platillo real o gramos ≤ 0.
4. **Compatibilidad de hardware y descarga Wi-Fi (Fase 5):**
   - `DeviceAiCapabilityDetector.kt`: matriz pura y testeable (`HardwareSpec` → `RecommendedBackend`):
     - **`NPU`:** ARM64 + RAM total ≥ 8 GB + disponible ≥ 3.0 GB + almacenamiento ≥ 2.5 GB + Google Tensor G5/G6 **únicamente** cuando existe artefacto compilado para NPU (si no, degrada limpiamente a `GPU`).
     - **`GPU`:** ARM64 + RAM total ≥ 6 GB + disponible ≥ 2.2 GB + almacenamiento ≥ 2.0 GB.
     - **`CPU`:** ARM64 + RAM total ≥ 6 GB + disponible ≥ 1.8 GB + almacenamiento ≥ 2.0 GB.
     - **`UNSUPPORTED`:** motivo claro ES/EN aclarando que Gym Core y el escáner LiteRT funcionan completos sin descargar el LLM.
   - `OnDeviceModelManager.kt`: descarga pública directa desde GitHub Releases (`https://github.com/VegaNaim/Gym-Core/releases/download/ai-models-v1/Gemma3-1B-IT_multi-prefill-seq_q8_ekv2048.task`, `HTTP 200 OK`, `1,073,765,694 bytes` / `~1.07 GB`, sin error `401`), SHA-256 verificado (`e79a6c3fc0fd109f3b2697e7ae0905fcfded68640656d0433ca6276dc8d1b734`), seguimiento manual de redirecciones (`301`/`302`/`303`/`307`/`308`), hasta **2 reintentos automáticos** (`1.2 s`) ante fallos transitorios en Wi-Fi, escritura atómica a `.tmp`, validación SHA-256, `formatReadableSize(...)`, y respaldo offline **`Importar archivo local (.litertlm)`**.
   - `AiModelSettingsSection.kt` en **Cuenta** (`ProScreen.kt`): diseño minimalista en **tipo oración** con identidad visual 100 % dorada (`accents.pro`: píldora `GPU · recomendado` / `NPU · recomendado` / `CPU · disponible`, estado `Instalado localmente`, barra de verificación y botón principal dorado), 2 minitarjetas simétricas de RAM disponible y espacio libre, y nota informativa compacta (`Gemma 3 1B (INT8) · ~1.07 GB · Solo Wi-Fi`).
5. **LLM opcional Gemma 3 1B para texto libre (Fase 6):**
   - `OnDeviceModelManager.kt` guarda el paquete de GitHub Releases con su extensión real **`gemma3_1b.task`** e incluye **migración automática en disco** (`gemma3_1b.litertlm` con cabecera `PK` / `00 00 00 00 PK` → `gemma3_1b.task`) sin volver a descargar 1.07 GB.
   - Motor dual en `OnDeviceLlmEngine.kt` con validación defensiva previa a JNI (`> 10 MB`, verificación de cabecera `00 00 00 00 PK` / `PK` para `.task` y `LITERTLM` para `.litertlm`), **MediaPipe Tasks GenAI `0.10.25`** (`LlmInference`, con respaldo automático `GPU` → `CPU` tanto en inicialización como en inferencia) y **LiteRT-LM `0.21.0`**, sanitización de mensajes de error (sin `%s` literal), timeout estricto de `12 s` y `close()` inmediato.
   - `GemmaTextMealParser.kt`: prompt compacto 2-shot ES/EN optimizado para modelos 1B, parser tolerante a Markdown (```` ```json ````), texto extra, objetos `{...}` individuales y alias de claves (`term`/`name`/`dish`/`food`/`platillo`/`alimento`, `quantity`/`qty`/`cantidad`, `unit`/`unidad`, `grams`/`gramos`), descarte estricto de macros inventados y **respaldo directo contra el catálogo local en Room** (`extractFallbackDishesFromUserText`) si Gemma devuelve vacío o no parseable.
   - `QuickTextMealSheet.kt` + `QuickTextMealBottomSheet.kt`: hoja Compose accesible en **Nutrición** (`Registrar por texto (IA)`) **únicamente cuando el modelo está descargado y listo**, con `TextFieldValue` estable, scroll anidado firme sin cierre accidental y ocultado suave del teclado al mostrar resultados.
6. **Benchmarks reproducibles solo en Debug (Fase 7):**
   - `AiBenchmarkMetrics.kt`, `MexicanMealBenchmarkDataset.kt` (banco fijo de 20 frases mexicanas cotidianas) y `OnDeviceAiBenchmarkRunner.kt`: miden latencia (`min`, `mean`, `p50`, `p95`, `max`), precisión (`top1Accuracy`, `top3Accuracy`, `roomResolutionRate`, `hallucinationRejectionRate`), RAM (`PSS` pico/tras cierre, `Java Heap`), batería (`chargeCounterDeltaUah`) y temperatura.
   - `AiBenchmarkBottomSheet.kt`: panel Compose **estrictamente oculto detrás de `BuildConfig.DEBUG`** con exportación directa a **CSV** y **JSON** vía `FileProvider`.
   - Protocolo experimental completo documentado en `docs/ON_DEVICE_AI_BENCHMARKS.md`.

---

## Sistema visual minimalista, Neón y UX

- **Paleta Neón / Alto contraste (`Color.kt`, `colors.xml`, `values-night/colors.xml`):**
  - Fondos negro puro `#000000` / superficie `#08080A` con texto blanco nítido `#FFFFFF` en modo oscuro, y fondo `#FAFAFC` / superficie `#FFFFFF` con texto `#09090B` en modo claro.
  - Acentos semánticos por módulo: **Entrenar** (`#00B4FF` / `#0070F3`), **Nutrición** (`#00F59B` / `#00B86B`), **Análisis** (`#B55CFF` / `#7C2AE8`), **Cuenta / Pro** (`#FFD600` / `#E6A800`) y **Alerta / Destructivo** (`#FF2E54` / `#E11D48`).
- **Colores por tipo de serie (`SetTypeColors.kt`):**
  - **`Efectiva`** → Azul · **`Drop set`** → Morado · **`Calentamiento`** → Verde · **`Al fallo`** → Naranja.
- **Consistencia visual y UX por módulo (`SectionTextSelectionScope`, `DialogInsetsHelper`, `GymBottomSheetHelper`):**
  - Cursores, bordes enfocados y selección de texto (`LocalTextSelectionColors` y `cursor_nutrition.xml` / `cursor_analytics.xml` / `cursor_pro.xml`) alineados automáticamente al color del módulo activo (Entrenar azul, Nutrición verde, Análisis morado, Cuenta dorado).
  - Selector de hora `PixelExactClockDial` (`GymTimePickerDialog.kt`) en `Canvas` + `TextMeasurer` con alineación exacta al píxel entre círculo, manecilla y dígitos (`00..23` y `00..55`) y acento dinámico por módulo.
  - `BottomSheetDialog` configurado con `android:windowIsFloating="false"`, `MATCH_PARENT × MATCH_PARENT` y `SOFT_INPUT_ADJUST_RESIZE` (`DialogInsetsHelper.kt`), sin `imePadding()` duplicado y con limpieza automática de foco en `GymBottomSheetHelper.kt` al arrastrar o desplazar la hoja.
- **Scroll limpio y háptica selectiva:** Scroll 100 % nativo sin scrollbars visibles, cierre deslizable en un solo intento (`GymBottomSheetHelper`), flechas digitales sin recuadro (`GymDigitalArrowButton`), menús contextuales `⋮` (`GymOverflowMenu`), placeholders limpios sin ejemplos `(ej. ...)` y **háptica exclusiva en controles de tiempo y fecha** (cronómetro, temporizador, hora y fecha).

---

## Módulos principales

### 1. Entrenamiento, temporizador y cronómetro en vivo
- **`WorkoutHomeScreen.kt` + `WorkoutFragment.kt`:** Botón protagonista **Sesión libre**, resumen de actividad en `tnum`, **Explorar rutinas** (`ExploreRoutinesScreen.kt` + `preset_routines.json`), **Nueva rutina**, **Guía** e **Importar enlace**, filtros por categoría y tarjetas con menú **`⋮`**. Hojas de detalle de solo lectura (`RoutineDetailBottomSheet.kt`, `PastSessionDetailBottomSheet.kt`) con acceso directo a editar, iniciar o compartir.
- **`EditRoutineBottomSheet.kt` + `EditRoutineSheet.kt`:** Auto-scroll automático al añadir ejercicios (`LazyListState.animateScrollToItem` + `BringIntoViewRequester`), **temporizador de descanso** limpio sin pestaña de cronómetro en edición de rutinas.
- **`ActiveWorkoutScreen.kt` + `WorkoutActivity.kt`:** Cronómetro de sesión visible en el encabezado superior (editable manualmente `hh:mm:ss`), botón **`Editar rutina`** siempre disponible en la barra inferior, **`TopRestTimerCard`** con selector compacto **`Temporizador | Cronómetro`** con **acento azul unificado de entrenamiento** (`#00B4FF` oscuro / `#0070F3` claro) en ambas pestañas activas, dígitos (`tnum`), botones (`Iniciar`/`Pausar`/`Reanudar`/`Reiniciar`/`Sonido`) y notificación `ActiveSessionNotificationHelper`, calculadora de discos (`PlateCalculator`), selector `kg`/`lb`, editor en vivo (`LiveRoutineEditorDialog.kt`), persistencia ante reinicios (`ActiveWorkoutDraftStore.kt`) y tabla de series alineada sin abreviaturas (**`Serie | Anterior | kg | Reps | ✓`** / **`Set | Previous | kg | Reps | ✓`**) con detección de PR (`PrCalculator`).
- **`WorkoutDialogsHelper.kt` + `WorkoutTimerController.kt` + `RestTimerService.kt`:** Selectores minimalistas digitales en Compose (`GymTimePickerDialog.kt` y `GymDatePickerDialog.kt` con meses completos sin abreviaturas y acento verde en Nutrición), formato de fechas completo en español y ordinal en inglés de EE. UU. (`DateTimeFormatHelper.kt`, ej. `Sunday December 27th 2026`), temporizador sincronizado en vivo con ajustes `-15`, `-5`, `+5`, `+15`, `+30` y notificaciones en vivo (`ActiveSessionNotificationHelper.kt`, API 36+ Live Updates / HyperIsland / Now Bar / Fluid Cloud).

### 2. Guía técnica y catálogo biomecánico
- **`ExerciseGuideSheet.kt` + `ExerciseGuideBottomSheet.kt`:** Reproductor offline con prioridad `<motionType>.webp`/`.gif` (Glide), `<motionType>.json` (Lottie) y respaldo vectorial (`ExerciseVectorMotionView`).
- **Catálogo (`exercises_catalog.json` + `exercises_media/`):** 56 ejercicios con animaciones WebP (`56/56`), catálogo muscular separado en **Formato Título** (`MuscleGroup`, `CustomExerciseMusclePickerDialog.kt` / `CustomExerciseMuscleStore.kt`) y atribución `Exercise data by RepDB (repdb.co)`.

### 3. Análisis, mapa anatómico y editor histórico
- **`AnalyticsScreen.kt` + `AnalyticsFragment.kt`:** Barra unificada de periodo completo sin abreviaciones (**`7 Días`**, **`30 Días`**, **`3 Meses`**, **`1 Año`**, **`Todo`**), resumen semanal cruzado (`WeeklyCrossSummaryEngine.kt`), cálculo de series efectivas (`MuscleVolumeCalculator.kt`), **mapa anatómico interactivo** Hombre/Mujer (`BodyMuscleMapView.kt`), **`RadarChart`** de 6 ejes (`MPAndroidChart`), medidas bilaterales (`BodyMeasurementEntity.kt` + `BodyFatCalculator.kt` Navy SEAL / Deurenberg) y editor total de sesiones históricas (`EditPastSessionBottomSheet.kt` / `PastSessionEditorEngine.kt`).

### 4. Cuenta, suscripciones y override remoto
- **`ProScreen.kt` + `ProFragment.kt` (pestaña `Cuenta` / `Account`):** Perfil Firebase Auth, plan **Gratis** / **Gym Core Pro** en **tipo oración** (`Analítica de día y semana`, `Analítica histórica de mes y año`, `Plan gratis`; ocultando los botones `Suscripción mensual` y `Suscripción anual` cuando ya tienes **`Pro activo`**), **Sincronizar ahora**, respaldos JSON/CSV (`BackupManager.kt`), exportación PDF/Excel, importación de enlaces (`ShareLinkCodec.kt`), selector de tema/idioma, política de privacidad (`PrivacyPolicySheet.kt`) y sección **`Asistente IA local`**.
- **Google Play Billing v9 (`BillingManager.kt`, `billing:9.2.1`)** + **override remoto en Firestore** (`EntitlementsManager.kt`, `users/{uid}/account/entitlement`, solo lectura).

### 5. Enlaces compartibles y exportación PDF / Excel formal
- **Cloudflare Worker (`cloudflare-worker/`):** `gymcore-links` en `https://gymcore-links.gymcore-app.workers.dev` sirviendo `/.well-known/assetlinks.json` y `/s?d=...` (OpenGraph + redirección a `gymcore://share?d=...`).
- **Exportación (`ReportExportManager.kt` + `ShareActionBottomSheet.kt`):**
  - **PDF vectorial (Claro y Oscuro neón)** para reportes generales, rutinas individuales, sesiones ejecutadas del historial y **reportes de nutrición por periodo (`Día`, `Semana`, `Mes`, `Año`)**, con soporte de **impresión directa** vía Android `PrintManager`.
  - **Excel `.xlsx` formal multi-hoja (OpenXML)** con un registro por fila, anchos ajustados, `wrapText`, rayado cebra, bordes limpios y encabezados inmovilizados (`freezePane`), incluyendo resumen y desglose diario de nutrición por periodo.

---

## Persistencia local y sincronización

- **Base de datos Room (`gym_core.db`, v14):**
  - Entidades: `RoutineEntity`, `WorkoutSessionEntity`, `SetLogEntity`, `MealLogEntity`, `MealGroupEntity`, `BodyMeasurementEntity`, `NutritionFoodEntity`.
  - Migraciones aditivas verificadas en `Migrations.kt`: **`3 → 14`**, sin `DROP TABLE` ni `fallbackToDestructiveMigration()`.
- **Sincronización incremental (`FirebaseSyncManager.kt`) y reglas (`firestore.rules`):** Fusión bidireccional idempotente por `uuid` / `updatedAt` con cursor `serverUpdatedAt` y aislamiento estricto por usuario en Cloud Firestore.

---

## Pruebas, compilación e instalación por ADB

### Ejecutar pruebas unitarias y compilar APK Release firmado (Windows PowerShell)
```powershell
.\gradlew.bat testDebugUnitTest assembleRelease --no-daemon
```
- **Suites y pruebas verificadas en `app/src/test/`:** **40 suites / 182 pruebas JVM** (`0` fallos, `0` errores), incluyendo:
  - IA On-Device: `FoodVectorClassifierEngineTest`, `LiteRtMexicanFoodEngineTest`, `FoodVisionRouterTest`, `FoodScanViewModelTest`, `DeviceAiCapabilityDetectorTest`, `OnDeviceModelManagerTest`, `GemmaTextMealParserTest`, `AiBenchmarkMetricsTest`.
  - Core / Persistencia / Exportación: `RoomMigrationTest`, `EntitlementsManagerTest`, `FirebaseSyncLifecycleTest`, `ReportExportManagerTest`, `DateTimeFormatHelperTest`, `WorkoutTimerControllerTest`, `PastSessionEditorEngineTest`, `BodyFatCalculatorTest`, `MuscleVolumeCalculatorTest`, `WeeklyCrossSummaryEngineTest`, `BackupManagerTest`.
- **APK Release generado:** `app\build\outputs\apk\release\app-release.apk`
- **Reportes JUnit XML:** `app\build\test-results\testDebugUnitTest\*.xml`

### Instalación por ADB sin pérdida de datos
```powershell
adb install -r app\build\outputs\apk\release\app-release.apk
```

### Despliegue de reglas de Cloud Firestore
```powershell
firebase deploy --only firestore:rules
```

---

## Reglas críticas de integridad y seguridad

1. **Identificador y firma inmutables:** Mantener siempre `applicationId "com.gymcore.app"` y firmar todos los builds de producción con la misma llave `gymcore-key.jks` configurada vía `local.properties`.
2. **Cero pérdida de datos en `gym_core.db`:** Toda evolución del esquema de Room debe agregarse como migración aditiva en `Migrations.kt` sin `DROP TABLE` ni `fallbackToDestructiveMigration()`.
3. **Secretos y artefactos locales fuera de Git:** Mantener siempre fuera del control de versiones `*.jks`, `google-services.json`, `local.properties` y `tools/` (`BuildConfig.GEMINI_API_KEY` permanece vacío en release).
4. **Sin credenciales ni overrides hardcodeados:** El acceso de cortesía a Pro se controla exclusivamente desde Cloud Firestore (`users/{uid}/account/entitlement`).
5. **Herramientas de diagnóstico aisladas:** El panel de benchmarks de IA (`AiBenchmarkBottomSheet`) permanece estrictamente protegido por `BuildConfig.DEBUG`.
