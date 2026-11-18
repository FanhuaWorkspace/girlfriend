"""Outbox 消费者：把 MySQL 的变更异步同步到 Qdrant。失败可重试。"""
import asyncio
import json
import logging
from datetime import datetime, timedelta

from . import db, embedding, qdrant_store
from .config import settings

log = logging.getLogger("memory.outbox")


def fetch_due(limit: int) -> list[dict]:
    return db.query(
        """
        SELECT id, event_id, aggregate_id, event_type, payload, retry_count
        FROM memory_outbox
        WHERE status = 'pending'
          AND (next_retry_at IS NULL OR next_retry_at <= UTC_TIMESTAMP(3))
        ORDER BY id
        LIMIT %s
        """,
        (limit,),
    )


def mark_processed(event_id: str) -> None:
    db.execute(
        "UPDATE memory_outbox SET status='processed', processed_at=UTC_TIMESTAMP(3) WHERE event_id=%s",
        (event_id,),
    )


def mark_failed(event_id: str, retry_count: int, error: str) -> None:
    delay = min(300, 5 * (2 ** min(retry_count, 6)))
    next_at = datetime.utcnow() + timedelta(seconds=delay)
    db.execute(
        """
        UPDATE memory_outbox
        SET retry_count = retry_count + 1,
            next_retry_at = %s,
            last_error = %s,
            status = CASE WHEN retry_count + 1 >= 10 THEN 'dead' ELSE 'pending' END
        WHERE event_id = %s
        """,
        (next_at, error[:1000], event_id),
    )


def handle(event: dict) -> None:
    payload = event["payload"]
    if isinstance(payload, str):
        payload = json.loads(payload or "{}")
    payload = payload or {}

    if event["event_type"] == "delete":
        qdrant_store.delete(int(payload["memory_id"]))
        return

    content = payload.get("content") or ""
    if not content:
        raise ValueError("empty content")
    vector = embedding.embed(content)
    qdrant_store.upsert(
        int(payload["memory_id"]),
        vector,
        {
            "memory_id": int(payload["memory_id"]),
            "scope_id": payload.get("scope_id"),
            "owner_id": payload.get("owner_id"),
            "category": payload.get("category"),
            "version": payload.get("version"),
            "status": payload.get("status", "approved"),
            "embedding_model": settings.embedding_model,
        },
    )


def run_once() -> dict:
    processed = failed = 0
    for event in fetch_due(settings.max_batch):
        try:
            handle(event)
            mark_processed(event["event_id"])
            processed += 1
        except Exception as exc:  # 单条失败不影响其它事件
            mark_failed(event["event_id"], int(event.get("retry_count") or 0), str(exc))
            failed += 1
            log.warning("outbox event %s failed: %s", event["event_id"], exc)
    return {"processed": processed, "failed": failed}


async def worker() -> None:
    while True:
        try:
            result = run_once()
            if result["processed"] or result["failed"]:
                log.info("outbox cycle %s", result)
        except Exception as exc:  # 循环本身不退出
            log.warning("outbox cycle error: %s", exc)
        await asyncio.sleep(settings.outbox_interval)


def pending_count() -> int:
    rows = db.query("SELECT COUNT(*) AS c FROM memory_outbox WHERE status='pending'")
    return int(rows[0]["c"]) if rows else 0


def dead_count() -> int:
    try:
        rows = db.query("SELECT COUNT(*) AS c FROM memory_outbox WHERE status='dead'")
        return int(rows[0]["c"]) if rows else 0
    except Exception:
        return -1


def retry_dead() -> int:
    return db.execute(
        "UPDATE memory_outbox SET status='pending', retry_count=0, next_retry_at=NULL "
        "WHERE status='dead'"
    )
