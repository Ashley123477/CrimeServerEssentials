package uk.co.crimecraft.crimeserveressentials.mixin;

import net.minecraft.network.protocol.PacketUtils;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.Entity;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import uk.co.crimecraft.crimeserveressentials.module.afk.AfkService;
import uk.co.crimecraft.crimeserveressentials.module.afk.PlayerActivity;

@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ServerActivityMixin {
    @Shadow public ServerPlayer player;
    @Shadow private Vec3 awaitingPositionFromClient;
    @Unique private Entity crimeserveressentials$vehicle;
    @Unique private float crimeserveressentials$vehicleYaw;

    // Hook only reset calls originating in client action handlers, not ServerPlayer.resetLastActionTime itself.
    // Server commands, damage, automatic inventory updates and other mods' timer resets do not count.
    @Inject(method = {"handlePlayerAction", "handleUseItemOn", "handleUseItem", "handleSetCarriedItem",
            "handleAnimate", "handlePlayerCommand", "handleInteract", "handleClientCommand",
            "handleContainerClick", "handlePlaceRecipe", "handleContainerButtonClick", "updateSignText"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerPlayer;resetLastActionTime()V"))
    private void crimeserveressentials$interaction(CallbackInfo ci) { AfkService.activity(player); }

    // Commands count for idle kicking, but must not clear /afk before its toggle executes.
    @Inject(method = "tryHandleChat", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerPlayer;resetLastActionTime()V"))
    private void crimeserveressentials$chatCommand(CallbackInfo ci) { AfkService.activity(player, false); }

    @Inject(method = "broadcastChatMessage", at = @At("HEAD"))
    private void crimeserveressentials$chatActivity(CallbackInfo ci) { AfkService.activity(player); }

    @Inject(method = "handleMovePlayer", at = @At("HEAD"))
    private void crimeserveressentials$move(ServerboundMovePlayerPacket packet, CallbackInfo ci) {
        PacketUtils.ensureRunningOnSameThread(packet, (ServerGamePacketListenerImpl)(Object)this, player.serverLevel());
        if (awaitingPositionFromClient != null || player.isChangingDimension()) return;
        double dx = packet.getX(player.getX()) - player.getX();
        double dy = packet.getY(player.getY()) - player.getY();
        double dz = packet.getZ(player.getZ()) - player.getZ();
        if (!Double.isFinite(dx) || !Double.isFinite(dy) || !Double.isFinite(dz)) return;
        var vehicle = player.getVehicle();
        float carriedYaw = vehicle != null && vehicle == crimeserveressentials$vehicle
                ? Mth.wrapDegrees(vehicle.getYRot() - crimeserveressentials$vehicleYaw) : 0;
        crimeserveressentials$vehicle = vehicle;
        crimeserveressentials$vehicleYaw = vehicle == null ? 0 : vehicle.getYRot();
        // Boats can turn the passenger camera without mouse input; subtract the vehicle's turn.
        if (packet.hasRotation() && PlayerActivity.looking(player.getYRot() + carriedYaw, player.getXRot(),
                packet.getYRot(player.getYRot()), packet.getXRot(player.getXRot()))
                || packet.hasPosition() && PlayerActivity.movement(dx, dy, dz,
                player.getDeltaMovement().x, player.getDeltaMovement().z, player.isPassenger(),
                player.hurtTime > 0, player.onGround(), packet.isOnGround())) AfkService.activity(player);
    }

    // Vehicle positions may change passively. Count rider controls instead.
    @Inject(method = "handlePlayerInput", at = @At("TAIL"))
    private void crimeserveressentials$input(ServerboundPlayerInputPacket packet, CallbackInfo ci) {
        if (packet.getXxa() != 0 || packet.getZza() != 0 || packet.isJumping()) AfkService.activity(player);
    }
}
