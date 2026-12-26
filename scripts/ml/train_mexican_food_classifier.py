#!/usr/bin/env python3
"""
Gym Core — Reproducible On-Device LiteRT Mexican Food Classifier Trainer & Exporter.

Trains a lightweight image classifier (MobileNetV3-Small or EfficientNet-Lite0) via
transfer learning, applies INT8 full-integer quantization, exports:
  - app/src/main/assets/models/mexican_food_classifier.tflite
  - app/src/main/assets/models/mexican_food_labels.json

and strictly validates that every class folder name (`foodId`) exists in
`app/src/main/assets/foods_nutrition_db.json` (Room `nutrition_foods` catalog).

Works identically on Google Colab (GPU) or local Python 3.10+ with TensorFlow 2.16+.

Dataset directory layout:
  dataset/
    tacos_al_pastor/
      img001.jpg
      ...
    chilaquiles_verdes_pollo/
      img001.jpg
      ...

Example (Colab / local):
  python scripts/ml/train_mexican_food_classifier.py \
      --data-dir ./dataset \
      --arch mobilenetv3_small \
      --epochs 15 \
      --fine-tune-epochs 8 \
      --quantize int8
"""

from __future__ import annotations

import argparse
import json
import os
import pathlib
import sys
from typing import Dict, List, Tuple


DEFAULT_CATALOG_PATH = pathlib.Path("app/src/main/assets/foods_nutrition_db.json")
DEFAULT_OUT_DIR = pathlib.Path("app/src/main/assets/models")


def load_catalog_index(catalog_path: pathlib.Path) -> Dict[str, dict]:
    if not catalog_path.exists():
        raise FileNotFoundError(f"Nutrition catalog not found: {catalog_path}")
    with catalog_path.open("r", encoding="utf-8") as f:
        data = json.load(f)
    foods = data.get("foods", [])
    return {item["id"]: item for item in foods if item.get("id")}


def validate_dataset_classes(
    data_dir: pathlib.Path,
    catalog_by_id: Dict[str, dict],
) -> List[str]:
    if not data_dir.exists() or not data_dir.is_dir():
        raise FileNotFoundError(f"Dataset directory not found: {data_dir}")
    class_dirs = sorted(
        d.name for d in data_dir.iterdir()
        if d.is_dir() and not d.name.startswith(".")
    )
    if not class_dirs:
        raise ValueError(f"No class subdirectories found inside {data_dir}")

    missing = [cid for cid in class_dirs if cid not in catalog_by_id]
    if missing:
        raise ValueError(
            "The following dataset class folders do NOT match any `id` in "
            f"foods_nutrition_db.json: {missing}"
        )
    return class_dirs


def build_model(arch: str, num_classes: int, input_size: int):
    import tensorflow as tf  # noqa: PLC0415

    inputs = tf.keras.Input(shape=(input_size, input_size, 3), name="image_rgb")
    # MobileNetV3 / EfficientNet expect [0..255] or [-1..1] handled cleanly inside the graph
    x = tf.keras.layers.RandomFlip("horizontal")(inputs)
    x = tf.keras.layers.RandomRotation(0.12)(x)
    x = tf.keras.layers.RandomZoom(0.15)(x)
    x = tf.keras.layers.RandomContrast(0.12)(x)

    if arch == "mobilenetv3_small":
        base = tf.keras.applications.MobileNetV3Small(
            input_shape=(input_size, input_size, 3),
            include_top=False,
            weights="imagenet",
            include_preprocessing=True,
        )
    elif arch == "efficientnet_lite0":
        # EfficientNetB0 closely matches EfficientNet-Lite0 topology with native Keras weights
        base = tf.keras.applications.EfficientNetB0(
            input_shape=(input_size, input_size, 3),
            include_top=False,
            weights="imagenet",
        )
    else:
        raise ValueError(f"Unsupported architecture: {arch}")

    base.trainable = False
    x = base(x, training=False)
    x = tf.keras.layers.GlobalAveragePooling2D()(x)
    x = tf.keras.layers.Dropout(0.25)(x)
    outputs = tf.keras.layers.Dense(num_classes, activation="softmax", name="probs")(x)
    model = tf.keras.Model(inputs=inputs, outputs=outputs)
    return model, base


def export_tflite_and_manifest(
    model,
    val_ds,
    class_names: List[str],
    catalog_by_id: Dict[str, dict],
    out_dir: pathlib.Path,
    input_size: int,
    quantize: str,
    model_version: str,
) -> Tuple[pathlib.Path, pathlib.Path]:
    import numpy as np  # noqa: PLC0415
    import tensorflow as tf  # noqa: PLC0415

    out_dir.mkdir(parents=True, exist_ok=True)
    tflite_path = out_dir / "mexican_food_classifier.tflite"
    manifest_path = out_dir / "mexican_food_labels.json"

    converter = tf.lite.TFLiteConverter.from_keras_model(model)
    input_type_str = "FLOAT32"

    if quantize == "int8":
        converter.optimizations = [tf.lite.Optimize.DEFAULT]

        def representative_dataset():
            count = 0
            for images, _ in val_ds.take(100):
                for img in images:
                    yield [np.expand_dims(img.numpy().astype(np.float32), axis=0)]
                    count += 1
                    if count >= 200:
                        return

        converter.representative_dataset = representative_dataset
        converter.target_spec.supported_ops = [tf.lite.OpsSet.TFLITE_BUILTINS_INT8]
        converter.inference_input_type = tf.uint8
        converter.inference_output_type = tf.uint8
        input_type_str = "UINT8"
    elif quantize == "dynamic":
        converter.optimizations = [tf.lite.Optimize.DEFAULT]

    tflite_bytes = converter.convert()
    tflite_path.write_bytes(tflite_bytes)

    manifest = {
        "modelVersion": model_version,
        "inputSize": input_size,
        "inputType": input_type_str,
        "mean": 127.5,
        "std": 127.5,
        "confidenceThreshold": 0.55,
        "uncertainThreshold": 0.30,
        "classes": [
            {
                "index": idx,
                "foodId": cid,
                "labelEs": catalog_by_id[cid]["nameEs"],
                "labelEn": catalog_by_id[cid]["nameEn"],
            }
            for idx, cid in enumerate(class_names)
        ],
    }
    manifest_path.write_text(
        json.dumps(manifest, ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8",
    )
    return tflite_path, manifest_path


def main() -> int:
    parser = argparse.ArgumentParser(
        description="Train and export Gym Core's LiteRT Mexican food classifier."
    )
    parser.add_argument("--data-dir", type=pathlib.Path, required=True)
    parser.add_argument("--catalog", type=pathlib.Path, default=DEFAULT_CATALOG_PATH)
    parser.add_argument("--out-dir", type=pathlib.Path, default=DEFAULT_OUT_DIR)
    parser.add_argument(
        "--arch",
        choices=["mobilenetv3_small", "efficientnet_lite0"],
        default="mobilenetv3_small",
    )
    parser.add_argument("--input-size", type=int, default=224)
    parser.add_argument("--batch-size", type=int, default=32)
    parser.add_argument("--epochs", type=int, default=15)
    parser.add_argument("--fine-tune-epochs", type=int, default=8)
    parser.add_argument("--quantize", choices=["int8", "dynamic", "fp32"], default="int8")
    parser.add_argument("--model-version", type=str, default="1.0.0")
    parser.add_argument("--validate-only", action="store_true")
    args = parser.parse_args()

    catalog_by_id = load_catalog_index(args.catalog)
    class_names = validate_dataset_classes(args.data_dir, catalog_by_id)
    print(f"[OK] Validated {len(class_names)} classes against {args.catalog}")
    if args.validate_only:
        return 0

    import tensorflow as tf  # noqa: PLC0415

    train_ds = tf.keras.utils.image_dataset_from_directory(
        args.data_dir,
        class_names=class_names,
        validation_split=0.2,
        subset="training",
        seed=42,
        image_size=(args.input_size, args.input_size),
        batch_size=args.batch_size,
    ).prefetch(tf.data.AUTOTUNE)

    val_ds = tf.keras.utils.image_dataset_from_directory(
        args.data_dir,
        class_names=class_names,
        validation_split=0.2,
        subset="validation",
        seed=42,
        image_size=(args.input_size, args.input_size),
        batch_size=args.batch_size,
    ).prefetch(tf.data.AUTOTUNE)

    model, base = build_model(args.arch, len(class_names), args.input_size)
    metrics = [
        tf.keras.metrics.SparseCategoricalAccuracy(name="top1_acc"),
        tf.keras.metrics.SparseTopKCategoricalAccuracy(k=3, name="top3_acc"),
    ]

    # Stage 1: Frozen backbone
    model.compile(
        optimizer=tf.keras.optimizers.Adam(1e-3),
        loss="sparse_categorical_crossentropy",
        metrics=metrics,
    )
    model.fit(train_ds, validation_data=val_ds, epochs=args.epochs)

    # Stage 2: Fine-tune top 25% of backbone layers
    if args.fine_tune_epochs > 0:
        base.trainable = True
        freeze_until = int(len(base.layers) * 0.75)
        for layer in base.layers[:freeze_until]:
            layer.trainable = False
        model.compile(
            optimizer=tf.keras.optimizers.Adam(1e-4),
            loss="sparse_categorical_crossentropy",
            metrics=metrics,
        )
        model.fit(train_ds, validation_data=val_ds, epochs=args.fine_tune_epochs)

    eval_results = model.evaluate(val_ds, return_dict=True)
    tflite_path, manifest_path = export_tflite_and_manifest(
        model=model,
        val_ds=val_ds,
        class_names=class_names,
        catalog_by_id=catalog_by_id,
        out_dir=args.out_dir,
        input_size=args.input_size,
        quantize=args.quantize,
        model_version=args.model_version,
    )
    size_mb = os.path.getsize(tflite_path) / (1024 * 1024)
    print(f"[EXPORTED] {tflite_path} ({size_mb:.2f} MB)")
    print(f"[EXPORTED] {manifest_path}")
    print(f"[METRICS] Top-1={eval_results.get('top1_acc', 0):.4f}, Top-3={eval_results.get('top3_acc', 0):.4f}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
