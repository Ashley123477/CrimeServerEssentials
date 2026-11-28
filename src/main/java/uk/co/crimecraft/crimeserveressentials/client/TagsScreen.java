package uk.co.crimecraft.crimeserveressentials.client;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import uk.co.crimecraft.crimeserveressentials.module.chat.network.TagActionPayload;
import uk.co.crimecraft.crimeserveressentials.module.chat.network.TagSnapshotPayload;

/** Custom identity panel, independent of inventory menus and vanilla container screens. */
public final class TagsScreen extends Screen {
    private static final int W = 560, H = 370;
    private static final int TEXT = 0xfff1f1f4, MUTED = 0xff929cad, ACCENT = 0xff00b88c;
    private TagSnapshotPayload state;
    private EditBox search;
    private float scale, left, top;
    private boolean replacing;
    private long searchDue;
    private String pendingQuery;
    private int refreshTicks;

    public TagsScreen(TagSnapshotPayload state) {
        super(Component.literal("Tags"));
        this.state = state;
    }

    public static void receive(TagSnapshotPayload payload) {
        var minecraft = Minecraft.getInstance();
        if (minecraft.player == null) return;
        if (payload.open() && payload.allowed()) minecraft.setScreen(new TagsScreen(payload));
        else if (minecraft.screen instanceof TagsScreen screen && screen.state.session().equals(payload.session())) {
            if (!payload.allowed()) {
                minecraft.setScreen(null);
                minecraft.player.displayClientMessage(Component.literal(payload.feedback()), false);
            } else screen.update(payload);
        }
    }

    @Override protected void init() {
        scale = Math.min(1.25F, Math.min((width - 20F) / W, (height - 20F) / H));
        scale = Math.max(0.1F, scale);
        left = (width - W * scale) / 2F;
        top = (height - H * scale) / 2F;
        search = new EditBox(font, 36, 73, W - 104, 16, Component.literal("Search tags"));
        search.setMaxLength(50);
        search.setBordered(false);
        search.setTextColor(TEXT);
        search.setTextColorUneditable(MUTED);
        search.setHint(Component.literal(state.canSearch() ? "Search by name, ID or description..." : "Search is locked for your group"));
        search.setValue(state.query());
        search.setEditable(state.canSearch());
        search.setResponder(query -> {
            if (replacing || !state.canSearch()) return;
            pendingQuery = query;
            searchDue = System.currentTimeMillis() + 250;
        });
        addRenderableWidget(search);
        addRenderableWidget(new PanelButton(W - 54, 20, 30, 24, Component.literal("x"), this::onClose));
        addRenderableWidget(new PanelButton(W - 54, 66, 30, 27, Component.literal("x"), () -> search.setValue("")));
        rebuildCards();
    }

    private void rebuildCards() {
        // Rebuild only result controls; keep the search widget and caret while typing.
        for (var child : List.copyOf(children())) if (child instanceof ResultButton) {
            if (getFocused() == child) setFocused(null);
            removeWidget(child);
        }
        for (int index = 0; index < state.cards().size(); index++) {
            var card = state.cards().get(index);
            addRenderableWidget(new CardButton(24 + (index % 3) * 174, 104 + (index / 3) * 64, card));
        }
        var previous = new ResultButton(24, 342, 28, 20, Component.literal("<"), () -> send("page", "", state.page() - 1));
        previous.active = state.page() > 0;
        addRenderableWidget(previous);
        var next = new ResultButton(58, 342, 28, 20, Component.literal(">"), () -> send("page", "", state.page() + 1));
        next.active = (state.page() + 1) * TagSnapshotPayload.PAGE_SIZE < state.total();
        addRenderableWidget(next);
        var clear = new ResultButton(W - 132, 342, 108, 20, Component.literal("Remove tag"), () -> send("clear", "", 0));
        clear.active = !state.selected().isEmpty();
        addRenderableWidget(clear);
    }

    private void update(TagSnapshotPayload payload) {
        boolean resultsChanged = !state.cards().equals(payload.cards()) || !state.selected().equals(payload.selected())
                || state.page() != payload.page() || state.total() != payload.total();
        state = payload;
        if (!payload.canSearch()) {
            replacing = true;
            search.setValue("");
            search.setEditable(false);
            pendingQuery = null;
            replacing = false;
        } else search.setEditable(true);
        search.setHint(Component.literal(state.canSearch() ? "Search by name, ID or description..." : "Search is locked for your group"));
        if (resultsChanged) rebuildCards();
    }

    private void send(String action, String value, int page) {
        if (minecraft != null && minecraft.getConnection() != null) {
            PacketDistributor.sendToServer(new TagActionPayload(state.session(), action, value, page));
        }
    }

    @Override public void tick() {
        if (pendingQuery != null && System.currentTimeMillis() >= searchDue) {
            send("query", pendingQuery, 0);
            pendingQuery = null;
            refreshTicks = 0;
        } else if (++refreshTicks >= 40 && pendingQuery == null) {
            refreshTicks = 0;
            send("refresh", "", state.page());
        }
    }

    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(0, 0, width, height, 0xb80a0d14);
        var pose = graphics.pose();
        pose.pushPose();
        pose.translate(left, top, 0);
        pose.scale(scale, scale, 1);
        int x = (int)((mouseX - left) / scale), y = (int)((mouseY - top) / scale);
        graphics.fill(3, 4, W + 3, H + 4, 0x70000000);
        graphics.fill(0, 0, W, H, 0xff101b1e);
        graphics.fill(0, 0, W, 3, ACCENT);
        graphics.fill(0, 0, 3, H, 0xff282f3d);
        graphics.fill(W - 1, 0, W, H, 0xff282f3d);
        graphics.drawString(font, "YOUR IDENTITY", 24, 18, ACCENT, false);
        pose.pushPose();
        pose.translate(24, 33, 0);
        pose.scale(1.7F, 1.7F, 1);
        graphics.drawString(font, "Tags", 0, 0, TEXT, false);
        pose.popPose();
        graphics.drawString(font, "Choose how you appear in chat.", 94, 42, MUTED, false);
        graphics.fill(24, 66, W - 24, 93, 0xff1c2330);
        graphics.fill(24, 92, W - 24, 93, search.isFocused() ? ACCENT : 0xff374153);
        if (state.cards().isEmpty()) {
            String title = "No tags found";
            String hint = "Try a different search or check back later.";
            graphics.drawString(font, title, (W - font.width(title)) / 2, 161, TEXT, false);
            graphics.drawString(font, hint, (W - font.width(hint)) / 2, 179, MUTED, false);
        }
        graphics.fill(24, 302, W - 24, 333, 0xff181e29);
        graphics.drawString(font, "CHAT PREVIEW", 34, 307, ACCENT, false);
        graphics.drawString(font, net.minecraft.locale.Language.getInstance().getVisualOrder(font.substrByWidth(state.preview(), W - 72)), 34, 319, TEXT, false);
        int pages = Math.max(1, (state.total() + TagSnapshotPayload.PAGE_SIZE - 1) / TagSnapshotPayload.PAGE_SIZE);
        graphics.drawString(font, "Page " + (state.page() + 1) + " / " + pages + "  |  " + state.total() + " tags", 96, 348, MUTED, false);
        if (!state.feedback().isEmpty()) graphics.drawString(font, font.plainSubstrByWidth(state.feedback(), 154), 262, 348, ACCENT, false);
        super.render(graphics, x, y, partialTick);
        pose.popPose();
    }

    @Override public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // The panel draws its own backdrop before its content. Screen.render calls this afterward;
        // applying vanilla blur here would blur our title, preview and panel behind the widgets.
    }

    private String ellipsize(String text, int maxWidth) {
        return font.width(text) <= maxWidth ? text : font.plainSubstrByWidth(text, maxWidth - font.width("...")) + "...";
    }

    @Override public boolean mouseClicked(double x, double y, int button) { return super.mouseClicked((x - left) / scale, (y - top) / scale, button); }
    @Override public boolean mouseReleased(double x, double y, int button) { return super.mouseReleased((x - left) / scale, (y - top) / scale, button); }
    @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy) { return super.mouseDragged((x - left) / scale, (y - top) / scale, button, dx / scale, dy / scale); }
    @Override public boolean mouseScrolled(double x, double y, double dx, double dy) {
        if (pendingQuery != null || dy == 0) return false;
        int page = state.page() + (dy < 0 ? 1 : -1);
        if (page >= 0 && page * TagSnapshotPayload.PAGE_SIZE < state.total()) send("page", "", page);
        return true;
    }
    @Override public void onClose() { if (minecraft != null) minecraft.setScreen(null); }
    @Override public void removed() { send("close", "", 0); }
    @Override public boolean isPauseScreen() { return false; }

    private class PanelButton extends AbstractButton {
        private final Runnable action;
        PanelButton(int x, int y, int width, int height, Component title, Runnable action) {
            super(x, y, width, height, title);
            this.action = action;
        }
        @Override public void onPress() { action.run(); }
        @Override protected void renderWidget(GuiGraphics graphics, int x, int y, float delta) {
            graphics.fill(getX(), getY(), getX() + getWidth(), getY() + getHeight(), isHoveredOrFocused() && active ? 0xff394153 : 0xff232b38);
            graphics.drawString(font, getMessage(), getX() + (getWidth() - font.width(getMessage())) / 2,
                    getY() + (getHeight() - 8) / 2, active ? TEXT : 0xff5d687a, false);
        }
        @Override protected void updateWidgetNarration(NarrationElementOutput output) { defaultButtonNarrationText(output); }
    }

    private class ResultButton extends PanelButton {
        ResultButton(int x, int y, int width, int height, Component title, Runnable action) { super(x, y, width, height, title, action); }
    }

    private final class CardButton extends ResultButton {
        private final TagSnapshotPayload.Card card;
        private final ItemStack icon;
        CardButton(int x, int y, TagSnapshotPayload.Card card) {
            super(x, y, 164, 56, card.label(), () -> send("select", card.id(), 0));
            this.card = card;
            active = card.unlocked();
            var id = ResourceLocation.tryParse(card.icon());
            icon = id == null ? ItemStack.EMPTY : new ItemStack(BuiltInRegistries.ITEM.get(id));
            setTooltip(Tooltip.create(card.label().copy().append("\n" + card.description() + "\n" +
                    (card.unlocked() ? "Click to use this tag." : "Locked - unlocked through server groups."))));
        }

        @Override protected void renderWidget(GuiGraphics graphics, int x, int y, float delta) {
            boolean selected = card.unlocked() && card.id().equals(state.selected());
            int background = selected ? 0xff12382f : isHoveredOrFocused() ? 0xff173039 : 0xff1b2330;
            graphics.fill(getX(), getY(), getX() + getWidth(), getY() + getHeight(), background);
            graphics.fill(getX(), getY(), getX() + 2, getY() + getHeight(), selected ? ACCENT : card.unlocked() ? 0xff546981 : 0xff3b4554);
            graphics.renderItem(icon, getX() + 10, getY() + 9);
            graphics.drawString(font, net.minecraft.locale.Language.getInstance().getVisualOrder(font.substrByWidth(card.label(), 126)), getX() + 32, getY() + 12, TEXT, false);
            graphics.drawString(font, ellipsize(card.description(), 143), getX() + 10, getY() + 29, MUTED, false);
            graphics.drawString(font, selected ? "SELECTED" : card.unlocked() ? "AVAILABLE" : "LOCKED", getX() + 10, getY() + 43,
                    selected ? ACCENT : card.unlocked() ? 0xff67e1b3 : 0xff6f7d91, false);
        }
    }
}
