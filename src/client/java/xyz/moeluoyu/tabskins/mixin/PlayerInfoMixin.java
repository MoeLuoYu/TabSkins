package xyz.moeluoyu.tabskins.mixin;

import xyz.moeluoyu.tabskins.OfflineSkinManager;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.world.entity.player.PlayerSkin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 可选全局模式（config: affectWorldSkins=true）：游戏内实体渲染使用的 PlayerInfo.getSkin()
 * 同样返回按名拉取的皮肤。默认关闭，避免与 CustomSkinLoader 等同类模组冲突。
 */
@Environment(EnvType.CLIENT)
@Mixin(PlayerInfo.class)
public final class PlayerInfoMixin {
	@Inject(method = "getSkin", at = @At("HEAD"), cancellable = true)
	private void tabskins$worldSkin(final CallbackInfoReturnable<PlayerSkin> cir) {
		OfflineSkinManager manager = OfflineSkinManager.get();
		if (manager == null) {
			return;
		}
		PlayerInfo self = (PlayerInfo) (Object) this;
		PlayerSkin custom = manager.resolveWorldOverride(self.getProfile());
		if (custom != null) {
			cir.setReturnValue(custom);
		}
	}
}
