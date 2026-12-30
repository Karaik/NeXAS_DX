/**
 * BHE 单机体 initializer 武装补齐包。
 *
 * <p>先补齐缺失武装，待角色定制和素材表扩宽完成后，再给九人的初始器绑定本人动作和语音。
 * 原有武装索引和重置规则由上游保留。</p>
 *
 * <p>当前模板来源固定为真实 BSDX 二进制资源：
 * `src/main/resources/game/bsdx/mek/Zako116a.mek` 与
 * `src/main/resources/game/bsdx/waz/Zako116a.waz`。
 * 2026-04-19 动态验证发现，BHE initializer skill 转换后会在目标引擎中触发
 * `std::length_error("vector<T> too long")`；BSDX 原生 Zako116a initializer skill
 * 原样追加到 Tsukuyomi 的武装 hover 演示中也会崩溃。{@link EnsureInitializerWeaponStep}
 * 复用 BSDX 武装行，保留 screen/change/blur 和两条 SE，移除模板机体的姿势和语音。</p>
 *
 * <p>{@link InitializerPresentation} 将临时站姿换成本人的动作，在第 3 帧请求本人语音，
 * 并重建这一条武装的素材预载。蒼保留 BHE 动作与语音，由 SouWeaponRoster 将初始器放在 FC 后、FEI 前。
 * {@link com.giga.nexas.transfer.util.InitializerRadialLines} 独立检查各阶段，只补缺少的集中线。</p>
 */
package com.giga.nexas.transfer.bhe2bsdx.meka.initializer;
