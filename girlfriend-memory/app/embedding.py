"""Embedding：本地 ONNX 推理（onnxruntime + tokenizers），模型文件预置在容器卷。

默认模型目录 /data/models/bge-small-zh-v1.5，包含 model.onnx / tokenizer.json。
BGE 系列使用 CLS 池化 + L2 归一化。
"""
import os
import threading
from typing import Iterable

import numpy as np

from .config import settings

MODEL_DIR = os.environ.get("MEMORY_MODEL_DIR", "/data/models/bge-small-zh-v1.5")
MAX_LENGTH = int(os.environ.get("MEMORY_MAX_TOKENS", "512"))

_embedder = None
_lock = threading.Lock()
_load_error: str | None = None


class _OnnxEmbedder:
    def __init__(self, model_dir: str):
        import onnxruntime as ort
        from tokenizers import Tokenizer

        tokenizer_path = os.path.join(model_dir, "tokenizer.json")
        model_path = os.path.join(model_dir, "model.onnx")
        if not os.path.exists(model_path):
            raise FileNotFoundError(f"missing {model_path}")

        self.tokenizer = Tokenizer.from_file(tokenizer_path)
        self.tokenizer.enable_truncation(max_length=MAX_LENGTH)
        self.tokenizer.enable_padding(pad_id=0, pad_token="[PAD]")

        opts = ort.SessionOptions()
        opts.intra_op_num_threads = 1   # 2 vCPU 机器上限制线程，避免挤占其它服务
        opts.inter_op_num_threads = 1
        opts.graph_optimization_level = ort.GraphOptimizationLevel.ORT_ENABLE_ALL
        self.session = ort.InferenceSession(model_path, opts, providers=["CPUExecutionProvider"])
        self.input_names = {i.name for i in self.session.get_inputs()}

    def encode(self, texts: Iterable[str]) -> list[list[float]]:
        batch = list(texts)
        encodings = self.tokenizer.encode_batch(batch)
        ids = np.array([e.ids for e in encodings], dtype=np.int64)
        mask = np.array([e.attention_mask for e in encodings], dtype=np.int64)
        feed = {"input_ids": ids, "attention_mask": mask}
        if "token_type_ids" in self.input_names:
            feed["token_type_ids"] = np.zeros_like(ids)
        hidden = self.session.run(None, feed)[0]
        cls = hidden[:, 0, :]  # BGE: CLS pooling
        norms = np.linalg.norm(cls, axis=1, keepdims=True)
        normalized = cls / np.maximum(norms, 1e-9)
        return normalized.tolist()


def _get() -> "_OnnxEmbedder":
    global _embedder, _load_error
    if _embedder is not None:
        return _embedder
    with _lock:
        if _embedder is None:
            try:
                _embedder = _OnnxEmbedder(MODEL_DIR)
                _load_error = None
            except Exception as exc:
                _load_error = f"{type(exc).__name__}: {exc}"
                raise
    return _embedder


def embed(text: str) -> list[float]:
    return [float(x) for x in _get().encode([text])[0]]


def embed_many(texts: Iterable[str]) -> list[list[float]]:
    return [[float(x) for x in v] for v in _get().encode(texts)]


def status() -> dict:
    return {
        "model": settings.embedding_model,
        "dims": settings.embedding_dims,
        "modelDir": MODEL_DIR,
        "loaded": _embedder is not None,
        "error": _load_error,
    }
