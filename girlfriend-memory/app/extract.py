"""抽取链路：用 Mem0 从对话文本抽取事实，再以 MySQL 为权威落库为候选。

注意：Mem0 只作为"抽取器 + 相似度辅助"，其向量集合在使用后清空，避免出现两套记忆。
"""
import logging
import uuid

from . import core, db, embedding, mem0_adapter, qdrant_store

log = logging.getLogger("memory.extract")


def extract_facts(text: str, user_id: str) -> list[str]:
    memory = mem0_adapter.memory()
    result = memory.add(text, user_id=user_id)
    facts = [r.get("memory", "") for r in result if r.get("event") in ("ADD", "UPDATE")]
    # 清空 mem0 的临时存储：权威数据在 MySQL，向量只保留 memory_v1
    try:
        memory.delete_all(user_id=user_id)
    except Exception as exc:  # 清空失败不影响主流程
        log.warning("mem0 cleanup failed: %s", exc)
    kept = []
    for fact in facts:
        if not core.should_store(fact):
            continue
        if core.is_meta_instruction(fact):
            log.info("skip meta instruction: %s", fact[:40])
            continue
        kept.append(fact)
    return kept


def persist_candidates(
    facts: list[str],
    scope_id: str,
    owner_id: int,
    conversation_id: str | None = None,
    message_id: int | None = None,
    category: str = "FACT",
) -> list[dict]:
    created: list[dict] = []
    for fact in facts:
        verdict = "NEW"
        vector = None
        conflict_id = None
        normalized = core.normalize_content(fact)
        # 1) 先做精确匹配（便宜且确定）
        try:
            rows = db.query(
                "SELECT public_id FROM memory_records WHERE scope_id=%s AND deleted_at IS NULL "
                "AND status IN ('pending_review','approved') AND content=%s LIMIT 1",
                (scope_id, normalized),
            )
            if rows:
                created.append({"content": fact, "verdict": "DUPLICATE", "publicId": None})
                continue
        except Exception as exc:
            log.warning("exact dedupe failed: %s", exc)

        # 2) 再做语义去重（候选也已入向量，所以能比到 pending）
        try:
            vector = embedding.embed(fact)
            hits = qdrant_store.search(vector, scope_id, limit=3, status=None)
            live = [h for h in hits if _is_live(h)]
            if live:
                verdict = core.similarity_verdict(float(live[0].score), len(normalized))
                if verdict == "POSSIBLE_CONFLICT":
                    conflict_id = int(live[0].id)
        except Exception as exc:  # 向量不可用时仍允许入库（标记未去重）
            log.warning("dedupe skipped: %s", exc)
            verdict = "UNDEDUPED"

        if verdict == "DUPLICATE":
            created.append({"content": fact, "verdict": verdict, "publicId": None})
            continue

        public_id = uuid.uuid4().hex[:26]
        record_id = db.insert_returning_id(
            """
            INSERT INTO memory_records
                (public_id, scope_id, owner_id, category, content, status, importance, confidence,
                 current_version, source_type, conflict_with)
            VALUES (%s, %s, %s, %s, %s, 'pending_review', 0.6, 0.6, 1, 'conversation', %s)
            """,
            (public_id, scope_id, owner_id, category.upper(), fact, conflict_id),
        )
        db.insert_returning_id(
            """
            INSERT INTO memory_versions
                (memory_id, version_number, content, category, change_type, actor_type, approval_status)
            VALUES (%s, 1, %s, %s, 'create', 'ai', 'pending_review')
            """,
            (record_id, fact, category.upper()),
        )
        if conversation_id or message_id:
            db.insert_returning_id(
                """
                INSERT INTO memory_evidence
                    (memory_id, version_id, conversation_id, message_id, source_type, evidence_excerpt)
                VALUES (%s, 1, %s, %s, 'conversation', %s)
                """,
                (record_id, conversation_id, message_id, fact[:500]),
            )
        created.append({"content": fact, "verdict": verdict, "publicId": public_id})
        # 候选也入向量（status=pending_review），这样重复的候选能被下一轮去重命中
        if vector is not None:
            try:
                qdrant_store.upsert(
                    record_id,
                    vector,
                    {
                        "memory_id": record_id,
                        "scope_id": scope_id,
                        "owner_id": owner_id,
                        "category": category.upper(),
                        "version": 1,
                        "status": "pending_review",
                    },
                )
            except Exception as exc:
                log.warning("index pending failed: %s", exc)
    return created
def _is_live(hit) -> bool:
    """去重前回查 MySQL：孤儿向量（记录已删）不算重复，并顺手清理。"""
    try:
        rows = db.query(
            "SELECT 1 FROM memory_records WHERE id=%s AND deleted_at IS NULL LIMIT 1",
            (int(hit.id),),
        )
        if rows:
            return True
        qdrant_store.delete(int(hit.id))
        return False
    except Exception:
        return False

