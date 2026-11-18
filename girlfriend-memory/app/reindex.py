"""全量重建 Qdrant 索引：从 MySQL 的 approved 记忆重新生成向量。

用法（在 memory-service 容器内）：
    python -m app.reindex
"""
import logging

from . import db, embedding, qdrant_store

log = logging.getLogger("memory.reindex")
logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(message)s")


def run() -> dict:
    qdrant_store.ensure_collection()
    rows = db.query(
        "SELECT id, public_id, scope_id, owner_id, category, content, current_version "
        "FROM memory_records WHERE status='approved' AND deleted_at IS NULL ORDER BY id"
    )
    log.info("rebuilding %d memories", len(rows))
    ok = failed = 0
    for row in rows:
        try:
            vector = embedding.embed(row["content"])
            qdrant_store.upsert(
                int(row["id"]),
                vector,
                {
                    "memory_id": int(row["id"]),
                    "scope_id": row["scope_id"],
                    "owner_id": row["owner_id"],
                    "category": row["category"],
                    "version": row["current_version"],
                    "status": "approved",
                },
            )
            ok += 1
        except Exception as exc:
            failed += 1
            log.warning("reindex %s failed: %s", row["public_id"], exc)

    db.execute(
        """
        INSERT INTO memory_index_state (collection_name, embedding_model, dimensions, status, last_rebuild_at)
        VALUES (%s, %s, %s, 'ready', UTC_TIMESTAMP(3))
        ON DUPLICATE KEY UPDATE
            embedding_model=VALUES(embedding_model),
            dimensions=VALUES(dimensions),
            status='ready',
            last_rebuild_at=VALUES(last_rebuild_at)
        """,
        (qdrant_store.settings.collection, embedding.settings.embedding_model, embedding.settings.embedding_dims),
    )
    result = {"ok": ok, "failed": failed, "points": qdrant_store.count()}
    log.info("reindex done: %s", result)
    return result


if __name__ == "__main__":
    print(run())
