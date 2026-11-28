package uk.co.crimecraft.crimeserveressentials.licence;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import uk.co.crimecraft.crimeserveressentials.api.licence.LicenceApi;

/** No machine-owned state. Every decision derives from current territory and current team permissions. */
public final class PlotLicences {
    public record Territory(String key, Set<UUID> members) {
        public Territory { members = Set.copyOf(members); }
    }
    public interface Territories { Optional<Territory> at(ServerLevel level, BlockPos pos); }
    public interface Permissions { boolean has(UUID member, String permission); }
    private record CacheKey(Territory territory, String permission) {}
    private final Territories territories;
    private final Permissions permissions;
    private final Map<CacheKey, Boolean> decisions = new HashMap<>();
    private record MachineKey(net.minecraft.resources.ResourceLocation adapter, net.minecraft.resources.ResourceLocation machine) {}
    private final Map<MachineKey, Boolean> machineMatches = new HashMap<>();
    private Map<net.minecraft.resources.ResourceLocation, List<LicenceSettings.Rule>> byAdapter;
    private long tick = Long.MIN_VALUE;
    private LicenceSettings settings;
    public PlotLicences(LicenceSettings settings, Territories territories, Permissions permissions) {
        this.territories = territories; this.permissions = permissions; settings(settings);
    }
    public void settings(LicenceSettings settings) {
        this.settings = settings;
        byAdapter = settings.rules().stream().collect(java.util.stream.Collectors.groupingBy(LicenceSettings.Rule::adapter));
        invalidate();
    }
    public LicenceSettings settings() { return settings; }
    public Set<net.minecraft.resources.ResourceLocation> activeAdapters() {
        if (!settings.enabled()) return Set.of();
        return settings.rules().stream().map(LicenceSettings.Rule::adapter).collect(java.util.stream.Collectors.toUnmodifiableSet());
    }
    public void invalidate() { decisions.clear(); machineMatches.clear(); tick = Long.MIN_VALUE; }
    public boolean mayApply(net.minecraft.resources.ResourceLocation adapter, net.minecraft.resources.ResourceLocation machine) {
        if (!settings.enabled()) return false;
        return machineMatches.computeIfAbsent(new MachineKey(adapter, machine), key -> byAdapter.getOrDefault(adapter, List.of()).stream()
                .anyMatch(rule -> rule.machines().isEmpty() || rule.machines().stream().anyMatch(s -> s.machine(machine))));
    }
    public LicenceApi.Decision check(LicenceApi.Process process) {
        if (!process.level().getServer().isSameThread()) throw new IllegalStateException("Licence checks require the server thread");
        if (!LicenceApi.adapters().containsKey(process.adapter())) return LicenceApi.Decision.deny("Unknown processing adapter", Set.of());
        if (!settings.enabled()) return LicenceApi.Decision.allow();
        var required = new LinkedHashSet<String>();
        for (var rule : byAdapter.getOrDefault(process.adapter(), List.of())) if (rule.matches(process)) required.add(rule.licence());
        if (required.isEmpty()) return LicenceApi.Decision.allow();
        var territory = territories.at(process.level(), process.controller()).orElse(null);
        if (territory == null || territory.members().isEmpty()) return LicenceApi.Decision.deny("No occupied plot at machine", required);
        // A controller alone cannot license a multiblock extending into another plot or wilderness.
        for (var pos : process.footprint()) {
            var part = territories.at(process.level(), pos).orElse(null);
            if (part == null || !part.key().equals(territory.key())) return LicenceApi.Decision.deny("Machine footprint crosses plot boundary", required);
        }
        long now = process.level().getServer().getTickCount();
        if (now != tick) { decisions.clear(); tick = now; }
        var missing = new LinkedHashSet<String>();
        for (var licence : required) {
            var permission = settings.licences().get(licence);
            boolean allowed = decisions.computeIfAbsent(new CacheKey(territory, permission), key -> {
                // Evaluate everyone, also starting asynchronous loads for offline members after an earlier success.
                boolean result = false;
                for (var member : territory.members()) result |= permissions.has(member, permission);
                return result;
            });
            if (!allowed) missing.add(licence);
        }
        return missing.isEmpty() ? LicenceApi.Decision.allow() : LicenceApi.Decision.deny("Plot team lacks required licence", missing);
    }
}
