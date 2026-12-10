package xyz.moeluoyu.tabskins.oneconfig;

import org.polyfrost.oneconfig.api.config.v1.ConfigEntrypoint;
import xyz.moeluoyu.tabskins.OfflineSkinManager;

/**
 * OneConfig 入口点（fabric.mod.json: "oneconfig:config"）。
 * 仅在安装了 OneConfig 时被调用；未安装时本类不会被加载。
 */
public final class TabSkinsOneConfig implements ConfigEntrypoint {
	@Override
	public void registerConfigs(Context context) {
		context.register(new TabSkinsConfigHolder());
		// ModMenu 界面保存后也反向同步 OneConfig 菜单显示
		OfflineSkinManager.oneConfigSyncHook = TabSkinsConfigHolder::pullFromConfig;
	}
}
