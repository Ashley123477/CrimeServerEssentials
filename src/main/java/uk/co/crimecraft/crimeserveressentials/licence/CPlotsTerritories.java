package uk.co.crimecraft.crimeserveressentials.licence;

import com.ashley.cplots.api.util.RegionProfile;
import com.ashley.cplots.api.util.helper.RegionHelper;
import com.ashley.cplots.api.util.helper.RegionTeamHelper;
import com.ashley.cplots.persistence.PersistentPlots;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** Uses canonical leases, including protectors/rent acceptors in unloaded chunks. Never loads a chunk. */
public final class CPlotsTerritories implements PlotLicences.Territories {
    private int tick = Integer.MIN_VALUE;
    private List<RegionProfile> profiles = List.of();
    private record Chunk(net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dimension, int x, int z) {}
    private final Map<Chunk, List<RegionProfile>> chunks = new HashMap<>();
    private final Map<RegionProfile, Optional<PlotLicences.Territory>> teams = new IdentityHashMap<>();
    @Override public Optional<PlotLicences.Territory> at(ServerLevel level, BlockPos pos) {
        if (!PersistentPlots.active()) return Optional.empty();
        int now = level.getServer().getTickCount();
        if (now != tick) {
            // Expire canonical leases before selecting a tenant; an ended lease cannot authorise a machine.
            PersistentPlots.expireIfNeeded();
            profiles = List.copyOf(RegionHelper.allProfiles.values()); teams.clear(); chunks.clear(); tick = now;
        }
        RegionProfile selected = null;
        var chunk = new Chunk(level.dimension(), pos.getX() >> 4, pos.getZ() >> 4);
        var candidates = chunks.computeIfAbsent(chunk, key -> profiles.stream().filter(profile -> {
            if (profile.getLevel() != level || profile.isGlobal()) return false;
            var box = profile.getRegion(); int x = key.x() << 4, z = key.z() << 4;
            return box.maxX > x && box.minX < (double)x + 16 && box.maxZ > z && box.minZ < (double)z + 16;
        }).toList());
        for (var profile : candidates) {
            if (profile.getLevel() == level && !profile.isGlobal() && profile.getRegion().contains(Vec3.atCenterOf(pos))
                    && RegionHelper.precedes(profile, selected)) selected = profile;
        }
        // The highest-priority domain wins even when vacant. Never fall through to a licensed plot underneath.
        return selected == null ? Optional.empty() : teams.computeIfAbsent(selected, this::occupants);
    }
    private Optional<PlotLicences.Territory> occupants(RegionProfile profile) {
        var lease = PersistentPlots.tenant(profile);
        if (lease == null || lease.tenant == null) return Optional.empty();
        var team = RegionTeamHelper.getTeam(lease.tenant);
        if (team == null) return Optional.empty();
        var members = new LinkedHashSet<UUID>();
        var owner = team.getOwnerUUID(); if (owner != null) members.add(owner);
        for (var member : team.getMembers()) members.add(member.getID());
        // Invitations and allies are deliberately excluded.
        return Optional.of(new PlotLicences.Territory(PersistentPlots.key(profile.getLevel(), profile.getOrigin().getBlockPos()), members));
    }
}
