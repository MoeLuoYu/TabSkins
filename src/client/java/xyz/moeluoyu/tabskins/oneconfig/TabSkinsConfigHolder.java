package xyz.moeluoyu.tabskins.oneconfig;

import org.polyfrost.oneconfig.api.config.v1.Config;
import org.polyfrost.oneconfig.api.config.v1.annotations.Dropdown;
import org.polyfrost.oneconfig.api.config.v1.annotations.Number;
import org.polyfrost.oneconfig.api.config.v1.annotations.Switch;
import xyz.moeluoyu.tabskins.OfflineSkinManager;
import xyz.moeluoyu.tabskins.TabSkinsConfig;

/**
 * OneConfig 模组菜单集成：所有项修改即时生效（OneConfig 无保存按钮，每项自带恢复默认）。
 * 数据主档仍是 config/tabskins.json——本菜单是它的实时视图。
 */
public final class TabSkinsConfigHolder extends Config {
	private static final String[] MODEL_OPTIONS = {"auto", "steve", "alex"};

	@Switch(title = "强制覆盖正版皮肤", description = "即使在正版服务器上，也使用按玩家名拉取的皮肤")
	public static boolean forceOverride = false;

	@Switch(title = "同时应用游戏内皮肤", description = "游戏内实体也使用拉取的皮肤（可能与 CustomSkinLoader 冲突）")
	public static boolean affectWorldSkins = false;

	@Switch(title = "读取CSL皮肤源", description = "自动复用 CustomSkinLoader 的皮肤服务器列表")
	public static boolean useCustomSkinLoaderConfig = true;

	@Switch(title = "调试日志", description = "在日志中输出皮肤拉取详情")
	public static boolean debugLog = false;

	@Dropdown(title = "皮肤模型", description = "auto = 跟随原版为该玩家选定的模型", options = {"auto", "steve", "alex"})
	public static int model = 0;

	@Number(title = "皮肤缓存天数", description = "磁盘缓存保留天数", min = 1, max = 365)
	public static int cacheDays = 7;

	@Number(title = "请求超时", unit = "秒", description = "单个皮肤服务器请求超时", min = 1, max = 60)
	public static int timeoutSeconds = 6;

	@Number(title = "失败重试间隔", unit = "分钟", description = "全部皮肤源失败后的重试间隔", min = 1, max = 120)
	public static int retryMinutes = 5;

	@Number(title = "下载线程数", description = "并发下载皮肤的数量", min = 1, max = 8)
	public static int threads = 2;

	public TabSkinsConfigHolder() {
		super("tabskins.json", "assets/tabskins/icon.png", "TabSkins", Category.UTILITY);
	}

	@Override
	protected void initialize(boolean firstLoad) {
		super.initialize(firstLoad);
		pullFromConfig();
		Runnable apply = TabSkinsConfigHolder::applyLive;
		addCallback("forceOverride", apply);
		addCallback("affectWorldSkins", apply);
		addCallback("useCustomSkinLoaderConfig", apply);
		addCallback("debugLog", apply);
		addCallback("model", apply);
		addCallback("cacheDays", apply);
		addCallback("timeoutSeconds", apply);
		addCallback("retryMinutes", apply);
		addCallback("threads", apply);
	}

	/** 菜单项被修改：写回 config/tabskins.json 并热重载皮肤管理器。 */
	private static void applyLive() {
		OfflineSkinManager manager = OfflineSkinManager.get();
		if (manager == null) {
			return;
		}
		TabSkinsConfig cfg = manager.config();
		cfg.forceOverride = forceOverride;
		cfg.affectWorldSkins = affectWorldSkins;
		cfg.useCustomSkinLoaderConfig = useCustomSkinLoaderConfig;
		cfg.debugLog = debugLog;
		cfg.model = MODEL_OPTIONS[Math.max(0, Math.min(model, MODEL_OPTIONS.length - 1))];
		cfg.cacheDays = clamp(cacheDays, 1, 365);
		cfg.timeoutSeconds = clamp(timeoutSeconds, 1, 60);
		cfg.retryMinutes = clamp(retryMinutes, 1, 120);
		cfg.threads = clamp(threads, 1, 8);
		manager.saveConfig(cfg);
		OfflineSkinManager.reload();
	}

	/** 从 config/tabskins.json 读取当前值到菜单（启动时与 ModMenu 界面保存后调用）。 */
	public static void pullFromConfig() {
		OfflineSkinManager manager = OfflineSkinManager.get();
		if (manager == null) {
			return;
		}
		TabSkinsConfig cfg = manager.config();
		forceOverride = cfg.forceOverride;
		affectWorldSkins = cfg.affectWorldSkins;
		useCustomSkinLoaderConfig = cfg.useCustomSkinLoaderConfig;
		debugLog = cfg.debugLog;
		model = switch (cfg.model == null ? "auto" : cfg.model.toLowerCase()) {
			case "steve" -> 1;
			case "alex" -> 2;
			default -> 0;
		};
		cacheDays = cfg.cacheDays;
		timeoutSeconds = cfg.timeoutSeconds;
		retryMinutes = cfg.retryMinutes;
		threads = cfg.threads;
	}

	private static int clamp(int value, int min, int max) {
		return Math.max(min, Math.min(max, value));
	}
}
