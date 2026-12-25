package nl.requios.effortlessbuilding.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import nl.requios.effortlessbuilding.buildpipeline.BuildPipelineClient;
import nl.requios.effortlessbuilding.compat.opac.OPACIntegration;
import nl.requios.effortlessbuilding.config.ServerConfig;
import nl.requios.effortlessbuilding.utilities.PlacedBlockTracker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

@Mixin(BlockItem.class)
public class MixinBlockItem {

    // Client: cancel vanilla block placement whenever the build pipeline should intercept.
    // Server: enforce OPAC claim access on vanilla single placement — the drag-unsafe fallback that
    // bypasses the build pipeline. Mirrors the CLAIM_DENIED check in ConstraintSystem.processBlocks.
    @Inject(method = "place(Lnet/minecraft/world/item/context/BlockPlaceContext;)Lnet/minecraft/world/InteractionResult;", at = @At("HEAD"), cancellable = true)
    private void onPlace(BlockPlaceContext context, CallbackInfoReturnable<InteractionResult> cir) {
        Level level = context.getLevel();
        if (level.isClientSide()) {
            if (!BuildPipelineClient.shouldInterceptPlacing()) return;
            cir.setReturnValue(InteractionResult.sidedSuccess(true));
            cir.cancel();
            return;
        }
        if (!ServerConfig.INSTANCE.enforceClaimAccess) return;
        if (!OPACIntegration.isAvailable()) return;
        Player player = context.getPlayer();
        if (!(player instanceof ServerPlayer serverPlayer)) return;
        BlockState state = ((BlockItem) (Object) this).getBlock().getStateForPlacement(context);
        if (OPACIntegration.isPlaceDenied(player, (ServerLevel) level, context.getClickedPos(), state)) {
            serverPlayer.displayClientMessage(Component.translatable("effortlessbuilding.message.claim_denied"), true);
            cir.setReturnValue(InteractionResult.FAIL);
            cir.cancel();
        }
    }

    // Track vanilla single-block placements so survival players can break them with build-mode breaking.
    @Inject(method = "place(Lnet/minecraft/world/item/context/BlockPlaceContext;)Lnet/minecraft/world/InteractionResult;", at = @At("TAIL"))
    private void effortlessbuilding$trackPlacement(BlockPlaceContext context, CallbackInfoReturnable<InteractionResult> cir) {
        InteractionResult result = cir.getReturnValue();
        if (!result.consumesAction()) return;

        Player player = context.getPlayer();
        if (player == null) return;

        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();

        if (level.isClientSide()) {
            PlacedBlockTracker.clientTrackAll(level.dimension(), List.of(pos));
        } else if (player instanceof ServerPlayer) {
            PlacedBlockTracker.trackAll(player.getUUID(), level.dimension(), List.of(pos));
        }
    }
}
