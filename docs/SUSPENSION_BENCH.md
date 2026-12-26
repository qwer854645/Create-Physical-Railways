# 垂向悬挂试验 A

日期：2026-12-26。实验已接线，并执行一次独立客户端台架试验；本次稳定性未通过，原生限位方向和车型间隙仍未完整验收。

## 历史依据

- e3dc810 的早期 pivot 开放垂向，行程 [-.06,.04]，setMotor(0,300,35,20000)，并开放两角度行程。
- 4e750df 改成刚性垂向承载，提交说明是稳定车体支承。
- 46adb04 明确记录多架车体在下方牵引冲量下侧摆，因此锁定侧滚/俯仰并增强偏航回正。不能据此断言垂向弹簧是唯一失败原因。

## 接口核查

固定核查 Sable mc1.21.1-2.0.6-neoforge 的 joints.rs/Cargo.lock 与其 Rapier 依赖 38e92f117590862481a53df6fc69a5d893e29186。

setConstraintMotor 调用 set_motor_position，未切换模型；Rapier JointMotor 默认 AccelerationBased，最大冲量为 max_force*dt。此 API 没有公开 force-based 切换，故不把 k=mω² 直接传入原生电机。

本试验使用显式弹簧力 F=k*q+c*qdot，对上车体与下架施加相反世界冲量并转换到各自局部坐标。q=(下锚点-上锚点)·关节上方向；qdot 包含各锚点相对质心的角速度。原生 LINEAR_Y 仅设置行程，不设该轴 motor。弹簧作用不抵消或重设重力。

这是对计划中“优先原生弹簧”的明确调整：公开 API 的默认质量归一化语义不符合本轮固定力刚度试验，因此选用显式力验证；不修改 Sable 原生库，也不把加速度型 motor 的数值包装成牛顿/米。

## 当前范围

- 只移除 pivot 的 LINEAR_Y 硬锁；侧滚/俯仰与偏航规则保持原样，双点轨道导向保持。
- BENCH 试验数值：设计质量 256，频率 2.5 Hz，阻尼比 .9，压缩/伸长各 1/32 格，力上限 50000。它们是台架种子，不是推荐的正式默认值。
- 设计质量不取实时车重，装货不会自动增硬；下架质量不混入设计车体承载。
- 没有多架总预算和姿态柔化；一个车体多架只开启其中一架可能被其他硬关节阻止位移。当前优先测试单架，不能据此宣称多架悬挂完成。
- 力作用仍在脱轨/制动时保持，缺少有效物理体或 joint 时不读取；异常进入既有故障隔离。

## 显式启用

只在独立测试存档选择一个转向架。开发客户端参数：`gradlew.bat runClient --offline -PverticalSuspensionBogie=<下架 UUID>`。此文档不是启动指令授权，本轮不自动执行。

Unit 初始化时将该安装座 VerticalSuspensionBench=1 持久化；其他旧车缺字段仍刚性。移除 JVM 参数不会把已启用且已压缩车辆硬切回刚性，避免重进弹射。当前不提供运行中关闭/调参界面。不要在重要存档批量启用；正式迁移、禁用和车型间隙预检仍未完成。

开启既有 detailedLogging 后，pivot 诊断包含 suspension、displacement、relativeSpeed 和 springForce。瞬时位移与速度不另写入存档，中位仍取原名义锚点。

## 验证层次

- SuspensionCheck 以显式线性模型检查回正符号、阻尼、力上限、质量增加时静态下沉和非法参数；不是 Rapier 求解结果。
- TrainRuntimeCheck 检查锚点角速度换算、两端冲量调用和无传送路径；不是实际动量守恒或限位方向验收。
- 下一次实机先使用单架轻载台架，在无动力下观察沉降、扰动衰减、限位正负和间隙；随后测试载重阶梯和重进。通过前不解锁多架侧滚/俯仰，不开放正式玩家配置。

源码依据：https://github.com/ryanhcode/sable/blob/mc1.21.1-2.0.6-neoforge/sable_rapier/src/main/rust/rapier/src/joints.rs 与 https://github.com/ryanhcode/rapier/blob/38e92f117590862481a53df6fc69a5d893e29186/src/dynamics/joint/generic_joint.rs 。

## 自动客户端试验入口

`-PsuspensionValidation` 添加独立的 suspensionValidation 源集和 runSuspensionValidationClient，仅载入开发测试代码，不进入发行 JAR。运行目录为 build/suspension-validation-client，使用 Suspension Bench 独立存档。场景通过生产放置入口建车，先刚性采样，再在静止试验台切为垂向模式，施加一次小扰动并增加一块铁块载重；输出 suspension-bench.csv。失败写 partial CSV 和 BENCH_FAILED 日志。

这一入口只自动测试单架静止沉降/扰动/载重，不证明所有车型间隙、真正重进或行程触底通过。原存档只读取一份 level.dat 世界生成元数据，不复制或改写其区块、车辆、玩家数据。

## 首次客户端实测：未通过

实际集成客户端运行成功，生产放置创建单架车，输出 341 条采样并正常保存退出。基线车体质量为 20，加一块铁块后为 24；并非参数所用的设计质量 256。

- 刚性阶段：位移约 0.000011764 格，末段无位移波动。
- 沉降阶段：末 25 条采样位移范围约 0.03928 格，最大垂向速度约 1.672 格/秒，未回稳。
- 扰动阶段：末段位移范围约 0.03160 格，最大垂向速度约 1.368 格/秒，持续振荡。
- 加载阶段：末段位移范围约 0.06762 格，最大垂向速度约 1.427 格/秒；采样位移最高约 0.03820，超过名义压缩限位 0.03125，存在求解误差/越界，不能认为限位已通过。
- 所有记录 detached=false；这只说明未释放轨道导向，不证明悬挂稳定。

上述末段统计使用各阶段最后 25 条、每 2 tick 一条的采样，最大速度是采样值而不是所有物理子步的真实峰值。数据见 build/suspension-validation-client/suspension-bench.csv，外部备份在 C:/Users/Administrator/AppData/Local/Temp/opencode/suspension-research-20261226/bench-result.csv。

初步假设：固定设计质量 256 形成的显式刚度/阻尼对实际质量 20 的台架过强，当前显式更新步长下可能不稳定；这是待排查假设，不能排除力/坐标、两体有效质量和软限位求解影响。下一步先记录实际子步 dt、双端位姿/速度和作用方向，核对冲量单位，再采用实际步长和轻质量进行数值稳定性分析；考虑受控的隐式力离散或原生 motor 对照，不靠单纯增加阻尼处理。

本轮没有进行重进、脱轨、载重极限或多架验证；没有修改重要存档。测试源集编译及生产完整离线构建通过，不改变本次物理稳定性失败结论。
