"""Project Memory 服务（P3 骨架）：检索 / 读取 / 时间线 / 候选提交 / 审核 / 删除。"""
import json
import os
import logging
import uuid
from contextlib import asynccontextmanager
from datetime import datetime, timezone
from typing import Any

from fastapi import Depends, FastAPI, Header, HTTPException, Query
from pydantic import BaseModel, Field

from . import core, db, embedding, extract, mem0_adapter, outbox, qdrant_store
from .config import settings

logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(name)s %(message)s")
log = logging.getLogger("memory.api")


def require_token(authorization: str | None = Header(default=None)) -> None:
    expected = settings.service_token
    if not expected:
        raise HTTPException(status_code=503, detail="MEMORY_SERVICE_TOKEN 未配置，拒绝服务")
    if authorization != f"Bearer {expected}":
        raise HTTPException(status_code=401, detail="未授权")


def run_retention() -> dict:
    """清理 30 天前软删的记录与旧的删除任务（FK 级联清理版本/证据/审核）。"""
    days = int(os.environ.get("MEMORY_RETENTION_DAYS", "30"))
    rows = db.query(
        "SELECT id FROM memory_records WHERE deleted_at IS NOT NULL "
        "AND deleted_at < UTC_TIMESTAMP(3) - INTERVAL %s DAY",
        (days,),
    )
    for row in rows:
        # 先删向量，避免留下孤儿点
        try:
            qdrant_store.delete(int(row["id"]))
        except Exception as exc:
            log.warning("retention vector delete failed id=%s error=%s", row["id"], exc)
        db.execute("DELETE FROM memory_records WHERE id=%s", (row["id"],))
    jobs = db.execute(
        "DELETE FROM memory_deletion_jobs WHERE created_at < UTC_TIMESTAMP(3) - INTERVAL %s DAY",
        (days,),
    )
    if rows or jobs:
        log.info("retention cleanup records=%d jobs=%d", len(rows), jobs)
    return {"records": len(rows), "jobs": jobs}


async def retention_worker() -> None:
    import asyncio

    while True:
        try:
            run_retention()
        except Exception as exc:
            log.warning("retention failed: %s", exc)
        await asyncio.sleep(6 * 3600)


def _warmup_embedding() -> None:
    try:
        embedding.embed("预热")
        log.info("embedding warmed up")
    except Exception as exc:
        log.warning("embedding warmup failed: %s", exc)


@asynccontextmanager
async def lifespan(app: FastAPI):
    try:
        qdrant_store.ensure_collection()
        log.info("qdrant collection ready: %s", settings.collection)
    except Exception as exc:
        log.warning("qdrant init failed: %s", exc)

    import asyncio
    import threading

    if os.environ.get("MEMORY_WARMUP", "true").lower() == "true":
        threading.Thread(target=_warmup_embedding, daemon=True).start()

    task = asyncio.create_task(outbox.worker()) if settings.outbox_enabled else None
    retention = asyncio.create_task(retention_worker()
                                  if os.environ.get("MEMORY_RETENTION_ENABLED", "true").lower() == "true" else asyncio.sleep(0))
    try:
        yield
    finally:
        if task:
            task.cancel()


app = FastAPI(title="Project Memory", version="0.3.0", lifespan=lifespan)


# ---------------------------------------------------------------- health
@app.get("/health")
def health() -> dict:
    return {
        "status": "UP" if db.ping() else "DEGRADED",
        "components": {
            "mysql": "UP" if db.ping() else "DOWN",
            "qdrant": "UP" if qdrant_store.healthy() else "DOWN",
            "embedding": embedding.status(),
        },
        "collection": settings.collection,
        "points": qdrant_store.count(),
        "outboxPending": outbox.pending_count() if db.ping() else -1,
        "outboxDead": outbox.dead_count() if db.ping() else -1,
        "outboxEnabled": settings.outbox_enabled,
        "mem0": mem0_adapter.status(),
    }


# ---------------------------------------------------------------- models
class SearchRequest(BaseModel):
    query: str
    limit: int = Field(default=5, ge=1, le=20)
    category: str | None = None


class ProposeRequest(BaseModel):
    content: str = Field(min_length=1, max_length=2000)
    category: str = "FACT"
    title: str | None = None
    importance: float = 0.6
    confidence: float = 0.6
    source_type: str = "conversation"
    conversation_id: str | None = None
    message_id: int | None = None
    evidence_excerpt: str | None = None


class FeedbackRequest(BaseModel):
    feedback_type: str = "correction"
    content: str | None = None


class ReviewRequest(BaseModel):
    reason: str | None = None


class ExtractRequest(BaseModel):
    text: str = Field(min_length=1, max_length=4000)
    conversation_id: str | None = None
    message_id: int | None = None
    category: str = "FACT"
    # mem0 的 user_id：我们用 scope 复用之，保持用户隔离
    user_id: str | None = None


class UpdateMemoryRequest(BaseModel):
    content: str = Field(min_length=1, max_length=2000)
    expected_version: int
    change_reason: str | None = None


# ---------------------------------------------------------------- queries
def find_record(public_id: str) -> dict | None:
    rows = db.query("SELECT * FROM memory_records WHERE public_id=%s AND deleted_at IS NULL", (public_id,))
    return rows[0] if rows else None


def enqueue(event_type: str, record: dict, status: str) -> None:
    db.insert_returning_id(
        """
        INSERT INTO memory_outbox (event_id, aggregate_id, event_type, payload, status)
        VALUES (%s, %s, %s, %s, 'pending')
        """,
        (
            str(uuid.uuid4()),
            record["public_id"],
            event_type,
            json.dumps(
                {
                    "memory_id": record["id"],
                    "scope_id": record["scope_id"],
                    "owner_id": record["owner_id"],
                    "category": record["category"],
                    "content": record["content"],
                    "version": record["current_version"],
                    "status": status,
                },
                ensure_ascii=False,
            ),
        ),
    )


# ---------------------------------------------------------------- endpoints
@app.post("/v1/memories/search", dependencies=[Depends(require_token)])
def search(payload: SearchRequest, x_scope_id: str = Header(alias="X-Scope-Id")) -> dict:
    if not db.ping():
        raise HTTPException(status_code=503, detail="mysql unavailable")
    vector = embedding.embed(payload.query)
    hits = qdrant_store.search(vector, x_scope_id, payload.limit, payload.category)

    items: list[dict] = []
    for hit in hits:
        rows = db.query(
            "SELECT public_id, content, category, importance, updated_at FROM memory_records "
            "WHERE id=%s AND status='approved' AND deleted_at IS NULL",
            (int(hit.id),),
        )
        if not rows:  # Qdrant 与 MySQL 不一致时以 MySQL 为准，直接跳过
            continue
        row = rows[0]
        items.append(
            {
                "publicId": row["public_id"],
                "content": row["content"],
                "category": row["category"],
                "importance": float(row["importance"]),
                "score": float(hit.score),
            }
        )
    return {"items": items, "count": len(items)}


@app.post("/v1/memories/extract", dependencies=[Depends(require_token)])
def extract_memories(payload: ExtractRequest, x_scope_id: str = Header(alias="X-Scope-Id"),
                     x_owner_id: int = Header(alias="X-Owner-Id", default=0)) -> dict:
    """对话文本 → Mem0 抽取 → 去重判定 → 落库为候选（pending_review）。"""
    if not settings.mem0_enabled:
        raise HTTPException(status_code=404, detail="mem0 disabled")
    try:
        facts = extract.extract_facts(payload.text, payload.user_id or x_scope_id)
    except Exception as exc:
        raise HTTPException(status_code=503, detail=f"extraction failed: {exc}")

    results = extract.persist_candidates(
        facts,
        scope_id=x_scope_id,
        owner_id=x_owner_id,
        conversation_id=payload.conversation_id,
        message_id=payload.message_id,
        category=payload.category,
    )
    return {
        "extracted": len(facts),
        "stored": sum(1 for r in results if r["publicId"]),
        "skippedDuplicates": sum(1 for r in results if r["verdict"] == "DUPLICATE"),
        "candidates": results,
    }


@app.put("/v1/memories/{public_id}", dependencies=[Depends(require_token)])
def update_memory(public_id: str, payload: UpdateMemoryRequest,
                  x_reviewer: str = Header(alias="X-Reviewer", default="admin")) -> dict:
    """更新记忆内容：乐观锁校验 + 新版本行 + 重新进入待审核。"""
    record = find_record(public_id)
    if not record:
        raise HTTPException(status_code=404, detail="memory not found")
    try:
        core.check_version(payload.expected_version, int(record["current_version"]))
    except core.VersionConflict as exc:
        raise HTTPException(status_code=409, detail=str(exc))

    next_version = int(record["current_version"]) + 1
    db.execute(
        "UPDATE memory_records SET content=%s, status='pending_review', current_version=%s, "
        "lock_version=lock_version+1 WHERE id=%s AND current_version=%s",
        (payload.content, next_version, record["id"], payload.expected_version),
    )
    db.insert_returning_id(
        """
        INSERT INTO memory_versions
            (memory_id, version_number, content, category, change_type, change_reason,
             actor_type, actor_id, approval_status)
        VALUES (%s, %s, %s, %s, 'update', %s, 'human', %s, 'pending_review')
        """,
        (record["id"], next_version, payload.content, record["category"],
         payload.change_reason, x_reviewer),
    )
    return {"publicId": public_id, "version": next_version, "status": "pending_review"}


@app.post("/v1/outbox/retry-dead", dependencies=[Depends(require_token)])
def retry_dead_events() -> dict:
    return {"retried": outbox.retry_dead()}


@app.get("/v1/memories", dependencies=[Depends(require_token)])
def list_memories(status: str | None = None, category: str | None = None, limit: int = 50,
                  x_scope_id: str = Header(alias="X-Scope-Id")) -> dict:
    sql = ("SELECT public_id, category, title, content, status, importance, confidence, "
           "current_version, source_type, conflict_with, created_at, updated_at FROM memory_records "
           "WHERE scope_id=%s AND deleted_at IS NULL")
    params: list[Any] = [x_scope_id]
    if status:
        sql += " AND status=%s"
        params.append(status)
    if category:
        sql += " AND category=%s"
        params.append(category.upper())
    sql += " ORDER BY id DESC LIMIT %s"
    params.append(min(max(limit, 1), 200))
    rows = db.query(sql, tuple(params))
    return {"items": rows, "count": len(rows)}


@app.get("/v1/outbox/dead", dependencies=[Depends(require_token)])
def list_dead_events(limit: int = 50) -> dict:
    rows = db.query(
        "SELECT id, event_id, aggregate_id, event_type, retry_count, LEFT(last_error, 200) AS last_error, "
        "created_at FROM memory_outbox WHERE status='dead' ORDER BY id DESC LIMIT %s",
        (min(max(limit, 1), 200),),
    )
    return {"items": rows, "count": len(rows)}


@app.get("/v1/stats", dependencies=[Depends(require_token)])
def stats() -> dict:
    rows = db.query("SELECT status, COUNT(*) AS c FROM memory_records WHERE deleted_at IS NULL GROUP BY status")
    by_status = {r["status"]: int(r["c"]) for r in rows}
    return {
        "byStatus": by_status,
        "pending": by_status.get("pending_review", 0),
        "approved": by_status.get("approved", 0),
        "outboxPending": outbox.pending_count(),
        "outboxDead": outbox.dead_count(),
        "points": qdrant_store.count(),
    }


class PurgeRequest(BaseModel):
    confirm: str = ""


@app.post("/v1/memories/purge", dependencies=[Depends(require_token)])
def purge_memories(payload: PurgeRequest, x_scope_id: str = Header(alias="X-Scope-Id")) -> dict:
    """清空该 scope 下所有记忆（软删 + 向量删除事件）。必须传 confirm=PURGE。"""
    if payload.confirm != "PURGE":
        raise HTTPException(status_code=400, detail="必须传 confirm=PURGE 才能清空")
    rows = db.query(
        "SELECT id, public_id, scope_id, owner_id, category, content, current_version "
        "FROM memory_records WHERE scope_id=%s AND deleted_at IS NULL",
        (x_scope_id,),
    )
    for record in rows:
        db.execute(
            "UPDATE memory_records SET status='deleted', deleted_at=UTC_TIMESTAMP(3), "
            "lock_version=lock_version+1 WHERE id=%s",
            (record["id"],),
        )
        db.insert_returning_id(
            "INSERT INTO memory_deletion_jobs (memory_id, requested_by, authorization_reference, status, mysql_completed) "
            "VALUES (%s, 'purge', 'bulk', 'pending', 1)",
            (record["id"],),
        )
        enqueue("delete", record, "deleted")
    return {"purged": len(rows)}


@app.get("/v1/memories/{public_id}", dependencies=[Depends(require_token)])
def get_memory(public_id: str) -> dict:
    record = find_record(public_id)
    if not record:
        raise HTTPException(status_code=404, detail="memory not found")
    return record


@app.get("/v1/memories/{public_id}/timeline", dependencies=[Depends(require_token)])
def timeline(public_id: str) -> dict:
    record = find_record(public_id)
    if not record:
        raise HTTPException(status_code=404, detail="memory not found")
    versions = db.query(
        "SELECT version_number, content, change_type, actor_type, approval_status, created_at "
        "FROM memory_versions WHERE memory_id=%s ORDER BY version_number",
        (record["id"],),
    )
    reviews = db.query(
        "SELECT reviewer_id, decision, reason, created_at FROM memory_reviews "
        "WHERE memory_id=%s ORDER BY created_at",
        (record["id"],),
    )
    return {"record": record, "versions": versions, "reviews": reviews}


@app.post("/v1/memories/propose", dependencies=[Depends(require_token)])
def propose(payload: ProposeRequest, x_scope_id: str = Header(alias="X-Scope-Id"),
            x_owner_id: int = Header(alias="X-Owner-Id", default=0)) -> dict:
    public_id = uuid.uuid4().hex[:26]
    record_id = db.insert_returning_id(
        """
        INSERT INTO memory_records
            (public_id, scope_id, owner_id, category, title, content, status,
             importance, confidence, current_version, source_type)
        VALUES (%s, %s, %s, %s, %s, %s, 'pending_review', %s, %s, 1, %s)
        """,
        (public_id, x_scope_id, x_owner_id, payload.category.upper(), payload.title,
         payload.content, payload.importance, payload.confidence, payload.source_type),
    )
    db.insert_returning_id(
        """
        INSERT INTO memory_versions
            (memory_id, version_number, content, category, change_type, actor_type, approval_status)
        VALUES (%s, 1, %s, %s, 'create', 'ai', 'pending_review')
        """,
        (record_id, payload.content, payload.category.upper()),
    )
    if payload.conversation_id or payload.message_id:
        db.insert_returning_id(
            """
            INSERT INTO memory_evidence
                (memory_id, version_id, conversation_id, message_id, source_type, evidence_excerpt)
            VALUES (%s, 1, %s, %s, %s, %s)
            """,
            (record_id, payload.conversation_id, payload.message_id, payload.source_type,
             (payload.evidence_excerpt or payload.content)[:500]),
        )
    # 候选也入向量（pending），便于后续去重命中；检索仍只返回 approved
    try:
        vector = embedding.embed(payload.content)
        qdrant_store.upsert(
            record_id,
            vector,
            {
                "memory_id": record_id,
                "scope_id": x_scope_id,
                "owner_id": x_owner_id,
                "category": payload.category.upper(),
                "version": 1,
                "status": "pending_review",
            },
        )
    except Exception as exc:
        log.warning("index pending failed: %s", exc)
    return {"publicId": public_id, "status": "pending_review"}


@app.post("/v1/memories/{public_id}/approve", dependencies=[Depends(require_token)])
def approve(public_id: str, payload: ReviewRequest, x_reviewer: str = Header(alias="X-Reviewer", default="admin")) -> dict:
    record = find_record(public_id)
    if not record:
        raise HTTPException(status_code=404, detail="memory not found")
    if record["status"] == "approved":
        return {"publicId": public_id, "status": "approved", "noop": True}

    db.execute(
        "UPDATE memory_records SET status='approved', lock_version=lock_version+1 WHERE id=%s",
        (record["id"],),
    )
    db.execute(
        "UPDATE memory_versions SET approval_status='approved', approved_at=UTC_TIMESTAMP(3) "
        "WHERE memory_id=%s AND version_number=%s",
        (record["id"], record["current_version"]),
    )
    db.insert_returning_id(
        "INSERT INTO memory_reviews (memory_id, version_id, reviewer_id, decision, reason) "
        "VALUES (%s, %s, %s, 'approve', %s)",
        (record["id"], record["current_version"], x_reviewer, payload.reason),
    )
    enqueue("upsert", {**record, "status": "approved"}, "approved")
    return {"publicId": public_id, "status": "approved"}


@app.post("/v1/memories/{public_id}/reject", dependencies=[Depends(require_token)])
def reject(public_id: str, payload: ReviewRequest, x_reviewer: str = Header(alias="X-Reviewer", default="admin")) -> dict:
    record = find_record(public_id)
    if not record:
        raise HTTPException(status_code=404, detail="memory not found")
    db.execute("UPDATE memory_records SET status='rejected', lock_version=lock_version+1 WHERE id=%s",
               (record["id"],))
    db.execute(
        "UPDATE memory_versions SET approval_status='rejected' WHERE memory_id=%s AND version_number=%s",
        (record["id"], record["current_version"]),
    )
    db.insert_returning_id(
        "INSERT INTO memory_reviews (memory_id, version_id, reviewer_id, decision, reason) "
        "VALUES (%s, %s, %s, 'reject', %s)",
        (record["id"], record["current_version"], x_reviewer, payload.reason),
    )
    # 拒绝：把候选向量从索引里清掉
    enqueue("delete", record, "rejected")
    return {"publicId": public_id, "status": "rejected"}


@app.post("/v1/memories/{public_id}/feedback", dependencies=[Depends(require_token)])
def feedback(public_id: str, payload: FeedbackRequest) -> dict:
    record = find_record(public_id)
    if not record:
        raise HTTPException(status_code=404, detail="memory not found")
    db.insert_returning_id(
        "INSERT INTO memory_feedback (memory_id, version_id, feedback_type, content) "
        "VALUES (%s, %s, %s, %s)",
        (record["id"], record["current_version"], payload.feedback_type, payload.content),
    )
    return {"publicId": public_id, "status": "recorded"}


@app.delete("/v1/memories/{public_id}", dependencies=[Depends(require_token)])
def delete(public_id: str, x_authorization: str = Header(alias="X-Authorization-Ref", default="")) -> dict:
    record = find_record(public_id)
    if not record:
        raise HTTPException(status_code=404, detail="memory not found")
    db.execute(
        "UPDATE memory_records SET status='deleted', deleted_at=UTC_TIMESTAMP(3), lock_version=lock_version+1 "
        "WHERE id=%s",
        (record["id"],),
    )
    db.insert_returning_id(
        "INSERT INTO memory_deletion_jobs (memory_id, requested_by, authorization_reference, status, mysql_completed) "
        "VALUES (%s, 'api', %s, 'pending', 1)",
        (record["id"], x_authorization),
    )
    enqueue("delete", record, "deleted")
    return {"publicId": public_id, "status": "deleted"}


@app.get("/v1/poc/mem0", dependencies=[Depends(require_token)])
def mem0_poc() -> dict:
    """Mem0 兼容性 PoC：add / search / delete 各一次，返回真实结果或错误。"""
    if not settings.mem0_poc_enabled:
        raise HTTPException(status_code=404, detail="mem0 poc disabled")
    return _mem0_roundtrip("poc-user", "用户正在学习 Rust", "他在学什么")


class Mem0AddRequest(BaseModel):
    text: str = Field(min_length=1, max_length=2000)
    user_id: str = "default"


class Mem0SearchRequest(BaseModel):
    query: str
    user_id: str = "default"
    limit: int = 5


class Mem0DeleteRequest(BaseModel):
    user_id: str = "default"
    memory_id: str | None = None


def _require_mem0():
    if not settings.mem0_enabled:
        raise HTTPException(status_code=404, detail="mem0 disabled")
    try:
        return mem0_adapter.memory()
    except Exception as exc:
        raise HTTPException(status_code=503, detail=f"mem0 init failed: {exc}")


def _mem0_roundtrip(user_id: str, text: str, query: str) -> dict:
    memory = _require_mem0()
    added = memory.add(text, user_id=user_id)
    found = memory.search(query, user_id=user_id)
    memory.delete_all(user_id=user_id)
    return {"ok": True, "added": added, "search": found}


@app.get("/v1/mem0/status", dependencies=[Depends(require_token)])
def mem0_status() -> dict:
    return mem0_adapter.status()


@app.post("/v1/mem0/add", dependencies=[Depends(require_token)])
def mem0_add(payload: Mem0AddRequest) -> dict:
    memory = _require_mem0()
    result = memory.add(payload.text, user_id=payload.user_id)
    return {"ok": True, "result": result}


@app.post("/v1/mem0/search", dependencies=[Depends(require_token)])
def mem0_search(payload: Mem0SearchRequest) -> dict:
    memory = _require_mem0()
    result = memory.search(payload.query, user_id=payload.user_id, limit=payload.limit)
    return {"ok": True, "result": result}


@app.post("/v1/mem0/delete", dependencies=[Depends(require_token)])
def mem0_delete(payload: Mem0DeleteRequest) -> dict:
    memory = _require_mem0()
    if payload.memory_id:
        memory.delete(payload.memory_id)
    else:
        memory.delete_all(user_id=payload.user_id)
    return {"ok": True}







