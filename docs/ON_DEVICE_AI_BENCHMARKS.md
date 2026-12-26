# Protocolo Experimental de Benchmarks On-Device AI (Gym Core)

Este documento describe la metodología reproducible para evaluar **precisión**, **latencia**, **memoria RAM (PSS/Heap)** y **consumo energético/térmico** de la arquitectura 100 % local de análisis nutricional de Gym Core, diseñada para el capítulo de resultados del documento de titulación.

---

## 1. Arquitectura Evaluada

1. **Tabla nutricional determinista en Room (`nutrition_foods`):** fuente única de verdad para calorías y macronutrientes (`NutritionFoodDao` + `FoodScanMacroCalculator`). Ningún modelo generativo inventa valores nutricionales.
2. **Clasificador visual primario (`LiteRtMexicanFoodEngine`):** Google AI Edge LiteRT (`litert-ynnpack:2.5.0` + `litert-gpu:2.5.0`), mapeando índices de salida a `foodId` reales mediante `mexican_food_labels.json`, con respaldo transparente a `LabelingEngine` (ML Kit + perfil HSV).
3. **LLM opcional de texto libre (`OnDeviceLlmEngine` + `GemmaTextMealParser`):** Gemma 3 1B (INT4) vía `litertlm-android:0.21.0`, descargable exclusivamente por Wi-Fi (`OnDeviceModelManager`), limitado a extraer JSON `[{"term","quantity","unit"}]` y resuelto estrictamente contra Room.

---

## 2. Condiciones Controladas de Prueba

Para resultados reproducibles en dispositivos físicos:

- **Batería:** nivel inicial entre 40 % y 90 %, desconectado del cargador (evita calentamiento por carga rápida y permite lectura fiel de `BATTERY_PROPERTY_CHARGE_COUNTER`).
- **Temperatura inicial:** dispositivo en reposo al menos 5 minutos antes de iniciar (temperatura de batería `< 34 °C`).
- **Conectividad:** modo avión o Wi-Fi en reposo (cero llamadas de red durante las inferencias).
- **Aplicaciones en segundo plano:** cerrar apps pesadas antes de abrir Gym Core (`debug` build).

---

## 3. Suites y Warmup (`OnDeviceAiBenchmarkRunner`)

| Suite | Warmup | Iteraciones medidas | Qué mide |
|---|---:|---:|---|
| **1. `room_nutrition_foods`** | 5 | 50 | Búsqueda normalizada SQLite/Room + escalado determinista de macros + precisión sobre 20 frases mexicanas. |
| **2. `vision_pipeline`** | 3 | 20 | Inferencia end-to-end sobre `Bitmap` `224×224` (`LiteRtMexicanFoodEngine` o respaldo `LabelingEngine`). |
| **3. `gemma_3_1b_live` / `gemma_3_1b_parser`** | 1 (live) / 0 (parser) | 5 (live) / 20 (parser) | Inferencia real de Gemma 3 1B sobre frases mexicanas cotidianas + liberación de RAM tras `engine.close()` (si el modelo no está instalado, evalúa el parser y resolución Room con `llmModelInstalled = false`). |

---

## 4. Definición Matemática de Métricas (`AiBenchmarkMetrics`)

- **Latencia (`ms`):** medida con reloj monotónico `System.nanoTime()` por iteración tras descartar el warmup.
  - `p50` (mediana) y `p95`: percentil de rango más cercano (*nearest-rank*) sobre la lista ordenada $x_{(1)} \le \dots \le x_{(n)}$:
    $$k = \left\lceil \frac{p}{100} \cdot n \right\rceil, \quad P_p = x_{(k)}$$
- **Precisión:**
  - `top1Accuracy` y `top3Accuracy`: fracción de casos donde el `foodId` esperado aparece en Top-1 o Top-3.
  - `roomResolutionRate`: proporción de platillos esperados del banco de 20 frases (`MexicanMealBenchmarkDataset`) resueltos exactamente a su `foodId` en Room.
  - `hallucinationRejectionRate`: proporción de ítems resueltos cuyos macros coinciden exactamente con `FoodScanMacroCalculator.compute(...)` descartando campos inventados (`calories`, `protein`, etc.) inyectados en la salida del LLM. Objetivo estricto: **100.0 % (`1.0000`)**.
- **Memoria RAM (`MB`):**
  - `pssBeforeMb`, `pssPeakMb`, `pssAfterCloseMb`: `Debug.MemoryInfo.totalPss / 1024.0` (incluye memoria nativa C++/GPU/NNAPI).
  - `deltaPeakMb = max(0, pssPeakMb - pssBeforeMb)`.
  - `javaHeapPeakMb`: `(Runtime.totalMemory - Runtime.freeMemory) / 1 MiB`.
- **Batería y temperatura:**
  - `batteryLevelBeforePct` / `AfterPct`: `ACTION_BATTERY_CHANGED` (`EXTRA_LEVEL / EXTRA_SCALE`).
  - `chargeCounterDeltaUah`: diferencia en $\mu\text{Ah}$ mediante `BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER` (`null` si el hardware no expone el contador).
  - `tempBeforeC` / `tempAfterC`: `EXTRA_TEMPERATURE / 10.0` (°C).

---

## 5. Cómo Reproducir y Exportar Datos para la Tesis

1. Instala la compilación `debug` en el teléfono físico (`.\gradlew.bat installDebug`).
2. Abre **Cuenta → Asistente IA local (Opcional)**.
3. Pulsa **Ejecutar benchmarks IA (Debug)** (este botón está oculto con `BuildConfig.DEBUG` y nunca aparece en `release`).
4. Al terminar las 3 suites, pulsa **Exportar CSV** (para importar directo en Excel / Python / LaTeX `pgfplots`) o **Exportar JSON** (registro estructurado con metadatos del SoC, API Android, RAM total y timestamp ISO-8601).
5. Repite la corrida en al menos 2 dispositivos de distintas gamas (ej. gama media 6 GB CPU/GPU vs. gama alta 8–12 GB GPU/NPU) para construir la tabla comparativa del capítulo de resultados.
