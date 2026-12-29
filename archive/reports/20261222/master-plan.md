# Home-Care 全仓文档整理与论文装配总方案（Master Plan）

本方案面向《系统分析大作业项目报告.docx》的 9 章交付与三件套打包，采用“**四层单向信息流 + 章节驱动**”模式，在不破坏现有代码与 Harness 校验脚本的前提下完成全仓文档收口与报告装配。

## 执行进度总览

- [x] **Phase 0：目录重构与基线固化** — 建立 `report/{00-control,chapters,assets,raw,dist}`，旧分模块素材无损迁入 `report/raw/`，写入只读模板，全仓 0 断链。
- [x] **Phase 1：全仓文档收口与规则对齐** — 统一 `contracts/README.md` 图表编号规则、更新 `docs/git-branch-handbook.md`、复跑 `check_links.py` 与 `check_ownership.py`。
- [x] **Phase 2：工程真值锚定（第 5 章 + 第 8 章）** — 基于 `database/m1~m3/*.sql`（18 表）与 M4 参考 SQL（9 表）完成第 5 章正文与 ER 图源；基于物理统一后的 `docs/architecture.md`、`docs/flows.md`、`docs/adr/` 与真实依赖版本完成第 8 章正文与架构图源。
- [x] **Phase 3：上游分析与建模统一（第 1–4、6–7 章）** — 已以第 5、8 章术语和实体为锚点，完成第 1–4 章与第 6–7 章正文定稿及全部 11 份建模图源（`fig-2-1` 至 `fig-6-4`），并通过 0/1 层 DFD 平衡核对。
- [x] **Phase 4：真实系统运行取证（第 9 章）** — 已归集 2026-12-22 物理统一后的 6 张 1440×900 真实 Playwright 界面截图与 1 张 M2 领域验证图至 `report/assets/screenshots/fig-9-1~9-7.png`，完成第 9 章正文定稿与表 9-1 未实现功能声明。
- [x] **Phase 5：模板局部填写、排版核验与三件套出包** — 已通过 Mermaid 渲染全部 17 张高清 PNG 存入 `report/assets/diagrams-img/`，装配生成 60 页正式报告 `report/dist/组名——系统分析大作业项目报告.docx`（含自动目录域、24 张图、16 张表并完成 PDF 目检），并同步导出 `home-care-database.sql` 与 `home-care-source.zip` 三件套。

## 四层单向信息流边界

1. **L1 工程真相层（只读）**：`backend/`、`frontend/`、`database/`、`harness/`
2. **L2 规范设计层（只读引用）**：`docs/`、`contracts/`
3. **L3 报告装配层（唯一写稿区）**：`report/00-control/`、`report/chapters/01~09`、`report/assets/`、`report/raw/`（历史只读）
4. **L4 最终交付层（打包出口）**：`report/dist/`（`.docx` + `home-care-database.sql` + `home-care-source.zip`）
