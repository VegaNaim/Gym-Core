# Gym Core

**Gym Core** (`com.gymcore.app`) es una aplicación Android nativa **Offline-First** de entrenamiento de fuerza, análisis biomecánico/muscular, medidas corporales y nutrición. Funciona íntegramente sin conexión usando **Room / SQLite** (`gym_core.db`) con migraciones aditivas y sincronización opcional en la nube mediante **Firebase Auth + Cloud Firestore**.

- **Versión actual:** `2.39` (`versionCode 39`)
- **ID de aplicación:** `com.gymcore.app`
- **Compatibilidad Android:** `minSdk 24` (Android 7.0) · `targetSdk 37` / `compileSdk 37`
- **Esquema de base de datos local:** Room `2.6.1`, esquema **versión 13** (6 entidades, migraciones aditivas `1 → 13`, sin `DROP TABLE`)
- **Interfaz:** Migración incremental completada en **Kotlin `2.3.10` + Jetpack Compose** (BOM `2024.12.01`, Material 3) coexistiendo con lógica de negocio, ViewModels y servicios en **Java 11** (13 archivos `.kt` + 126 archivos `.java`)
- **Identidad visual:** Paleta **Neón / Alto contraste** con negro puro (`#000000`) / carbón profundo (`#08080A`) y texto blanco nítido (`#FFFFFF`) en modo oscuro, más selector manual **Sistema / Oscuro / Claro** (`ThemePreferences`)
- **Idiomas soportados:** Español (`es`, por defecto) e Inglés (`en`) con cambio dinámico en tiempo real
- **Pruebas unitarias verificadas:** **29 suites / 117 pruebas JVM** (`testDebugUnitTest`)

---

## Stack tecnológico

| Capa | Tecnologías y versiones reales |
| :--- | :--- |
| **Lenguajes y Build** | Kotlin `2.3.10` + Java 11, Android Gradle Plugin `9.4.1`, `org.jetbrains.kotlin.plugin.compose` |
| **UI Declarativa y Tema** | Jetpack Compose BOM `2024.12.01` (`ui`, `material3`, `runtime-livedata`, `ui-tooling`), `GymCoreTheme` + `LocalGymCoreAccents` sincronizados 1:1 con `colors.xml` / `values-night/colors.xml`, `ThemePreferences` |
| **Arquitectura** | MVVM (`MainViewModel`, `WorkoutViewModel`, `NutritionViewModel`, `AnalyticsViewModel`), patrón `UiState` inmutable + `Actions` + `ComposeHost` (`DisposeOnViewTreeLifecycleDestroyed`) |
| **Persistencia local** | Room `2.6.1` (`gym_core.db`, v13, `annotationProcessor`), `ActiveWorkoutDraftStore` (SharedPreferences JSON con re-anclaje tras reinicio), `BackupManager` (JSON/CSV vía SAF) |
| **Nube y Seguridad** | Firebase BoM `35.3.0` (`firebase-auth`, `firebase-firestore`), cursor incremental autoritativo `serverUpdatedAt` (`FieldValue.serverTimestamp()`), reglas `firestore.rules`, `security-crypto` |
| **Suscripciones** | Google Play Billing `7.1.1` (`gymcore_pro_monthly`, `gymcore_pro_yearly`, `BillingManager`, `EntitlementsManager`) |
| **Gráficas y Media** | `MPAndroidChart v3.1.0` (`LineChart`, `BarChart`, `RadarChart`), `BodyMuscleMapView`, `ExerciseVectorMotionView`, `Lottie 6.4.0`, `Glide 4.16.0` |
| **Visión on-device** | ML Kit Image Labeling `17.0.9` + perfilado de color HSV + catálogo offline (`foods_nutrition_db.json`) y arquitectura desacoplada para Gemini Nano (`com.google.mlkit:genai-prompt:1.0.0`) |
| **Exportación** | Generación nativa de PDF vectorial (`PdfDocument`, modo Claro y modo Oscuro neón), Excel `.xlsx` multi-hoja (OpenXML) y tarjetas verticales PNG `1080×1920` (`StoryShareCardGenerator`) |

---

## Módulos y pantallas (Jetpack Compose + Java)

Todas las pantallas principales y hojas interactivas clave operan en **Jetpack Compose** bajo el patrón **`UiState` inmutable + interfaz `Actions` + `ComposeHost`** dentro de `GymCoreTheme`, manteniendo la lógica de repositorio, servicios, Room y diálogos nativos en Java:

### 1. Entrenar y sesión en vivo
- **`WorkoutHomeScreen.kt` + `WorkoutFragment.java`:** Cabecera con guía rápida (`QuickGuideBottomSheet`), cambio de idioma y cierre de sesión; tarjeta protagonista **Sesión libre** (`52dp`), resumen de última sesión y sesiones en 7 días (`tnum`), accesos a **Explorar rutinas**, **Nueva rutina** e **Importar enlace compartido**, chips horizontales de categoría, tarjetas de rutinas (hasta 3 ejercicios + contador, **Iniciar**, **Editar**, **Eliminar** y compartir) e historial reciente con acceso directo al editor histórico.
- **`ExploreRoutinesScreen.kt` + `ExploreRoutinesActivity.java`:** Catálogo precargado (`preset_routines.json`) con botón **Volver**, filtros por categoría, vista previa de ejercicios con acceso a guía técnica y clonación en un toque con configuración de peso/series/reps/descanso.
- **`ActiveWorkoutScreen.kt` + `WorkoutActivity.java`:**
  - **Barra superior compacta fija sin saltos de IME:** Colapsa suavemente al hacer scroll mostrando **Atrás**, nombre, **cronómetro en vivo** (`tnum`), **Pausar / Reanudar**, unidad `kg`/`lb` y **Terminar**; congela la transición mientras `WindowInsets.ime` esté abierto.
  - **Encabezado grande y temporizador superior:** Título editable al tocar, cronómetro editable manualmente (`hh:mm:ss`, `WorkoutTimerController`), tarjeta del temporizador (`mm:ss`, **Iniciar/Pausar**, **Sonido** y ajustes `-30`, `-15`, `-5`, `+5`, `+15`, `+30`), calculadora de discos (`PlateCalculator`), edición en vivo de la rutina (`LiveRoutineEditorDialog`) y opción de actualizar la rutina plantilla al finalizar.
  - **Tabla de series estilo Hevy:** Columnas alineadas y centradas (`Serie | Ant. | kg/lb | Reps | ✓`) con etiqueta completa **`Efectiva`** (sin abreviar), tipos de serie (`NORMAL`, `WARMUP`, `FAILURE`, `DROPSET`), notas por serie, badge dorado **`PR`** con celebración Lottie (`PrCalculator`), reordenamiento (`↑`/`↓`) preservando `blockId`, y borrado de serie específica (1, 2, 3...) con renumeración automática.
  - **Barra inferior dinámica condicional:** Aparece únicamente cuando la tarjeta del temporizador superior sale de pantalla (`!isTopRestTimerVisible`), mostrando **Editar rutina** y el botón compacto de temporizador (`ic_timer`, o cuenta regresiva `mm:ss + Saltar`) sin duplicar el cronómetro de sesión.
  - **Persistencia continua (`ActiveWorkoutDraftStore`):** Atrás minimiza la sesión sin descartarla; la minibarra persistente en `MainActivity` y el borrador JSON sobreviven a minimización, cierre del proceso por Android y reinicio del teléfono.

### 2. Guía técnica y catálogo muscular
- **`ExerciseGuideSheet.kt` + `ExerciseGuideBottomSheet.java`:** Reproductor multimedia offline con prioridad `<motionType>.webp`/`.gif` (Glide a resolución original), `<motionType>.json` (Lottie) y respaldo vectorial 60 fps (`ExerciseVectorMotionView`) embebido vía `AndroidView`, con visor ampliable a pantalla completa, pasos numerados, consejo anti-lesiones y asignación personalizada de músculos (`CustomExerciseMusclePickerDialog` / `CustomExerciseMuscleStore`).
- **Catálogo (`exercises_catalog.json` + `exercises_media/`):** 56 ejercicios con animaciones WebP embebidas (`56/56`), 15 grupos musculares normalizados (`MuscleGroup`: `primaryMuscle` y `secondaryMuscles`) y atribución `Exercise data by RepDB (repdb.co)`.

### 3. Nutrición
- **`NutritionScreen.kt` + `NutritionFragment.java`:** Navegación por fecha (`<`, selector / `Hoy` / `Ayer`, `>`), accesos a **Metas** y **Plan semanal** (`WeeklyMealPlanBottomSheet`), tarjeta protagonista de calorías (`DisplayMetric` `tnum`) y barras de proteína, carbohidratos y grasas, acciones rápidas (**Agregar comida**, **Escanear**, **Nuevo grupo**), chips de filtro por etiqueta y grupos de comida (`MealGroupEntity` / `MealLogEntity`) con CRUD completo.
- **Escáner offline (`FoodScanBottomSheet` + `FoodVision*`):** Análisis local sin internet combinando ML Kit Image Labeling, perfilado de color HSV y `foods_nutrition_db.json` (+350 platillos e ingredientes), umbral estricto de confianza y transparencia del motor activo en UI.

### 4. Análisis, mapa muscular, medidas corporales y editor histórico
- **`AnalyticsScreen.kt` + `AnalyticsFragment.java`:**
  - **Resumen de últimos 7 días (`WeeklyCrossSummaryEngine`):** Motor determinista sin IA que cruza sesiones, volumen, fuerza estimada, peso, cintura, calorías y proteína en cuadrícula de 2 columnas (`tnum`), con hoja de detalle `WeeklySummaryDetailBottomSheet` y accesos rápidos de scroll a músculos y medidas.
  - **Músculos trabajados:** Series efectivas (`MuscleVolumeCalculator`: primario `1.0`, secundario `0.5`, calentamiento `0`), chips de periodo (`7D`, `30D`, `3M`, `Todo`), selector **Mapa / Radar**, `BodyMuscleMapView` (Frente y Espalda) y `RadarChart` de 6 ejes (`MPAndroidChart`) embebidos vía `AndroidView`, botón **Ampliar mapa**, lista completa al 100 % del ancho con badges y barras neón, chips de ejercicios sin clasificar y detalle `MuscleDetailSheet.kt` (`MuscleDetailBottomSheet`).
  - **Progreso de entrenamiento:** Periodos (`Día`, `Semana`, `Mes`, `Año`), **Exportar reporte (PDF/Excel)**, tarjeta vertical **9:16** (`StoryShareCardGenerator`), `BarChart` de volumen por sesión y `LineChart` de peso máximo / 1RM estimado vía `AndroidView`, selector de ejercicio, tabla de series y botón **Eliminar**.
  - **Medidas corporales (`BodyMeasurementEntity`, `BodyMeasurementAnalytics`, `BodyFatCalculator`):** Selector `cm`/`in`, métricas bilaterales (cuello, cintura, pecho, cadera, brazo/antebrazo/muslo/pantorrilla Izq. y Der.), promedio móvil de 7 días para peso, cálculo de % de grasa **U.S. Navy SEAL** ($\log_{10}$) y **Deurenberg**, y `LineChart` vía `AndroidView`.
- **`EditPastSessionSheet.kt` + `EditPastSessionBottomSheet.java` + `PastSessionEditorEngine.java`:** Editor total de sesiones históricas en Compose (nombre, categoría, fecha/hora de inicio, duración `hh:mm:ss` sincronizada con fin vía `NumberPicker`, reordenamiento y edición de ejercicios/series con etiqueta `Efectiva`, borrado por serie con renumeración, notas y recálculo atómico de PRs).

### 5. Cuenta (antes Pro)
- **`ProScreen.kt` + `ProFragment.java` (pestaña `Cuenta` / `Account` con ícono `ic_account`):**
  - **Perfil y sesión (arriba):** Avatar, nombre/correo o *"Sin iniciar sesión"*, badge de plan (**Gratis** / **Pro**), **Sincronizar ahora** y **Salir / Iniciar sesión**.
  - **Plan y suscripción:** Comparativa Gratis vs. Pro, suscripción mensual (`gymcore_pro_monthly`), anual (`gymcore_pro_yearly`) y **Restaurar compras** vía Google Play Billing.
  - **Respaldo y datos:** Guardar/restaurar copia local (`BackupManager`), descargar reporte completo en **Excel `.xlsx`** o **PDF con selector Modo claro / Modo oscuro neón** (`ReportExportManager`), e importar enlaces compartidos (`ShareLinkCodec`).
  - **Preferencias y privacidad:** Selector de **Tema (`Sistema` / `Oscuro` / `Claro`)**, selector de **Idioma (`ES` / `EN`)**, **Política de privacidad** detallada (`es`/`en`) y **Eliminar cuenta** (borrado completo de las 6 subcolecciones en Firestore vía `FirebaseSyncManager.deleteAllUserCloudData(...)`, `FirebaseUser.delete()` con manejo de reautenticación y limpieza opcional de datos locales).

### 6. Notificaciones en vivo (HyperIsland / Now Bar / Fluid Cloud / Live Updates)
- **`ActiveSessionNotificationHelper.java` + `RestTimerService.java`:**
  - `ForegroundService` unificado (`foregroundServiceType="specialUse"`) con dos notificaciones independientes:
    1. **Rutina activa (`NOTIFICATION_ID_WORKOUT = 4100`):** canal silencioso `active_workout_live_updates`, cronómetro ascendente nativo (`setUsesChronometer(true)`, `CATEGORY_STOPWATCH`), acento `#00B4FF`, acciones **Pausar / Reanudar** y **Abrir**.
    2. **Temporizador de descanso (`NOTIFICATION_ID_REST_TIMER = 4101`):** cuenta regresiva nativa (`setChronometerCountDown(true)`, `CATEGORY_ALARM`), acento `#FF7A00`, acciones **Pausar / Reanudar**, **+15 s** y **Saltar**, y canal de alarma de alta prioridad con sonido/vibración personalizables al finalizar.
  - Promoción segura a **Android Live Updates (API 36+)** (`POST_PROMOTED_NOTIFICATIONS`, `android.requestPromotedOngoing`, `setRequestPromotedOngoing(true)` y `setShortCriticalText`) compatible desde `minSdk 24`, con punto de extensión documentado para `miui.focus.param` (Xiaomi HyperIsland).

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
│   │   ├── nutrition/           # NutritionScreen.kt
│   │   ├── pro/                 # ProScreen.kt (pestaña Cuenta)
│   │   ├── theme/               # Color.kt, Shape.kt, Type.kt, GymCoreTheme.kt
│   │   ├── view/                # BodyMuscleMapView, ExerciseVectorMotionView
│   │   └── workout/             # WorkoutHomeScreen.kt, ExploreRoutinesScreen.kt, ActiveWorkoutScreen.kt,
│   │                            # ExerciseGuideSheet.kt, ActiveWorkoutDraftStore, LiveRoutineEditorDialog
│   ├── util/                    # BackupManager, BodyFatCalculator, MuscleVolumeCalculator,
│   │                            # PastSessionEditorEngine, WeeklyCrossSummaryEngine, PrCalculator, FoodVision*
│   └── utils/                   # ThemePreferences, BottomNavigationHelper, LocaleHelper, UnitConverter, UiHelper
└── res/
    ├── drawable/                # Íconos vectoriales (ic_account, ic_timer, ic_edit, ic_nav_*, etc.)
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
4. **Propiedad de datos y privacidad:** La sincronización en la nube es opcional; cada usuario puede exportar respaldos completos en JSON/PDF/Excel y eliminar permanentemente tanto su cuenta de Firebase como sus documentos en Firestore desde **Cuenta → Preferencias y privacidad → Eliminar cuenta**.
