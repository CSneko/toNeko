package org.cneko.toneko.common.mod.blocks;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import org.cneko.toneko.common.mod.settlement.SettlementMenu;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.cneko.toneko.common.mod.items.ToNekoItems;
import org.cneko.toneko.common.mod.util.NekoIds;

public class TeaTableBlock extends BaseEntityBlock {
    public static final String ID = "tea_table";
    public static final MapCodec<TeaTableBlock> CODEC = simpleCodec(TeaTableBlock::new);
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static final VoxelShape X_SEATS = Shapes.or(
            box(3, 10, 2, 13, 12, 14), box(6, 0, 5, 10, 10, 11),
            box(-10, 5, 4, -2, 7, 12), box(18, 5, 4, 26, 7, 12),
            box(-8, 0, 6, -4, 5, 10), box(20, 0, 6, 24, 5, 10));
    private static final VoxelShape Z_SEATS = Shapes.or(
            box(2, 10, 3, 14, 12, 13), box(5, 0, 6, 11, 10, 10),
            box(4, 5, -10, 12, 7, -2), box(4, 5, 18, 12, 7, 26),
            box(6, 0, -8, 10, 5, -4), box(6, 0, 20, 10, 5, 24));

    public static BlockBehaviour.Properties tableProperties() {
        return NekoIds.blockProps(ID).strength(1.5f).sound(SoundType.WOOD)
                .noOcclusion().pushReaction(PushReaction.BLOCK);
    }

    public TeaTableBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected MapCodec<TeaTableBlock> codec() {
        return CODEC;
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction facing = context.getHorizontalDirection().getOpposite();
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockState neighbor = context.getLevel().getBlockState(context.getClickedPos().relative(side));
            if (neighbor.is(this) && neighbor.getValue(FACING).getAxis() == side.getAxis()) {
                facing = neighbor.getValue(FACING);
                break;
            }
        }
        return defaultBlockState().setValue(FACING, facing);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return rotate(state, mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos,
                                  CollisionContext context) {
        return state.getValue(FACING).getAxis() == Direction.Axis.Z ? X_SEATS : Z_SEATS;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new TeaTableBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide() ? null : createTickerHelper(type, ToNekoBlockEntities.TEA_TABLE, TeaTableBlockEntity::tick);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (placer instanceof ServerPlayer player && level.getBlockEntity(pos) instanceof TeaTableBlockEntity table) {
            table.setManager(player.getUUID());
        }
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                               BlockHitResult hit) {
        if (!player.getMainHandItem().isEmpty() || player.isSpectator()) return InteractionResult.PASS;
        if (level instanceof ServerLevel server && server.getBlockEntity(pos) instanceof TeaTableBlockEntity table) {
            if (player.isShiftKeyDown() && player instanceof ServerPlayer sp) SettlementMenu.open(sp, table);
            else table.sitOrTap(server, player);
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                          Player player, InteractionHand hand, BlockHitResult hit) {
        if (player.isSpectator()) return InteractionResult.PASS;
        if (stack.is(ToNekoItems.CHRISTMAS_BELL)) {
            if (level instanceof ServerLevel server && server.getBlockEntity(pos) instanceof TeaTableBlockEntity table) {
                table.playChristmasSong(server, player, false);
            }
            return InteractionResult.SUCCESS;
        }
        if (stack.is(Items.BOOK)) {
            if (level instanceof ServerLevel server && server.getBlockEntity(pos) instanceof TeaTableBlockEntity table) {
                table.readRecord(server, player);
            }
            return InteractionResult.SUCCESS;
        }
        if (stack.is(ToNekoItems.COFFEE_BEANS)) {
            if (level instanceof ServerLevel server && server.getBlockEntity(pos) instanceof TeaTableBlockEntity table
                    && table.inviteNeko(server, player)) {
                stack.consume(1, player);
            }
            return InteractionResult.SUCCESS;
        }
        return super.useItemOn(stack, state, level, pos, player, hand, hit);
    }
}
