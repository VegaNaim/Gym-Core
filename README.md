# Gym Core

**Gym Core** (`com.gymcore.app`) es una aplicación Android nativa **Offline-First** para entrenamiento de fuerza, análisis biomecánico y muscular, medidas corporales y nutrición con **IA 100 % on-device**. Opera sin conexión sobre **Room / SQLite** (`gym_core.db`) con migraciones estrictamente aditivas y sincronización opcional en la nube mediante **Firebase Auth + Cloud Firestore**.

- **Versión actual:** `2.39` (`versionCode 39`)
- **ID de aplicación:** `com.gymcore.app`
- **Compatibilidad Android:** `minSdk 24` (Android 7.0) · `targetSdk 37` / `compileSdk 37`
- **Base de datos local:** Room `2.6.1` procesado con **KSP `2.3.6`** (`gym_core.db`, esquema **versión 15**, 8 entidades, migraciones aditivas `3 → 15` sin `DROP TABLE` ni `fallbackToDestructiveMigration()`)
- **Lenguajes e interfaz:** **100 % Kotlin `2.3.10` + Jetpack Compose** (BOM `2024.12.01`, Material 3) — **184 archivos `.kt`** en producción (`0` archivos `.java` restantes)
- **Pruebas unitarias verificadas:** **42 suites / 193 pruebas JVM** (`testDebugUnitTest`, 0 fallos, 0 errores)
- **Compilación Release:** R8 activo con **`minifyEnabled true`** y **`shrinkResources true`** (`app/proguard-rules.pro`)
- **Identidad visual:** Estética minimalista de alto contraste con acentos **Neón** por módulo, scroll 100 % nativo sin barras visibles, selector **Sistema / Oscuro / Claro** (`ThemePreferences`) e **ícono dinámico de la app** (`AppIconSwitcher`)
- **Idiomas soportados:** Español (`es`, por defecto) e Inglés (`en`) con cambio dinámico en tiempo real
- **Correo público de soporte:** `support.gymcore.app@gmail.com`

---

## Stack tecnológico

| Capa | Tecnologías y versiones reales en disco |
| :--- | :--- |
| **Lenguajes y Build** | **100 % Kotlin `2.3.10`** (JVM 11), Android Gradle Plugin `9.4.1`, `org.jetbrains.kotlin.plugin.compose`, **KSP `2.3.6`** (`ksp libs.room.compiler`), R8 (`minifyEnabled true`, `shrinkResources true`) |
| **UI Declarativa y Tema** | Jetpack Compose BOM `2024.12.01` (`ui`, `material3`, `runtime-livedata`, `ui-tooling`), `GymCoreTheme` + `LocalGymCoreAccents` + `GymCoreAccentScope` / `SectionTextSelectionScope` (`LocalTextSelectionColors` dentro de `MaterialTheme`), sincronizados con `colors.xml` / `values-night/colors.xml` |
| **Modales y Foco/Teclado** | `GymComposeModalSheet` (`DialogFragment` 1:1 sin `CoordinatorLayout` ni `BottomSheetBehavior`), `GymTextInputFocusGuard` (`ClearFocusOnImeCloseAndUserDrag` + `rememberStableTextFieldValue`), `GymBottomSheetHelper`, `DialogInsetsHelper` (`windowIsFloating="false"`, `SOFT_INPUT_ADJUST_RESIZE`, `shortEdges`), `GymDatePickerDialog`, `GymTimePickerDialog` |
| **Ícono dinámico** | `AppIconSwitcher` + `<activity-alias>` (`.MainActivityDark` / `.MainActivityLight` hacia `.SplashActivity`) + íconos adaptativos `ic_launcher_dark` / `ic_launcher_light` con capa `<monochrome>` (Android 13+) |
| **Arquitectura** | MVVM (`MainViewModel`, `WorkoutViewModel`, `NutritionViewModel`, `AnalyticsViewModel`, `FoodScanViewModel`), patrón `UiState` inmutable + `Actions` + `ComposeHost` (`DisposeOnViewTreeLifecycleDestroyed`) |
| **Persistencia local** | Room `2.6.1` (`gym_core.db`, v15, 8 entidades, KSP), `ActiveWorkoutDraftStore` (SharedPreferences JSON con re-anclaje tras reinicio), `BackupManager` (respaldos JSON y exportación CSV vía SAF) |
| **IA On-Device** | **Google AIY Vision Classifier Food V1** (`aiy_vision_classifier_food_V1.tflite`, `21.15 MB`, 2,024 platillos) + vectorización espacial HSV 3×3/textura con similitud coseno (`FoodVectorClassifierEngine`) sobre **LiteRT `2.5.0`**, motor LLM dual (**MediaPipe Tasks GenAI `0.10.25`** para `.task` + **LiteRT-LM `0.21.0`** para `.litertlm`), ML Kit Image Labeling `17.0.9` como respaldo y tabla determinista `nutrition_foods` en Room |
| **Nube y Seguridad** | Firebase BoM `35.3.0` (`firebase-auth`, `firebase-firestore`), cursor incremental `serverUpdatedAt`, reglas `firestore.rules`, `androidx.security:security-crypto:1.1.0-alpha06` |
| **Backend y App Links** | **Cloudflare Worker** (`cloudflare-worker/src/index.js`, `gymcore-links` en `BuildConfig.WORKER_BASE_URL` = `https://gymcore-links.gymcore-app.workers.dev`) |
| **Suscripciones y Pro** | **Google Play Billing `9.2.1`** (`gymcore_pro_monthly`, `gymcore_pro_yearly`), `BillingManager` + verificación en servidor (`SubscriptionVerifier.kt` → `POST /api/verify-subscription`) + `EntitlementsManager` (`users/{uid}/account/entitlement`) |
| **Gráficas y Media** | `MPAndroidChart v3.1.0` (`LineChart`, `BarChart`, `RadarChart`), `BodyMuscleMapView`, `ExerciseVectorMotionView`, `Lottie 6.4.0`, `Glide 4.16.0` |
| **Exportación** | Reportes PDF vectoriales (`PdfDocument`, Claro/Oscuro, paginación atómica y selector explícito `kg`/`lb`) con `PrintManager`, Excel `.xlsx` multi-hoja (OpenXML) y tarjetas verticales PNG `1080×1920` con vista previa previa (`StoryShareCardGenerator`) |

---

## Módulos principales

### 1. Entrenar (`ui/workout/`)
- **Catálogo de ejercicios tipo Hevy y Room v15 (`ExerciseCatalogEntity.kt`, `ExerciseCatalogDao.kt`, `ExerciseCatalogSeeder.kt`, `ExercisePickerBottomSheet.kt`, `ExerciseCatalogLinkHelper.kt`):**
  - Tabla `exercise_catalog` y columna `set_logs.exercise_id` agregadas mediante migración aditiva `14 → 15` sin `DROP TABLE`, con normalización automática de nombres históricos y sembrado idempotente del catálogo maestro (24 ejercicios base con perfiles musculares primarios/secundarios).
  - Selector `ExercisePickerBottomSheet` con búsqueda en tiempo real, filtros de grupo muscular (ordenados A–Z según idioma/acentos con `Collator`) y equipo, botón **`+ Crear`** siempre accesible en cabecera y CTA contextual **`Crear ejercicio: "<texto>"`** cuando no hay coincidencia exacta.
  - Creación guiada mediante `CustomExerciseMusclePickerDialog` (nombre editable, equipo con chips centrados, **1 músculo principal obligatorio** y secundarios opcionales ordenados A–Z) y detección automática al renombrar ejercicios para heredar o vincular `exerciseId`, músculos e historial `"Anterior"`.
- **`WorkoutHomeScreen.kt` + `WorkoutFragment.kt`:** botón **Sesión libre**, resumen de actividad en cifras tabulares (`tnum`), **Explorar rutinas** (`ExploreRoutinesScreen.kt` + `preset_routines.json`), **Nueva rutina**, **Guía** e **Importar enlace**, filtros por categoría y tarjetas de rutinas e historial con el **badge de tipo de rutina** (`Hipertrofia`, `Fuerza`, etc.) alineado junto al nombre (sin recortarse ni desplazar el botón `⋮`) y línea limpia de fecha/hora/duración a todo lo ancho debajo. Hojas de solo lectura (`RoutineDetailBottomSheet.kt`, `PastSessionDetailBottomSheet.kt`).
- **`ActiveWorkoutScreen.kt` + `WorkoutActivity.kt`:** cronómetro de sesión editable (`hh:mm:ss`), botón **`Editar rutina`** en la barra inferior, `TopRestTimerCard` con selector **`Temporizador | Cronómetro`** en acento azul de entrenamiento, calculadora de discos (`PlateCalculator`), selector `kg`/`lb`, editor en vivo (`LiveRoutineEditorDialog.kt`) con filas compactas y botones directos `↑`/`↓`, persistencia ante reinicios (`ActiveWorkoutDraftStore.kt`), precarga exacta de peso por número de serie desde `previousSets` + copia en un toque desde la columna **`Anterior`**, etiqueta compacta `Calent.` sin truncamiento, sincronización del temporizador con el descanso configurado por ejercicio y detección de PR (`PrCalculator`).
- **Editores de rutinas y sesiones (`EditRoutineBottomSheet.kt`, `EditRoutineSheet.kt`, `EditPastSessionBottomSheet.kt`, `EditPastSessionSheet.kt`):** migrados a `GymComposeModalSheet` con botones directos `↑` / `↓` en cada tarjeta de ejercicio, adición guiada vía `ExercisePickerBottomSheet` y protección `GymTextInputFocusGuard` para evitar desfase de teclado o cursor.
- **Guía técnica (`ExerciseGuideSheet.kt`, `ExerciseGuideBottomSheet.kt`):** reproductor offline 100 % nativo sobre el motor vectorial propio **`ExerciseVectorMotionView`** (`ExerciseBiomechanicsRenderer.kt`) e insets inferiores (`navigationBarsPadding()`) para evitar cortes del consejo técnico.
- **Temporizador y servicio en primer plano (`RestTimerService.kt`, `WorkoutTimerController.kt`, `ActiveSessionNotificationHelper.kt`):** inicia únicamente por acción explícita del usuario (`START_NOT_STICKY`), muestra controles rápidos en notificación (`-15 s`, `+15 s`, `Pausar/Reanudar`, `Saltar`) y se detiene con `stopSelf()` al finalizar o cancelar.

### 2. Nutrición (`ui/nutrition/`)
- **`NutritionScreen.kt` + `NutritionFragment.kt`:** registro diario con selector de fecha, objetivos de calorías y macronutrientes, grupos de comidas en orden cronológico (`Desayuno → Comida → Snack → Cena`), etiquetas (`MealTag`) y consistencia calórica validada (`WorkoutVolumeCalculator`).
- **Plan semanal (`WeeklyMealPlanBottomSheet.kt`):** plantillas reutilizables y carga masiva de comidas por día o semana.
- **Escáner de fotos offline (`FoodScanBottomSheet.kt`, `FoodScanSheet.kt`, `FoodScanViewModel.kt`, `FoodScanUiState.kt`):** alojado en `GymComposeModalSheet`, utiliza **Google AIY Vision Classifier Food V1** + vectorización espacial HSV (`FoodVectorClassifierEngine.kt`) con mapeo estricto a `nutrition_foods` en Room (390 alimentos), candidatos sugeridos, buscador en vivo, presets de porción y confirmación explícita antes de guardar. Documentación técnica completa en `docs/ON_DEVICE_AI_GUIDE.md`.
- **Registro rápido por texto con IA on-device (`QuickTextMealBottomSheet.kt`, `QuickTextMealSheet.kt`, `OnDeviceLlmEngine.kt`, `GemmaTextMealParser.kt`):** opcional con **Gemma 3 1B (INT8)** descargable por Wi-Fi (`OnDeviceModelManager.kt`, `DeviceAiCapabilityDetector.kt`). Los macros siempre provienen de Room (`nutrition_foods`), nunca inventados por el LLM.

### 3. Análisis (`ui/analytics/`)
- **`AnalyticsScreen.kt` + `AnalyticsFragment.kt`:** barra unificada de periodo (`7 Días`, `30 Días`, `3 Meses`, `1 Año`, `Todo`), tarjeta **Resumen de últimos 7 días** con título completo en su propio renglón, selector compacto sincronizado **`kg` / `lb`** en **Resumen semanal**, **Progreso de entrenamiento**, **Medidas corporales** y dentro del modal `WeeklySummaryDetailBottomSheet`, cálculo unificado de volumen efectivo (`WorkoutVolumeCalculator.kt`), resumen semanal cruzado (`WeeklyCrossSummaryEngine.kt`), historial de sesiones y vista previa **Story 9:16** (`StoryShareCardGenerator.kt`) con alternancia `kg` / `lb` antes de compartir.
- **Mapa muscular y radar (`BodyMuscleMapView.kt`, `MuscleDetailSheet.kt`, `MuscleDetailBottomSheet.kt`):** siluetas interactivas **Frente / Espalda** (Hombre / Mujer), **RadarChart de 10 ejes** (`MPAndroidChart`), pluralización dinámica (`1 serie efectiva` vs `N series efectivas`) y gráfica muscular con **Series efectivas + Volumen efectivo** en vista general, habilitando la curva dedicada de **1RM estimado** al seleccionar un ejercicio específico.
- **Medidas corporales (`BodyMeasurementEditorActivity.kt`, `BodyMeasurementDetailActivity.kt`, `BodyMeasurementEditorDialog.kt`):** seguimiento bilateral con encabezados explícitos **`Izquierdo` / `Derecho`**, placeholders adaptados a `cm`/`in`, `contentDescription` accesibles, botones compañeros **`kg` / `lb`** y **`cm` / `in`** en Detalle de medidas, cálculo dual de grasa corporal (**Navy SEAL / Deurenberg** en `BodyFatCalculator.kt`) y acento morado de Análisis (`@color/accent_analytics`).

### 4. Cuenta / Pro (`ui/pro/`) y Exportación (`export/`)
- **`ProScreen.kt` + `ProFragment.kt`:** perfil de Firebase Auth, estado del plan (**Gratis** / **Gym Core Pro**), nube y botón **Sincronizar ahora** en acento azul (`FirebaseSyncManager.kt`), respaldos JSON/CSV (`BackupManager.kt`), diálogo **Descargar reporte** en amarillo/dorado (`accents.pro`, texto `#09090B`) con selector **`kg` | `lb`** previo para PDF/Excel, importación de enlaces (`ShareLinkCodec.kt`), selector de tema (**Sistema / Oscuro / Claro**), cambio dinámico de idioma (**ES / EN**), fila clicable de **Soporte y contacto** (`support.gymcore.app@gmail.com`, flecha `›` en `colors.onSurface`), **Política de privacidad** (`PrivacyPolicySheet.kt`) y **Eliminar cuenta y datos**.
- **Exportación unificada PDF / Excel (`ReportExportManager.kt`, `ShareActionBottomSheet.kt`):** hoja `Compartir y exportar` con acento dinámico según el módulo activo (azul Entrenar, verde Nutrición, morado Análisis, amarillo/dorado Cuenta), resumen en **lista formal vertical** (pares `Etiqueta: Valor` sin puntos `·`), selector **`kg` | `lb`** previo a exportar, descargar, imprimir o compartir; paginación atómica en PDFs, `StaticLayout` en KPIs/cabecera/tablas sin truncamiento (ej. fechas completas y **`Generado el:`** en la cabecera superior), espacio no separable entre valor y unidad (`300 lb`), redondeo limpio (`0.5 lb` / enteros en `lb`), normalización ortográfica (`bíceps`, `barra Z`, `máquina Smith`) y comidas ordenadas cronológicamente con calorías consistentes.
- **Sección `Asistente IA local` (`AiModelSettingsSection.kt`):** muestra compatibilidad de hardware (RAM/almacenamiento) con badges de estado en acento verde (`accents.nutrition`), descarga/borrado por Wi-Fi, importación local `.litertlm`/`.task` y acceso a `AiBenchmarkBottomSheet.kt` (protegido estrictamente detrás de `BuildConfig.DEBUG`).
- **Suscripciones (`billing/`):** `BillingManager.kt` (**Google Play Billing `9.2.1`**), `SubscriptionVerifier.kt` (validación contra el Worker con ventana de gracia offline acotada) y `EntitlementsManager.kt` (override remoto de solo lectura en `users/{uid}/account/entitlement`).

---

## Sistema visual y estabilidad UI

- **Colores de cursor y selección (`LocalTextSelectionColors`) por módulo:**
  - En `GymCoreTheme.kt`, `LocalTextSelectionColors` se provee **dentro** de `MaterialTheme(...)` mediante `moduleAccent` / `accentSelector` (y helpers `GymCoreAccentScope` / `SectionTextSelectionScope`) para evitar que Material 3 sobrescriba el acento.
  - Los `EditText` nativos aplican `UiHelper.applyModuleEditTextTint(...)` (`textCursorDrawable`, `textSelectHandle*` y `highlightColor`) junto con `cursor_workout.xml`, `cursor_nutrition.xml`, `cursor_analytics.xml` y `cursor_pro.xml`:
    - **Entrenar:** Azul (`#00B4FF` oscuro / `#0070F3` claro)
    - **Nutrición:** Verde (`#00F59B` oscuro / `#00B86B` claro)
    - **Análisis:** Morado (`#B55CFF` oscuro / `#7C2AE8` claro)
    - **Cuenta / Pro:** Amarillo / Dorado (`#FFD600` oscuro / `#E6A800` claro)
- **Protección de foco y teclado en modales y formularios desplazables:**
  - `GymComposeModalSheet.kt` + `ThemeOverlay.GymCore.ComposeModalSheetDialog` eliminan el desfase `CoordinatorLayout` / `BottomSheetBehavior` usando `DialogFragment` 1:1 (`MATCH_PARENT × MATCH_PARENT`, `shortEdges`) y una sola fuente de verdad para IME (`WindowInsets.navigationBars.union(WindowInsets.ime)`).
  - `GymTextInputFocusGuard.kt` provee `ClearFocusOnImeCloseAndUserDrag(interactionSource)` usando `collectIsDraggedAsState()` (solo limpia foco cuando el usuario arrastra físicamente o cuando el teclado se cierra, nunca por `BringIntoView` programático) y `rememberStableTextFieldValue(...)` para mantener estable la posición del cursor.

---

## Backend, privacidad y pre-lanzamiento (Google Play)

- **Cloudflare Worker (`cloudflare-worker/src/index.js`, `gymcore-links`):**
  - `GET /.well-known/assetlinks.json`: verificación de **Android App Links** para `com.gymcore.app`.
  - `GET /s?d=...`: vista previa OpenGraph y redirección a `gymcore://share?d=...`.
  - `GET /privacy` (`?lang=es|en`): Política de privacidad bilingüe con avisos de IA (Gemma Terms of Use y Apache 2.0) y correo `support.gymcore.app@gmail.com`. Cabecera **`Cache-Control: no-store, no-cache, must-revalidate`**.
  - `GET /delete-account` (`?lang=es|en`): instrucciones oficiales de eliminación de cuenta y solicitud por correo. Cabecera **`Cache-Control: no-store, no-cache, must-revalidate`**.
  - `POST /api/verify-subscription`: firma JWT **RS256** con WebCrypto (`GOOGLE_PLAY_CLIENT_EMAIL`, `GOOGLE_PLAY_PRIVATE_KEY`), consulta la **Google Play Developer API v3** (`subscriptionsv2`), valida `SUBSCRIPTION_STATE_ACTIVE` / `SUBSCRIPTION_STATE_IN_GRACE_PERIOD`, `expiryTime` y `acknowledgementState`, y opcionalmente refleja el estado verificado en Firestore (`users/{uid}/account/entitlement`) cuando se reciben `Authorization: Bearer <firebaseIdToken>`, `FIREBASE_PROJECT_ID` y `FIREBASE_WEB_API_KEY`.
- **Correo público de soporte:** `support.gymcore.app@gmail.com` (configurado en `values*/strings.xml`, visible y clicable `mailto:` en `ProScreen.kt` y `PrivacyPolicySheet.kt`, y usado como fallback de `env.SUPPORT_EMAIL` en `cloudflare-worker/src/index.js`).
- **Reglas de Cloud Firestore (`firestore.rules`):** aislamiento por `request.auth.uid == userId`, `allow delete` en `/users/{userId}`, validación estricta en `body_measurements`, y `account/entitlement` de solo lectura para el cliente (`create, update: if false`).
- **Licencias y avisos de terceros (`THIRD_PARTY_LICENSES.md`):**
  - Documenta **Google AIY Vision Classifier Food V1** (Apache 2.0), **Gemma 3 1B** (`Gemma Terms of Use` en `https://ai.google.dev/gemma/terms`) y todas las bibliotecas open-source.
  - Todas las animaciones de ejercicios se renderizan mediante el motor vectorial propio **`ExerciseVectorMotionView`** (sin archivos multimedia de terceros).
- **Pre-lanzamiento en Google Play (`docs/PLAY_CONSOLE_PRELAUNCH.md`):**
  - Declaración exacta ES/EN de `foregroundServiceType="specialUse"` (`workout_rest_timer` en `RestTimerService.kt`), guion del video de 15 segundos, comandos `wrangler secret put` y checklist final antes de enviar a revisión.

---

## Comandos útiles

### Pruebas unitarias (42 suites / 193 pruebas JVM)
```powershell
.\gradlew.bat testDebugUnitTest --no-daemon
```
Reportes XML: `app\build\test-results\testDebugUnitTest\*.xml`

### Compilación Release con R8 (`minifyEnabled true`, `shrinkResources true`)
```powershell
# APK Release firmado
.\gradlew.bat testDebugUnitTest assembleRelease --no-daemon

# Android App Bundle (AAB) para Google Play Console
.\gradlew.bat bundleRelease --no-daemon
```
- APK generado: `app\build\outputs\apk\release\app-release.apk`
- Mapping R8 para Play Console: `app\build\outputs\mapping\release\mapping.txt`

### Instalación por ADB (sin pérdida de datos)
```powershell
adb install -r app\build\outputs\apk\release\app-release.apk
```

### Despliegue del Cloudflare Worker y secrets
```powershell
cd cloudflare-worker
npx wrangler secret put SUPPORT_EMAIL
npx wrangler secret put GOOGLE_PLAY_CLIENT_EMAIL
npx wrangler secret put GOOGLE_PLAY_PRIVATE_KEY
npx wrangler secret put FIREBASE_PROJECT_ID
npx wrangler secret put FIREBASE_WEB_API_KEY
npx wrangler deploy
```

### Despliegue de reglas de Cloud Firestore
```powershell
firebase deploy --only firestore:rules
```
