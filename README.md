# TabSkins

让离线（offline-mode）多人服务器的 Tab 列表像正版服务器一样显示玩家头像。

**下载：[Modrinth](https://modrinth.com/mod/tabskin)** · [GitHub](https://github.com/MoeLuoYu/TabSkins)

在离线服务器上，Tab 列表默认完全不显示头像。装上 TabSkins 后，头像列会自动出现，
并按玩家名从皮肤服务器加载真实头像——和你进入游戏后看到的皮肤保持一致。

## 特性

- 离线服务器 Tab 列表强制显示头像列
- 按玩家名从皮肤服务器拉取头像，支持 CustomSkinLoader 标准协议
- 自动复用 CustomSkinLoader 的皮肤服务器配置（LittleSkin、ElyBy、自建皮肤站、本地皮肤文件夹等）
- 皮肤磁盘缓存，二次进入秒显
- 正版登录 / authlib-injector 用户的自己头像直接取本地会话皮肤，无需皮肤站
- 检测到 CustomSkinLoader 时自动让位，零冲突
- **OneConfig 模组菜单集成**：开关、滑条、下拉全部即改即生效（无保存按钮，逐项可恢复默认）
- ModMenu 图形化设置，保存即时生效
- 纯客户端，单文件，不依赖 Fabric API

## 安装

1. Minecraft 26.4 + Fabric Loader（≥ 0.20.1）
2. 将 `tabskins-<版本>-fabric-26.4.jar` 放入 `mods/` 目录

设置入口任选（共享同一份 `config/tabskins.json`）：

- 装了 [OneConfig](https://modrinth.com/mod/oneconfig)：OneConfig 模组菜单 → TabSkins，
  每项修改即时生效；
- 装了 [ModMenu](https://modrinth.com/mod/modmenu)：模组列表 → TabSkins → 设置；
- 都没有：直接编辑 `config/tabskins.json` 后重启游戏。

## 配置一览

| 配置 | 默认 | 说明 |
|---|---|---|
| `forceOverride` | `false` | 正版服务器上也使用按名拉取的皮肤 |
| `affectWorldSkins` | `false` | 同时替换游戏内实体皮肤（未装 CSL 时想要完整换肤可开启） |
| `useCustomSkinLoaderConfig` | `true` | 复用 CustomSkinLoader 的皮肤服务器列表 |
| `model` | `auto` | 皮肤模型：`auto` / `steve` / `alex` |
| `cacheDays` | `7` | 皮肤缓存保留天数 |
| `sources` | minotar, crafatar | 自定义皮肤源；URL 支持 `%s`、`{username}`、`{model}`、`{uuid}` 占位符，纯 BaseUrl 自动按标准协议拼接 |

> 默认源（minotar / crafatar）只提供正版账号的皮肤。纯离线昵称想要有头像，
> 请配置你自己的皮肤站，或安装 CustomSkinLoader 并配置皮肤源（TabSkins 会自动复用）。

## 隐私说明

本模组会把服务器上看到的玩家名发送给配置中启用的皮肤服务器。介意者请自行
精简 `sources` 并关闭 `useCustomSkinLoaderConfig`。

## 构建

```bash
./gradlew build   # 产物：build/libs/tabskins-<版本>-fabric-26.4.jar
```

OneConfig 集成所需的 `libs/config-1.11.2.jar`、`libs/config-impl-1.11.2.jar`
取自 [OneConfig](https://github.com/Polyfrost/OneConfig)（Polyfrost，仅编译期使用、不随本
模组分发）。若删除这两个 jar，构建会自动跳过 OneConfig 集成源码，其余功能不受影响。

## 许可

MIT © MoeLuoYu
