package uk.co.crimecraft.crimeserveressentials.module.audit;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.nbt.TagParser;

/** Validates both snapshots before mutation and compensates a rejected/partial write where possible. */
public final class BlockRecovery {
    private record Prepared(net.minecraft.world.level.block.state.BlockState state,BlockEntity entity) {}
    private static Prepared prepare(ServerLevel level,BlockPos pos,BlockSnapshot snapshot) throws Exception {
        var state=snapshot.resolve(level);
        var entity=snapshot.blockEntity().isEmpty()?null:BlockEntity.loadStatic(pos,state,TagParser.parseTag(snapshot.blockEntity()),level.registryAccess());
        if(!snapshot.blockEntity().isEmpty() && entity==null) throw new IllegalArgumentException("Missing or invalid block entity");
        return new Prepared(state,entity);
    }
    public static void apply(ServerLevel level,BlockPos pos,BlockSnapshot expected,BlockSnapshot desired) throws Exception {
        if(!level.hasChunkAt(pos) || !expected.equivalent(BlockSnapshot.capture(level,pos))) throw new IllegalStateException("Snapshot conflict");
        var target=prepare(level,pos,desired); var original=prepare(level,pos,expected);
        try {
            write(level,pos,target);
            if(!desired.equivalent(BlockSnapshot.capture(level,pos))) throw new IllegalStateException("Restored snapshot did not match");
        } catch(Exception failure) {
            try {
                write(level,pos,original);
                if(!expected.equivalent(BlockSnapshot.capture(level,pos))) throw new IllegalStateException("Compensation did not match original snapshot");
            } catch(Exception compensation) { failure.addSuppressed(compensation); }
            throw failure;
        }
    }
    private static void write(ServerLevel level,BlockPos pos,Prepared prepared) {
        if(level.getBlockEntity(pos)!=null) level.removeBlockEntity(pos);
        if(!level.setBlock(pos,prepared.state(),2|16) && level.getBlockState(pos)!=prepared.state()) throw new IllegalStateException("Block write rejected");
        if(prepared.entity()!=null) { level.setBlockEntity(prepared.entity()); prepared.entity().setChanged(); }
        level.sendBlockUpdated(pos,prepared.state(),prepared.state(),2);
    }
}
