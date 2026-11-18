# 依赖审计（dependency-audit）

| 项 | 值 |
|---|---|
| 阶段 | P0 |
| 日期 | 2026-11-18 |
| 目的 | 核对目标技术栈在本项目的可用性与代价 |

---

## 1. 目标依赖 vs 现状

| 依赖 | 目标用途 | 现状 | 结论 |
|---|---|---|---|
| MySQL 8.4 | 权威记忆库 | ✅ 已运行（容器，未暴露宿主端口） | 可直接用 |
| Qdrant | 向量索引 | ❌ 未部署 | 需新增容器 |
| Mem0 OSS | 抽取/检索/去重 | ❌ 未引入 | **Python 库**，Java 进程无法直接引用 |
| Embedding Provider | 向量化 | ❌ 未配置 | **必须新增决策** |
| DeepSeek API | LLM | ✅ 已接入（`deepseek-flash`） | 注意：**DeepSeek 无 embedding 接口** |
| Java 21 | 运行时 | ⚠️ 实际 **25** | 以代码为准，文档需更新 |
| Python 3.x | 运行 Mem0 | 服务器有 `python3`（系统包） | 可运行，但需独立虚拟环境 |
| FastAPI | Mem0 包装成服务 | ❌ 未实现 | 若走 sidecar 路线需新建 |

---

## 2. 关键阻塞：Mem0 与 Java 的运行时错配

Mem0 OSS 是 Python 包。三条可行路线：

| 路线 | 做法 | 代价 | 风险 |
|---|---|---|---|
| **A. 不用 Mem0** | 在 Java 内自己实现抽取/去重/版本，向量用 Qdrant HTTP API | 无新运行时；工作量中等 | 需要自己写语义去重 |
| **B. Python sidecar** | 新容器跑 FastAPI + Mem0，Girlfriend 通过 REST 调用 | +1 容器（约 200–400 MB）、+1 套部署/监控 | Mem0 历史默认 SQLite，违反"无未管理 SQLite" |
| **C. 只用 Mem0 的检索** | sidecar 仅做 embedding + Qdrant 检索，业务仍在 Java | 中等 | 仍需 Python 运行时 |

**建议 A**：与现有 Java 技术栈一致、不引入第二个运行时、资源可控；代价是放弃 Mem0 的现成能力（但目标文档只说"负责"，未强制）。

---

## 3. Embedding Provider 决策（必须先定）

| 选项 | 说明 | 资源/成本 | 适配性 |
|---|---|---|---|
| 本地 ONNX（如 bge-small-zh） | 进程内推理，无外部调用 | 需 ~300–500 MB 内存或独立小容器 | 隐私最好，但 3.8 GB 宿主压力大 |
| 第三方 embedding API（如硅基流动 / OpenAI） | HTTP 调用 | 按量计费，几乎不占内存 | 最简单；需多一个 Key |
| DeepSeek | — | **不支持 embeddings** | 不可用 |

> 这一项不定，Qdrant 侧的维度、索引重建策略都无法确定。

---

## 4. 资源预算（新增组件）

| 组件 | 预估内存 | 说明 |
|---|---|---|
| Qdrant | 150–300 MB | 单机、数据量小（< 1 万向量）可压到 150 MB |
| Mem0 sidecar（若选 B） | 200–400 MB | Python + 依赖 |
| 本地 embedding（若选本地） | 300–500 MB | 与 app 同容器则挤占 JVM |
| **合计（最坏）** | **~1.2 GB** | 宿主当前可用约 1.9 GB，且与 Mailu 共享 |

结论：**不能同时上 Qdrant + Mem0 sidecar + 本地 embedding**，必须至少砍掉一项。

---

## 5. 版本兼容核查清单（P1 前完成）

- [ ] Mem0 OSS 版本的 Python 要求与向量库适配（若选 B）
- [ ] Qdrant 镜像版本与 Java 客户端（或直接 REST）
- [ ] embedding 模型维度与 Qdrant collection 配置一致
- [ ] 现有 MySQL 8.4 与新增表的字符集/排序规则一致
- [ ] Spring Boot 4.1.2 下新增依赖的兼容性（避免再出现 Boot 4 模块拆分问题）
