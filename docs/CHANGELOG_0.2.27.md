# 0.2.27 Alpha — Changes since 0.2.26

## Signal compatibility

- Automatic running now checks section occupancy through Create's train-aware signal query. This allows occupancy exposed by addons such as Create Simurail and Create: Loconautics through that query to participate in the physical train's stop decision.
- The query excludes the requesting consist while retaining other trains' occupancy and the physical railway reservation ledger.
- Consists without a published Create train identity can still query signals. Routes without signals do not require a published identity.
- Physical occupancy projections are refreshed before automatic driving, reducing false blockage caused by an outdated proxy footprint after a section is cleared or a consist changes.

## Signal update efficiency

- Server-side occupancy updates and client synchronization are now separate. Intermediate pre-drive states are not broadcast; the post-drive phase sends the final signal state only when it differs from the last sent state.
- Reuse consist checks within a tick, with revalidation when the consist snapshot changes or native train identities may have been rebuilt.
- Index route reservations by consist owner and reuse immutable membership snapshots. Renewing an unchanged reservation no longer scans all reservations or rebuilds its membership snapshot.
- Keep the lightweight occupancy republication required after Create clears its native signal sets. Signal detection and driving decisions still update every tick.

## Scope and validation

- This update improves how Physical Railways reads addon signal occupancy. It does not establish complete two-way compatibility for addon reservations, couplers, consist control or schedules.
- Offline regressions passed: 56 signal-ledger/control assertions, 17 signal-query assertions, and 319 runtime-order/boundary checks, alongside the full build. Additional loaded-server signal fixtures compile but were not executed in this update.
- No client or server was started for this update. Actual addon mixed running, multiplayer, save/reload behavior and performance gains still need in-game validation; no FPS or server tick-time improvement is claimed.
- This remains an unstable Alpha build. Back up existing worlds before updating. Update both client and server.

Minecraft 1.21.1 · NeoForge · Create 6.0.10 · Sable 2.0.x.

---

# 0.2.27 Alpha — 相对 0.2.26 的更新

## 信号兼容

- 自动运行改用 Create 按列车身份查询区段占用的接口。Create Simurail、Create: Loconautics 等附属模组通过该接口提供的占用，现在可以进入物理列车的停车判断。
- 查询排除当前编组自身，同时保留其他列车的占用和物理铁路原有的预约账本。
- 尚未发布 Create 列车身份的编组仍可查询信号；没有信号的路线不再依赖身份发布。
- 自动驾驶前刷新物理占用投影，减少区段清空或编组变化后，旧代理占用造成的误停车。

## 信号更新效率

- 分离服务端占用更新和客户端同步。驾驶前的中间状态不再广播，驾驶后只在最终信号状态相对上次发送发生变化时同步。
- 同一 tick 内复用编组检查结果；编组快照变化或原生身份可能重建时重新核对。
- 按编组所有者索引区段预约并复用不可变成员快照。预约成员不变时，续期不再遍历全部预约或重建成员快照。
- 保留 Create 清空原生信号集合后所需的轻量占用重发布，信号检测和驾驶判断仍逐 tick 更新。

## 范围与验证

- 本次改进的是物理铁路读取附属模组信号占用的路径，不代表第三方预约、车钩、编组控制和时刻表已完成双向兼容。
- 离线回归通过：信号账本与控制 56 项断言、信号查询 17 项断言、运行时序与边界 319 项检查，以及完整构建。新增服务端信号测试用例已编译，本轮未执行。
- 本轮没有启动客户端或服务器。实际混跑、多人、保存重进和性能收益仍需游戏验收，不承诺具体帧率或服务器 tick 耗时提升。
- 仍为不稳定的 Alpha 测试版本。更新已有存档前请备份，客户端和服务端均需更新。

Minecraft 1.21.1 · NeoForge · Create 6.0.10 · Sable 2.0.x。
