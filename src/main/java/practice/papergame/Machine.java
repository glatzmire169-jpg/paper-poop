package practice.papergame;

import java.util.Random;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.phys.BlockHitResult;

/** Layout is found from the lever, so it survives restarts and can be hand-built. */
final class Machine {
    private static final int ROLL_TICKS = 40;
    private static final Random RANDOM = new Random();
    private static volatile Round round;

    private static final class Round {
        ServerLevel level;
        Layout layout;
        UUID player;
        int a, b, age;
        String mode;
    }

    private record Layout(BlockPos gold, Direction front, BlockPos signA, BlockPos signB, BlockPos info) {
        static Layout fromLever(Level level, BlockPos lever) {
            BlockState state = level.getBlockState(lever);
            if (!state.is(Blocks.LEVER) || state.getValue(LeverBlock.FACE) != AttachFace.WALL) return null;
            Direction front = state.getValue(LeverBlock.FACING);
            BlockPos gold = lever.relative(front.getOpposite());
            // "Left" as seen by someone looking at the front of the machine.
            Direction left = front.getOpposite().getCounterClockWise();
            BlockPos a = gold.relative(left), b = gold.relative(left.getOpposite());
            if (!level.getBlockState(gold).is(Blocks.GOLD_BLOCK)
                    || !level.getBlockState(a).is(Blocks.DISPENSER)
                    || !level.getBlockState(b).is(Blocks.DISPENSER)
                    || !level.getBlockState(a.below()).is(Blocks.DIAMOND_BLOCK)
                    || !level.getBlockState(b.below()).is(Blocks.EMERALD_BLOCK)) return null;
            return new Layout(gold, front, a.below().relative(front),
                    b.below().relative(front), gold.below().relative(front));
        }
    }

    static void reset() { round = null; }

    static InteractionResult onUse(Player player, Level level, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND || player.isShiftKeyDown() && !player.getMainHandItem().isEmpty()
                || player.isSpectator()) return InteractionResult.PASS;
        if (level.isClientSide() && !PaperGameClient.allowed()) return InteractionResult.PASS;
        BlockPos pos = hit.getBlockPos();

        // Sneak + empty hand on the gold block opens settings.
        if (level.isClientSide() && player.isShiftKeyDown() && level.getBlockState(pos).is(Blocks.GOLD_BLOCK)) {
            PaperGameClient.requestSettings();
            return InteractionResult.FAIL;
        }
        if (player.isShiftKeyDown()) return InteractionResult.PASS;

        Layout layout = Layout.fromLever(level, pos);
        if (layout == null) return InteractionResult.PASS;
        if (round != null) return InteractionResult.FAIL; // no flicking mid-roll

        if (level instanceof ServerLevel serverLevel) {
            MinecraftServer server = serverLevel.getServer();
            if (server.isDedicatedServer() || server.isPublished()) return InteractionResult.PASS;
            round = draw(serverLevel, layout, player.getUUID());
        }
        return InteractionResult.PASS; // let vanilla flip the lever
    }

    private static int number() { return 1 + RANDOM.nextInt(9); }

    private static Round draw(ServerLevel level, Layout layout, UUID player) {
        Round r = new Round();
        r.level = level;
        r.layout = layout;
        r.player = player;
        boolean biased = PaperGameClient.biased;
        int rate = PaperGameClient.winRate;
        r.mode = biased ? "RIGGED " + rate + "%" : "FAIR MODE";
        if (!biased) {
            r.a = number();
            r.b = number();
        } else if (RANDOM.nextInt(100) < rate) {
            int x = number(), y;
            do { y = number(); } while (y == x);
            r.a = Math.max(x, y);
            r.b = Math.min(x, y);
        } else {
            r.a = r.b = number();
        }
        return r;
    }

    static void tick(MinecraftServer server) {
        Round r = round;
        if (r == null || r.level.getServer() != server) return;
        r.age++;
        BlockPos gold = r.layout.gold();
        if (r.age < ROLL_TICKS) {
            if (r.age % 4 == 1) {
                int a = number(), b = number();
                show(r.level, r.layout, r.mode, "> " + a + " <", "> " + b + " <", "rolling...", "rolling...");
                sound(r.level, gold, SoundEvents.NOTE_BLOCK_HAT.value(), 0.8f + r.age / 50f);
            }
            return;
        }
        String resultA = r.a > r.b ? "WINNER" : r.a < r.b ? "lost" : "TIE";
        String resultB = r.b > r.a ? "WINNER" : r.b < r.a ? "lost" : "TIE";
        show(r.level, r.layout, r.mode, "> " + r.a + " <", "> " + r.b + " <", resultA, resultB);
        sound(r.level, gold, r.a > r.b ? SoundEvents.PLAYER_LEVELUP
                : r.a < r.b ? SoundEvents.NOTE_BLOCK_BASS.value()
                : SoundEvents.EXPERIENCE_ORB_PICKUP, 1f);
        ServerPlayer player = server.getPlayerList().getPlayer(r.player);
        if (player != null) {
            String winner = r.a > r.b ? "Diamond wins" : r.a < r.b ? "Emerald wins" : "Tie";
            player.displayClientMessage(Component.literal(
                    "[SIMULATION] Diamond " + r.a + " - " + r.b + " Emerald: " + winner), true);
        }
        round = null;
    }

    private static void sound(ServerLevel level, BlockPos pos, SoundEvent event, float pitch) {
        level.playSound(null, pos, event, SoundSource.BLOCKS, 1f, pitch);
    }

    private static void show(ServerLevel level, Layout l, String mode,
                             String a, String b, String resultA, String resultB) {
        write(level, l.signA(), "DIAMOND (A)", a, resultA, "SIMULATION");
        write(level, l.signB(), "EMERALD (B)", b, resultB, "SIMULATION");
        write(level, l.info(), "PRACTICE ONLY", mode, "SIMULATION", "not real odds");
    }

    private static void write(ServerLevel level, BlockPos pos, String... lines) {
        if (!(level.getBlockEntity(pos) instanceof SignBlockEntity sign)) return;
        sign.updateText(text -> {
            for (int i = 0; i < 4; i++) text = text.setMessage(i, Component.literal(lines[i]));
            return text;
        }, true);
        sign.setWaxed(true);
    }

    /** Builds four blocks ahead of the player, facing them. Never overwrites blocks. */
    static void build(UUID playerId) {
        MinecraftServer server = Minecraft.getInstance().getSingleplayerServer();
        if (server == null) return;
        server.execute(() -> {
            ServerPlayer player = server.getPlayerList().getPlayer(playerId);
            if (player == null) return;
            ServerLevel level = player.level();
            Direction look = player.getDirection(), front = look.getOpposite();
            Direction left = look.getCounterClockWise();
            BlockPos gold = player.blockPosition().relative(look, 4).above();
            BlockPos a = gold.relative(left), b = gold.relative(left.getOpposite());

            for (BlockPos p : new BlockPos[] {a, gold, b}) {
                for (BlockPos q : new BlockPos[] {p, p.below(), p.relative(front), p.below().relative(front)}) {
                    if (!level.getBlockState(q).canBeReplaced()) {
                        player.displayClientMessage(Component.literal(
                                "Not enough room. Try an open, flat area."), false);
                        return;
                    }
                }
            }
            level.setBlockAndUpdate(a.below(), Blocks.DIAMOND_BLOCK.defaultBlockState());
            level.setBlockAndUpdate(gold.below(), Blocks.SMOOTH_STONE.defaultBlockState());
            level.setBlockAndUpdate(b.below(), Blocks.EMERALD_BLOCK.defaultBlockState());
            BlockState dispenser = Blocks.DISPENSER.defaultBlockState().setValue(DispenserBlock.FACING, front);
            level.setBlockAndUpdate(a, dispenser);
            level.setBlockAndUpdate(gold, Blocks.GOLD_BLOCK.defaultBlockState());
            level.setBlockAndUpdate(b, dispenser);
            level.setBlockAndUpdate(gold.relative(front), Blocks.LEVER.defaultBlockState()
                    .setValue(LeverBlock.FACE, AttachFace.WALL).setValue(LeverBlock.FACING, front));
            BlockState sign = Blocks.OAK_WALL_SIGN.defaultBlockState().setValue(WallSignBlock.FACING, front);
            Layout layout = new Layout(gold, front, a.below().relative(front),
                    b.below().relative(front), gold.below().relative(front));
            level.setBlockAndUpdate(layout.signA(), sign);
            level.setBlockAndUpdate(layout.signB(), sign);
            level.setBlockAndUpdate(layout.info(), sign);
            show(level, layout, "flick lever", "> ? <", "> ? <", "ready", "ready");
        });
    }
}
