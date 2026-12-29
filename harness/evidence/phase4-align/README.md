# Phase 4 Harness 防线补强、治理收口与课程报告校准实测 · 2026-12-29

- 分支：`contract/align-verify-and-report`（基于已同步至 `origin/main` 的 `main` 提交 `002bbc2`，不动业务代码）
- 校验环境：Harness 隔离 PG16 容器 + 增强后的 `./harness/run check` + `./harness/run verify all` + `./harness/run down`

## 1. 本阶段交付内容

1. **Harness 检验防线补强**：
   - 新增 [check_openapi_coverage.py](../../scripts/check_openapi_coverage.py)，解析 `harness/tests/contracts/openapi/home-care.json` 与 `backend/src/main/java/com/homecare` 下所有 `@RestController` 映射，实测 `59/59` 端点 100% 匹配（0 缺失、0 冗余）。
   - 更新 [run.py](../../scripts/run.py) 的 `check` 流程：接入 `check_openapi_coverage.py`，并在非 `main`/`develop` 分支自动执行真实分支 `bash harness/scripts/check-ownership.sh`（同时保留合成仓库单测 `check_ownership.py`），并更新 [harness/README.md](../../README.md)。
2. **治理、ADR 评审索引与四成员签认核对清单**：
   - 更新 [docs/decisions/README.md](../../../docs/decisions/README.md) 与 [docs/decisions/review.md](../../../docs/decisions/review.md)：严格区分“已实装并通过自动化验收”与“小组评审定稿”，如实保持 `ADR-003`–`006` 为 `Proposed`、`ADR-001` 标注 `Spring Boot 3.2.5` 版本微调待确认。
   - 新增 [member-signoff.md](../../acceptance/member-signoff.md)（并从 [acceptance/README.md](../../acceptance/README.md) 索引），汇总 M1–M4 四模块核对要点与 ADR 签认表，全部明确标为**待成员本人签认**（未代签）。
   - 同步更新 [T04-platform-gaps.md](../../tasks/T04-platform-gaps.md)、[tasks/README.md](../../tasks/README.md) 与 [status.md](../../status.md)。
3. **课程报告终版校准与 `report/dist/` 三件套重生**：
   - 校准 [03-business-process.md](../../../report/chapters/03-business-process.md)、[04-requirements-model.md](../../../report/chapters/04-requirements-model.md)、[05-data-modeling.md](../../../report/chapters/05-data-modeling.md)（27 张真实生产表逐列核对）、[06-process-modeling.md](../../../report/chapters/06-process-modeling.md)、[07-feasibility.md](../../../report/chapters/07-feasibility.md)、[08-architecture.md](../../../report/chapters/08-architecture.md)、[09-implementation.md](../../../report/chapters/09-implementation.md)（补齐新版三端 1440×960 截图 `fig-9-8`–`fig-9-10` 与标注版本的 M4 历史截图 `fig-9-11`–`fig-9-12`，如实声明残余局限与待签认项），同步更新 [figure-table-registry.md](../../../report/assets/figure-table-registry.md)、[report/README.md](../../../report/README.md)、[gap-and-consistency.md](../../../report/gap-and-consistency.md) 与 [dist/README.md](../../../report/dist/README.md)。
   - 在本地重新生成 `report/dist/` 三件套（Git 忽略产物）：
     - `home-care-database.sql` / `home-care-database-four-modules.sql`（26,895 字节，27 张生产表 + 合成种子，洁净 PG16 导入与 4 模块约束校验通过）
     - `组名——系统分析大作业项目报告.docx`（5.5 MB，保留封面与目录域，内嵌 29 张图表与 17 张数据表）
     - `home-care-source.zip`（651 个文件，0 个 `node_modules`/`.git`/`target`/`.runtime`/`runs` 泄漏）

## 2. 实测结果摘要

| 检查项 | 命令 | 结果 |
|---|---|---|
| OpenAPI 端点覆盖 | `python3 harness/scripts/check_openapi_coverage.py` | **PASS**（59/59 matched, 0 missing, 0 extra） |
| 增强后工程全检 | `./harness/run check` | **PASSED**（Maven 50 项 + 27 表约束/导出 + Vite 构建 + 契约 + OpenAPI 59/59 + M2 领域 + 链接 + 合成与真实分支所有权全通过） |
| 全量 HTTP 集成 | `./harness/run verify all` | **7/7 PASSED**（E1–E7 真实 HTTP + PG16） |
| 链接与图表总账 | `python3 harness/scripts/check_links.py` | **PASS**（46 个登记资产，145+ 篇文档，0 问题） |
| 环境清理 | `./harness/run down` | **PASSED** |

## 3. 尚未完成的人工事项

- 四位成员本人独立验收与 `ADR-001`（`3.2.5` 微调）/`ADR-003`–`006` 签认（见 [member-signoff.md](../../acceptance/member-signoff.md)）。
- 提交课程报告前在 Word/WPS 中填写封面班级/成员信息并右键更新目录域。
