package uk.co.crimecraft.crimeserveressentials.module.chat;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;

public final class TagCatalog {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private final Path file;
    private List<TagDefinition> tags = List.of();
    private static List<TagDefinition> defaults() { return List.of(
            new TagDefinition("vip", "&6[VIP]", "A little extra status.", "minecraft:gold_ingot", 10),
            new TagDefinition("criminal", "&c[Criminal]", "Life on the wrong side of the law.", "minecraft:iron_sword", 20),
            new TagDefinition("law", "&9[Law]", "Keeping order on the streets.", "minecraft:shield", 30),
            defaultTag("hustler", "&e[Hustler]", "Turning pocket change into an empire.", "ceconomy:copper_coin", "minecraft:copper_ingot", 40),
            defaultTag("dealer", "&2[Dealer]", "The streets know who to call.", "calemicrime:teenth_of_kush", "minecraft:bundle", 50),
            defaultTag("smuggler", "&8[Smuggler]", "Precious cargo. No questions asked.", "calemicrime:bag", "minecraft:chest", 60),
            defaultTag("grower", "&a[Grower]", "Green fingers and a secret harvest.", "calemicrime:cannabis_seeds", "minecraft:wheat_seeds", 70),
            defaultTag("botanist", "&2[Botanist]", "Every great strain starts with good genetics.", "calemicrime:cannabis_field_guide", "minecraft:book", 80),
            defaultTag("chemist", "&b[Chemist]", "Precision, patience and a hazmat suit.", "calemicrime:hazmat_hood", "minecraft:brewing_stand", 90),
            defaultTag("kingpin", "&4[Kingpin]", "Big money. Bigger influence.", "ceconomy:rich_money_bag", "minecraft:netherite_ingot", 100),
            defaultTag("high_roller", "&6[High Roller]", "Small stakes were never the plan.", "ceconomy:diamond_coin", "minecraft:diamond", 110),
            defaultTag("banker", "&e[Banker]", "Every coin accounted for.", "ceconomy:wallet", "minecraft:gold_ingot", 120),
            defaultTag("fixer", "&7[Fixer]", "The right payment opens the right doors.", "ceconomy:check", "minecraft:paper", 130),
            defaultTag("counterfeiter", "&a[Counterfeiter]", "Making money takes on a whole new meaning.", "crimeadditions:counterfeit_money", "minecraft:emerald", 140),
            defaultTag("jailbird", "&c[Jailbird]", "A familiar face behind bars.", "crimeadditions:prison_keycard", "minecraft:iron_bars", 150),
            defaultTag("insider", "&3[Insider]", "Access is everything.", "crimeadditions:green_keycard", "minecraft:tripwire_hook", 160),
            defaultTag("baker", "&6[Baker]", "These brownies have a secret ingredient.", "crimeadditions:weed_brownie", "minecraft:cookie", 170),
            defaultTag("prospector", "&d[Prospector]", "Chasing the next rare find.", "ceconomy:raritanium", "minecraft:amethyst_shard", 180),
            defaultTag("play24h", "&e[Day One]", "Played for 24 real hours online.", "minecraft:clock", "minecraft:clock", 190),
            defaultTag("play1week", "&b[Regular]", "Played for one real week: 168 hours online.", "minecraft:clock", "minecraft:clock", 200),
            defaultTag("play28days", "&6[Lifer]", "Played for 28 real days: 672 hours online.", "minecraft:clock", "minecraft:clock", 210),
            defaultTag("deaths250", "&7[Big F]", "Died 250 times and kept coming back.", "minecraft:skeleton_skull", "minecraft:skeleton_skull", 220),
            defaultTag("bags1000000", "&6[Bag Baron]", "Bought 1,000,000 packaging bags.", "calemicrime:bag", "minecraft:bundle", 230),
            defaultTag("kills100", "&4[UMadBro]", "Defeated 100 players.", "minecraft:netherite_sword", "minecraft:netherite_sword", 240),
            defaultTag("s2_player", "&b[S2 Player]", "A player of Season 2.", "minecraft:name_tag", "minecraft:name_tag", 250),
            defaultTag("taniun_tier1", "&a[Tanium I]", "Sold 1,000 Tanium.", "calemicrime:teenth_of_taniun", "minecraft:bundle", 260),
            defaultTag("taniun_tier2", "&b[Tanium II]", "Sold 10,000 Tanium.", "calemicrime:teenth_of_taniun", "minecraft:bundle", 270),
            defaultTag("taniun_tier3", "&6[Tanium III]", "Sold 100,000 Tanium.", "calemicrime:teenth_of_taniun", "minecraft:bundle", 280),
            defaultTag("cannabis_tier1", "&a[Cannabis I]", "Sold 1,000 cannabis teenths across all strains and grades.", "calemicrime:teenth_of_kush", "minecraft:bundle", 290),
            defaultTag("cannabis_tier2", "&b[Cannabis II]", "Sold 10,000 cannabis teenths across all strains and grades.", "calemicrime:teenth_of_kush", "minecraft:bundle", 300),
            defaultTag("cannabis_tier3", "&6[Cannabis III]", "Sold 100,000 cannabis teenths across all strains and grades.", "calemicrime:teenth_of_kush", "minecraft:bundle", 310),
            defaultTag("lsd_tier1", "&a[LSD I]", "Sold 1,000 LSD.", "calemicrime:lsd", "minecraft:bundle", 320),
            defaultTag("lsd_tier2", "&b[LSD II]", "Sold 10,000 LSD.", "calemicrime:lsd", "minecraft:bundle", 330),
            defaultTag("lsd_tier3", "&6[LSD III]", "Sold 100,000 LSD.", "calemicrime:lsd", "minecraft:bundle", 340),
            defaultTag("psilocybin_tier1", "&a[Psilocybin I]", "Sold 1,000 Psilocybin.", "calemicrime:psilocybin_mushroom", "minecraft:bundle", 350),
            defaultTag("psilocybin_tier2", "&b[Psilocybin II]", "Sold 10,000 Psilocybin.", "calemicrime:psilocybin_mushroom", "minecraft:bundle", 360),
            defaultTag("psilocybin_tier3", "&6[Psilocybin III]", "Sold 100,000 Psilocybin.", "calemicrime:psilocybin_mushroom", "minecraft:bundle", 370),
            defaultTag("meth_tier1", "&a[Meth I]", "Sold 1,000 Meth.", "calemicrime:teenth_of_meth", "minecraft:bundle", 380),
            defaultTag("meth_tier2", "&b[Meth II]", "Sold 10,000 Meth.", "calemicrime:teenth_of_meth", "minecraft:bundle", 390),
            defaultTag("meth_tier3", "&6[Meth III]", "Sold 100,000 Meth.", "calemicrime:teenth_of_meth", "minecraft:bundle", 400),
            defaultTag("cocaine_tier1", "&a[Cocaine I]", "Sold 1,000 Cocaine.", "calemicrime:teenth_of_cocaine", "minecraft:bundle", 410),
            defaultTag("cocaine_tier2", "&b[Cocaine II]", "Sold 10,000 Cocaine.", "calemicrime:teenth_of_cocaine", "minecraft:bundle", 420),
            defaultTag("cocaine_tier3", "&6[Cocaine III]", "Sold 100,000 Cocaine.", "calemicrime:teenth_of_cocaine", "minecraft:bundle", 430),
            defaultTag("heroin_tier1", "&a[Heroin I]", "Sold 1,000 Heroin.", "calemicrime:teenth_of_heroin", "minecraft:bundle", 440),
            defaultTag("heroin_tier2", "&b[Heroin II]", "Sold 10,000 Heroin.", "calemicrime:teenth_of_heroin", "minecraft:bundle", 450),
            defaultTag("heroin_tier3", "&6[Heroin III]", "Sold 100,000 Heroin.", "calemicrime:teenth_of_heroin", "minecraft:bundle", 460),
            defaultTag("black_tar_heroin_tier1", "&a[Black Tar Heroin I]", "Sold 1,000 Black Tar Heroin.", "calemicrime:teenth_of_black_tar_heroin", "minecraft:bundle", 470),
            defaultTag("black_tar_heroin_tier2", "&b[Black Tar Heroin II]", "Sold 10,000 Black Tar Heroin.", "calemicrime:teenth_of_black_tar_heroin", "minecraft:bundle", 480),
            defaultTag("black_tar_heroin_tier3", "&6[Black Tar Heroin III]", "Sold 100,000 Black Tar Heroin.", "calemicrime:teenth_of_black_tar_heroin", "minecraft:bundle", 490),
            defaultTag("p2p_meth_tier1", "&a[P2P Meth I]", "Sold 1,000 P2P Meth.", "calemicrime:teenth_of_biker_meth", "minecraft:bundle", 500),
            defaultTag("p2p_meth_tier2", "&b[P2P Meth II]", "Sold 10,000 P2P Meth.", "calemicrime:teenth_of_biker_meth", "minecraft:bundle", 510),
            defaultTag("p2p_meth_tier3", "&6[P2P Meth III]", "Sold 100,000 P2P Meth.", "calemicrime:teenth_of_biker_meth", "minecraft:bundle", 520),
            defaultTag("ketamine_tier1", "&a[Ketamine I]", "Sold 1,000 Ketamine.", "calemicrime:ketamine", "minecraft:bundle", 530),
            defaultTag("ketamine_tier2", "&b[Ketamine II]", "Sold 10,000 Ketamine.", "calemicrime:ketamine", "minecraft:bundle", 540),
            defaultTag("ketamine_tier3", "&6[Ketamine III]", "Sold 100,000 Ketamine.", "calemicrime:ketamine", "minecraft:bundle", 550),
            defaultTag("beer_tier1", "&a[Beer I]", "Sold 1,000 Beer.", "alcocraftplus:keg", "minecraft:bundle", 560),
            defaultTag("beer_tier2", "&b[Beer II]", "Sold 10,000 Beer.", "alcocraftplus:keg", "minecraft:bundle", 570),
            defaultTag("beer_tier3", "&6[Beer III]", "Sold 100,000 Beer.", "alcocraftplus:keg", "minecraft:bundle", 580));
    }

    private static TagDefinition defaultTag(String id, String display, String description, String icon, String fallback, int order) {
        // Keep fresh installs usable when the optional content mods are absent.
        String availableIcon = BuiltInRegistries.ITEM.containsKey(ResourceLocation.parse(icon)) ? icon : fallback;
        return new TagDefinition(id, display, description, availableIcon, order);
    }

    public TagCatalog(Path file) { this.file = file; }

    public void load() throws IOException {
        prepareReload().run();
    }

    public Runnable prepareReload() throws IOException {
        if (Files.notExists(file)) {
            Files.createDirectories(file.getParent());
            try (var writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
                GSON.toJson(new Configuration(defaults()), writer);
            }
        }
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            var config = GSON.fromJson(reader, Configuration.class);
            if (config == null || config.tags == null || config.tags.size() > 1000) throw new IOException("Expected a tags array with at most 1000 entries");
            var seen = new HashSet<String>();
            for (var tag : config.tags) {
                if (tag == null || tag.id() == null || !tag.id().matches("[a-z0-9][a-z0-9_-]{0,47}") || tag.id().equals("search") || !seen.add(tag.id())
                        || tag.display() == null || tag.display().length() > 128 || StyledText.plain(tag.display()).isBlank()
                        || tag.description() == null || tag.description().length() > 256 || tag.icon() == null) {
                    throw new IOException("Invalid or duplicate tag definition");
                }
                var icon = ResourceLocation.tryParse(tag.icon());
                if (icon == null || !BuiltInRegistries.ITEM.containsKey(icon) || tag.icon().equals("minecraft:air")) throw new IOException("Invalid item icon for tag " + tag.id());
            }
            // Commit only after full validation. Invalid reloads retain the previous catalog.
            var replacement = config.tags.stream().sorted(Comparator.comparingInt(TagDefinition::order).thenComparing(TagDefinition::id)).toList();
            return () -> tags = replacement;
        } catch (JsonParseException | IllegalStateException malformed) {
            throw new IOException("Invalid tags JSON", malformed);
        }
    }

    public void initialLoad() {
        try { load(); }
        catch (IOException failure) { LogUtils.getLogger().error("Cannot load tag catalog {}; tags will stay unavailable until a valid reload", file, failure); }
    }

    public TagDefinition find(String id) {
        return tags.stream().filter(tag -> tag.id().equals(id)).findFirst().orElse(null);
    }

    public List<TagDefinition> search(String query) {
        String needle = query.toLowerCase(Locale.ROOT).strip();
        return tags.stream().filter(tag -> tag.id().toLowerCase(Locale.ROOT).contains(needle)
                || StyledText.plain(tag.display()).toLowerCase(Locale.ROOT).contains(needle)
                || StyledText.plain(tag.description()).toLowerCase(Locale.ROOT).contains(needle)).toList();
    }

    private record Configuration(List<TagDefinition> tags) {}
}
