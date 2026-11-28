package uk.co.crimecraft.crimeserveressentials.licence;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.registries.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import uk.co.crimecraft.crimeserveressentials.api.licence.LicenceApi;

/** Immutable, strictly validated policy; failed reloads retain the previous policy. */
public record LicenceSettings(boolean enabled, Map<String, String> licences, List<Rule> rules) {
    public static final String FILE = "crime/crimeserveressentials-licences.json";
    public static final String DEFAULT = """
        {
          "schema": 1,
          "enabled": true,
          "licences": {
            "ae2_processors": "crimeserveressentials.licence.ae2_processors"
          },
          "rules": [
            {
              "id": "ae2_processor_presses",
              "adapter": "ae2:inscriber",
              "licence": "ae2_processors",
              "machines": ["ae2:inscriber"],
              "inputs": ["ae2:logic_processor_press", "ae2:calculation_processor_press", "ae2:engineering_processor_press", "ae2:silicon_press"]
            }
          ]
        }
        """;
    public LicenceSettings { licences = Map.copyOf(licences); rules = List.copyOf(rules); }
    public static LicenceSettings load(Path path) throws IOException {
        if (Files.notExists(path)) {
            Files.createDirectories(path.getParent());
            Files.writeString(path, DEFAULT, StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW);
        }
        if (Files.size(path) > 1_048_576) throw new IOException("Licence configuration exceeds 1 MiB");
        try (var reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            return parse(JsonParser.parseReader(reader).getAsJsonObject());
        } catch (RuntimeException failure) { throw new IOException("Invalid licence configuration: " + failure.getMessage(), failure); }
    }
    public static LicenceSettings parse(JsonObject json) {
        keys(json, "schema", "enabled", "licences", "rules");
        if (json.get("schema").getAsInt() != 1) throw new IllegalArgumentException("Unsupported licence schema");
        if (!json.get("enabled").isJsonPrimitive() || !json.getAsJsonPrimitive("enabled").isBoolean())
            throw new IllegalArgumentException("enabled must be boolean");
        var licences = new LinkedHashMap<String, String>();
        json.getAsJsonObject("licences").entrySet().forEach(e -> {
            if (!e.getKey().matches("[a-z0-9_]{1,64}")) throw new IllegalArgumentException("Invalid licence ID: " + e.getKey());
            var permission = e.getValue().getAsString();
            if (!permission.matches("[a-z0-9_-]+(?:\\.[a-z0-9_*-]+)+") || permission.length() > 256)
                throw new IllegalArgumentException("Invalid permission: " + permission);
            licences.put(e.getKey(), permission);
        });
        if (licences.size() > 256) throw new IllegalArgumentException("Too many licences");
        var rules = new ArrayList<Rule>(); var ids = new HashSet<String>();
        for (var entry : json.getAsJsonArray("rules")) {
            var rule = entry.getAsJsonObject(); keys(rule, "id", "adapter", "licence", "machines", "inputs", "outputs");
            var id = rule.get("id").getAsString();
            if (!id.matches("[a-z0-9_]{1,64}") || !ids.add(id)) throw new IllegalArgumentException("Invalid/duplicate rule ID: " + id);
            var adapter = ResourceLocation.parse(rule.get("adapter").getAsString());
            var capabilities = LicenceApi.adapters().get(adapter);
            if (capabilities == null) throw new IllegalArgumentException("No registered licence adapter: " + adapter);
            var licence = rule.get("licence").getAsString();
            if (!licences.containsKey(licence)) throw new IllegalArgumentException("Unknown licence: " + licence);
            var machines = selectors(rule, "machines"); var inputs = selectors(rule, "inputs"); var outputs = selectors(rule, "outputs");
            if (machines.isEmpty() && inputs.isEmpty() && outputs.isEmpty()) throw new IllegalArgumentException("Rule has no selectors: " + id);
            if (!inputs.isEmpty() && !capabilities.inputs() || !outputs.isEmpty() && !capabilities.outputs())
                throw new IllegalArgumentException("Adapter cannot inspect these item selectors: " + id);
            if (adapter.equals(LicenceApi.ITEM_USE) && inputs.isEmpty()) throw new IllegalArgumentException("Item use rule needs inputs: " + id);
            rules.add(new Rule(id, adapter, licence, machines, inputs, outputs));
        }
        if (rules.size() > 1024) throw new IllegalArgumentException("Too many rules");
        return new LicenceSettings(json.get("enabled").getAsBoolean(), licences, rules);
    }
    private static void keys(JsonObject object, String... allowed) {
        var keys = Set.of(allowed);
        for (var key : object.keySet()) if (!keys.contains(key)) throw new IllegalArgumentException("Unknown configuration field: " + key);
    }
    private static List<Selector> selectors(JsonObject object, String key) {
        if (!object.has(key)) return List.of();
        var result = new ArrayList<Selector>();
        for (var element : object.getAsJsonArray(key)) {
            var value = element.getAsString(); boolean tag = value.startsWith("#");
            result.add(new Selector(ResourceLocation.parse(tag ? value.substring(1) : value), tag));
        }
        if (result.size() > 256 || result.isEmpty()) throw new IllegalArgumentException("Selectors must contain 1..256 entries: " + key);
        return List.copyOf(result);
    }
    public record Selector(ResourceLocation id, boolean tag) {
        public boolean item(ItemStack stack) {
            return !stack.isEmpty() && (tag ? stack.is(TagKey.create(Registries.ITEM, id)) : BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(id));
        }
        public boolean machine(ResourceLocation machine) {
            return tag ? BuiltInRegistries.BLOCK.getOptional(machine).map(block -> block.defaultBlockState().is(TagKey.create(Registries.BLOCK, id))).orElse(false) : id.equals(machine);
        }
    }
    public record Rule(String id, ResourceLocation adapter, String licence, List<Selector> machines, List<Selector> inputs, List<Selector> outputs) {
        public Rule { machines = List.copyOf(machines); inputs = List.copyOf(inputs); outputs = List.copyOf(outputs); }
        public boolean matches(LicenceApi.Process process) {
            return adapter.equals(process.adapter()) && (machines.isEmpty() || machines.stream().anyMatch(s -> s.machine(process.machine())))
                    && (inputs.isEmpty() || inputs.stream().anyMatch(s -> process.inputs().stream().anyMatch(s::item)))
                    && (outputs.isEmpty() || outputs.stream().anyMatch(s -> process.outputs().stream().anyMatch(s::item)));
        }
    }
}
