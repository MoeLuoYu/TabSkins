package xyz.moeluoyu.tabskins;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/**
 * 内置设置界面（通过 ModMenu → TabSkins → 设置 打开）。
 * 在配置的副本上编辑，"保存并重载"才写入文件并热重载；"取消"直接丢弃。
 * 注：模组逻辑强制开启；检测到 CustomSkinLoader 时强制让位——两者均无开关。
 */
public final class TabSkinsConfigScreen extends Screen {
	private static final String[] MODEL_CYCLE = {"auto", "steve", "alex"};

	private final Screen parent;
	private TabSkinsConfig work;
	private final List<IntRow> intRows = new ArrayList<>();
	private Button modelButton;

	private record IntRow(EditBox box, IntConsumer setter) {
	}

	public TabSkinsConfigScreen(Screen parent) {
		super(Component.literal("TabSkins 设置"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		this.intRows.clear();
		OfflineSkinManager manager = OfflineSkinManager.get();
		if (manager == null) {
			return;
		}
		if (this.work == null) {
			this.work = manager.config().copy();
		}
		TabSkinsConfig cfg = this.work;

		int left = this.width / 2 - 165;
		int right = this.width / 2 + 15;
		int y = 40;

		// 左列：开关
		int ly = y + 6;
		ly = addCheckbox("强制覆盖正版皮肤", left, ly, cfg.forceOverride, v -> cfg.forceOverride = v);
		ly = addCheckbox("同时应用游戏内皮肤", left, ly, cfg.affectWorldSkins, v -> cfg.affectWorldSkins = v);
		ly = addCheckbox("读取CSL皮肤源列表", left, ly, cfg.useCustomSkinLoaderConfig, v -> cfg.useCustomSkinLoaderConfig = v);
		ly = addCheckbox("调试日志", left, ly, cfg.debugLog, v -> cfg.debugLog = v);

		// 模型循环按钮
		this.modelButton = Button.builder(modelLabel(cfg.model), button -> {
			cfg.model = nextModel(cfg.model);
			button.setMessage(modelLabel(cfg.model));
		}).bounds(left, ly, 150, 20).build();
		this.addRenderableWidget(this.modelButton);

		// 右列：数值
		int ry = y + 6;
		ry = addIntField("皮肤缓存天数", right, ry, cfg.cacheDays, v -> cfg.cacheDays = clamp(v, 1, 365));
		ry = addIntField("请求超时(秒)", right, ry, cfg.timeoutSeconds, v -> cfg.timeoutSeconds = clamp(v, 1, 60));
		ry = addIntField("失败重试间隔(分)", right, ry, cfg.retryMinutes, v -> cfg.retryMinutes = clamp(v, 1, 120));
		ry = addIntField("下载线程数", right, ry, cfg.threads, v -> cfg.threads = clamp(v, 1, 8));

		// 底部按钮
		int by = this.height - 27;
		this.addRenderableWidget(Button.builder(Component.literal("保存并重载"), (button) -> this.save(manager)).bounds(this.width / 2 - 155, by, 100, 20).build());
		this.addRenderableWidget(Button.builder(Component.literal("恢复默认"), (button) -> this.resetDefaults(manager)).bounds(this.width / 2 - 50, by, 100, 20).build());
		this.addRenderableWidget(Button.builder(Component.literal("取消"), (button) -> this.minecraft.setScreenAndShow(this.parent)).bounds(this.width / 2 + 55, by, 100, 20).build());
	}

	private int addCheckbox(String label, int x, int y, boolean value, Consumer<Boolean> setter) {
		this.addRenderableWidget(
			Checkbox.builder(Component.literal(label), this.font).pos(x, y).selected(value).onValueChange((checkbox, v) -> setter.accept(v)).build()
		);
		return y + 22;
	}

	private int addIntField(String label, int x, int y, int value, IntConsumer setter) {
		this.addRenderableWidget(new StringWidget(x, y, 150, 10, Component.literal(label), this.font));
		EditBox box = new EditBox(this.font, x, y + 12, 60, 18, Component.literal(label));
		box.setMaxLength(4);
		box.setValue(Integer.toString(value));
		this.addRenderableWidget(box);
		this.intRows.add(new IntRow(box, setter));
		return y + 36;
	}

	private static Component modelLabel(String model) {
		return Component.literal("皮肤模型: " + model);
	}

	private static String nextModel(String current) {
		for (int i = 0; i < MODEL_CYCLE.length; i++) {
			if (MODEL_CYCLE[i].equalsIgnoreCase(current)) {
				return MODEL_CYCLE[(i + 1) % MODEL_CYCLE.length];
			}
		}
		return MODEL_CYCLE[0];
	}

	private static int clamp(int value, int min, int max) {
		return Math.max(min, Math.min(max, value));
	}

	private void save(OfflineSkinManager manager) {
		for (IntRow row : this.intRows) {
			try {
				row.setter().accept(Integer.parseInt(row.box().getValue().trim()));
			} catch (NumberFormatException ignored) {
				// 非法输入：保留原值
			}
		}
		manager.saveConfig(this.work);
		OfflineSkinManager.reload();
		this.minecraft.setScreenAndShow(this.parent);
	}

	private void resetDefaults(OfflineSkinManager manager) {
		manager.saveConfig(new TabSkinsConfig());
		OfflineSkinManager.reload();
		this.work = null; // 重新打开界面读取新配置
		this.minecraft.setScreenAndShow(new TabSkinsConfigScreen(this.parent));
	}

	@Override
	public void onClose() {
		this.minecraft.setScreenAndShow(this.parent);
	}
}
