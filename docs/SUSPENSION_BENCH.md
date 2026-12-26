# 垂向悬挂试验 A

日期：2026-12-26。实验已接线但没有启动游戏；不可视为悬挂稳定性、原生限位方向或车型间隙已通过验收。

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
