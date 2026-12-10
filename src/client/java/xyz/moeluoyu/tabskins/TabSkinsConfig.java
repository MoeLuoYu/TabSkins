package xyz.moeluoyu.tabskins;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * 配置文件：config/tabskins.json
 * 首次运行自动生成。
 */
public final class TabSkinsConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

	/** true = 即使服务器是正版（profile 自带皮肤）也用按名字拉取的皮肤覆盖 */
	public boolean forceOverride = false;
	/** true = 除 Tab 列表外，同时把离线玩家的皮肤应用到游戏内实体渲染（慎用，可能与 CustomSkinLoader 冲突） */
	public boolean affectWorldSkins = false;
	/** true = 自动读取 CustomSkinLoader 的服务器列表 */
	public boolean useCustomSkinLoaderConfig = true;
	/** auto | steve | alex —— 皮肤模型（slim/宽臂），auto 时使用原版按名字哈希的规则 */
	public String model = "auto";
	/** 皮肤 PNG 磁盘缓存保留天数 */
	public int cacheDays = 7;
	/** 单个皮肤服务器请求超时（秒） */
	public int timeoutSeconds = 6;
	/** 全部皮肤服务器都失败后，间隔多少分钟重试 */
	public int retryMinutes = 5;
	/** 并发下载线程数 */
	public int threads = 2;
	/** 输出调试日志 */
	public boolean debugLog = false;
	/** 自定义皮肤源（优先级最高，排在 CSL 列表与内置源之前）。url 支持 %s / {username} / {model} 占位符 */
	public List<SourceEntry> sources = defaultSources();

	public static final class SourceEntry {
		public String name = "custom";
		public String url = "";
		public boolean enabled = true;
	}

	private static List<SourceEntry> defaultSources() {
		List<SourceEntry> list = new ArrayList<>();
		list.add(entry("minotar", "https://minotar.net/skin/%s"));
		list.add(entry("crafatar", "https://crafatar.com/skins/%s"));
		return list;
	}

	private static SourceEntry entry(String name, String url) {
		SourceEntry e = new SourceEntry();
		e.name = name;
		e.url = url;
		return e;
	}

	public static TabSkinsConfig load(Path file) {
		TabSkinsConfig config;
		if (Files.exists(file)) {
			try {
				String json = Files.readString(file, StandardCharsets.UTF_8);
				config = GSON.fromJson(json, TabSkinsConfig.class);
				if (config == null) {
					config = new TabSkinsConfig();
				}
			} catch (Exception e) {
				TabSkinsMod.LOGGER.warn("解析 {} 失败，使用默认配置: {}", file, e.toString());
				config = new TabSkinsConfig();
			}
		} else {
			config = new TabSkinsConfig();
			save(config, file);
		}
		if (config.sources == null || config.sources.isEmpty()) {
			config.sources = defaultSources();
		}
		if (config.cacheDays < 1) {
			config.cacheDays = 1;
		}
		if (config.timeoutSeconds < 1) {
			config.timeoutSeconds = 1;
		}
		if (config.retryMinutes < 1) {
			config.retryMinutes = 1;
		}
		if (config.threads < 1) {
			config.threads = 1;
		}
		return config;
	}

	public static void save(TabSkinsConfig config, Path file) {
		try {
			Files.createDirectories(file.getParent());
			Files.writeString(file, GSON.toJson(config), StandardCharsets.UTF_8);
		} catch (IOException e) {
			TabSkinsMod.LOGGER.warn("写入配置文件 {} 失败", file, e);
		}
	}

	/** 深拷贝（设置界面在副本上编辑，"保存"前不影响运行时）。 */
	public TabSkinsConfig copy() {
		TabSkinsConfig c = new TabSkinsConfig();
		c.forceOverride = this.forceOverride;
		c.affectWorldSkins = this.affectWorldSkins;
		c.useCustomSkinLoaderConfig = this.useCustomSkinLoaderConfig;
		c.model = this.model;
		c.cacheDays = this.cacheDays;
		c.timeoutSeconds = this.timeoutSeconds;
		c.retryMinutes = this.retryMinutes;
		c.threads = this.threads;
		c.debugLog = this.debugLog;
		List<SourceEntry> list = new ArrayList<>();
		if (this.sources != null) {
			for (SourceEntry e : this.sources) {
				SourceEntry n = new SourceEntry();
				n.name = e.name;
				n.url = e.url;
				n.enabled = e.enabled;
				list.add(n);
			}
		}
		c.sources = list;
		return c;
	}
}
