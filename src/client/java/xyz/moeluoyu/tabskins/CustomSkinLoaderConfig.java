package xyz.moeluoyu.tabskins;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 读取 CustomSkinLoader 的配置，复用其皮肤服务器列表，保证 Tab 头像与进入游戏后的皮肤一致。
 *
 * 支持两种格式：
 * 1. CSL 11+ 新版：{"loadlist": [{"name":..,"type":"CustomSkinAPI","root":"https://littleskin.cn/csl/"},
 *    {"type":"ElyByAPI","root":..}, {"type":"Legacy","skin":"LocalSkin/skins/{USERNAME}.png", ...}, ...]}
 * 2. 旧版：{"ServerList": [{"Name":..,"BaseUrl":..,"Protocol":..}]}
 *
 * 需要 UUID/正版会话的类型（GameProfile/MojangAPI/MinecraftCapesAPI 等）会被跳过：
 * 前者本模组另有"本地会话皮肤"处理，正版名由 minotar/crafatar 兜底。
 */
final class CustomSkinLoaderConfig {
	private CustomSkinLoaderConfig() {
	}

	static List<SkinSource> read(Path gameDir) {
		Path file = gameDir.resolve("CustomSkinLoader").resolve("CustomSkinLoader.json");
		if (!Files.isRegularFile(file)) {
			return List.of();
		}
		List<SkinSource> sources = new ArrayList<>();
		try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
			JsonElement root = JsonParser.parseReader(reader);
			if (!root.isJsonObject()) {
				return List.of();
			}
			JsonObject obj = root.getAsJsonObject();
			JsonArray loadlist = firstArray(obj, "loadlist", "LoadList", "ServerList", "CustomSkin");
			if (loadlist == null) {
				return List.of();
			}
			for (JsonElement el : loadlist) {
				if (!el.isJsonObject()) {
					continue;
				}
				JsonObject entry = el.getAsJsonObject();
				String name = orDefault(getString(entry, "name", "Name"), "csl");
				String type = lower(getString(entry, "type", "Type", "protocol", "Protocol"));
				String baseUrl = getString(entry, "root", "Root", "baseUrl", "BaseUrl", "url", "URL");
				String skinPath = getString(entry, "skin", "Skin");

				// Legacy / 旧版：显式给出皮肤路径模板（支持本地文件与远程 URL）
				String template = skinPath != null ? skinPath : baseUrl;
				if (template != null && !template.isBlank()
						&& (template.contains("%s") || template.contains("{USERNAME}") || template.contains("{username}") || (skinPath != null && !type.isEmpty()))) {
					sources.add(toSource(name, template));
					continue;
				}

				if (baseUrl == null || baseUrl.isBlank()) {
					continue;
				}
				switch (type) {
					// CSL 标准协议：{root}/getSkin?username=xx&type=xx
					case "customskinapi", "customskin", "custom", "default", "skinapi" -> {
						String base = baseUrl.endsWith("/") ? baseUrl : baseUrl + "/";
						sources.add(new SkinSource(name, base + "getSkin?username={username}&type={model}"));
					}
					// ElyBy 协议：直接把用户名拼在 root 后面
					case "elybyapi", "elyby" -> sources.add(new SkinSource(name, baseUrl + "{username}"));
					// 需要正版 UUID / 会话的类型：跳过
					case "mojang", "mojangapi", "gameprofile", "minecraftcapesapi", "bds" -> {
						// ignore
					}
					default -> {
						String base = baseUrl.endsWith("/") ? baseUrl : baseUrl + "/";
						sources.add(new SkinSource(name, base + "getSkin?username={username}&type={model}"));
					}
				}
			}
		} catch (Exception e) {
			TabSkinsMod.LOGGER.debug("读取 CustomSkinLoader 配置失败: {}", e.toString());
		}
		return sources;
	}

	private static SkinSource toSource(String name, String template) {
		String t = template.replace("{USERNAME}", "{username}").replace("{USER_NAME}", "{username}");
		if (!t.startsWith("http://") && !t.startsWith("https://")) {
			return new SkinSource(name, t, true); // 本地文件路径
		}
		if (!t.contains("%s") && !t.contains("{username}") && !t.contains("{model}")) {
			t = (t.endsWith("/") ? t : t + "/") + "getSkin?username={username}&type={model}";
		}
		return new SkinSource(name, t);
	}

	private static JsonArray firstArray(JsonObject obj, String... keys) {
		for (String key : keys) {
			if (obj.has(key) && obj.get(key).isJsonArray()) {
				return obj.getAsJsonArray(key);
			}
		}
		return null;
	}

	private static String getString(JsonObject obj, String... keys) {
		for (String key : keys) {
			if (obj.has(key) && obj.get(key).isJsonPrimitive()) {
				return obj.get(key).getAsString();
			}
		}
		return null;
	}

	private static String lower(String s) {
		return s == null ? "" : s.toLowerCase(Locale.ROOT);
	}

	private static String orDefault(String s, String def) {
		return s == null || s.isBlank() ? def : s;
	}
}
