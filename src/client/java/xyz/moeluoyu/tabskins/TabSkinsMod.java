package xyz.moeluoyu.tabskins;

import net.fabricmc.api.ClientModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class TabSkinsMod implements ClientModInitializer {
	public static final String MOD_ID = "tabskins";
	public static final Logger LOGGER = LoggerFactory.getLogger("TabSkins");

	@Override
	public void onInitializeClient() {
		OfflineSkinManager.init();
		LOGGER.info("TabSkins 已初始化：离线服务器 Tab 列表头像将按玩家名从皮肤服务器加载（像 CustomSkinLoader 一样）");
	}
}
