package xyz.moeluoyu.tabskins.mixin;

import xyz.moeluoyu.tabskins.OfflineSkinManager;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.world.entity.player.PlayerSkin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Tab 列表渲染时，把 PlayerInfo.getSkin() 的返回值替换为按玩家名拉取的皮肤（若已就绪）。
 * extractContents 每帧执行，皮肤下载完成后会自动显示，无需任何刷新操作。
 */
@Environment(EnvType.CLIENT)
@Mixin(PlayerTabOverlay.class)
public final class PlayerTabOverlayMixin {
	/**
	 * 原版 26.4：showHead = connection.onlineMode()，离线服务器整个头像列直接不渲染
	 * （连史蒂夫都没有）。模组启用时强行返回 true，让 Tab 像正版服务器一样显示头像列。
	 */
	@Redirect(
		method = "extractContents",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientPacketListener;onlineMode()Z")
	)
	private boolean tabskins$forceHeadColumn(final ClientPacketListener connection) {
		OfflineSkinManager manager = OfflineSkinManager.get();
		if (manager != null && manager.forceHeads()) {
			return true;
		}
		return connection.onlineMode();
	}

	@Redirect(
		method = "extractContents",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/PlayerInfo;getSkin()Lnet/minecraft/world/entity/player/PlayerSkin;")
	)
	private PlayerSkin tabskins$resolveSkin(final PlayerInfo info) {
		OfflineSkinManager manager = OfflineSkinManager.get();
		if (manager != null) {
			PlayerSkin custom = manager.resolveOverride(info.getProfile());
			if (custom != null) {
				return custom;
			}
		}
		return info.getSkin();
	}
}
