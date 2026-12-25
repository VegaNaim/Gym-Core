# Gym Core

**Gym Core** (`com.gymcore.app`) es una aplicación Android nativa **Offline-First** de entrenamiento de fuerza, análisis biomecánico/muscular, medidas corporales y nutrición. Funciona íntegramente sin conexión usando **Room / SQLite** (`gym_core.db`) con migraciones aditivas y sincronización opcional en la nube mediante **Firebase Auth + Cloud Firestore**.

- **Versión actual:** `2.39` (`versionCode 39`)
- **ID de aplicación:** `com.gymcore.app`
- **Compatibilidad Android:** `minSdk 24` (Android 7.0) · `targetSdk 37` / `compileSdk 37`
- **Esquema de base de datos local:** Room `2.6.1`, esquema **versión 13** (6 entidades, migraciones aditivas `1 → 13`, sin `DROP TABLE`)
- **Interfaz:** **Kotlin `2.3.10` + Jetpack Compose** (BOM `2024.12.01`, Material 3) coexistiendo con lógica de negocio, ViewModels y servicios en **Java 11** (`19` archivos `.kt` + `128` archivos `.java`)
- **Identidad visual:** Paleta **Neón / Alto contraste** con negro puro (`#000000`) / carbón profundo (`#08080A`) y texto blanco nítido (`#FFFFFF`) en modo oscuro, blanco puro (`#FFFFFF`) y carbón (`#09090B`) en modo claro, más selector manual **Sistema / Oscuro / Claro** (`ThemePreferences`) e **ícono dinámico de la app** (`AppIconSwitcher`)
- **Idiomas soportados:** Español (`es`, por defecto) e Inglés (`en`) con cambio dinámico en tiempo real
- **Pruebas unitarias verificadas:** **29 suites / 117 pruebas JVM** (`testDebugUnitTest`)

---

## Stack tecnológico

| Capa | Tecnologías y versiones reales |
| :--- | :--- |
| **Lenguajes y Build** | Kotlin `2.3.10` + Java 11, Android Gradle Plugin `9.4.1`, `org.jetbrains.kotlin.plugin.compose` |
| **UI Declarativa y Tema** | Jetpack Compose BOM `2024.12.01` (`ui`, `material3`, `runtime-livedata`, `ui-tooling`), `GymCoreTheme` + `LocalGymCoreAccents` sincronizados 1:1 con `colors.xml` / `values-night/colors.xml`, `ThemePreferences`, `GymScrollbar`, `GymHaptics`, `GymOverflowMenu` |
| **Ícono dinámico** | `AppIconSwitcher` + `<activity-alias>` (`.MainActivityDark` / `.MainActivityLight` apuntando a `.SplashActivity`) + íconos adaptativos `ic_launcher_dark` / `ic_launcher_light` con capa `<monochrome>` (Android 13+) |
| **Arquitectura** | MVVM (`MainViewModel`, `WorkoutViewModel`, `NutritionViewModel`, `AnalyticsViewModel`), patrón `UiState` inmutable + `Actions` + `ComposeHost` (`DisposeOnViewTreeLifecycleDestroyed`) |
| **Persistencia local** | Room `2.6.1` (`gym_core.db`, v13, `annotationProcessor`), `ActiveWorkoutDraftStore` (SharedPreferences JSON con re-anclaje tras reinicio), `BackupManager` (JSON/CSV vía SAF) |
| **Nube y Seguridad** | Firebase BoM `35.3.0` (`firebase-auth`, `firebase-firestore`), cursor incremental autoritativo `serverUpdatedAt` (`FieldValue.serverTimestamp()`), reglas `firestore.rules`, `security-crypto` |
| **Suscripciones** | Google Play Billing `7.1.1` (`gymcore_pro_monthly`, `gymcore_pro_yearly`, `BillingManager`, `EntitlementsManager`) |
| **Gráficas y Media** | `MPAndroidChart v3.1.0` (`LineChart`, `BarChart`, `RadarChart`), `BodyMuscleMapView`, `ExerciseVectorMotionView`, `Lottie 6.4.0`, `Glide 4.16.0` |
| **Visión on-device** | ML Kit Image Labeling `17.0.9` + perfilado de color HSV + catálogo offline (`foods_nutrition_db.json`) y arquitectura desacoplada para Gemini Nano (`com.google.mlkit:genai-prompt:1.0.0`) |
| **Exportación** | Generación nativa de PDF vectorial (`PdfDocument`, modo Claro y modo Oscuro neón), Excel `.xlsx` multi-hoja (OpenXML) y tarjetas verticales PNG `1080×1920` (`StoryShareCardGenerator`) |

---

## Sistema visual Neón, UX e interacciones

- **Paleta Neón / Alto contraste (`Color.kt`, `colors.xml`, `values-night/colors.xml`):**
  - Fondos negro puro `#000000` / superficie `#08080A` con texto blanco `#FFFFFF` en modo oscuro, y fondo `#FAFAFC` / superficie `#FFFFFF` con texto `#09090B` en modo claro.
  - Acentos semánticos vívidos por módulo: **Entrenar** (`#00B4FF` / `#0070F3`), **Nutrición** (`#00F59B` / `#00B86B`), **Análisis** (`#B55CFF` / `#7C2AE8`), **Cuenta / Pro** (`#FFD600` / `#E6A800`) y **Alerta / Destructivo** (`#FF2E54` / `#E11D48`).
- **Colores exactos por tipo de serie (`SetTypeColors.kt`):**
  - **`Efectiva`** → Azul (`#00B4FF` oscuro / `#0070F3` claro), siempre con etiqueta completa sin abreviar.
  - **`Drop set`** → Morado (`#B55CFF` oscuro / `#7C2AE8` claro).
  - **`Calentamiento`** → Verde (`#00F59B` oscuro / `#00B86B` claro).
  - **`Al fallo`** → Naranja (`#FF7A00` oscuro / `#EA580C` claro).
- **Scrollbar neón gruesa e interactiva (`GymScrollbar.kt`):**
  - Modificador reutilizable `Modifier.gymNeonScrollbar(...)` para `LazyListState` y `ScrollState` (`6dp` de grosor, halo sutil en `#FFFFFF` oscuro / `#09090B` claro, pista translúcida, ocultación automática cuando no hay scroll y banda táctil invisible de `24dp` para pulsar/arrastrar directamente con vibración en los topes).
  - Aplicada en todas las pantallas y modales desplazables (`WorkoutHomeScreen`, `ExploreRoutinesScreen`, `NutritionScreen`, `AnalyticsScreen`, `ProScreen`, `ActiveWorkoutScreen`, `EditPastSessionSheet`, `ExerciseGuideSheet`, `MuscleDetailSheet`, `PrivacyPolicySheet` y `bottom_sheet_weekly_summary_detail.xml` con `bg_scrollbar_thumb_neon` / `bg_scrollbar_track_neon`).
- **Respuesta háptica consistente (`GymHaptics.kt` + `HapticFeedbackHelper.java`):**
  - Retroalimentación táctil vía `View.performHapticFeedback` (`VIRTUAL_KEY` / `CLOCK_TICK`) respetando la configuración de vibración del sistema en tarjetas, chips, botones, menús `⋮`, flechas digitales y scrollbar.
- **Flechas digitales limpias sin recuadro (`GymDigitalArrowButton`):**
  - Vectores geométricos `ic_arrow_digital_left.xml` e `ic_arrow_digital_right.xml` (`40dp × 40dp` con ripple circular, sin fondo ni borde, en `#FFFFFF` oscuro / `#09090B` claro) usados en navegación de fechas (**Nutrición**) y botones de volver (**Explorar rutinas** y **Entrenamiento activo**).
- **Menús contextuales de 3 puntos `⋮` (`GymOverflowMenu.kt` + `ic_more_vert.xml`):**
  - Área táctil `40dp × 40dp`, `DropdownMenu` redondeado (`16dp`) con contraste en Claro/Oscuro y acciones destructivas en rojo vívido, despejando tarjetas y filas de botones visibles de `Eliminar` / `Quitar`.
- **Ícono dinámico de la app (`AppIconSwitcher.java` + `AndroidManifest.xml`):**
  - Dos variantes adaptativas con la mancuerna minimalista de la pantalla de inicio centrada en la zona segura de `108dp` y capa `<monochrome>` para iconos temáticos de Android 13+:
    - **Oscuro (`ic_launcher_dark` / `.MainActivityDark`):** fondo `#000000`, mancuerna `#FFFFFF`.
    - **Claro (`ic_launcher_light` / `.MainActivityLight`):** fondo `#FFFFFF`, mancuerna `#09090B`.
  - Alterna automáticamente con `PackageManager.DONT_KILL_APP` al cambiar el tema en `ThemePreferences` o al cambiar el tema del sistema en modo `SYSTEM` (`GymCoreApplication.onConfigurationChanged`), sin interrumpir `RestTimerService` ni `ActiveWorkoutDraftStore`.

---

## Módulos y pantallas (Jetpack Compose + Java)

Todas las pantallas principales y hojas interactivas operan en **Jetpack Compose** bajo el patrón **`UiState` inmutable + interfaz `Actions` + `ComposeHost`** dentro de `GymCoreTheme`, manteniendo la lógica de repositorio, servicios, Room y diálogos nativos en Java:

### 1. Entrenar y sesión en vivo
- **`WorkoutHomeScreen.kt` + `WorkoutFragment.java`:** Interfaz limpia sin encabezados redundantes; tarjeta protagonista **Sesión libre** (`52dp`), resumen de actividad en `tnum`, fila de **Explorar rutinas** / **Nueva rutina** y fila simétrica **Guía** (`QuickGuideBottomSheet`) / **Importar enlace**, chips horizontales de categoría, tarjetas de rutina con botón principal **`Iniciar`** a todo lo ancho y menú **`⋮`** (**Editar**, **Compartir**, **Eliminar**), e historial reciente con menú **`⋮`**.
- **`ExploreRoutinesScreen.kt` + `ExploreRoutinesActivity.java`:** Catálogo precargado (`preset_routines.json`) con flecha digital limpia de regreso, filtros por categoría, vista previa de ejercicios con guía técnica y clonación en un toque.
- **`ActiveWorkoutScreen.kt` + `WorkoutActivity.java`:**
  - **Barra superior fija sin saltos de IME:** Flecha digital de regreso, acciones rápidas (**Editar rutina**, **Discos**, `kg`/`lb`) y menú **`⋮`** alineado debajo del ícono (**Descartar entrenamiento**). Al deslizar, colapsa mostrando título, cronómetro en vivo (`tnum`), **Pausar / Reanudar**, unidad y **Terminar**; congela transiciones mientras el teclado IME esté abierto.
  - **Encabezado grande y temporizador superior:** Título y cronómetro editables manualmente (`hh:mm:ss`, `WorkoutTimerController`), tarjeta del temporizador (`mm:ss`, **Iniciar/Pausar**, **Sonido**, ajustes `-30` a `+30`) y fila protagonista **Agregar ejercicio** / **Terminar**.
  - **Tarjetas de ejercicio y tabla estilo Hevy:** Título con salto de línea limpio (`softWrap`), chip compacto del temporizador (`ic_timer`) en la misma fila del título y menú **`⋮`** (**Guía técnica**, **Mover arriba**, **Mover abajo**, **Quitar serie**, **Quitar ejercicio**). Columnas alineadas (`Serie | Ant. | kg/lb | Reps | ✓`) con colores exactos por tipo de serie, badge dorado **`PR`** con Lottie (`PrCalculator`), botón **Agregar** a todo lo ancho y borrado de serie específica con renumeración automática.
  - **Barra inferior dinámica condicional y minimización limpia:** Aparece solo cuando el temporizador superior sale de pantalla (`Editar rutina` + `ic_timer` / cuenta regresiva + `Saltar`). Al minimizar la sesión, el aviso `"Entrenamiento minimizado"` se muestra en la parte superior (`UiHelper.showTopToast`) sin tapar la barra de navegación ni la minibarra persistente (`ActiveWorkoutDraftStore`).

### 2. Guía técnica y catálogo muscular
- **`ExerciseGuideSheet.kt` + `ExerciseGuideBottomSheet.java`:** Reproductor multimedia offline con prioridad `<motionType>.webp`/`.gif` (Glide a resolución original), `<motionType>.json` (Lottie) y respaldo vectorial 60 fps (`ExerciseVectorMotionView`) vía `AndroidView`, visor ampliable a pantalla completa, pasos numerados, consejo anti-lesiones, scrollbar neón y asignación personalizada de músculos (`CustomExerciseMusclePickerDialog` / `CustomExerciseMuscleStore`).
- **Catálogo (`exercises_catalog.json` + `exercises_media/`):** 56 ejercicios con animaciones WebP embebidas (`56/56`), 15 grupos musculares normalizados (`MuscleGroup`: `primaryMuscle` y `secondaryMuscles`) y atribución `Exercise data by RepDB (repdb.co)`.

### 3. Nutrición
- **`NutritionScreen.kt` + `NutritionFragment.java`:** Navegación por fecha con flechas digitales limpias sin recuadro, acciones simétricas (**Metas**, **Plan semanal**, **Compartir**), tarjeta protagonista de calorías (`tnum`) y barras de macros, botones **Escanear**, **Agregar comida** y **Nuevo grupo**, chips de etiqueta y tarjetas de grupos de comida con menú **`⋮`** (**Agregar alimento**, **Renombrar grupo**, **Eliminar grupo**) y menú **`⋮`** en cada alimento (**Editar**, **Eliminar**).
- **Escáner offline (`FoodScanBottomSheet` + `FoodVision*`):** Análisis local sin internet combinando ML Kit Image Labeling, perfilado HSV y `foods_nutrition_db.json` (+350 platillos e ingredientes), umbral estricto de confianza y etiqueta visible del motor activo.

### 4. Análisis, mapa muscular, medidas corporales y editor histórico
- **`AnalyticsScreen.kt` + `AnalyticsFragment.java`:**
  - **Resumen de últimos 7 días (`WeeklyCrossSummaryEngine`):** Motor determinista sin IA en cuadrícula de 2 columnas (`tnum`), con hoja de detalle `WeeklySummaryDetailBottomSheet` (listas con mayúscula inicial tras viñeta y scrollbar neón) y accesos directos de scroll a músculos y medidas.
  - **Músculos trabajados:** Series efectivas (`MuscleVolumeCalculator`: primario `1.0`, secundario `0.5`, calentamiento `0`), chips de periodo (`7D`, `30D`, `3M`, `Todo`), selector **Mapa / Radar**, `BodyMuscleMapView` (Frente y Espalda) y `RadarChart` de 6 ejes (`MPAndroidChart`), lista al 100 % del ancho y detalle `MuscleDetailSheet.kt`.
  - **Progreso de entrenamiento y medidas corporales:** Periodos (`Día`, `Semana`, `Mes`, `Año`), **Exportar reporte (PDF/Excel)**, tarjeta **9:16**, gráficas `BarChart`/`LineChart`, tarjetas de ejercicio con **`⋮`** (**Compartir PR**, **Eliminar**), historial de sesiones y medidas bilaterales (`BodyMeasurementEntity`, % de grasa **U.S. Navy SEAL** y **Deurenberg**, promedio móvil 7d, unidades protegidas con `\u2060` contra cortes de línea) con **`⋮`** en cada fila.
- **`EditPastSessionSheet.kt` + `EditPastSessionBottomSheet.java` + `PastSessionEditorEngine.java`:** Editor completo de sesiones históricas en Compose con colores por tipo de serie, menú **`⋮`** superior (**Eliminar entrenamiento**), menú **`⋮`** por ejercicio (**Editar músculo**, **Mover arriba/abajo**, **Quitar serie**, **Eliminar ejercicio**), scrollbar neón, `rememberNestedScrollInteropConnection()` y cierre por arrastre habilitado únicamente cuando la lista está en el tope superior.

### 5. Cuenta (antes Pro)
- **`ProScreen.kt` + `ProFragment.java` (pestaña `Cuenta` / `Account` con ícono `ic_account`):**
  - **Perfil y sesión (arriba):** Avatar, nombre/correo o *"Sin iniciar sesión"*, badge (**Gratis** / **Pro**), **Sincronizar ahora** y **Salir / Iniciar sesión** (la sesión se gestiona únicamente desde aquí).
  - **Plan y suscripción (`ic_pro_badge` dorado neón):** Comparativa Gratis vs. Pro y botones de alto contraste para suscripción mensual (`gymcore_pro_monthly`) y anual (`gymcore_pro_yearly`) tanto habilitados como en carga.
  - **Respaldo y datos (`ic_cloud_sync` azul neón):** Guardar/restaurar copia JSON (`BackupManager`), descargar reporte completo en **Excel `.xlsx`** o **PDF con selector Modo claro / Modo oscuro neón** (`ReportExportManager`) e importar enlaces compartidos (`ShareLinkCodec`).
  - **Preferencias y privacidad:** Selector de **Tema (`Sistema` / `Oscuro` / `Claro`)**, fila de **Idioma (`ic_language`)** con nombre completo legible (**Español** / **English**) y menú **`⋮`** en la esquina superior derecha con **Política de privacidad**, **Restaurar compras** y **Eliminar cuenta** (rojo vívido).
  - **Política de privacidad formal (`PrivacyPolicySheet.kt` + `PrivacyPolicyBottomSheet.java`):** Hoja modal en Compose con encabezado formal (`ic_privacy_shield`, título y fecha de actualización), 6 tarjetas numeradas (datos locales/cuenta, nube Firebase, Google Play Billing, privacidad de cámara local, derechos/eliminación de cuenta y contacto), scrollbar neón, cierre por arrastre en tope y botón **`Entendido`** con respuesta háptica.

### 6. Notificaciones en vivo (HyperIsland / Now Bar / Fluid Cloud / Live Updates)
- **`ActiveSessionNotificationHelper.java` + `RestTimerService.java`:**
  - `ForegroundService` unificado (`foregroundServiceType="specialUse"`) con dos notificaciones independientes:
    1. **Rutina activa (`NOTIFICATION_ID_WORKOUT = 4100`):** canal silencioso `active_workout_live_updates`, cronómetro ascendente nativo (`setUsesChronometer(true)`, `CATEGORY_STOPWATCH`), acento `#00B4FF`, acciones **Pausar / Reanudar** y **Abrir**.
    2. **Temporizador de descanso (`NOTIFICATION_ID_REST_TIMER = 4101`):** cuenta regresiva nativa (`setChronometerCountDown(true)`, `CATEGORY_ALARM`), acento `#FF7A00`, acciones **Pausar / Reanudar**, **+15 s** y **Saltar**, y canal de alarma de alta prioridad al finalizar.
  - Promoción segura a **Android Live Updates (API 36+)** (`POST_PROMOTED_NOTIFICATIONS`, `android.requestPromotedOngoing`, `setRequestPromotedOngoing(true)` y `setShortCriticalText`) compatible desde `minSdk 24`.

---

## Estructura de paquetes y `assets/`

```text
app/src/main/
├── assets/
│   ├── animations/              # Lottie JSON (PR, estados vacíos)
│   ├── exercises_media/         # 56 archivos WebP (guías técnicas) + siluetas base
│   ├── exercises_catalog.json   # Catálogo normalizado (15 grupos musculares + motionType)
│   ├── foods_nutrition_db.json  # Base nutricional offline (+350 platillos/ingredientes + HSV)
│   └── preset_routines.json     # Rutinas prearmadas bilingües (es/en)
├── java/com/gymcore/app/
│   ├── billing/                 # BillingManager, EntitlementsManager
│   ├── data/
│   │   ├── local/               # AppDatabase (v13), Migrations (1→13), DAOs y Entities
│   │   └── repository/          # GymRepository, FirebaseSyncManager (serverUpdatedAt)
│   ├── export/                  # ReportExportManager (PDF Claro/Oscuro + XLSX), StoryShareCardGenerator
│   ├── models/                  # Modelos de dominio (MuscleGroup, RoutineExerciseConfig, etc.)
│   ├── service/                 # RestTimerService, ActiveSessionNotificationHelper
│   ├── share/                   # ShareLinkCodec
│   ├── ui/
│   │   ├── analytics/           # AnalyticsScreen.kt, EditPastSessionSheet.kt, MuscleDetailSheet.kt, controllers
│   │   ├── components/          # GymOverflowMenu.kt, GymHaptics.kt (GymDigitalArrowButton), SetTypeColors.kt
│   │   ├── nutrition/           # NutritionScreen.kt
│   │   ├── pro/                 # ProScreen.kt (Cuenta), PrivacyPolicySheet.kt, PrivacyPolicyBottomSheet.java
│   │   ├── theme/               # Color.kt, Shape.kt, Type.kt, GymCoreTheme.kt, GymScrollbar.kt
│   │   ├── view/                # BodyMuscleMapView, ExerciseVectorMotionView
│   │   └── workout/             # WorkoutHomeScreen.kt, ExploreRoutinesScreen.kt, ActiveWorkoutScreen.kt,
│   │                            # ExerciseGuideSheet.kt, ActiveWorkoutDraftStore, LiveRoutineEditorDialog
│   ├── util/                    # BackupManager, BodyFatCalculator, MuscleVolumeCalculator,
│   │                            # PastSessionEditorEngine, WeeklyCrossSummaryEngine, PrCalculator, FoodVision*
│   └── utils/                   # ThemePreferences, AppIconSwitcher, BottomNavigationHelper,
│                                # HapticFeedbackHelper, LocaleHelper, UnitConverter, UiHelper
└── res/
    ├── drawable/                # Vectores (ic_account, ic_pro_badge, ic_cloud_sync, ic_language,
    │                            # ic_privacy_shield, ic_more_vert, ic_arrow_digital_*, ic_launcher_*_fg/bg)
    ├── mipmap-anydpi-v26/       # ic_launcher_dark(_round).xml, ic_launcher_light(_round).xml (+ monochrome)
    ├── layout/                  # Layouts XML de actividad/respaldo y diálogos
    ├── menu/                    # bottom_navigation_menu.xml (Entrenar, Nutrición, Análisis, Cuenta)
    ├── values/ & values-night/  # colors.xml (Neón / Alto contraste), styles.xml, dimens.xml, themes.xml
    └── values-es/ & values-en/  # Cadenas bilingües sincronizadas
```

---

## Compilación, pruebas e instalación

### Pruebas unitarias y compilación Release firmada (Windows PowerShell)
```powershell
.\gradlew.bat testDebugUnitTest assembleRelease --no-daemon
```
- **Debug APK:** `.\gradlew.bat testDebugUnitTest assembleDebug --no-daemon`
- **APK Release generado:** `app\build\outputs\apk\release\app-release.apk`
- **Resultados JUnit:** `app\build\test-results\testDebugUnitTest\*.xml` (**29 suites, 117 pruebas**)

### Instalación por ADB (sin desinstalar para conservar `gym_core.db`)
```powershell
adb install -r app\build\outputs\apk\release\app-release.apk
```

### Despliegue de reglas de Cloud Firestore
```powershell
firebase deploy --only firestore:rules
```
Las reglas en `firestore.rules` aíslan estrictamente cada usuario bajo `users/{userId}/` (`routines`, `sessions`, `set_logs`, `meals`, `meal_groups`, `body_measurements`) y validan tipos y rangos numéricos en medidas corporales.

---

## Reglas críticas de persistencia y seguridad

1. **Identificador y firma inmutables:** Mantener siempre `applicationId "com.gymcore.app"` y firmar todos los builds de producción con la misma llave `gymcore-key.jks` configurada vía `local.properties` para permitir actualizaciones in-place sin pérdida de datos.
2. **Integridad de `gym_core.db`:** Todas las migraciones de Room (`1 → 13`) son estrictamente aditivas (`ALTER TABLE` / `CREATE TABLE IF NOT EXISTS`). Prohibido usar `DROP TABLE` o `fallbackToDestructiveMigration()`.
3. **Archivos sensibles fuera de Git:** Nunca subir a control de versiones `local.properties`, `gymcore-key.jks`, contraseñas de keystore ni claves privadas de API (`BuildConfig.GEMINI_API_KEY` permanece vacío en release).
4. **Propiedad de datos y privacidad:** La sincronización en la nube es opcional; cada usuario puede exportar respaldos completos en JSON/PDF/Excel y eliminar permanentemente tanto su cuenta de Firebase como sus documentos en Firestore desde **Cuenta → Preferencias y privacidad → `⋮` → Eliminar cuenta**.
