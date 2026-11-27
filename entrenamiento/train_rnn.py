from __future__ import annotations

import argparse
import json
import random
import re
import shutil
import unicodedata
from pathlib import Path

import numpy as np
import tensorflow as tf
from sklearn.metrics import classification_report, confusion_matrix
from sklearn.model_selection import StratifiedGroupKFold

ROOT = Path(__file__).resolve().parent
DEFAULT_DATASET = ROOT / "motovoice_dataset.csv"
DEFAULT_OUTPUT = ROOT / "artifacts"
SEED = 42


def normalize(text: str) -> str:
    text = unicodedata.normalize("NFD", text.lower().strip())
    text = "".join(character for character in text if unicodedata.category(character) != "Mn")
    text = re.sub(r"[^\w\s]", " ", text, flags=re.UNICODE)
    return re.sub(r"\s+", " ", text)


def split_group(text: str, label: str) -> str:
    # Keep mechanically expanded versions of the same utterance together.
    tokens = [token for token in normalize(text).split() if token not in {"por", "favor", "ahora"}]
    return f"{label}:{' '.join(tokens)}"


def load_dataset(path: Path) -> tuple[list[str], list[str], list[str]]:
    import csv

    texts: list[str] = []
    labels: list[str] = []
    groups: list[str] = []
    seen: set[tuple[str, str]] = set()
    with path.open(encoding="utf-8-sig", newline="") as file:
        reader = csv.DictReader(file)
        if reader.fieldnames is None or not {"text", "intent"}.issubset(reader.fieldnames):
            raise ValueError("El CSV debe tener las columnas text,intent")
        for line, row in enumerate(reader, start=2):
            text = normalize(row.get("text", ""))
            label = (row.get("intent") or "").strip().upper()
            if not text or not label:
                raise ValueError(f"Fila {line}: texto o intención vacíos")
            key = (text, label)
            if key in seen:
                raise ValueError(f"Duplicado en fila {line}: {text!r} / {label}")
            seen.add(key)
            texts.append(text)
            labels.append(label)
            groups.append(split_group(text, label))
    if len(set(labels)) < 2:
        raise ValueError("Se requieren al menos dos intenciones")
    return texts, labels, groups


def build_model(vocabulary_size: int, num_classes: int, sequence_length: int) -> tf.keras.Model:
    # Integer token input keeps text preprocessing outside the TFLite graph;
    # the vocabulary is exported in metadata for a later Android tokenizer.
    inputs = tf.keras.Input(shape=(sequence_length,), dtype=tf.int32, name="token_ids")
    x = tf.keras.layers.Embedding(vocabulary_size, 48, mask_zero=True, name="embedding")(inputs)
    # Unrolling a short fixed-length sequence avoids TensorList ops that the
    # standard TFLite converter cannot lower for a dynamic recurrent graph.
    x = tf.keras.layers.LSTM(48, dropout=0.2, unroll=True, name="lstm")(x)
    x = tf.keras.layers.Dense(32, activation="relu")(x)
    x = tf.keras.layers.Dropout(0.3)(x)
    outputs = tf.keras.layers.Dense(num_classes, activation="softmax", name="intent_probabilities")(x)
    return tf.keras.Model(inputs, outputs, name="motovoice_intent_lstm")


def main() -> None:
    parser = argparse.ArgumentParser(description="Entrena una RNN LSTM para clasificar intenciones de MotoVoice")
    parser.add_argument("--data", type=Path, default=DEFAULT_DATASET)
    parser.add_argument("--output", type=Path, default=DEFAULT_OUTPUT)
    parser.add_argument("--epochs", type=int, default=60)
    parser.add_argument("--batch-size", type=int, default=16)
    args = parser.parse_args()

    random.seed(SEED)
    np.random.seed(SEED)
    tf.keras.utils.set_random_seed(SEED)
    texts, labels, groups = load_dataset(args.data)
    class_names = sorted(set(labels))
    label_to_id = {label: index for index, label in enumerate(class_names)}
    y = np.array([label_to_id[label] for label in labels], dtype=np.int32)
    x_all = np.array(texts, dtype=object)
    group_ids = np.array(groups, dtype=object)
    outer_split = StratifiedGroupKFold(n_splits=5, shuffle=True, random_state=SEED)
    train_val_indices, test_indices = next(outer_split.split(x_all, y, group_ids))
    x_train_val, y_train_val = x_all[train_val_indices], y[train_val_indices]
    groups_train_val = group_ids[train_val_indices]
    test_indices = np.asarray(test_indices)
    x_test, y_test = x_all[test_indices], y[test_indices]

    validation_split = StratifiedGroupKFold(n_splits=4, shuffle=True, random_state=SEED + 1)
    train_indices, val_indices = next(validation_split.split(x_train_val, y_train_val, groups_train_val))
    x_train, y_train = x_train_val[train_indices], y_train_val[train_indices]
    x_val, y_val = x_train_val[val_indices], y_train_val[val_indices]

    vectorizer = tf.keras.layers.TextVectorization(
        max_tokens=5000, standardize=None, split="whitespace", output_mode="int"
    )
    vectorizer.adapt(tf.data.Dataset.from_tensor_slices(x_train).batch(32))
    vocabulary = vectorizer.get_vocabulary()
    max_length = min(32, max(8, max(len(t.split()) for t in texts) + 2))
    vectorizer = tf.keras.layers.TextVectorization(
        max_tokens=5000, standardize=None, split="whitespace", output_mode="int",
        output_sequence_length=max_length, vocabulary=vocabulary,
    )
    x_train_ids = vectorizer(tf.constant(x_train.tolist())).numpy()
    x_val_ids = vectorizer(tf.constant(x_val.tolist())).numpy()
    x_test_ids = vectorizer(tf.constant(x_test.tolist())).numpy()
    model = build_model(len(vocabulary), len(class_names), max_length)
    model.compile(optimizer=tf.keras.optimizers.Adam(learning_rate=1e-3),
                  loss="sparse_categorical_crossentropy", metrics=["accuracy"])
    class_counts = np.bincount(y_train, minlength=len(class_names))
    class_weights = {
        class_id: float(len(y_train) / (len(class_names) * count))
        for class_id, count in enumerate(class_counts) if count > 0
    }
    args.output.mkdir(parents=True, exist_ok=True)
    callbacks = [
        tf.keras.callbacks.EarlyStopping(monitor="val_loss", patience=8, restore_best_weights=True),
        tf.keras.callbacks.ModelCheckpoint(args.output / "best_model.keras", monitor="val_loss", save_best_only=True),
    ]
    model.fit(x_train_ids, y_train, validation_data=(x_val_ids, y_val), epochs=args.epochs,
              batch_size=args.batch_size, class_weight=class_weights, callbacks=callbacks, verbose=1)

    best = tf.keras.models.load_model(args.output / "best_model.keras")
    probabilities = best.predict(x_test_ids, verbose=0)
    predictions = probabilities.argmax(axis=1)
    report = classification_report(y_test, predictions, labels=np.arange(len(class_names)),
                                   target_names=class_names, zero_division=0, output_dict=True)
    print(classification_report(y_test, predictions, labels=np.arange(len(class_names)),
                                target_names=class_names, zero_division=0))
    print("Matriz de confusión (filas=reales, columnas=predichas):")
    print(confusion_matrix(y_test, predictions, labels=np.arange(len(class_names))))

    best.save(args.output / "motovoice_intent_lstm.keras")
    metadata = {
        "labels": class_names,
        "label_to_id": label_to_id,
        "vocabulary": vocabulary,
        "max_sequence_length": max_length,
        "confidence_threshold": 0.70,
        "seed": SEED,
        "test_report": report,
        "validation_protocol": "StratifiedGroupKFold; variantes con palabras de cortesía/tiempo quedan en el mismo grupo",
        "notes": "El conjunto es texto sintético: aún se debe validar con transcripciones reales del teléfono, voces nuevas y ruido antes de depender de él.",
    }
    (args.output / "metadata.json").write_text(json.dumps(metadata, ensure_ascii=False, indent=2), encoding="utf-8")
    converter = tf.lite.TFLiteConverter.from_keras_model(best)
    tflite_model = converter.convert()
    tflite_path = args.output / "motovoice_intent_lstm.tflite"
    metadata_path = args.output / "metadata.json"
    tflite_path.write_bytes(tflite_model)

    # Keep the Android app wired to every newly trained model by default.
    android_assets = ROOT.parent / "app" / "src" / "main" / "assets"
    android_assets.mkdir(parents=True, exist_ok=True)
    shutil.copy2(tflite_path, android_assets / "motovoice_intent_lstm.tflite")
    shutil.copy2(metadata_path, android_assets / "intent_metadata.json")
    print(f"Artefactos guardados en: {args.output.resolve()}")
    print(f"Modelo y tokenizer exportados a: {android_assets.resolve()}")


if __name__ == "__main__":
    main()
