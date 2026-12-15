# 用户手动校验包（2026-11-13）

> 本页的通过项和待办对应文中所列构建。　[按时间回溯](progress.md) · [按角色查阅](README.md) · [后续交付对照](pipeline-performance-20261215.md)

用户明确要求准备并保留可直接打开的完整游戏。已复用aa9b5cf56对应最新构建run_20261113_101044_989_087ad924，不重跑pipeline。

游戏目录：`D:\Code\NeXAS_DX\target\bhe-playable-runtime\user-validation-20261113-24\game`；打开其中`BaldrSky.exe`。完整28份输入5805717317B，prepare已核源与副本内容。EXE为1ac677…，PAC为18fdc37f…，与build.json一致。

这份case保持prepared，没有launch.lock，助手未启动游戏或自动回收会话；用户已明确要求保留，根目录KEEP_FOR_USER.txt记录此要求。在用户确认手动校验结束前，不自动运行一次性harness或清除本包。用户直接打开EXE时使用游戏常规存档机制；case中的docs私有存档只供隔离launcher使用。

小文本身份记录位于src/test/resources/bhe-runtime-evidence-20261113/user-validation-package.json，不提交游戏二进制。仅完成完整目录准备，不代表新增技能或整包实机验收通过；原目标仍暂停，不借此恢复其他改造。
