# Guía Técnica de IA On-Device en Gym Core

**Gym Core** (`com.gymcore.app`, `v2.39` / `versionCode 39`) integra una arquitectura híbrida de **inteligencia artificial 100 % local (on-device)** para el análisis nutricional de fotografías y texto libre. Este documento describe el diseño, las decisiones de ingeniería, las garantías de exactitud y la operación reproducible del módulo como referencia del proyecto y base técnica para la tesis.

---

## 1. Resumen Ejecutivo y Principios de Diseño

El subsistema de nutrición inteligente está construido sobre cuatro principios invariables:

1. **Offline-First estricto (`minSdk 24` · Android 7.0+):** Tanto la clasificación visual de platillos como la resolución de calorías y macronutrientes funcionan sin conexión a internet, sin claves de API y sin enviar fotografías o registros alimentarios a servidores externos.
2. **100 % Kotlin + Jetpack Compose:** Toda la capa de inferencia, estado, persistencia e interfaz de usuario está implementada en Kotlin `2.3.10` con Jetpack Compose (BOM `2024.12.01`), `GymCoreTheme` (Modo Claro y Oscuro) y cifras tabulares (`tnum`).
3. **Cero alucinaciones nutricionales:** Ningún modelo de visión o lenguaje (LLM) genera, estima ni aporta calorías ni macronutrientes. La **única fuente de verdad nutricional** es la tabla local determinista `nutrition_foods` en **Room (`gym_core.db`, versión 14)**. Todo campo `calories`, `protein`, `carbs` o `fat` emitido por el LLM se descarta explícitamente.
4. **Degradación elegante y separación de motores (texto vs. fotos):** El LLM opcional (**Gemma 3 1B INT8**, `~1.07 GB`) es **únicamente de texto libre** (`QuickTextMealSheet`). El escáner de fotos (`FoodScanSheet`) utiliza su pipeline embebido (`LiteRT 2.5.0` + respaldo `ML Kit` / HSV) y funciona offline sin descargar el archivo del LLM.

---

## 2. Arquitectura General

El flujo de datos separa estrictamente la **percepción/extracción** (modelos locales), la **verdad nutricional** (Room SQLite) y la **confirmación explícita del usuario**:

```mermaid
flowchart TD
    A["Usuario: Foto (FoodScanSheet)"] --> B["FoodVisionRouter"]
    B -->|"1. Primario (embebido 21.15 MB)"| C["FoodVectorClassifierEngine\n(AIY Food V1 · 2,024 clases + HSV 3×3 Coseno)"]
    B -->|"2. Último respaldo"| D["LabelingEngine\n(ML Kit + perfil HSV)"]
    C -->|"Top-5 mapeados a Room"| E["FoodCatalogResolver"]
    D -->|"Etiquetas visuales"| E

    F["Usuario: Texto libre (QuickTextMealSheet)"] --> G["OnDeviceLlmEngine\n(Gemma 3 1B · MediaPipe .task / LiteRT-LM)"]
    G -->|"JSON estricto: term, qty, unit"| H["GemmaTextMealParser\n(Descarta macros inventados)"]
    H --> E

    E --> I[("Room v14\nnutrition_foods (390 alimentos)")]
    I --> J["Confirmación explícita\n(Platillo + porción 0.7x/1.0x/1.4x o gramos)"]
    J --> K[("Room v14\nmeal_logs + markUsedAt")]
```

**Puntos clave de desacoplamiento:**
- `FoodScanViewModel` y `QuickTextMealBottomSheet` jamás escriben directamente en `meal_logs` sin intervención del usuario.
- `FoodScanMacroCalculator` calcula calorías y macros únicamente a partir de `servingGrams` y la fila real de `nutrition_foods`.
- Si un platillo no alcanza el umbral mínimo o no existe en el catálogo, la UI muestra **0 kcal / 0 g** y exige selección manual antes de habilitar **Confirmar y guardar**.

---

## 3. Tabla Nutricional Determinista en Room (Migración `13 → 14`)

La migración aditiva `MIGRATION_13_14` en `Migrations.kt` introduce la tabla `nutrition_foods` **sin `DROP TABLE` ni `fallbackToDestructiveMigration()`**:

| Columna | Tipo SQLite | Restricciones | Propósito |
| :--- | :--- | :--- | :--- |
| `foodId` | `TEXT` | `NOT NULL PRIMARY KEY` | Identificador canónico (`tacos_al_pastor`, `molletes`, etc.). |
| `nameEs` / `nameEn` | `TEXT` | `NOT NULL` | Nombres localizados en español e inglés. |
| `normalizedName` | `TEXT` | `NOT NULL` | Nombre sin acentos/puntuación para búsqueda rápida. |
| `category` | `TEXT` | `NOT NULL` | Categoría nutricional (`MEAL`, `PROTEIN`, `CARBS`, etc.). |
| `colorProfile` | `TEXT` | `NOT NULL` | Perfil cromático de apoyo para `LabelingEngine`. |
| `servingGrams` | `INTEGER` | `NOT NULL` | Gramos de referencia por porción estándar. |
| `servingEs` / `servingEn` | `TEXT` | `NOT NULL` | Descripción humana de la porción (`3 tacos`, `1 plato`). |
| `caloriesPerServing` | `REAL` | `NOT NULL` | Calorías exactas por porción de referencia. |
| `proteinPerServing` | `REAL` | `NOT NULL` | Proteína (g) por porción de referencia. |
| `carbsPerServing` | `REAL` | `NOT NULL` | Carbohidratos (g) por porción de referencia. |
| `fatPerServing` | `REAL` | `NOT NULL` | Grasas (g) por porción de referencia. |
| `searchTokens` | `TEXT` | `NOT NULL` | Sinónimos y términos de búsqueda separados por `|`. |
| `isMexicanDish` | `INTEGER` | `NOT NULL DEFAULT 0` | Prioriza platillos mexicanos en búsquedas empatadas. |
| `source` | `TEXT` | `NOT NULL DEFAULT 'SEED_CATALOG'` | Origen (`SEED_CATALOG` o `USER_CUSTOM`). |
| `catalogVersion` | `INTEGER` | `NOT NULL DEFAULT 1` | Control de versión para actualizaciones seguras. |
| `lastUsedAt` | `INTEGER` | `NOT NULL DEFAULT 0` | Marca temporal de último uso para lista de **Recientes**. |

**Índices:**
- `index_nutrition_foods_normalizedName` sobre `(normalizedName)`.
- `index_nutrition_foods_category` sobre `(category)`.
- `index_nutrition_foods_lastUsedAt` sobre `(lastUsedAt)` (en `NutritionFoodEntity`).

**Sembrado asíncrono y preservación de recientes:**
- El catálogo base (`app/src/main/assets/foods_nutrition_db.json`, `version = 2`) contiene **390 alimentos** (incluyendo ~88 entradas mexicanas/latinas).
- El sembrado se ejecuta fuera del hilo principal (`AppDatabase.databaseWriteExecutor`).
- `NutritionFoodDao.seedPreservingRecents(...)` corre dentro de `@Transaction`, lee los `lastUsedAt` existentes antes de actualizar filas del catálogo y los conserva para nunca perder el historial de alimentos recientes del usuario.

---

## 4. Motor Visual Vectorial Embebido (`FoodVectorClassifierEngine` + AIY Food V1)

### Modelo especializado embebido y dependencias sin colisiones (`app/build.gradle`)
Se embebe el clasificador cuantizado **Google AIY Vision Classifier Food V1** directamente en el APK:
- `app/src/main/assets/models/aiy_vision_classifier_food_V1.tflite` (`21,151,551` bytes / `21.15 MB`, `TFL3`, entrada `192×192×3` `UINT8`, **2,024 clases de platillos**).
- `app/src/main/assets/models/aiy_food_V1_labelmap.csv` (`34,210` bytes, `id,name`, índices `0..2023` con `__background__` en `0`).

Se ejecuta sobre **Google AI Edge LiteRT `2.5.0`** (`CompiledModel`, `GPU` con respaldo automático a `CPU`), excluyendo el módulo transitivo `litert` en `litert-gpu` para evitar colisiones de `.so` con `litertlm-android:0.21.0` y `tasks-genai:0.10.25`:

```gradle
implementation("com.google.ai.edge.litert:litert-ynnpack:2.5.0")
implementation("com.google.ai.edge.litert:litert-gpu:2.5.0") {
    exclude group: "com.google.ai.edge.litert", module: "litert"
}
```

### Multi-crop + Vectorización HSV 3×3 y similitud coseno
- **Promedio multi-crop:** evalúa cuadro completo (`0.45`) y recorte central al 78 % (`0.55`) para estabilizar la predicción frente a mesas o cubiertos.
- **Vector visual determinista (60 dimensiones):** histograma espacial HSV de **3×3 zonas** (54 dims) + densidad de bordes/textura (1 dim) + proporciones globales de salsas roja, verde, crema/queso, dorado/tortilla y café/carne (5 dims), comparado por **similitud coseno** contra perfiles de referencia para desempatar variantes mexicanas (p. ej. *Enchiladas rojas* vs *Enchiladas verdes* vs *Enmoladas* vs *Chilaquiles*) y evitar confusiones con platillos incompatibles como *Sushi de salmón*.
- **Umbral estricto de no-comida / baja confianza:** si `__background__ >= 0.42` o `topFoodProb < 0.22`, devuelve estado incierto (`No estoy seguro — búscalo en el catálogo`, `0 kcal`) sin inventar porcentajes ni macros. En UI se muestra el badge **`Visión vectorial local`** / **`Local vector vision`**, y `LabelingEngine` queda solo como último respaldo.

### Contrato mexicano personalizado y script de entrenamiento (`LiteRtMexicanFoodEngine.kt`)
`MexicanFoodLabelsManifest.kt` lee `app/src/main/assets/models/mexican_food_labels.json` (`inputSize = 224`, `inputType = UINT8`, `mean = 127.5`, `std = 127.5`), que mapea **32 platillos mexicanos** por índice de salida directamente a `foodId` reales verificados en `foods_nutrition_db.json`.

Esto permite reentrenar y reemplazar `mexican_food_classifier.tflite` y `mexican_food_labels.json` sin modificar el código Kotlin de inferencia.

### Bandas de confianza (`LiteRtMexicanFoodEngine.kt`)
La inferencia se confina estrictamente a un hilo de fondo dedicado (`Executors.newSingleThreadExecutor()`), intentando `Accelerator.GPU` con respaldo automático a `Accelerator.CPU`:

| Confianza `top1` | Comportamiento en `FoodVisionRouter` | Macros iniciales |
| :--- | :--- | :--- |
| **`>= 0.55`** | Resultado confiable (`LITERT_MEXICAN`), expone Top-3 y preselecciona `top1`. | Valores exactos de Room para `servingGrams`. |
| **`0.30 .. < 0.55`** | Estado **Incierto** (`isUncertain = true`), muestra Top-3 para elección manual. | **`0 kcal / 0 g`** (hasta confirmar platillo). |
| **`< 0.30` o `.tflite` ausente/corrupto** | Respaldo transparente a `LabelingEngine` (ML Kit + HSV). | Según coincidencia o **`0`** si no hay match. |

### Entrenamiento y exportación INT8 reproducible
El script [`scripts/ml/train_mexican_food_classifier.py`](../scripts/ml/train_mexican_food_classifier.py) funciona tanto en Google Colab (GPU) como en Python 3.10+ local con TensorFlow 2.16+. Soporta `mobilenetv3_small` o `EfficientNet-Lite0`, valida que cada carpeta de clase coincida con un `foodId` real de `foods_nutrition_db.json` y exporta el modelo cuantizado INT8 + manifiesto:

```bash
python scripts/ml/train_mexican_food_classifier.py \
  --data-dir ./dataset \
  --arch mobilenetv3_small \
  --epochs 15 \
  --fine-tune-epochs 8 \
  --quantize int8
```

Salidas generadas:
- `app/src/main/assets/models/mexican_food_classifier.tflite`
- `app/src/main/assets/models/mexican_food_labels.json`

---

## 5. Compatibilidad de Hardware, Descarga Wi-Fi e Importación Local (`.litertlm`)

### Matriz de hardware (`DeviceAiCapabilityDetector.kt`)
La evaluación es pura y testeable en JVM (`HardwareSpec` → `DeviceAiCapability`):

| Backend | Arquitectura | RAM total | RAM disponible | Espacio libre | Condición adicional |
| :--- | :--- | ---: | ---: | ---: | :--- |
| **`NPU`** | `arm64-v8a` | ≥ 8.0 GB | ≥ 3.0 GB | ≥ 2.5 GB | Google Tensor G5/G6 (`gs501`/`gs601`/`laguna`/`malibu`) **y** `hasNpuCompiledArtifact == true`. Sin artefacto NPU degrada limpiamente a `GPU`. |
| **`GPU`** | `arm64-v8a` | ≥ 6.0 GB | ≥ 2.2 GB | ≥ 2.0 GB | Recomendado por defecto en equipos compatibles. |
| **`CPU`** | `arm64-v8a` | ≥ 6.0 GB | ≥ 1.8 GB | ≥ 2.0 GB | Respaldo básico cuando la RAM disponible no alcanza para `GPU`. |
| **`UNSUPPORTED`** | No-ARM64 | < 6.0 GB | < 1.8 GB | < 2.0 GB | Muestra motivo claro ES/EN (`UnsupportedReason`). |

### Descarga pública Wi-Fi segura (`OnDeviceModelManager.kt`)
- **Ubicación local y migración automática:** `filesDir/ai_models/gemma3_1b.task`. Si ya existe un archivo previo `filesDir/ai_models/gemma3_1b.litertlm` cuya cabecera binaria es `PK` (`0x50 0x4B`), `migrateLegacyModelFileIfNeeded()` lo renombra automáticamente a `gemma3_1b.task` sin volver a descargar 1.07 GB (MediaPipe `LlmInference` selecciona el parser según la extensión `.task`).
- **Modelo y release público (sin error `HTTP 401`):** `Gemma 3 1B (INT8)` (`Gemma3-1B-IT_multi-prefill-seq_q8_ekv2048.task`, **`1,073,765,694 bytes`** / **`~1.07 GB`**).
  - Release: `https://github.com/VegaNaim/Gym-Core/releases/tag/ai-models-v1`
  - URL directa verificada (`HTTP 200 OK`): `https://github.com/VegaNaim/Gym-Core/releases/download/ai-models-v1/Gemma3-1B-IT_multi-prefill-seq_q8_ekv2048.task`
  - SHA-256 verificado: `e79a6c3fc0fd109f3b2697e7ae0905fcfded68640656d0433ca6276dc8d1b734`
- **Regla estricta Wi-Fi:** verifica `NetworkCapabilities.TRANSPORT_WIFI` + `NET_CAPABILITY_INTERNET` antes de iniciar y cada `256 KB` durante la transferencia; si se pierde Wi-Fi, cancela y elimina el temporal `.tmp`.
- **Escritura atómica, reintentos y SHA-256:** descarga a `gemma3_1b.litertlm.tmp`, ejecuta `output.fd.sync()`, valida checksum SHA-256 (`DEFAULT_GEMMA3_1B_SHA256`) y renombra atómicamente al destino final. Incluye hasta **2 reintentos automáticos** (`1.2 s`) ante fallos transitorios de red en Wi-Fi (sin reintentar `401`/`403`/`404` ni errores de SHA-256).
- **Redirecciones HTTP y mensajes claros:** `DEFAULT_HTTP_OPENER` sigue manualmente hasta **6 redirecciones** (`301`, `302`, `303`, `307`, `308`), soportando saltos HTTP ↔ HTTPS y encabezados `Location` relativos. `formatDownloadErrorMessage(...)` traduce códigos `401`/`403`/`404` a mensajes claros en español e inglés.
- **UI en `Cuenta` (`AiModelSettingsSection.kt` + `ProScreen.kt`):** tipografía unificada en **tipo oración** (`Opcional · 100 % local`, `GPU · recomendado` / `NPU · recomendado` / `CPU · disponible`, `Plan gratis`, `Analítica de día y semana`, `Analítica histórica de mes y año`), 2 minitarjetas simétricas (`RAM disponible` y `Espacio libre` con `formatReadableSize(...)`), botón principal dorado y ocultamiento automático de `Suscripción mensual` / `Suscripción anual` cuando ya tienes **`Pro activo`**.

### Respaldo offline: Importación Local (`.litertlm`)
Si se desea probar sin conexión o con otro archivo compatible en almacenamiento local:
1. Copia previamente el archivo `.litertlm` (o `.task` compatible) en el almacenamiento del teléfono.
2. Abre **Gym Core → Cuenta → Asistente IA local**.
3. Pulsa el botón secundario **`Importar archivo local (.litertlm)`**.
4. Selecciona el archivo mediante el selector del sistema (`ActivityResultContracts.OpenDocument`).
5. `OnDeviceModelManager.importFromUri(...)` copia el archivo de forma atómica (sin requerir Wi-Fi), verifica tamaño `> 0` (y SHA-256 si aplica), lo mueve a `filesDir/ai_models/gemma3_1b.litertlm` y cambia el estado a **`Instalado localmente`**.

---

## 6. LLM Opcional Gemma 3 1B (Motor Dual: MediaPipe Tasks GenAI `0.10.25` + LiteRT-LM `0.21.0`)

Cuando el modelo está listo en disco y el equipo es compatible, **Nutrición** habilita automáticamente la acción **`Registrar por texto (IA)`**:

- **Motor de inferencia dual (`OnDeviceLlmEngine.kt`):**
  - Valida defensivamente el archivo local (`exists`, `isFile`, `canRead`, `length >= 10 MB` y extensión coincidente con *magic bytes*) antes de invocar JNI e inspecciona la cabecera (`detectModelFormat`):
    - **`00 00 00 00 PK` / `PK` → `.task`:** ejecuta `Gemma3-1B-IT_multi-prefill-seq_q8_ekv2048.task` directamente mediante **`com.google.mediapipe:tasks-genai:0.10.25`** (`LlmInference.createFromOptions(...)`, sin `litert_lm_loader.cc`), con respaldo automático `GPU` → `CPU` tanto en inicialización como durante `generateResponse(...)`.
    - **`LITERTLM` → `.litertlm`:** ejecuta paquetes nativos `.litertlm` mediante **`litertlm-android:0.21.0`** (`Backend.NPU` en Tensor G5/G6 con artefacto NPU, o `Backend.GPU()` con respaldo a `Backend.CPU()`).
  - Sanitización de errores C++ (`sanitizeErrorMessage`, eliminando `%s` / `INVALID_ARGUMENT:` literales en UI), log de diagnóstico bajo tag `OnDeviceLlmEngine`, timeout estricto de **`12 s`**, candado de concurrencia (`AtomicBoolean`), cancelación limpia y cierre garantizado (`close()`) en ambos runtimes.
  - Aislamiento con capturas explícitas de `Exception` y `LinkageError` (nunca `catch (Throwable)`), preservando compatibilidad desde `minSdk 24`.
- **Parser tolerante y respaldo de catálogo (`GemmaTextMealParser.kt`):**
  - Prompt compacto 2-shot ES/EN afinado para Gemma 3 1B (`"taco"` → `[{"term":"taco","quantity":1,"unit":"taco"}]` y ejemplo multi-alimento).
  - Limpia bloques ` ```json `, extrae el primer bloque balanceado `[...]` o `{...}` rodeado de texto, acepta alias de claves (`term`/`name`/`dish`/`food`/`platillo`/`alimento`, `quantity`/`qty`/`cantidad`, `unit`/`unidad`, `grams`/`gramos`), aplica tope máximo de **`6` ítems** y **descarta cualquier caloría o macro inventado**.
  - Resuelve cada platillo contra `NutritionFoodDao.searchSync(...)`; si Gemma devuelve salida vacía o no parseable, `extractFallbackDishesFromUserText(...)` realiza respaldo directo contra `nutrition_foods` en Room.
- **UI de confirmación (`QuickTextMealSheet.kt` + `QuickTextMealBottomSheet.kt`):**
  - `TextFieldValue` local estable, scroll anidado firme (`rememberNestedScrollInteropConnection` + `isDraggable` dinámico), ocultado suave del teclado al llegar resultados y limpieza inmediata de foco al analizar o desplazar para evitar gotas de cursor huérfanas.

---

## 7. Pruebas Unitarias, Compilación y Referencia a Benchmarks

### Compilación y suite de pruebas verificadas
```powershell
.\gradlew.bat testDebugUnitTest assembleRelease --no-daemon
```

- **Resultado actual verificado en disco:** **40 suites / 182 pruebas JVM** (`0` fallos, `0` errores).
- Suites principales del módulo de IA On-Device:
  - `FoodVectorClassifierEngineTest` (validación de assets AIY Food V1 embebidos, desempate vectorial HSV de *Enchiladas rojas* vs *Enchiladas verdes*, mapeo de *Taco*/*Hamburger*/*Sushi*, similitud coseno y rechazo estricto de baja confianza/no-comida).
  - `LiteRtMexicanFoodEngineTest` (validación 100 % de `mexican_food_labels.json` contra `foods_nutrition_db.json`, `softmax`, dequantización y 3 bandas de confianza).
  - `FoodVisionRouterTest` (enrutamiento primario `LITERT_MEXICAN`, respaldo por baja confianza/indisponibilidad, concurrencia y cancelación).
  - `FoodScanViewModelTest` (escalado exacto `0.7×` / `1.0×` / `1.4×` / gramos, estado incierto en `0 kcal` y botón guardar deshabilitado hasta confirmar platillo real).
  - `DeviceAiCapabilityDetectorTest` (matriz `NPU` / `GPU` / `CPU` / `UNSUPPORTED`, incluyendo Tensor G5/G6 con y sin artefacto NPU).
  - `OnDeviceModelManagerTest` (bloqueo fuera de Wi-Fi, SHA-256 válido/corrupto, HTTP `404`/`401`, importación local atómica, autodetección de *magic bytes* `.task`/`LITERTLM` y borrado de temporales).
  - `GemmaTextMealParserTest` (JSON limpio/markdown, objeto único `{...}`, alias de claves ES/EN, descarte total de macros alucinados, tope de 6 ítems y respaldo directo contra Room para `"taco"`, `"pizza"` y `"enchiladas verdes"`).
  - `AiBenchmarkMetricsTest` (percentiles `p50`/`p95`, Top-1/Top-3, banco de 20 frases mexicanas y exportación CSV/JSON).

### Benchmarks reproducibles (solo `BuildConfig.DEBUG`)
El protocolo experimental completo (condiciones controladas, warmup, fórmulas de percentiles, medición de PSS/Heap, `BATTERY_PROPERTY_CHARGE_COUNTER`, temperatura y exportación CSV/JSON desde `AiBenchmarkBottomSheet`) está documentado en:

- [`docs/ON_DEVICE_AI_BENCHMARKS.md`](./ON_DEVICE_AI_BENCHMARKS.md)
