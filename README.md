# Gym Core (`com.gymcore.app`)

**Versión actual:** `2.14` (`versionCode: 16`)  
**Plataforma:** Android Nativo (Java 11 · `minSdk 24` · `compileSdk 37` · `targetSdk 37`)  
**Arquitectura:** Offline-First · MVVM · Room (`gym_core.db`, esquema `v10`) · Material Components  

---

## 1. Resumen General

**Gym Core** es una aplicación Android nativa diseñada con enfoque **Offline-First** para el registro completo de entrenamiento de fuerza, hipertrofia y nutrición diaria. Toda la operación principal —rutinas, sesiones activas, temporizador de descanso, récords personales (PRs), guía técnica biomecánica 1-a-1, escáner nutricional por foto, planificador semanal, analíticas históricas y exportación ejecutiva— funciona al 100 % sin conexión sobre SQLite/Room (`gym_core.db`), con copias de seguridad locales y sincronización incremental opcional en la nube mediante Firebase Auth y Cloud Firestore.

---

## 2. Módulos y Funcionalidades Completas

### Entrenar (`WorkoutFragment`, `WorkoutActivity`, `WorkoutExerciseListController`, `ExploreRoutinesActivity`)
- **Gestión CRUD de rutinas con categorías y fecha/hora:** Crear, editar, renombrar y eliminar rutinas con clasificación (`RoutineCategory`: *Fuerza*, *Hipertrofia*, *Push/Pull/Legs*, *Full Body*, *Cardio*, *Casa*), chips de filtro y fecha/hora editable (`dd MMM yyyy · HH:mm` mediante `DateTimeFormatHelper`).
- **Catálogo de rutinas precargadas (`ExploreRoutinesActivity`):** Explora 11 rutinas estructuradas en `assets/preset_routines.json` y clónalas con un toque a tu biblioteca local.
- **Sesiones activas, libres y arquitectura modular (`WorkoutActivity`, `WorkoutExerciseListController`, `WorkoutSessionMetadataDialog`):** Soporta entrenamientos guiados por rutina o sesiones libres, edición de metadatos de sesión (nombre, categoría y fecha/hora), bloques de ejercicios con drag & drop, filas de series y restauración completa al rotar pantalla (`onSaveInstanceState`).
- **Cronómetro inmune a suspensión profunda:** Basado en `SystemClock.elapsedRealtime()` (`WorkoutTimerController`), manteniendo precisión exacta ante reposo del dispositivo o cambios de reloj.
- **Temporizador de descanso en segundo plano (`RestTimerService`):** Servicio en primer plano con notificación persistente y alarma sonora/vibración personalizable.
- **Tipos de serie, PRs y comparativa:** Soporte para series `NORMAL`, `WARMUP`, `FAILURE` y `DROPSET`; detección automática de récords personales (`PrCalculator` con celebración Lottie y háptica); columna de rendimiento anterior (`ANT.`).
- **Calculadora de discos y unidades globales:** `PlateCalculator` para calcular discos por lado en barra y selector global `KG` / `LB`.

### Guía Técnica y Motor Gráfico Biomecánico (`ExerciseGuideBottomSheet`, `ExerciseVectorMotionView`, `ExerciseBiomechanicsRenderer`)
- **Catálogo bilingüe offline (`assets/exercises_catalog.json`):** **54 ejercicios fundamentales** (pecho, hombro, espalda, bíceps, tríceps, cuádriceps, femoral, glúteo, pantorrilla y abdomen) con búsqueda tolerante a acentos y variantes (`ExerciseCatalogMatcher`), pasos numerados de ejecución y consejos anti-lesiones.
- **Motor vectorial biomecánico 1-a-1 a 60 fps (`230dp`):** **40 motores biomecánicos dedicados (`motionType`)** con aparatos dibujados con nitidez (`drawFlatBench`, `drawInclineBench`, `drawPreacherBench`, `drawHighPulleyRig`, `drawLowPulleyRig`, `drawDualCableCrossoverRig`, `drawOlympicBarbell`, `drawDumbbells`, `drawSquatRack`, `drawLegPressMachine`, `drawLegExtensionCurlMachine`, `drawPullUpBar`, `drawParallelBars`, `drawFloorMat`, `drawCalfBlock`) y extremidades articuladas mediante cinemática inversa de 2 huesos (`solveTwoBoneIK`).
- **Marcadores anatómicos y leyenda integrada:** Silueta muscular pulsante en verde esmeralda (`#10B981` claro / `#34D399` oscuro) sincronizada con la fase concéntrica, trayectoria punteada con flechas direccionales animadas (`#2563EB` claro / `#38BDF8` oscuro), punto focal en la articulación protagonista y leyenda bilingüe integrada (`● Músculo activo` / `➔ Dirección del movimiento`).

### Nutrición, Escáner por Foto y Planificador Semanal (`NutritionFragment`, `FoodPhotoAnalyzer`, `FoodScanBottomSheet`, `WeeklyMealPlanBottomSheet`)
- **Grupos de comidas personalizables con sincronización en la nube (`MealGroupEntity`, `MealGroupDao`):** Grupos precargados (*Desayuno*, *Comida*, *Cena*, *Snack*) más creación (`+ Nuevo grupo`), edición/renombrado y eliminación segura de grupos propios, sincronizados también en Firestore.
- **Registro con fecha/hora editable y etiquetas (`MealLogEntity`, `MealTag`):** Fecha y hora exactas editables (`DatePickerDialog` y `TimePickerDialog`) y etiquetas opcionales (*Alta en proteína*, *Pre-entreno*, *Post-entreno*, *Ligera*, *Libre*) con filtro rápido.
- **Gráfico anillo vectorial (`MacroRingView`):** Visualización animada de calorías, proteína, carbohidratos y grasas con metas diarias editables.
- **Escáner por foto on-device sin internet ni configuración (`FoodPhotoAnalyzer`, `OfflineFoodMatcher`, `FoodScanBottomSheet`):**
  - Combina **ML Kit Image Labeling** con perfilado de color **HSV** (`FoodColorProfile`) sobre los píxeles centrales del `Bitmap` y una base bilingüe de **390 platillos e ingredientes** (`assets/foods_nutrition_db.json`).
  - **Umbral estricto de confianza e incertidumbre (`isUncertain`):** Exige evidencia alimentaria `≥ 0.55f` más puntuación de etiquetas y combinada sobre umbral; ante fotos ambiguas o que no son comida, evita inventar macros, muestra un banner amigable y enfoca automáticamente el buscador local instantáneo.
  - Incluye selección rápida de los 5 mejores candidatos en chips y deslizador de porción (`0.5x`–`3.0x`).
- **Planificador Semanal de Comidas (`WeeklyMealPlanBottomSheet`, `WeeklyMealPlanCatalog`, `WeeklyMealPlanStore`):** Planes prearmados (*Déficit / Definición*, *Mantenimiento*, *Volumen Limpio*) o plantillas propias aplicables con un toque a cualquier fecha del calendario.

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
  - Cada documento sube tanto `updatedAt` (resolución de conflictos *Last-Write-Wins*: `remote.updatedAt > local.updatedAt`) como `serverUpdatedAt: FieldValue.serverTimestamp()`, usando el `Timestamp` autoritativo del servidor como cursor incremental independiente del reloj local de cada teléfono.

### Identidad Visual y Multi-idioma
- **Soporte bilingüe en tiempo real (`LocaleHelper`):** Español e Inglés con **436 cadenas sincronizadas** en `values/strings.xml`, `values-es/strings.xml` y `values-en/strings.xml` (Tipo oración, `textAllCaps="false"`).
- **Temas adaptativos Claro / Oscuro**, cabeceras centradas al ancho completo, navegación `ViewPager2` + `BottomNavigationView` con acentos semánticos por pestaña y retroalimentación háptica global (`HapticFeedbackHelper`).

---

## 3. Stack Tecnológico y Estructura del Proyecto

### Stack Principal
| Capa | Tecnología / Librería |
| :--- | :--- |
| Lenguaje y Build | Java 11 · Gradle `9.6.0` · Android Gradle Plugin `9.4.1` |
| Persistencia Local | Room `2.6.1` (`gym_core.db`, versión `10`, 5 tablas/DAOs) |
| Arquitectura | MVVM (`ViewModel`, `LiveData`, repositorio local + nube) |
| Nube y Pagos | Firebase BoM `35.3.0` (Auth + Cloud Firestore) · Google Services `4.6.0` · Google Play Billing `7.1.1` |
| Visión / ML On-Device | ML Kit Image Labeling `17.0.9` + perfilador HSV nativo |
| UI, Gráficas y Animación | Material Components · `ViewPager2` · `MPAndroidChart` · Lottie · Glide · Canvas Hardware 60 fps |
| Pruebas Unitarias | JUnit · `sqlite-jdbc:3.46.1.3` (validación real de migraciones SQLite) |

### Árbol de Paquetes y Recursos
```text
app/src/main/
├── assets/
│   ├── animations/                  # Recursos Lottie (PR, escáner, estados vacíos)
│   ├── exercises_catalog.json       # 54 ejercicios bilingües con 40 motionTypes dedicados
│   ├── foods_nutrition_db.json      # 390 alimentos/platillos bilingües con colorProfile HSV
│   └── preset_routines.json         # 11 rutinas precargadas clonables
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
│   ├── nutrition/ (FoodPhotoAnalyzer, OfflineFoodMatcher, FoodAnalysisResult, FoodColorProfile, WeeklyMealPlanCatalog, WeeklyMealPlanStore)
│   ├── service/ (RestTimerService)
│   ├── share/ (ShareLinkCodec)
│   ├── ui/
│   │   ├── workout/ (WorkoutExerciseListController, WorkoutSessionMetadataDialog)
│   │   ├── view/ (ExerciseVectorMotionView, ExerciseBiomechanicsRenderer, MacroRingView)
│   │   └── WorkoutFragment, NutritionFragment, AnalyticsFragment, ProFragment,
│   │       ExerciseGuideBottomSheet, FoodScanBottomSheet, WeeklyMealPlanBottomSheet,
│   │       SharePreviewBottomSheet, WorkoutTimerController, WorkoutDialogsHelper
│   ├── util/ (BackupManager, DateTimeFormatHelper, ExerciseCatalogMatcher, NutritionCalculator, PlateCalculator, PrCalculator, PresetRoutineLoader)
│   └── utils/ (BottomNavigationHelper, HapticFeedbackHelper, LocaleHelper, UiHelper, UnitConverter)
└── res/
    ├── values/strings.xml           # 436 claves sincronizadas
    ├── values-es/strings.xml        # 436 claves sincronizadas
    └── values-en/strings.xml        # 436 claves sincronizadas
```

---

## 4. Compilación, Pruebas e Instalación

### Compilar, ejecutar pruebas unitarias y generar APK Release firmado
```powershell
.\gradlew.bat testDebugUnitTest assembleRelease --no-daemon
```

El proyecto ejecuta **16 suites de pruebas unitarias (58 pruebas)** con 0 fallos:
- **`RoomMigrationTest`:** Valida sobre SQLite real (`sqlite-jdbc`) la cadena completa de migraciones de `gym_core.db` desde `v3` hasta `v10`, asegurando cero `DROP TABLE` y preservación intacta de registros y columnas.
- **`ExerciseCatalogMatcherTest`:** Verifica los 54 ejercicios, los 40 motores biomecánicos dedicados y el 100 % de `preset_routines.json` en español e inglés.
- **`MealGroupSyncTest`:** Valida la serialización/deserialización de `MealGroupEntity` para Firestore y la monotonicidad del cursor `serverUpdatedAt`.
- **`OfflineFoodMatcherTest` y `FoodPhotoAnalyzerParserTest`:** Validan el umbral de incertidumbre (`isUncertain`), el perfilado HSV y el escalado de porciones.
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
