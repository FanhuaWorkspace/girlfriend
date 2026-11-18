"""记忆核心逻辑：去重判定、版本校验、抽取结果落库。

设计原则（P4 决策）：
* MySQL（memory_records）是唯一权威；
* Mem0 只负责"从文本里抽取事实"和"相似度辅助"，不保存权威数据；
* 向量只保留一套（memory_v1），mem0 自己的 collection 不作为检索路径。
"""
from typing import Literal

# 相似度阈值：>= DUP 认为重复；>= CONFLICT 认为可能冲突（同一主题、不同内容）
DUP_THRESHOLD = 0.92
CONFLICT_THRESHOLD = 0.80

Verdict = Literal["DUPLICATE", "POSSIBLE_CONFLICT", "NEW"]


class VersionConflict(Exception):
    """乐观锁冲突：调用方持有的版本号已过期。"""

    def __init__(self, expected: int, current: int):
        self.expected = expected
        self.current = current
        super().__init__(f"version conflict: expected {expected}, current {current}")


def similarity_verdict(score: float, dup: float = DUP_THRESHOLD, conflict: float = CONFLICT_THRESHOLD) -> Verdict:
    """根据与已有记忆的最高相似度给出判定。"""
    if score >= dup:
        return "DUPLICATE"
    if score >= conflict:
        return "POSSIBLE_CONFLICT"
    return "NEW"


def check_version(expected: int, current: int) -> None:
    if expected != current:
        raise VersionConflict(expected, current)


def normalize_content(text: str) -> str:
    return " ".join((text or "").split()).strip()


def should_store(text: str, min_length: int = 4) -> bool:
    """过滤空内容与过短碎片，避免把语气词写进记忆。"""
    normalized = normalize_content(text)
    if len(normalized) < min_length:
        return False
    if normalized in {"好的", "嗯嗯", "哈哈", "收到", "是的"}:
        return False
    return True
