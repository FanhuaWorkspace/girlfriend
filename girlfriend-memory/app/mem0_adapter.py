"""Mem0 适配器：让 Mem0 OSS 使用本地 ONNX embedding 而不是 OpenAI。

做法：实现 mem0 的 EmbeddingBase 子类，并 patch EmbedderFactory.create，
使 provider 名为 local_onnx 时返回本地实现。LLM 走 OpenAI 兼容接口（DeepSeek）。
"""
import logging
import os
import threading

log = logging.getLogger("memory.mem0")

from mem0.embeddings.base import EmbeddingBase

_lock = threading.Lock()
_memory = None
_error: str | None = None

COLLECTION = os.environ.get("MEM0_COLLECTION", "mem0_memories")
# 历史策略：ephemeral = 丢弃（放容器 /tmp，重启即消失）；persistent = 落受管卷
HISTORY_MODE = os.environ.get("MEM0_HISTORY_MODE", "ephemeral").lower()
HISTORY_PATH = (
    "/tmp/mem0-history.db"
    if HISTORY_MODE == "ephemeral"
    else os.environ.get("MEM0_HISTORY_PATH", "/data/mem0/history.db")
)


class LocalOnnxEmbedding(EmbeddingBase):
    """mem0 EmbeddingBase 的本地 ONNX 实现。"""

    def __init__(self, config=None):
        from mem0.configs.embeddings.base import BaseEmbedderConfig

        if config is None:
            config = BaseEmbedderConfig(embedding_dims=512)
        elif isinstance(config, dict):
            config = BaseEmbedderConfig(**config)
        super().__init__(config)

    def embed(self, text, memory_action=None):
        from .embedding import embed

        return embed(text)

    def embed_batch(self, texts, memory_action=None):
        from .embedding import embed_many

        return embed_many(texts)


def _patch_factory() -> None:
    """Mem0 在 pydantic 层校验 embedder provider 白名单，所以配置里用合法 provider（openai），
    再在工厂层强制返回本地 ONNX 实现。memory-service 只会用本地 embedding。"""
    from mem0.utils.factory import EmbedderFactory

    if getattr(EmbedderFactory, "_local_patched", False):
        return

    def create(cls, provider_name, config, *args, **kwargs):
        return LocalOnnxEmbedding(config)

    EmbedderFactory.create = classmethod(create)
    EmbedderFactory._local_patched = True
    log.info("mem0 embedder factory patched: all providers -> local_onnx")


def _build():
    _patch_factory()
    from mem0 import Memory

    api_key = os.environ.get("LLM_API_KEY") or os.environ.get("MEM0_LLM_API_KEY")
    base_url = os.environ.get("LLM_BASE_URL", "https://api.deepseek.com")
    model = os.environ.get("LLM_MODEL", "deepseek-flash")
    if not api_key:
        raise RuntimeError("缺少 LLM_API_KEY，无法初始化 Mem0 的 LLM")

    os.makedirs(os.path.dirname(HISTORY_PATH), exist_ok=True)
    if HISTORY_MODE == "ephemeral":
        # 丢弃策略：启动时清掉上次残留
        for suffix in ("", "-shm", "-wal"):
            try:
                os.remove(HISTORY_PATH + suffix)
            except FileNotFoundError:
                pass

    config = {
        "llm": {
            "provider": "openai",
            "config": {
                "model": model,
                "api_key": api_key,
                "openai_base_url": base_url.rstrip("/"),
                "temperature": 0.2,
                # DeepSeek 要求 top_p ∈ (0, 1]，mem0 默认值会被拒绝
                "top_p": 1.0,
                "max_tokens": 2000,
            },
        },
        "embedder": {
            # provider 只是占位（mem0 会做白名单校验），实际由 _patch_factory 强制替换为本地 ONNX
            "provider": "openai",
            "config": {
                "api_key": "local-onnx",
                "model": "local-onnx",
                "embedding_dims": int(os.environ.get("MEMORY_EMBEDDING_DIMS", "512")),
            },
        },
        "vector_store": {
            "provider": "qdrant",
            "config": {
                "collection_name": COLLECTION,
                "host": "qdrant",
                "port": 6333,
                "embedding_model_dims": int(os.environ.get("MEMORY_EMBEDDING_DIMS", "512")),
            },
        },
        "history_db_path": HISTORY_PATH,
    }
    log.info("initializing mem0 collection=%s model=%s history=%s", COLLECTION, model, HISTORY_PATH)
    return Memory.from_config(config)


def memory():
    global _memory, _error
    if _memory is not None:
        return _memory
    with _lock:
        if _memory is None:
            try:
                _memory = _build()
                _error = None
            except Exception as exc:
                _error = f"{type(exc).__name__}: {exc}"
                raise
    return _memory


def status() -> dict:
    return {
        "enabled": os.environ.get("MEMORY_MEM0_ENABLED", "false").lower() == "true",
        "collection": COLLECTION,
        "historyPath": HISTORY_PATH,
        "ready": _memory is not None,
        "error": _error,
    }



