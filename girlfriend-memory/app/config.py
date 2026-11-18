import os
from dataclasses import dataclass


def _int(name: str, default: int) -> int:
    try:
        return int(os.environ.get(name, default))
    except ValueError:
        return default


@dataclass(frozen=True)
class Settings:
    db_host: str = os.environ.get("MEMORY_DB_HOST", "mysql")
    db_port: int = _int("MEMORY_DB_PORT", 3306)
    db_name: str = os.environ.get("MEMORY_DB_NAME", "girlfriend")
    db_user: str = os.environ.get("MEMORY_DB_USER", "memory_service")
    db_password: str = os.environ.get("MEMORY_DB_PASSWORD", "")
    qdrant_url: str = os.environ.get("QDRANT_URL", "http://qdrant:6333")
    collection: str = os.environ.get("MEMORY_COLLECTION", "memory_v1")
    embedding_model: str = os.environ.get("MEMORY_EMBEDDING_MODEL", "BAAI/bge-small-zh-v1.5")
    embedding_dims: int = _int("MEMORY_EMBEDDING_DIMS", 512)
    service_token: str = os.environ.get("MEMORY_SERVICE_TOKEN", "")
    cache_dir: str = os.environ.get("MEMORY_CACHE_DIR", "/data/models")
    outbox_enabled: bool = os.environ.get("MEMORY_OUTBOX_ENABLED", "true").lower() == "true"
    outbox_interval: int = _int("MEMORY_OUTBOX_INTERVAL_SECONDS", 10)
    max_batch: int = _int("MEMORY_OUTBOX_BATCH", 20)
    mem0_poc_enabled: bool = os.environ.get("MEMORY_MEM0_POC", "false").lower() == "true"
    mem0_enabled: bool = os.environ.get("MEMORY_MEM0_ENABLED", "false").lower() == "true"


settings = Settings()
