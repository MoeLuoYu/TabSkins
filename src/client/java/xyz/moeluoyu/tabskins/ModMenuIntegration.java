package xyz.moeluoyu.tabskins;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;

/**
 * ModMenu 入口点（仅在安装了 ModMenu 时被调用，无 ModMenu 不影响游戏）。
 */
public final class ModMenuIntegration implements ModMenuApi {
	@Override
	public ConfigScreenFactory<?> getModConfigScreenFactory() {
		return TabSkinsConfigScreen::new;
	}
}
