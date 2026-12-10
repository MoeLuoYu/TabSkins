package xyz.moeluoyu.tabskins;

import com.google.common.hash.Hashing;
import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.platform.NativeImage;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.core.ClientAsset;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URLConnection;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * 按玩家名拉取皮肤（CustomSkinLoader 风格），并在 26.4 的 GUI 皮肤管线中注册为动态纹理，
 * 让离线多人服务器的 Tab 列表（以及可选的游戏内实体）显示真实头像。
 */
public final class OfflineSkinManager {
	private static final int MAX_DOWNLOAD_BYTES = 2_000_000;
	/** 硬编码：皮肤站普遍按 UA 放行 CustomSkinLoader 生态的请求 */
	private static final String USER_AGENT = "CustomSkinLoader";
	private static OfflineSkinManager instance;

	private final TabSkinsConfig config;
	private final Path gameDir;
	private final Path configFile;
	private final boolean cslLoaded;
	private final List<SkinSource> sources;
	private final Path cacheDir;
	private final Map<String, Slot> slots = new ConcurrentHashMap<>();
	private final Map<Identifier, TextureResources> uploadedTextures = new ConcurrentHashMap<>();
	private final ExecutorService pool;

	private static final class Slot {
		volatile PlayerSkin skin;
		volatile boolean queued;
		volatile long retryAtMs;
	}

	public static void init() {
		Path gameDir = FabricLoader.getInstance().getGameDir();
		instance = new OfflineSkinManager(gameDir);
		runSyncHook();
	}

	/** OneConfig 集成钩子：配置变更后反向同步 OneConfig 菜单（未安装 OneConfig 时为 null）。 */
	public static volatile Runnable oneConfigSyncHook;

	private static void runSyncHook() {
		Runnable hook = oneConfigSyncHook;
		if (hook != null) {
			try {
				hook.run();
			} catch (Throwable ignored) {
			}
		}
	}

	public static OfflineSkinManager get() {
		return instance;
	}

	private OfflineSkinManager(Path gameDir) {
		this.gameDir = gameDir;
		this.configFile = gameDir.resolve("config").resolve("tabskins.json");
		this.config = TabSkinsConfig.load(this.configFile);
		this.cslLoaded = FabricLoader.getInstance().isModLoaded("customskinloader")
			|| FabricLoader.getInstance().isModLoaded("csl");
		this.cacheDir = gameDir.resolve("config").resolve("tabskins").resolve("cache");
		this.sources = collectSources(gameDir, this.config);
		this.pool = Executors.newFixedThreadPool(this.config.threads, runnable -> {
			Thread thread = new Thread(runnable, "TabSkins-Downloader");
			thread.setDaemon(true);
			return thread;
		});
		if (this.cslLoaded) {
			TabSkinsMod.LOGGER.info("[TabSkins] 检测到 CustomSkinLoader 已加载，防冲突让位：本模组逻辑全部停用");
		} else {
			TabSkinsMod.LOGGER.info("[TabSkins] 皮肤源共 {} 个: {}", this.sources.size(), describeSources());
		}
	}

	/** 本模组当前是否生效：逻辑强制开启，仅在检测到 CustomSkinLoader 时让位。 */
	public boolean active() {
		return !this.cslLoaded;
	}

	public boolean cslLoaded() {
		return this.cslLoaded;
	}

	public TabSkinsConfig config() {
		return this.config;
	}

	public void saveConfig(TabSkinsConfig config) {
		TabSkinsConfig.save(config, this.configFile);
	}

	/** 设置界面保存后热重载：重建管理器（重新读配置/皮肤源，下载线程池换新）。 */
	public static void reload() {
		OfflineSkinManager old = instance;
		instance = new OfflineSkinManager(FabricLoader.getInstance().getGameDir());
		if (old != null) {
			old.pool.shutdownNow();
		}
		runSyncHook();
	}

	private String describeSources() {
		StringBuilder sb = new StringBuilder();
		for (SkinSource source : this.sources) {
			if (!sb.isEmpty()) {
				sb.append(", ");
			}
			sb.append(source.name()).append('(').append(source.urlTemplate()).append(')');
		}
		return sb.toString();
	}

	private static List<SkinSource> collectSources(Path gameDir, TabSkinsConfig config) {
		List<SkinSource> result = new ArrayList<>();
		Set<String> seen = new HashSet<>();
		// CSL 列表放最前：保证 Tab 头像与玩家进入游戏后（CSL 加载）的皮肤一致
		if (config.useCustomSkinLoaderConfig) {
			for (SkinSource source : CustomSkinLoaderConfig.read(gameDir)) {
				add(result, seen, source);
			}
		}
		if (config.sources != null) {
			for (TabSkinsConfig.SourceEntry entry : config.sources) {
				if (entry.enabled && entry.url != null && !entry.url.isBlank()) {
					String url = entry.url.trim();
					boolean local = !url.startsWith("http://") && !url.startsWith("https://");
					add(result, seen, new SkinSource(entry.name == null ? "custom" : entry.name, url, local));
				}
			}
		}
		return List.copyOf(result);
	}

	private static void add(List<SkinSource> list, Set<String> seen, SkinSource source) {
		if (seen.add(source.urlTemplate())) {
			list.add(source);
		}
	}

	/**
	 * Tab 列表调用：若该玩家应有"按名拉取"的自定义皮肤则返回它，否则返回 null（走原版逻辑）。
	 * 皮肤尚未就绪时会异步触发下载。
	 */
	public PlayerSkin resolveOverride(GameProfile profile) {
		if (!active() || profile == null || profile.name() == null) {
			return null;
		}
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null) {
			return null;
		}
		boolean online = hasPackedTextures(profile);
		if (online && !this.config.forceOverride) {
			return null;
		}
		// 自己：优先使用本地会话皮肤（正版登录 / authlib-injector / 小皮肤站客户端方案）
		if (profile.id().equals(mc.getUser().getProfileId())) {
			GameProfile sessionProfile = mc.getGameProfile();
			if (hasPackedTextures(sessionProfile)) {
				return mc.getSkinManager().createLookup(sessionProfile, false).get();
			}
		}
		String key = profile.name().toLowerCase(Locale.ROOT);
		Slot slot = this.slots.computeIfAbsent(key, k -> new Slot());
		PlayerSkin ready = slot.skin;
		if (ready != null) {
			return ready;
		}
		long now = System.currentTimeMillis();
		if (!slot.queued && now >= slot.retryAtMs) {
			synchronized (slot) {
				if (!slot.queued && System.currentTimeMillis() >= slot.retryAtMs) {
					slot.queued = true;
					GameProfile captured = profile;
					this.pool.submit(() -> loadAsync(key, captured));
				}
			}
		}
		return null;
	}

	/** 26.4 原版仅在正版服务器渲染 Tab 头像列（showHead = onlineMode()）；启用本模组时强制显示。 */
	public boolean forceHeads() {
		return active();
	}

	/** PlayerInfo.getSkin 全局钩子（affectWorldSkins=true 时生效，游戏内实体也换肤）。 */
	public PlayerSkin resolveWorldOverride(GameProfile profile) {
		if (!this.config.affectWorldSkins) {
			return null;
		}
		return resolveOverride(profile);
	}

	private static boolean hasPackedTextures(GameProfile profile) {
		try {
			Minecraft mc = Minecraft.getInstance();
			if (mc != null && mc.services() != null && mc.services().sessionService() != null) {
				return mc.services().sessionService().getPackedTextures(profile) != null;
			}
		} catch (Throwable ignored) {
		}
		// 无法判定时保守视为"有皮肤"，不做覆盖
		return true;
	}

	private void loadAsync(String key, GameProfile profile) {
		Slot slot = this.slots.get(key);
		boolean ok = false;
		try {
			Path cacheFile = this.cacheDir.resolve(sha1(key) + ".png");
			byte[] png = readCache(cacheFile);
			if (png == null) {
				for (SkinSource source : this.sources) {
					boolean fromLocal = source.local();
					if (fromLocal) {
						png = readLocal(source, profile);
					} else {
						png = tryFetch(buildUrl(source, profile));
					}
					if (png != null) {
						if (this.config.debugLog) {
							TabSkinsMod.LOGGER.info("[TabSkins] {} 的皮肤来自 {} ({})", profile.name(), source.name(), source.urlTemplate());
						}
						if (!fromLocal) {
							writeCache(cacheFile, png); // 本地源不写缓存：改文件即时生效
						}
						break;
					}
				}
			}
			if (png == null) {
				return;
			}
			NativeImage image;
			try {
				image = NativeImage.read(png);
			} catch (Exception e) {
				if (this.config.debugLog) {
					TabSkinsMod.LOGGER.debug("[TabSkins] {} 的皮肤不是有效 PNG: {}", key, e.toString());
				}
				return;
			}
			int width = image.getWidth();
			int height = image.getHeight();
			if (width != 64 || (height != 32 && height != 64)) {
				image.close();
				if (this.config.debugLog) {
					TabSkinsMod.LOGGER.debug("[TabSkins] {} 的皮肤尺寸无效: {}x{}", key, width, height);
				}
				return;
			}
			ok = registerTexture(key, normalizeSkin(image), profile);
		} catch (Throwable t) {
			if (this.config.debugLog) {
				TabSkinsMod.LOGGER.debug("[TabSkins] 加载 {} 失败", key, t);
			}
		} finally {
			if (slot != null) {
				slot.queued = false;
				if (!ok) {
					slot.retryAtMs = System.currentTimeMillis() + TimeUnit.MINUTES.toMillis(this.config.retryMinutes);
				}
			}
		}
	}

	private boolean registerTexture(String key, NativeImage image, GameProfile profile) {
		Identifier id = Identifier.fromNamespaceAndPath(TabSkinsMod.MOD_ID, "skins/" + sha1(key));
		// 非主线程调用时，execute() 必然把任务排入渲染线程队列
		Minecraft.getInstance().execute(() -> {
			try (image) {
				TextureResources resources = TextureResources.from2dImage(id::toString, image);
				Minecraft.getInstance().getTextureManager().registerProvider(id, new ExternalTextureProvider(resources));
				TextureResources previous = this.uploadedTextures.put(id, resources);
				if (previous != null) {
					previous.close();
				}
				Slot slot = this.slots.get(key);
				if (slot != null && slot.skin == null) {
					// texturePath == 注册的 Identifier，PlayerTabOverlay 渲染时经 TextureManager 命中我们的动态纹理
					slot.skin = PlayerSkin.insecure(new ClientAsset.ResourceTexture(id, id), null, null, pickModel(profile));
				}
			} catch (Throwable t) {
				TabSkinsMod.LOGGER.warn("[TabSkins] 注册皮肤纹理失败: {}", t.toString());
				Slot slot = this.slots.get(key);
				if (slot != null) {
					slot.retryAtMs = System.currentTimeMillis() + TimeUnit.MINUTES.toMillis(this.config.retryMinutes);
				}
			}
		});
		return true;
	}

	// ---------- URL / 路径模板 ----------

	private String buildUrl(SkinSource source, GameProfile profile) {
		String url = source.urlTemplate();
		if (!hasPlaceholder(url)) {
			// 视为皮肤服务器 BaseUrl，使用 CustomSkinLoader/skinapi 标准接口
			if (!url.endsWith("/")) {
				url = url + "/";
			}
			url = url + "getSkin?username={username}&type={model}";
		}
		return fillTemplate(url, profile, true).replace(" ", "%20");
	}

	private byte[] readLocal(SkinSource source, GameProfile profile) {
		try {
			String path = fillTemplate(source.urlTemplate(), profile, false);
			Path file = this.gameDir.resolve(path);
			if (!Files.isRegularFile(file)) {
				return null;
			}
			byte[] bytes = Files.readAllBytes(file);
			return isPng(bytes) ? bytes : null;
		} catch (Exception e) {
			if (this.config.debugLog) {
				TabSkinsMod.LOGGER.debug("[TabSkins] 本地皮肤读取失败 {}: {}", source.urlTemplate(), e.toString());
			}
			return null;
		}
	}

	private static boolean hasPlaceholder(String template) {
		String lower = template.toLowerCase(Locale.ROOT);
		return template.contains("%s") || lower.contains("{username}") || lower.contains("{model}") || lower.contains("{uuid}");
	}

	private String fillTemplate(String template, GameProfile profile, boolean urlEncode) {
		String name = profile.name();
		String nameOut = urlEncode ? URLEncoder.encode(name, StandardCharsets.UTF_8).replace("+", "%20") : name;
		String model = pickModel(profile) == PlayerModelType.SLIM ? "alex" : "steve";
		String uuid = profile.id().toString();
		String s = template;
		s = s.replace("{username}", nameOut).replace("{USERNAME}", nameOut).replace("%s", nameOut);
		s = s.replace("{model}", model).replace("{MODEL}", model);
		s = s.replace("{uuid}", uuid).replace("{UUID}", uuid);
		return s;
	}

	private PlayerModelType pickModel(GameProfile profile) {
		String model = this.config.model == null ? "auto" : this.config.model.toLowerCase(Locale.ROOT);
		return switch (model) {
			case "alex", "slim" -> PlayerModelType.SLIM;
			case "steve", "wide", "default" -> PlayerModelType.WIDE;
			// auto：跟随原版为该玩家选定的默认模型
			default -> DefaultPlayerSkin.get(profile).model();
		};
	}

	// ---------- HTTP ----------

	private byte[] tryFetch(String url) {
		for (int hop = 0; hop < 4; hop++) {
			HttpURLConnection connection = null;
			String current = url;
			try {
				URLConnection connection0 = URI.create(current).toURL().openConnection(Minecraft.getInstance().getProxy());
				if (!(connection0 instanceof HttpURLConnection http)) {
					return null;
				}
				connection = http;
				connection.setRequestMethod("GET");
				connection.setConnectTimeout(this.config.timeoutSeconds * 1000);
				connection.setReadTimeout(this.config.timeoutSeconds * 1000);
				connection.setInstanceFollowRedirects(false);
				connection.setRequestProperty("User-Agent", USER_AGENT);
				connection.setRequestProperty("Accept", "image/png,image/*;q=0.8,*/*;q=0.5");
				int status = connection.getResponseCode();
				if (status >= 300 && status < 400) {
					String location = connection.getHeaderField("Location");
					String base = connection.getURL().toString();
					connection.disconnect();
					connection = null;
					if (location == null || location.isBlank()) {
						return null;
					}
					url = new URI(base).resolve(location.replace(" ", "%20")).toString();
					continue;
				}
				if (status != 200) {
					return null;
				}
				try (InputStream in = connection.getInputStream()) {
					byte[] bytes = readCapped(in);
					return isPng(bytes) ? bytes : null;
				}
			} catch (Exception e) {
				if (this.config.debugLog) {
					TabSkinsMod.LOGGER.debug("[TabSkins] 请求失败 {}: {}", current, e.toString());
				}
				return null;
			} finally {
				if (connection != null) {
					connection.disconnect();
				}
			}
		}
		return null;
	}

	private static byte[] readCapped(InputStream in) throws IOException {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		byte[] buffer = new byte[8192];
		int total = 0;
		int read;
		while ((read = in.read(buffer)) != -1) {
			total += read;
			if (total > MAX_DOWNLOAD_BYTES) {
				return null;
			}
			out.write(buffer, 0, read);
		}
		return out.toByteArray();
	}

	private static boolean isPng(byte[] bytes) {
		return bytes != null
			&& bytes.length >= 8
			&& bytes[0] == (byte) 0x89
			&& bytes[1] == 'P'
			&& bytes[2] == 'N'
			&& bytes[3] == 'G'
			&& bytes[4] == (byte) 0x0D
			&& bytes[5] == (byte) 0x0A
			&& bytes[6] == (byte) 0x1A
			&& bytes[7] == (byte) 0x0A;
	}

	// ---------- 磁盘缓存 ----------

	private byte[] readCache(Path file) {
		try {
			if (!Files.isRegularFile(file)) {
				return null;
			}
			long age = System.currentTimeMillis() - Files.getLastModifiedTime(file).toMillis();
			if (age > TimeUnit.DAYS.toMillis(this.config.cacheDays)) {
				Files.deleteIfExists(file);
				return null;
			}
			byte[] bytes = Files.readAllBytes(file);
			return isPng(bytes) ? bytes : null;
		} catch (IOException e) {
			return null;
		}
	}

	private void writeCache(Path file, byte[] data) {
		try {
			Files.createDirectories(file.getParent());
			Files.write(file, data);
		} catch (IOException e) {
			if (this.config.debugLog) {
				TabSkinsMod.LOGGER.debug("[TabSkins] 写缓存失败: {}", e.toString());
			}
		}
	}

	private static String sha1(String text) {
		return Hashing.sha1().hashString(text, StandardCharsets.UTF_8).toString();
	}

	// ---------- 皮肤图像规范化（移植自原版 SkinTextureDownloader.processLegacySkin） ----------

	private static NativeImage normalizeSkin(NativeImage image) {
		int height = image.getHeight();
		boolean isLegacy = height == 32;
		if (isLegacy) {
			NativeImage newImage = new NativeImage(64, 64, true);
			newImage.copyFrom(image);
			image.close();
			image = newImage;
			image.fillRect(0, 32, 64, 32, 0);
			image.copyRect(4, 16, 16, 32, 4, 4, true, false);
			image.copyRect(8, 16, 16, 32, 4, 4, true, false);
			image.copyRect(0, 20, 24, 32, 4, 12, true, false);
			image.copyRect(4, 20, 16, 32, 4, 12, true, false);
			image.copyRect(8, 20, 8, 32, 4, 12, true, false);
			image.copyRect(12, 20, 16, 32, 4, 12, true, false);
			image.copyRect(44, 16, -8, 32, 4, 4, true, false);
			image.copyRect(48, 16, -8, 32, 4, 4, true, false);
			image.copyRect(40, 20, 0, 32, 4, 12, true, false);
			image.copyRect(44, 20, -8, 32, 4, 12, true, false);
			image.copyRect(48, 20, -16, 32, 4, 12, true, false);
			image.copyRect(52, 20, -8, 32, 4, 12, true, false);
			doNotchTransparencyHack(image, 32, 0, 64, 32);
		}
		setNoAlpha(image, 0, 0, 32, 16);
		setNoAlpha(image, 0, 16, 64, 32);
		setNoAlpha(image, 16, 48, 48, 64);
		return image;
	}

	private static void doNotchTransparencyHack(NativeImage image, int x0, int y0, int x1, int y1) {
		for (int x = x0; x < x1; x++) {
			for (int y = y0; y < y1; y++) {
				if (ARGB.alpha(image.getPixel(x, y)) < 128) {
					return;
				}
			}
		}
		for (int x = x0; x < x1; x++) {
			for (int y = y0; y < y1; y++) {
				image.setPixel(x, y, image.getPixel(x, y) & 0xFFFFFF);
			}
		}
	}

	private static void setNoAlpha(NativeImage image, int x0, int y0, int x1, int y1) {
		for (int x = x0; x < x1; x++) {
			for (int y = y0; y < y1; y++) {
				image.setPixel(x, y, ARGB.opaque(image.getPixel(x, y)));
			}
		}
	}
}
