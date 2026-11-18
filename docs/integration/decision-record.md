# 决策记录与资源核验（decision-record）

| 项 | 值 |
|---|---|
| 阶段 | P0（追加） |
| 日期 | 2026-11-18 |
| 触发 | 用户对 G1/G2/G3 的答复 |

---

## 1. 已确定的技术路线

| 编号 | 决策 | 影响 |
|---|---|---|
| **D1** | Project Memory 作为**独立服务**（不是嵌入模块） | 新增一个进程/容器；Girlfriend 只通过 REST 调用；不跨库直连 |
| **D2** | 使用 **Mem0 OSS sidecar**（Python + FastAPI 包装） | 新增 Python 运行时；需处理 Mem0 历史默认 SQLite 的问题 |
| **D3** | Embedding 用**本地 BGE-M3** → **已改为 bge-small-zh-v1.5（512 维）** | 内存从 ~1.25 GB 降到 ~150 MB，宿主可承受；语义质量略降，P3 用真实数据对比 |
| **D3.1** | 推理方式：**onnxruntime + tokenizers 直推本地 ONNX**（模型取自 `hf-mirror` 的 `Xenova/bge-small-zh-v1.5`） | fastembed 的模型源 `storage.googleapis.com` 返回 403，无法下载；直推方案 0.69s 首调用、~50–100ms 后续 |

组合后的目标形态：

```
Girlfriend (Java 25)
   │ REST
   ▼
memory-service (Python/FastAPI)  ── Mem0 OSS
   │                    │
   ├── MySQL 8.4（权威）  ├── Qdrant（向量）
   └── BGE-M3（本地推理，1024 维）
```

---

## 2. 宿主机资源实测（2026-11-18 09:40）

| 指标 | 数值 |
|---|---|
| 总内存 | 3,884 MB |
| 已用 / 可用 | 2,004 MB / **1,880 MB** |
| Swap | 2,559 MB（其中 463 MB 已被占用） |
| 磁盘可用 | 9.6 GB |
| CPU | 2 vCPU |

现有占用：

| 组件 | 实测内存 |
|---|---|
| girlfriend-app | 258 MB |
| girlfriend-mysql | 285 MB |
| girlfriend-napcat | 216 MB |
| Mailu（9 容器合计） | ≈ 494 MB |
| 系统 + 其它 | ≈ 750 MB |

---

## 3. 新组件的内存预算

| 方案 | Mem0/FastAPI | Qdrant | BGE-M3 推理 | 合计新增 | 可行性 |
|---|---|---|---|---|---|
| BGE-M3 **fp32** | 300 MB | 200 MB | ~2,300 MB | **≈2.8 GB** | ❌ 不可能 |
| BGE-M3 **fp16** | 300 MB | 200 MB | ~1,200 MB | **≈1.7 GB** | ⚠️ 几乎吃满可用内存 |
| BGE-M3 **ONNX int8** | 300 MB | 200 MB | ~750 MB | **≈1.25 GB** | ⚠️ 理论可行，风险高 |
| 换 bge-small-zh（512 维） | 300 MB | 200 MB | ~150 MB | **≈0.65 GB** | ✅ 安全 |

### 关键结论

1. **fp32 的 BGE-M3 在这台机器上不可行**（单模型就要 2.3 GB）。
2. int8 ONNX 是唯一能保留 BGE-M3 的形态，但要用掉可用内存的 **约 2/3**，而：
   - 当前 swap 已占用 463 MB，说明系统本来就有内存压力；
   - Mailu 在收信高峰会波动；
   - 2 vCPU 上 BGE-M3 单条 embedding 预计 **300–800 ms**（需实测）。
3. 因此 **D3 存在执行风险**，需要在 P1 开始前再确认一次。

---

## 4. 建议

| 选项 | 说明 | 风险 |
|---|---|---|
| **A（推荐）** | 保留独立服务 + Mem0 + Qdrant，但 embedding 换成 **bge-small-zh-v1.5**（512 维，~150 MB） | 低；语义质量略降 |
| B | 坚持 BGE-M3，用 **ONNX int8 + 限 1 线程 + 严格 mem_limit** | 中高；需先做 24h 压测，Mailu 有被 OOM 波及风险 |
| C | BGE-M3 放**另一台机器**或改用外部 embedding API | 低；需要额外资源/费用 |

---

## 5. 对 P1 的影响

无论选 A/B/C，以下 P1 工作**都要先做**：

1. 正式库表设计（`memory_versions` / `memory_evidence` / `memory_reviews` / `memory_outbox` / scope）。
2. memory-service 骨架（FastAPI + 健康检查 + 只读接口）。
3. Compose 编排（新服务 + Qdrant，含 `mem_limit` 与日志轮转）。
4. 降级链路：memory-service 不可用时 Girlfriend 继续用现有关键词检索。

**embedding 方案（A/B/C）只影响 P2 的向量检索部分，不阻塞 P1。**
