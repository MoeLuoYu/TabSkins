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
	}
}
