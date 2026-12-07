package com.jarda.lifesteal.mixin;

import com.jarda.lifesteal.event.LavaFishingEvent;
import com.jarda.lifesteal.LifeSteal;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Mixin to intercept fishing hook behavior for Lava Fishing event.
 * Intercepts reel-in actions and cast registration for lava fishing.
 * Also modifies hook physics to seek the upper surface of source lava in the Nether.
 */
@Mixin(FishingHook.class)
public abstract class LavaFishingHookMixin {

    /** Vanilla bobber tick counter; 0 while the hook sits in liquid. */
    @Shadow
    private int life;

    /** Vanilla bite timer; raised past any reachable value to suppress bites. */
    @Shadow
    private int timeUntilHooked;

    private static final int SUPPRESSED_BITE_TIMER = Integer.MAX_VALUE / 2;

    /**
     * Modify hook physics to seek the upper surface of source lava in the Nether.
     * This runs at the end of the vanilla tick() method to adjust the hook position
     * after vanilla physics have been applied.
     * Also registers new hooks for lava fishing on their first tick.
     */
    @Inject(method = "tick", at = @At("TAIL"))
    private void adjustHookPositionInLava(CallbackInfo ci) {
        FishingHook hook = (FishingHook) (Object) this;
        
        // Only apply to server-side hooks owned by players
        net.minecraft.world.entity.player.Player player = hook.getPlayerOwner();
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return;
        }
        
        // Only in the Nether
        if (hook.level().dimension() != Level.NETHER) {
            return;
        }
        
        // Check if Lava Fishing event is active
        var manager = LifeSteal.getWeeklyEventManager();
        if (manager == null || !manager.hasActiveEvent()) {
            return;
        }
        
        var eventOpt = manager.getEvent(LavaFishingEvent.EVENT_ID);
        if (eventOpt.isEmpty()) {
            return;
        }
        
        var lavaEvent = (LavaFishingEvent) eventOpt.get();
        
        // Register new hooks for lava fishing on their first tick (life == 0)
        // The 'life' field is 0 when the hook is in liquid (not on ground)
        // Only register if this hook is not already tracked
        if (this.life == 0 && lavaEvent.canLavaFish(serverPlayer)) {
            if (!lavaEvent.hasActiveHookWithId(serverPlayer.getUUID(), hook.getId())) {
                LavaFishingEvent.onFishingRodCast(serverPlayer);
            }
        }

        // Check if this player is lava fishing
        if (!lavaEvent.canLavaFish(serverPlayer)) {
            return;
        }

        // Disable vanilla bite logic for lava fishing hooks
        // Set timeUntilHooked to a very large value so vanilla never triggers a bite
        if (this.timeUntilHooked < SUPPRESSED_BITE_TIMER) {
            this.timeUntilHooked = SUPPRESSED_BITE_TIMER;
        }
        
        // Get the hook's current position
        BlockPos hookPos = hook.blockPosition();
        BlockState state = hook.level().getBlockState(hookPos);
        
        // If hook is in source lava, adjust its Y position to sit on the surface
        if (state.is(Blocks.LAVA) && state.getBlock() instanceof LiquidBlock liquid) {
            int level = state.getValue(LiquidBlock.LEVEL);
            if (level == 0) {
                // Source lava - adjust hook to sit on the surface (Y + 1 - small offset)
                // The surface of a source lava block is at Y + 1 (top of block)
                // We want the bobber to float slightly above the surface
                double targetY = hookPos.getY() + 1.0 - 0.15; // Slightly below block top for visual
                double currentY = hook.getY();
                
                // Only adjust if we're significantly below the surface
                if (currentY < targetY - 0.1) {
                    // Move the hook up to the surface
                    hook.setPos(hook.getX(), targetY, hook.getZ());
                    // Reset vertical velocity to prevent sinking
                    hook.setDeltaMovement(hook.getDeltaMovement().x, 0, hook.getDeltaMovement().z);
                }
            }
        }
    }

    /**
     * Intercept reel-in action to check for lava fishing catch.
     * This is called when the player reels in their fishing rod (retrieve method).
     * We inject at TAIL so vanilla retrieve() runs first (discarding the hook, etc.),
     * then we override the result if this was a lava fishing hook.
     */
    @Inject(method = "retrieve", at = @At("TAIL"))
    private void onReelIn(ItemStack rod, CallbackInfoReturnable<Integer> cir) {
        FishingHook hook = (FishingHook) (Object) this;
        net.minecraft.world.entity.player.Player player = hook.getPlayerOwner();
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return;
        }
        
        InteractionResult result = LavaFishingEvent.onFishingRodReel(serverPlayer);
        if (result != InteractionResult.PASS) {
            // This was a lava fishing catch - override the vanilla result
            // Vanilla retrieve() has already discarded the hook, so we just need to override the return value
            cir.setReturnValue(result == InteractionResult.SUCCESS ? 1 : 0);
        }
    }
}