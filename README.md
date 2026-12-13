# Gym Core (`com.gymcore.app`)

**Versión actual:** `2.16` (`versionCode: 18`)  
**Plataforma:** Android Nativo (Java 11 · `minSdk 24` · `compileSdk 37` · `targetSdk 37`)  
**Arquitectura:** Offline-First · MVVM · Room (`gym_core.db`, esquema `v10`) · Material Components  

---

## 1. Resumen General

**Gym Core** es una aplicación Android nativa con enfoque **Offline-First** para el registro integral de entrenamiento de fuerza, hipertrofia y nutrición diaria. Toda la operación esencial —rutinas, sesiones activas, temporizador de descanso, récords personales (PRs), guía técnica biomecánica 1-a-1, escáner dual de comida on-device sin internet ni claves de API, planificador semanal, analíticas históricas y exportación ejecutiva— se ejecuta de forma local sobre SQLite/Room (`gym_core.db`), complementada con copias de seguridad locales y sincronización incremental opcional en la nube mediante Firebase Auth y Cloud Firestore.

---

## 2. Módulos y Funcionalidades Completas

### Entrenar (`WorkoutFragment`, `WorkoutActivity`, `WorkoutExerciseListController`, `ExploreRoutinesActivity`)
- **Gestión CRUD de rutinas con categorías y fecha/hora:** Crear, editar, renombrar y eliminar rutinas con clasificación (`RoutineCategory`: *Fuerza*, *Hipertrofia*, *Push/Pull/Legs*, *Full Body*, *Cardio*, *Casa*), chips de filtro y fecha/hora editable (`dd MMM yyyy · HH:mm` mediante `DateTimeFormatHelper`).
- **Catálogo de rutinas precargadas (`ExploreRoutinesActivity`):** Explora **11 rutinas** organizadas en **5 categorías** (`assets/preset_routines.json`) y clónalas con un toque a tu biblioteca local.
- **Sesiones activas, libres y arquitectura modular (`WorkoutActivity`, `WorkoutExerciseListController`, `WorkoutSessionMetadataDialog`):** Entrenamientos guiados por rutina o sesiones libres, edición de metadatos de sesión (nombre, categoría y fecha/hora), bloques de ejercicios con drag & drop, filas de series y restauración completa al rotar pantalla (`onSaveInstanceState`).
- **Cronómetro inmune a suspensión profunda:** Basado en `SystemClock.elapsedRealtime()` (`WorkoutTimerController`), preservando precisión exacta ante reposo del dispositivo o cambios de reloj del sistema.
- **Temporizador de descanso en segundo plano (`RestTimerService`):** Servicio en primer plano con notificación persistente y alarma sonora/vibración personalizable.
- **Tipos de serie, PRs y comparativa:** Soporte para series `NORMAL`, `WARMUP`, `FAILURE` y `DROPSET`; detección automática de récords personales (`PrCalculator` con celebración Lottie y háptica); comparativa de rendimiento anterior (`ANT.`).
- **Calculadora de discos y unidades globales:** `PlateCalculator` para calcular la carga de discos por lado en barra y selector global `KG` / `LB`.

### Guía Técnica y Motor Gráfico Biomecánico (`ExerciseGuideBottomSheet`, `ExerciseVectorMotionView`, `ExerciseBiomechanicsRenderer`)
- **Catálogo bilingüe offline (`assets/exercises_catalog.json`, `v4`):** **56 ejercicios fundamentales** (pecho, hombro, espalda, bíceps, tríceps, cuádriceps, femoral, glúteo, pantorrilla y abdomen) con búsqueda tolerante a acentos y alias (`ExerciseCatalogMatcher`), pasos numerados de ejecución y consejos anti-lesiones.
- **Motor vectorial biomecánico 1-a-1 a 60 fps (`230dp`):** **56 escenas dedicadas (`MovementType`, biyección exacta 1-a-1 con el catálogo)** que diferencian visualmente **mancuernas, barra olímpica, poleas, máquinas y peso corporal** (ej. `DUMBBELL_OVERHEAD_PRESS` vs `BARBELL_OVERHEAD_PRESS`, `DUMBBELL_INCLINE_PRESS` vs `BARBELL_INCLINE_PRESS`, `FLOOR_PRESS`, `MACHINE_CHEST_PRESS`, `PEC_DECK_FLY`, `CABLE_LATERAL_RAISE`, `PENDLAY_ROW`, `DUMBBELL_BENT_ROW`, `INCLINE_DUMBBELL_CURL`, `FRONT_SQUAT` vs `GOBLET_SQUAT`, `SUMO_DEADLIFT`, `DUMBBELL_ROMANIAN_DEADLIFT` y `GLUTE_BRIDGE`).
- **Cinemática articulada verificada:** Extremidades resueltas mediante cinemática inversa analítica de 2 huesos (`solveTwoBoneIK`) con direcciones de flexión anatómicas validadas en pruebas unitarias, junto con trazadores dedicados de bancos, racks, torres de polea, máquinas, barras olímpicas y mancuernas.
- **Marcadores anatómicos y leyenda integrada:** Resaltado pulsante del músculo activo en verde esmeralda (`#10B981` claro / `#34D399` oscuro) sincronizado con la fase concéntrica, trayectoria punteada con flechas direccionales animadas (`#2563EB` claro / `#38BDF8` oscuro), punto focal articular y leyenda bilingüe integrada (`● Músculo activo` / `➔ Dirección del movimiento`).

### Nutrición, Escáner Dual On-Device y Planificador Semanal (`NutritionFragment`, `FoodVisionRouter`, `GeminiNanoEngine`, `LabelingEngine`, `FoodScanBottomSheet`, `WeeklyMealPlanBottomSheet`)
- **Grupos de comidas personalizables con sincronización en la nube (`MealGroupEntity`, `MealGroupDao`):** Grupos precargados (*Desayuno*, *Comida*, *Cena*, *Snack*) más creación (`+ Nuevo grupo`), edición/renombrado y eliminación segura de grupos propios, sincronizados también en Firestore.
- **Registro con fecha/hora editable y etiquetas (`MealLogEntity`, `MealTag`):** Fecha y hora exactas editables (`DatePickerDialog` y `TimePickerDialog`) y etiquetas opcionales (*Alta en proteína*, *Pre-entreno*, *Post-entreno*, *Ligera*, *Libre*) con filtro horizontal sin recortes.
- **Gráfico anillo vectorial (`MacroRingView`):** Visualización animada de calorías, proteína, carbohidratos y grasas con metas diarias configurables.
- **Arquitectura híbrida de visión local sin internet ni claves de API (`FoodVisionEngine`, `FoodVisionRouter`, `FoodPhotoAnalyzer`):**
  - **`GeminiNanoEngine` (API 26+, AICore):** Integrado mediante **ML Kit GenAI Prompt API** (`com.google.mlkit:genai-prompt:1.0.0`, `GenerativeModelFutures`) y aislado bajo `@RequiresApi(26)` mediante `FoodVisionEngineFactory` para conservar `minSdk 24`. Solicita JSON compacto de hasta **4 alimentos por foto** dentro de `maxOutputTokens = 256` sin inventar calorías ni macros, con timeout de `9 s`, validación estricta (`FoodVisionJsonValidator`), 1 reintento ante JSON inválido, bloqueo de concurrencia, cancelación en ciclo de vida, liberación segura del `Bitmap` al cierre de toda la cadena y soporte de consentimiento/progreso cuando el estado es `DOWNLOADABLE`. Incluye diálogo de diagnóstico exclusivo de compilaciones debug (`BuildConfig.DEBUG` → `GeminiNanoDiagnosticDialog`, `GeminiNanoDiagnosticProbe`).
  - **`LabelingEngine` (respaldo automático API 24+):** Usa **ML Kit Image Labeling** (`17.0.9`) combinado con perfilado de color **HSV** (`FoodColorProfile`) sobre los píxeles centrales y una puerta estricta de confianza (`≥ 0.55f`). Entra automáticamente ante `UNAVAILABLE`, `DOWNLOADABLE`, `DOWNLOADING`, timeout, cuota agotada, `BUSY`, segundo plano o JSON inválido tras reintento.
  - **Emparejamiento nutricional y UX transparente (`FoodCatalogResolver`, `OfflineFoodMatcher`, `FoodScanBottomSheet`):** Resuelve cada alimento contra **390 platillos e ingredientes bilingües** (`assets/foods_nutrition_db.json`) exigiendo puntuación mínima de similitud y escalando macros exclusivamente por `estimatedGrams / servingGrams`. Muestra siempre qué motor generó el análisis (`Motor: Gemini Nano (IA local)` vs `Motor: Visión estándar (Offline)`), aviso de cantidades estimadas, tarjetas con gramos editables por platillo y totales en vivo, alternativas del catálogo, estado *"Sin coincidencia en catálogo"* con búsqueda dirigida y estado de incertidumbre (*"No estoy seguro — Búscalo tú mismo"*) con macros en `0`. Nada se guarda sin confirmación explícita.
- **Planificador Semanal de Comidas (`WeeklyMealPlanBottomSheet`, `WeeklyMealPlanCatalog`, `WeeklyMealPlanStore`):** Planes prearmados (*Déficit / Definición*, *Mantenimiento*, *Volumen Limpio*) o plantillas guardadas del usuario aplicables con un toque a cualquier fecha.

### Análisis (`AnalyticsFragment`)
- **Gráficas históricas interactivas con `MPAndroidChart`:** `LineChart` y `BarChart` para volumen, sesiones, progresión y calorías.
- **Filtros por periodo:** `DAY`, `WEEK`, `MONTH` y `YEAR`.
- **Historial de PRs y gestión directa:** Consulta de récords históricos con edición y borrado directo.

### Compartir por Enlace y Exportación Ejecutiva (`ShareLinkCodec`, `SharePreviewBottomSheet`, `ReportExportManager`)
- **Enlaces interactivos compartibles:** Codificación y decodificación compacta (`https://gymcore.app/s?d=...` y `gymcore://share?d=...`) con vista previa e importación directa en `SharePreviewBottomSheet`.
- **Exportación nativa sin conexión:** Generación de reportes ejecutivos en PDF vectorial y libros Excel multipestaña (`.xlsx`) mediante `ReportExportManager`.

### Pro, Copias de Seguridad y Nube (`ProFragment`, `BillingManager`, `BackupManager`, `FirebaseSyncManager`)
- **Modelo Freemium (`BillingManager`, `EntitlementsManager`):** Suscripciones gestionadas con Google Play Billing (`7.1.1`).
- **Copias de seguridad locales en lenguaje cotidiano (`ProFragment`, `BackupManager` esquema `v3`):** *Guardar copia de seguridad*, *Restaurar copia de seguridad* (rutinas, sesiones, series, comidas y grupos de comidas; retrocompatible con `v1` y `v2`) y *Descargar reporte en Excel / PDF*.
- **Sincronización incremental autoritativa en Cloud Firestore (`FirebaseSyncManager`, `MealGroupFirestoreMapper`):**
  - Colecciones aisladas por usuario: `users/{userId}/routines`, `sessions`, `set_logs`, `meals` y `meal_groups`.
  - Cada documento persiste tanto `updatedAt` (resolución de conflictos *Last-Write-Wins*: `remote.updatedAt > local.updatedAt`) como `serverUpdatedAt: FieldValue.serverTimestamp()`, utilizando la marca autoritativa del servidor como cursor incremental independiente del reloj local de cada dispositivo.

### Identidad Visual y Multi-idioma
- **Soporte bilingüe en tiempo real (`LocaleHelper`):** Español e Inglés con **468 claves sincronizadas** en `values/strings.xml`, `values-es/strings.xml` y `values-en/strings.xml` (Tipo oración, `textAllCaps="false"`).
- **Temas adaptativos Claro / Oscuro**, cabeceras centradas al ancho completo, navegación `ViewPager2` + `BottomNavigationView` con acentos semánticos por pestaña y retroalimentación háptica global (`HapticFeedbackHelper`).

---

## 3. Stack Tecnológico y Estructura del Proyecto

### Stack Principal
| Capa | Tecnología / Librería |
| :--- | :--- |
| Lenguaje y Build | Java 11 · Android SDK (`minSdk 24` · `compileSdk 37` · `targetSdk 37`) · Gradle `9.6.0` · AGP `9.4.1` |
| Persistencia Local | Room `2.6.1` (`gym_core.db`, versión `10`, 5 tablas/DAOs) |
| Arquitectura | MVVM (`ViewModel`, `LiveData`, repositorio local + nube) |
| Nube y Pagos | Firebase BoM `35.3.0` (Auth + Cloud Firestore) · Google Services `4.6.0` · Google Play Billing `7.1.1` |
| IA y Visión On-Device | ML Kit GenAI Prompt API (`1.0.0`, Guava `33.3.1-android`, API 26+) · ML Kit Image Labeling (`17.0.9`) · Perfilado HSV nativo |
| UI, Gráficas y Animación | Material Components · `ViewPager2` · `MPAndroidChart` (`v3.1.0`) · Lottie (`6.4.0`) · Glide (`4.16.0`) · Canvas Hardware 60 fps |
| Pruebas Unitarias | JUnit `4.13.2` · `org.json:20240303` · `sqlite-jdbc:3.46.1.3` (validación real de migraciones SQLite) |

### Árbol de Paquetes y Recursos
```text
app/src/main/
├── assets/
│   ├── animations/                  # 12 animaciones Lottie (PR, escáner, patrones y estados vacíos)
│   ├── exercises_catalog.json       # v4: 56 ejercicios bilingües con 56 motionTypes 1-a-1
│   ├── foods_nutrition_db.json      # 390 alimentos/platillos bilingües con colorProfile HSV
│   └── preset_routines.json         # 11 rutinas precargadas en 5 categorías
├── java/com/gymcore/app/
│   ├── MainActivity.java
│   ├── WorkoutActivity.java         # Sesión activa (633 líneas, delega listas y diálogos)
│   ├── ExploreRoutinesActivity.java
│   ├── billing/ (BillingManager, EntitlementsManager)
│   ├── data/
│   │   ├── local/
│   │   │   ├── AppDatabase.java     # Room v10 (5 entidades, 5 DAOs)
│   │   │   ├── Migrations.java      # MIGRATION_3_4 .. MIGRATION_9_10 (solo aditivas)
│   │   │   ├── RoutineEntity / RoutineDao / RoutineCategory
│   │   │   ├── WorkoutSessionEntity / WorkoutSessionDao
│   │   │   ├── SetLogEntity / SetLogDao / SetType
│   │   │   ├── MealLogEntity / MealLogDao / MealTag / MealType
│   │   │   └── MealGroupEntity / MealGroupDao
│   │   └── repository/ (GymRepository, FirebaseSyncManager, MealGroupFirestoreMapper)
│   ├── export/ (ReportExportManager)
│   ├── models/ (ExerciseGuide, PresetRoutine, Routine, SetLog, AnalyticsData, ...)
│   ├── nutrition/
│   │   ├── FoodVisionEngine.java / FoodVisionRouter.java / FoodVisionEngineFactory.java
│   │   ├── GeminiNanoEngine.java (@RequiresApi 26) / LabelingEngine.java (API 24+)
│   │   ├── FoodVisionJsonValidator.java / FoodCatalogResolver.java
│   │   ├── FoodPhotoAnalyzer.java / OfflineFoodMatcher.java / FoodAnalysisResult.java
│   │   ├── FoodCatalogItem.java / FoodCategory.java / FoodColorProfile.java
│   │   ├── GeminiNanoDiagnosticProbe.java (solo BuildConfig.DEBUG)
│   │   └── WeeklyMealPlanCatalog.java / WeeklyMealPlanStore.java
│   ├── service/ (RestTimerService)
│   ├── share/ (ShareLinkCodec)
│   ├── ui/
│   │   ├── workout/ (WorkoutExerciseListController, WorkoutSessionMetadataDialog)
│   │   ├── view/ (ExerciseVectorMotionView, ExerciseBiomechanicsRenderer, MacroRingView)
│   │   └── WorkoutFragment, NutritionFragment, AnalyticsFragment, ProFragment,
│   │       ExerciseGuideBottomSheet, FoodScanBottomSheet, WeeklyMealPlanBottomSheet,
│   │       ShareActionBottomSheet, SharePreviewBottomSheet, GeminiNanoDiagnosticDialog,
│   │       WorkoutTimerController, WorkoutDialogsHelper, MainPagerAdapter
│   ├── util/ (BackupManager, DateTimeFormatHelper, ExerciseCatalogMatcher, NutritionCalculator, PlateCalculator, PrCalculator, PresetRoutineLoader)
│   └── utils/ (BottomNavigationHelper, HapticFeedbackHelper, LocaleHelper, UiHelper, UnitConverter)
└── res/
    ├── values/strings.xml           # 468 claves sincronizadas
    ├── values-es/strings.xml        # 468 claves sincronizadas
    └── values-en/strings.xml        # 468 claves sincronizadas
```

---

## 4. Compilación, Pruebas e Instalación

### Compilar, ejecutar pruebas unitarias y generar APK Release firmado
```powershell
.\gradlew.bat testDebugUnitTest assembleRelease --no-daemon
```

El proyecto ejecuta **17 suites de pruebas unitarias (67 pruebas)** con 0 fallos:
- **`RoomMigrationTest`:** Valida sobre SQLite real (`sqlite-jdbc`) la cadena completa de migraciones de `gym_core.db` desde `v3` hasta `v10`, asegurando cero `DROP TABLE` y preservación intacta de registros y columnas.
- **`ExerciseCatalogMatcherTest`:** Verifica unicidad 1-a-1 de los 56 ejercicios y sus 56 `MovementType`, coherencia de equipo en `exercises_catalog.json` y `preset_routines.json` (ES/EN) e invariantes anatómicos de `solveTwoBoneIK`.
- **`FoodVisionRouterTest`, `FoodPhotoAnalyzerParserTest` y `OfflineFoodMatcherTest`:** Validan el enrutamiento dual (`GeminiNanoEngine` + respaldo `LabelingEngine`), validación estricta de JSON compacto para hasta 4 platillos dentro de 256 tokens, reintento único, escalado de macros, sin coincidencia, incertidumbre (`isUncertain`), concurrencia/cancelación y perfilado HSV.
- **`MealGroupSyncTest`:** Valida la serialización/deserialización de `MealGroupEntity` para Firestore y la monotonicidad del cursor `serverUpdatedAt`.
- Resto de suites: `WeeklyMealPlanTest`, `BackupManagerTest`, `ReportExportManagerTest`, `ShareLinkCodecTest`, `WorkoutTimerControllerTest`, `PrCalculatorTest`, `PlateCalculatorTest`, `NutritionCalculatorTest`, `PresetRoutineLoaderTest`, `EntitlementsManagerTest`, `ExampleUnitTest`.

### Despliegue de reglas de Firestore
```powershell
firebase deploy --only firestore:rules
```
Las reglas en `firestore.rules` protegen las 5 colecciones (`routines`, `sessions`, `set_logs`, `meals`, `meal_groups`) bajo `users/{userId}` restringiendo lectura y escritura exclusivamente al propietario autenticado (`request.auth != null && request.auth.uid == userId`).

### Instalación por ADB conservando datos del usuario
```powershell
adb install -r app\build\outputs\apk\release\app-release.apk
```
El flag `-r` actualiza la aplicación preservando íntegramente `gym_core.db` y las preferencias locales.

---

## 5. Reglas de Persistencia y Seguridad

1. **`applicationId` fijo:** Mantener siempre `com.gymcore.app` para actualizar sobre instalaciones existentes sin pérdida de datos.
2. **Firma Release desde `local.properties`:** La llave (`gymcore-key.jks`), alias y credenciales se cargan exclusivamente desde `local.properties` y nunca se versionan.
3. **Migraciones Room estrictamente aditivas:** Toda evolución de esquema en `Migrations.java` utiliza únicamente `ALTER TABLE ... ADD COLUMN` o `CREATE TABLE IF NOT EXISTS`. Queda prohibido `DROP TABLE` o `fallbackToDestructiveMigration()` en producción.
4. **Aislamiento de datos en la nube:** Ningún usuario puede acceder a documentos fuera de su propio espacio `users/{userId}` en Cloud Firestore.
5. **Compatibilidad `minSdk 24` garantizada:** Las clases de ML Kit GenAI Prompt API (`@RequiresApi(26)`) se mantienen aisladas detrás de comprobaciones de `Build.VERSION.SDK_INT` y captura explícita de `Exception` y `LinkageError`.
