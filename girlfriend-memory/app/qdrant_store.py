"""Qdrant 访问：collection 维度固定为 embedding 维度，payload 不含敏感正文。"""
from qdrant_client import QdrantClient
from qdrant_client.models import Distance, FieldCondition, Filter, MatchValue, PointStruct, VectorParams

from .config import settings

_client: QdrantClient | None = None


def client() -> QdrantClient:
    global _client
    if _client is None:
        _client = QdrantClient(url=settings.qdrant_url, timeout=5)
    return _client


def ensure_collection() -> None:
    existing = [c.name for c in client().get_collections().collections]
    if settings.collection not in existing:
        client().create_collection(
            collection_name=settings.collection,
            vectors_config=VectorParams(size=settings.embedding_dims, distance=Distance.COSINE),
        )


def upsert(point_id: int, vector: list[float], payload: dict) -> None:
    client().upsert(
        collection_name=settings.collection,
        points=[PointStruct(id=point_id, vector=vector, payload=payload)],
        wait=True,
    )


def delete(point_id: int) -> None:
    client().delete(collection_name=settings.collection, points_selector=[point_id], wait=True)


def search(vector: list[float], scope_id: str, limit: int = 5, category: str | None = None,
           status: str | None = "approved"):
    conditions = [FieldCondition(key="scope_id", match=MatchValue(value=scope_id))]
    if status:
        conditions.append(FieldCondition(key="status", match=MatchValue(value=status)))
    if category:
        conditions.append(FieldCondition(key="category", match=MatchValue(value=category)))
    return client().search(
        collection_name=settings.collection,
        query_vector=vector,
        query_filter=Filter(must=conditions),
        limit=limit,
        with_payload=True,
    )


def count() -> int:
    try:
        return client().count(collection_name=settings.collection, exact=True).count
    except Exception:
        return -1


def healthy() -> bool:
    try:
        client().get_collections()
        return True
    except Exception:
        return False
