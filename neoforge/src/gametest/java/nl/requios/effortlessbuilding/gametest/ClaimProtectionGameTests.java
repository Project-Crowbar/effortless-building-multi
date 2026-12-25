package nl.requios.effortlessbuilding.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import nl.requios.effortlessbuilding.Constants;
import nl.requios.effortlessbuilding.config.ServerConfig;
import xaero.pac.common.server.api.OpenPACServerAPI;
import xaero.pac.common.server.claims.ServerClaimsManager;

import java.util.UUID;

/**
 * Verifies that the vanilla single-placement path (the drag-unsafe fallback that bypasses the build
 * pipeline) respects Open Parties and Claims, matching the pipeline's {@code CLAIM_DENIED} check.
 *
 * <p>Runs only when OPAC is loaded; drop the OPAC NeoForge jar into {@code runs/gameTestServer/mods}
 * to exercise it (same pattern as the compat matrix in {@link DragSafetyGameTests}). A drag-unsafe
 * block (oak door) placed inside a claim the player lacks access to is rejected; inside a claim the
 * player owns it is placed.
 */
@GameTestHolder(Constants.MOD_ID)
@PrefixGameTestTemplate(false)
public class ClaimProtectionGameTests {

    private static final String TEMPLATE = "empty";

    @GameTest(template = TEMPLATE)
    public static void dragUnsafeSinglePlacementRespectsClaims(GameTestHelper helper) {
        if (!ModList.get().isLoaded("openpartiesandclaims")) {
            Constants.LOG.info("[ClaimTest] skipped: openpartiesandclaims not loaded");
            helper.succeed();
            return;
        }

        boolean previous = ServerConfig.INSTANCE.enforceClaimAccess;
        ServerConfig.INSTANCE.enforceClaimAccess = true;
        ServerLevel level = helper.getLevel();
        ServerPlayer player = fakePlayer(helper);
        BlockPos pos = helper.absolutePos(new BlockPos(2, 2, 2));
        try {
            // Ground so the door resolves a placement state.
            level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());

            // Denied: the chunk is claimed by a player other than the fake player.
            UUID stranger = UUID.randomUUID();
            claim(helper, level, pos, stranger);
            placeSingle(helper, level, player, pos, (BlockItem) Items.OAK_DOOR);
            if (!level.getBlockState(pos).isAir()) {
                helper.fail("door was placed in a denied claim: " + level.getBlockState(pos));
            }

            // Allowed: the chunk is claimed by the placing player.
            unclaim(helper, level, pos);
            claim(helper, level, pos, player.getUUID());
            placeSingle(helper, level, player, pos, (BlockItem) Items.OAK_DOOR);
            if (level.getBlockState(pos).isAir()) {
                helper.fail("door was not placed in an allowed claim");
            }
        } finally {
            unclaim(helper, level, pos);
            ServerConfig.INSTANCE.enforceClaimAccess = previous;
        }
        helper.succeed();
    }

    /** Runs the vanilla single-placement path ({@link BlockItem#place}) server-side. */
    private static void placeSingle(GameTestHelper helper, ServerLevel level, ServerPlayer player,
                                    BlockPos pos, BlockItem item) {
        ItemStack stack = new ItemStack(item);
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        BlockPlaceContext context = new BlockPlaceContext(level, player, InteractionHand.MAIN_HAND, stack, hit) {};
        item.place(context);
    }

    private static void claim(GameTestHelper helper, ServerLevel level, BlockPos pos, UUID owner) {
        ServerClaimsManager claims = (ServerClaimsManager) OpenPACServerAPI
                .get(level.getServer()).getServerClaimsManager();
        if (claims.claim(level.dimension().location(), owner, -1, pos.getX() >> 4, pos.getZ() >> 4, false) == null) {
            helper.fail("could not create claim at " + pos);
        }
    }

    private static void unclaim(GameTestHelper helper, ServerLevel level, BlockPos pos) {
        ServerClaimsManager claims = (ServerClaimsManager) OpenPACServerAPI
                .get(level.getServer()).getServerClaimsManager();
        claims.unclaim(level.dimension().location(), pos.getX() >> 4, pos.getZ() >> 4);
    }

    /** A fake player does not fire login events, so the mod's join sync stays out of the tests. */
    private static ServerPlayer fakePlayer(GameTestHelper helper) {
        return net.neoforged.neoforge.common.util.FakePlayerFactory.getMinecraft(helper.getLevel());
    }
}