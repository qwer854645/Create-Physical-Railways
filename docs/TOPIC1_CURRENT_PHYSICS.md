# 专题一：当前悬挂与轨道附着实现

核查日期：2026-12-26。我们为 8a8a1bb 基线；参考 Simurail 6ed75b6、Loconautics 2335037。源码分析，非统一游戏试验。

## 我们的结构

每副转向架有一个下架物理体，与上部车体通过 pivot 连接；没有逐轮刚体。VehiclePhysics.connectPivot 锁定三向平移，BearingLock 对单架和多架均锁定侧滚与俯仰，只保留偏航。BogieYawModel 用 18/n 刚度、60/n 阻尼、360/n 力矩上限回正，n 为同车体支承数。这是转向回正，不是上下/横向悬挂。数值属于引擎参数，不宣称对应真实 SI 悬挂参数。

轨道侧每副下架有两个导向点。TrackNetwork.follow 将真实轴点投影并沿现有边/节点跟随，后轴跟随前轴的路径规则。每点约束锁定轨道坐标系横向与垂向，其中一个锁侧滚；两点间距共同确定朝向与俯仰。纵向不锁，VehicleTraction 计算力后在两端施加冲量。不是依赖实际轮缘与轨面接触自然导向，也不是直接设定列车前进坐标。

短暂找不到轨道时保留旧导向：MISS_LIMIT=3，第一次和第二次 miss 保持，第三次释放；这是物理子步计数，不是三个游戏 tick。release 清掉本副两点导向，保留车体/下架 pivot 与速度，持久记录 detached。采样半径 .8 是查询条件，不是悬挂允许行程。缺轨始终可释放；曲率/横向冲击脱轨另由默认 false 的配置开关控制，通过持续暴露判断后释放。

优点：自由度少，约束和控制逻辑直观，纵向力学保留，多架回正预算不会简单翻倍。限制：没有真实可压缩的二系垂向悬挂，没有横移悬挂或车体侧滚弹簧；多架对车体姿态的硬约束可能互相影响，应通过特殊坡道/扭曲轨道试验观察，不能仅据约束数量宣布已经冲突。不是轮重测量/黏着打滑模型。

## Simurail

通过 pivot 与轴级轨道关节组织结构。pivotJoint 锁纵向，其他自由度按 options 设置行程；vertical/lateral offset 允许时由 motorJoint 的弹簧、阻尼、最大力回中，roll 有弹簧、阻尼、最大力矩与曲率相关倾斜目标。频率平方生成 stiffness，2×频率×阻尼率生成 damping，不能把配置数值直接作为我们的刚度复制。

轴的 railJoint 有阻尼与角度限制，并用限位管理横向/垂向附着；允许垂向运动时存在单侧支承式范围，超曲率阈值时放宽相应限位。pivot 可是 box object 或兼容模式子空间，不能一律等同我们独立方块下架。

共同点：轨道参考坐标、物理约束、纵向动力和可释放附着。主要区别：我们硬锁更多自由度；Simurail 将允许的移动、限位、回中分开，有真实可变化的位移，但求解和配置耦合更复杂。

## Loconautics

SableTrainDriver 以 car/车体为中心。具有 lead/trail 参考且非 pose settling 时可走 force glue；其他情况走 advancePinned/pinCar。RailGlue 提供 RIGID/PIVOT/ROLLING/ROLLING_HELD，按状态选择不同锁轴；也可把轨道所在的活动子空间作为约束另一端，而不是始终固定世界。

ROLLING 下另有 WheelSupports，按左右轮侧生成支承点，计算抬轮、侧滚、扭转与曲线效应；CarriageRoll 中还有向目标倾角收敛的 suspension/阻尼状态，SuspensionLean 向客户端同步。不能把所有侧倾都说成纯贴图效果，也不能把整套称为 Simurail 同款二系悬挂。轨道游标随速度推进并读取物理速度修正；恢复 settling 阶段允许直接贴轨校正，不同于我们正常运行中只用轴点投影和纵向冲量。

优势是状态分支、轮侧支承和特殊轨道宿主处理更丰富；代价是模式切换、游标与真实车体、恢复校正和客户端姿态之间需保持一致。

## 后续研究重点

1. 明确悬挂放在车体—下架间，还是下架—轨道间，或分层；两个层面不能用同一个参数含混控制。
2. 先定义静态承载高度、行程限位、失去支承与重新接触，再选弹簧/阻尼。
3. 同车体多架的俯仰/侧滚约束须共同设计，不可只解锁一个轴就宣称柔性悬挂完成。
4. 曲率/冲击触发的规则脱轨，与支承失效后的物理离轨分开；黏着不足不等于横向脱轨。
5. 轮重/承载是后续黏着上限的依据，现有均分支承质量不等于真实测得的动态轮重。
6. 本轮只保存研究方案，不更改关节、配置、默认玩法或存档。

源码入口：我们 VehiclePhysics.connectPivot/stepVehicle/hold/release/checkDerailment、BearingLock、BogieYawModel、SeamRules；Simurail PhysicsBogeyBlockEntity.updatePivotLimits/updateForces、PhysicsBogeyAxle.updateJoint/updateLimits、SimurailJoints；Loconautics SableTrainDriver、RailGlue、WheelSupports、CarriageRoll、SuspensionLean。
