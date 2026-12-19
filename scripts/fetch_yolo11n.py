#!/usr/bin/env python3
"""Supply the Phase 2 YOLO11n LiteRT asset without a local copy of any other repo.

The debug build and CI do not run this script. Weights are gitignored.
CI assembles without yolo11n.tflite. A prebuilt .tflite URL is not published yet.

Modes:
  python3 scripts/fetch_yolo11n.py
      Download a prebuilt .tflite when AUTO_EYE_YOLO_URL and AUTO_EYE_YOLO_SHA256 are set.
      If the asset is already present, verify AUTO_EYE_YOLO_SHA256 when that variable is set.

  python3 scripts/fetch_yolo11n.py --checkpoint
      Download the pinned Ultralytics yolo11n.pt into build/model_export and verify its SHA-256.

  python3 scripts/fetch_yolo11n.py --convert
      Download the checkpoint, then export FP16 LiteRT with ultralytics/onnx/tensorflow
      when those packages are installed. The output must match the tensor contract below.

Tensor contract for app/src/main/assets/yolo11n.tflite:
  input  [1, 640, 640, 3]
  output [1, 84, 8400]
  file size > 1_000_000 bytes

Pinned detection checkpoint (PyTorch, not the on-device graph):
  https://github.com/ultralytics/assets/releases/download/v8.3.0/yolo11n.pt
  sha256 0ebbc80d4a7680d14987a577cd21342b65ecfd94632bd9a8da63ae6417644ee1
  size   5613764 bytes
"""

from __future__ import annotations

import argparse
import hashlib
import os
import shutil
import sys
import urllib.request
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parent.parent
ASSET_PATH = REPO_ROOT / "app" / "src" / "main" / "assets" / "yolo11n.tflite"
WORK_DIR = Path(os.environ.get("AUTO_EYE_MODEL_WORKDIR", REPO_ROOT / "build" / "model_export"))

CHECKPOINT_URL = "https://github.com/ultralytics/assets/releases/download/v8.3.0/yolo11n.pt"
CHECKPOINT_SHA256 = "0ebbc80d4a7680d14987a577cd21342b65ecfd94632bd9a8da63ae6417644ee1"
CHECKPOINT_BYTES = 5_613_764

MIN_TFLITE_BYTES = 1_000_000
EXPECTED_INPUT_SHAPE = [1, 640, 640, 3]
EXPECTED_OUTPUT_SHAPE = [1, 84, 8400]


def sha256_file(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as handle:
        for chunk in iter(lambda: handle.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def download(url: str, destination: Path) -> None:
    destination.parent.mkdir(parents=True, exist_ok=True)
    partial = destination.with_suffix(destination.suffix + ".partial")
    print(f"Downloading {url}")
    urllib.request.urlretrieve(url, partial)
    partial.replace(destination)


def verify_tflite_contract(path: Path) -> None:
    if not path.is_file() or path.stat().st_size < MIN_TFLITE_BYTES:
        raise SystemExit(f"{path} is missing or smaller than {MIN_TFLITE_BYTES} bytes")
    try:
        from ai_edge_litert.interpreter import Interpreter  # type: ignore
    except ImportError:
        try:
            import tensorflow as tf  # type: ignore
        except ImportError:
            print(
                f"Saved {path} ({path.stat().st_size} bytes, sha256 {sha256_file(path)}). "
                "Install ai-edge-litert or tensorflow to verify tensor shapes."
            )
            return
        Interpreter = tf.lite.Interpreter

    interpreter = Interpreter(model_path=str(path), num_threads=2)
    try:
        input_shape = [int(dim) for dim in interpreter.get_input_details()[0]["shape"]]
        output_shape = [int(dim) for dim in interpreter.get_output_details()[0]["shape"]]
    except (RuntimeError, ValueError, IndexError) as error:
        raise SystemExit(f"Could not read tensor shapes for {path}: {error}") from error
    try:
        interpreter.allocate_tensors()
    except RuntimeError as error:
        raise SystemExit(
            f"{path.name} input {input_shape} output {output_shape} "
            f"failed to allocate: {error}"
        ) from error
    if input_shape != EXPECTED_INPUT_SHAPE or output_shape != EXPECTED_OUTPUT_SHAPE:
        raise SystemExit(
            f"Unexpected tensor shapes for {path}: input {input_shape}, output {output_shape}. "
            f"Expected input {EXPECTED_INPUT_SHAPE}, output {EXPECTED_OUTPUT_SHAPE}."
        )
    print(
        f"Verified {path} ({path.stat().st_size} bytes) "
        f"input {input_shape} output {output_shape} sha256 {sha256_file(path)}"
    )


def fetch_prebuilt() -> int:
    url = os.environ.get("AUTO_EYE_YOLO_URL", "").strip()
    expected = os.environ.get("AUTO_EYE_YOLO_SHA256", "").strip().lower()
    if ASSET_PATH.is_file() and not url:
        if expected and sha256_file(ASSET_PATH) != expected:
            raise SystemExit(f"SHA-256 mismatch for existing {ASSET_PATH}")
        verify_tflite_contract(ASSET_PATH)
        return 0
    if not url or not expected:
        raise SystemExit(
            "No prebuilt YOLO asset is configured.\n"
            "Set AUTO_EYE_YOLO_URL and AUTO_EYE_YOLO_SHA256 to a LiteRT yolo11n.tflite\n"
            "with input [1, 640, 640, 3] and output [1, 84, 8400], or run:\n"
            "  python3 scripts/fetch_yolo11n.py --convert\n"
            f"Checkpoint: {CHECKPOINT_URL}\n"
            f"sha256 {CHECKPOINT_SHA256}"
        )
    download(url, ASSET_PATH)
    actual = sha256_file(ASSET_PATH)
    if actual != expected:
        ASSET_PATH.unlink(missing_ok=True)
        raise SystemExit(f"SHA-256 mismatch: expected {expected}, got {actual}")
    verify_tflite_contract(ASSET_PATH)
    return 0


def fetch_checkpoint() -> Path:
    WORK_DIR.mkdir(parents=True, exist_ok=True)
    destination = WORK_DIR / "yolo11n.pt"
    if not destination.is_file() or destination.stat().st_size != CHECKPOINT_BYTES:
        download(CHECKPOINT_URL, destination)
    actual = sha256_file(destination)
    if actual != CHECKPOINT_SHA256:
        destination.unlink(missing_ok=True)
        raise SystemExit(
            f"Checkpoint SHA-256 mismatch: expected {CHECKPOINT_SHA256}, got {actual}"
        )
    print(f"Checkpoint verified: {destination} sha256 {actual}")
    return destination


def publish_direct_tflite(saved_model_dir: Path) -> int | None:
    """Use a .tflite onnx2tf already wrote when it does not return a Keras model."""
    candidates = sorted(saved_model_dir.rglob("*.tflite"))
    if not candidates:
        print(f"onnx2tf wrote no .tflite file under {saved_model_dir}")
        return None
    # The camera feeds float32 NHWC. A float16 input graph fails the CPU interpreter
    # and does not match FramePrep, so the float32 file is the one to publish.
    preferred = sorted(candidates, key=lambda path: (0 if "float32" in path.name else 1, path.name))
    failures: list[str] = []
    for candidate in preferred:
        try:
            verify_tflite_contract(candidate)
        except SystemExit as error:
            failures.append(str(error))
            continue
        ASSET_PATH.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(candidate, ASSET_PATH)
        print(
            "Prebuilt URL for CI: publish this file, then set AUTO_EYE_YOLO_URL and "
            f"AUTO_EYE_YOLO_SHA256={sha256_file(ASSET_PATH)}"
        )
        return 0
    print("No converted .tflite matched the tensor contract:")
    for failure in failures:
        print(failure)
    return None


def convert_checkpoint(checkpoint: Path) -> int:
    try:
        import numpy as np
        import tensorflow as tf  # type: ignore
        from ultralytics import YOLO  # type: ignore
    except ImportError as error:
        raise SystemExit(
            "Conversion needs Python packages ultralytics, onnx, onnx2tf, and tensorflow "
            f"in the current environment ({error}). "
            "The pinned checkpoint download itself succeeded."
        ) from error

    onnx_path = WORK_DIR / "yolo11n.onnx"
    print(f"Exporting {checkpoint} to ONNX (640)")
    model = YOLO(str(checkpoint))
    exported = model.export(format="onnx", imgsz=640, simplify=True, opset=17)
    exported_path = Path(exported)
    if exported_path.resolve() != onnx_path.resolve():
        shutil.copy2(exported_path, onnx_path)

    try:
        import inspect

        import onnx2tf  # type: ignore
    except ImportError as error:
        raise SystemExit(
            f"ONNX export is at {onnx_path}, but onnx2tf is not installed ({error})."
        ) from error

    saved_model_dir = WORK_DIR / "yolo11n_saved_model"
    if saved_model_dir.exists():
        shutil.rmtree(saved_model_dir)
    convert_kwargs = {
        "input_onnx_file_path": str(onnx_path),
        "output_folder_path": str(saved_model_dir),
        "output_signaturedefs": True,
        "copy_onnx_input_output_names_to_tflite": False,
        "not_use_onnxsim": True,
        "disable_strict_mode": True,
        "non_verbose": True,
    }
    # flatbuffer_direct returns None and writes a .tflite. tf_converter returns a
    # Keras model so the wrapper below can transpose [1, 8400, 84] to [1, 84, 8400].
    keras_model = onnx2tf.convert(**convert_kwargs)
    print(f"onnx2tf returned {type(keras_model).__name__}")
    written = sorted(path for path in saved_model_dir.rglob("*") if path.is_file())
    for path in written:
        print(f"wrote {path} ({path.stat().st_size} bytes)")

    if keras_model is None:
        published = publish_direct_tflite(saved_model_dir)
        if published == 0:
            return published
        if "tflite_backend" not in inspect.signature(onnx2tf.convert).parameters:
            raise SystemExit("onnx2tf did not return a model or a matching .tflite file")
        print("Retrying onnx2tf with the legacy tf_converter backend")
        shutil.rmtree(saved_model_dir)
        keras_model = onnx2tf.convert(**convert_kwargs, tflite_backend="tf_converter")
        print(f"onnx2tf tf_converter returned {type(keras_model).__name__}")
        if keras_model is None:
            published = publish_direct_tflite(saved_model_dir)
            if published == 0:
                return published
            raise SystemExit("Legacy onnx2tf conversion produced no usable model")

    class YoloModule(tf.Module):
        def __init__(self, wrapped) -> None:
            super().__init__()
            self._model = wrapped

        @tf.function(
            input_signature=[
                tf.TensorSpec(shape=[1, 640, 640, 3], dtype=tf.float32, name="images")
            ]
        )
        def __call__(self, images):
            output = self._model(images, training=False)
            if isinstance(output, (list, tuple)):
                output = output[0]
            elif isinstance(output, dict):
                output = next(iter(output.values()))
            if output.shape.as_list() == [1, 8400, 84]:
                output = tf.transpose(output, perm=[0, 2, 1])
            return tf.identity(output, name="output0")

    module = YoloModule(keras_model)
    concrete = module.__call__.get_concrete_function()
    converter = tf.lite.TFLiteConverter.from_concrete_functions([concrete], module)
    converter.optimizations = [tf.lite.Optimize.DEFAULT]
    converter.target_spec.supported_types = [tf.float16]
    ASSET_PATH.parent.mkdir(parents=True, exist_ok=True)
    ASSET_PATH.write_bytes(converter.convert())
    del np
    verify_tflite_contract(ASSET_PATH)
    print(
        "Prebuilt URL for CI: publish this file, then set AUTO_EYE_YOLO_URL and "
        f"AUTO_EYE_YOLO_SHA256={sha256_file(ASSET_PATH)}"
    )
    return 0


def main(argv: list[str]) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--checkpoint",
        action="store_true",
        help="download and verify the pinned yolo11n.pt checkpoint only",
    )
    parser.add_argument(
        "--convert",
        action="store_true",
        help="download the checkpoint and export app/src/main/assets/yolo11n.tflite",
    )
    args = parser.parse_args(argv)
    if args.convert:
        return convert_checkpoint(fetch_checkpoint())
    if args.checkpoint:
        fetch_checkpoint()
        return 0
    return fetch_prebuilt()


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
