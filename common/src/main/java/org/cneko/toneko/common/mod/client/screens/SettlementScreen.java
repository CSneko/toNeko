package org.cneko.toneko.common.mod.client.screens;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.cneko.toneko.common.mod.items.ToNekoItems;
import org.cneko.toneko.common.mod.packets.SettlementActionPayload;
import org.cneko.toneko.common.mod.packets.SettlementViewPayload;
import org.cneko.toneko.common.mod.packets.SettlementViewPayload.Row;
import org.cneko.toneko.common.mod.settlement.Profession;
import org.cneko.toneko.common.mod.settlement.SettlementGrowth;
import org.cneko.toneko.common.mod.settlement.SettlementStores;
import org.cneko.toneko.common.mod.settlement.SettlementStores.Good;

import java.util.Locale;
import java.util.UUID;

import static org.cneko.toneko.common.mod.settlement.SettlementBoard.*;

public final class SettlementScreen extends Screen {
    private static final int GOLD = 0xFFFFD18B, WHITE = 0xFFFFF4E2, MINT = 0xFF92E6C3;
    private SettlementViewPayload view;
    private int left, top, index;
    private enum Page { ROSTER, STORES, BOARD, GROWTH }
    private int growthTicks;
    private Page page = Page.ROSTER;
    private boolean editing, confirming;
    private Good selected = Good.CATNIP;

    private static Component text(String key, Object... args) {
        return Component.translatable("settlement.toneko." + key, args);
    }

    private SettlementScreen(SettlementViewPayload view) {
        super(text("title"));
        this.view = view;
    }

    public static void receive(SettlementViewPayload view) {
        var client = Minecraft.getInstance();
        if (view.open()) {
            client.setScreen(new SettlementScreen(view));
        } else if (client.screen instanceof SettlementScreen screen && view.table().equals(screen.view.table())) {
            UUID selected = screen.selectedId();
            if (view.progress() < 100 || !view.village().equals(screen.view.village())) screen.page = Page.ROSTER;
            screen.view = view;
            screen.index = 0;
            for (int i = 0; i < view.rows().size(); i++) {
                if (view.rows().get(i).id().equals(selected)) screen.index = i;
            }
            screen.confirming = screen.editing = false;
            screen.rebuildWidgets();
        }
    }

    private UUID selectedId() {
        return view.rows().isEmpty() ? view.village() : view.rows().get(index).id();
    }

    private void send(String action, String value) {
        ClientPlayNetworking.send(new SettlementActionPayload(view.table(), view.village(), action, selectedId(), value));
    }

    private Button button(int x, int y, int w, Component label, Runnable action) {
        return addRenderableWidget(Button.builder(label, b -> action.run()).bounds(left + x, top + y, w, 18).build());
    }

    private void step(int delta) {
        confirming = false;
        index = Math.floorMod(index + delta, view.rows().size());
        rebuildWidgets();
    }

    @Override
    public void tick() {
        super.tick();
        if (page == Page.GROWTH && ++growthTicks >= 100) {
            growthTicks = 0;
            send("refresh", "");
        }
    }

    @Override
    protected void init() {
        left = (width - 308) / 2;
        top = (height - 224) / 2;
        button(12, 195, 48, text("refresh"), () -> send("refresh", ""));
        button(252, 195, 44, Component.translatable("gui.done"), this::onClose);
        if (view.progress() < 100) return;
        button(64, 195, 60, text(page == Page.STORES ? "roster" : "stores"), () -> toggle(Page.STORES));
        button(128, 195, 58, text(page == Page.BOARD ? "roster" : "board"), () -> toggle(Page.BOARD));
        button(190, 195, 58, text(page == Page.GROWTH ? "roster" : "growth"), () -> toggle(Page.GROWTH));
        if (page == Page.GROWTH) {
            boolean open = view.growth().open();
            var toggle = button(64, 146, 180, text(open ? "migration_on" : "migration_off"),
                    () -> send("migration", open ? "off" : "on"));
            toggle.active = view.manager();
            toggle.setTooltip(Tooltip.create(text("migration_hint")));
            return;
        }
        if (page == Page.BOARD) {
            view.board().supply().ifPresent(d -> submitButton(65, d.id()));
            view.board().gathering().filter(g -> !g.tea()).ifPresent(g -> submitButton(107, g.id()));
            return;
        }
        if (page == Page.STORES) {
            initStores();
            return;
        }
        if (editing) {
            var name = addRenderableWidget(new EditBox(font, left + 14, top + 9, 194, 16, title));
            name.setMaxLength(24);
            name.setValue(view.name());
            setInitialFocus(name);
            button(216, 8, 80, Component.translatable("gui.done"), () -> send("rename", name.getValue()));
        } else if (view.manager()) {
            button(216, 8, 80, text("rename"), () -> { editing = true; rebuildWidgets(); });
        }
        if (view.rows().isEmpty()) return;
        button(12, 59, 22, Component.literal("<"), () -> step(-1));
        button(274, 59, 22, Component.literal(">"), () -> step(1));
        Row row = view.rows().get(index);
        if (!row.member()) {
            button(70, 146, 168, text("invite"), () -> send("invite", ""));
            return;
        }
        if (row.job() != Profession.NONE) {
            button(218, 120, 78, text("trade"), () -> send("trade", row.job().name()))
                    .active = row.stock() > 0 && row.present();
        }
        if (view.manager()) {
            button(12, 146, 91, text("bed"), () -> send("bed", ""));
            button(108, 146, 91, text("job"), () -> send("job", ""));
            button(204, 146, 92, text(confirming ? "confirm" : "leave"), () -> {
                if (confirming) send("leave", "");
                else { confirming = true; rebuildWidgets(); }
            });
        }
    }

    private void toggle(Page target) {
        page = page == target ? Page.ROSTER : target;
        editing = confirming = false;
        rebuildWidgets();
    }

    private void submitButton(int y, UUID id) {
        button(224, y, 72, text("submit"), () -> ClientPlayNetworking.send(
                new SettlementActionPayload(view.table(), view.village(), "submit", id, "")));
    }

    private void request(GuiGraphicsExtractor g, String key, UUID author, int xp, Good good, int count, int y) {
        String name = view.rows().stream().filter(r -> r.id().equals(author)).map(Row::name).findFirst().orElse("");
        String title = text(key, xp).getString() + " · " + name;
        g.text(font, font.plainSubstrByWidth(title, good == null ? 282 : 204), left + 13, top + y, GOLD, false);
        if (good == null) {
            line(g, text("tea_goal"), y + 15, WHITE);
        } else {
            var stack = good.stack(1);
            g.item(stack, left + 13, top + y + 12);
            g.text(font, font.plainSubstrByWidth(count + " × " + stack.getHoverName().getString(), 185),
                    left + 34, top + y + 16, WHITE, false);
        }
    }

    private void drawGrowth(GuiGraphicsExtractor g) {
        var growth = view.growth();
        int population = view.population();
        int score = growth.score(population);
        line(g, text("prosperity", score, SettlementGrowth.THRESHOLD), 60, GOLD);
        g.fill(left + 24, top + 73, left + 284, top + 78, 0xFF564352);
        g.fill(left + 24, top + 73, left + 24 + 260 * score / 100, top + 78, MINT);
        int mark = left + 24 + 260 * SettlementGrowth.THRESHOLD / 100;
        g.fill(mark, top + 72, mark + 1, top + 79, WHITE);
        line(g, text("growth_food", growth.food(), population * 2, growth.foodPoints(population),
                growth.workers(), population, growth.workPoints(population)), 85, WHITE);
        line(g, text("growth_help", growth.helped() ? 20 : 0, growth.safe() ? 20 : 0), 100, WHITE);
        var status = switch (growth.reason()) {
            case "visiting" -> text("migration.visiting", growth.seconds(), growth.visitor());
            case "food" -> text("migration.food", population + 1 - growth.food());
            default -> text("migration." + growth.reason());
        };
        line(g, status, 124, GOLD);
    }

    private void drawBoard(GuiGraphicsExtractor g) {
        var board = view.board();
        board.supply().ifPresentOrElse(d -> request(g, "materials", d.author(), DELIVERY_XP, d.good(), d.count(), 60),
                () -> line(g, text("no_supply"), 70, MINT));
        g.fill(left + 12, top + 94, left + 296, top + 95, 0xFF564352);
        board.gathering().ifPresentOrElse(event -> request(g, event.tea() ? "tea" : "feast", event.author(),
                        GATHERING_XP, event.tea() ? null : Good.FISH, FISH_COST, 102),
                () -> line(g, text("no_event"), 111, MINT));
        g.fill(left + 12, top + 136, left + 296, top + 137, 0xFF564352);
        board.alert().ifPresentOrElse(a -> line(g, text("defend", a.pos().toShortString(), DEFENSE_XP), 148, GOLD),
                () -> line(g, text("peace"), 148, MINT));
    }

    private void initStores() {
        for (Good good : Good.ALL) {
            int i = good.ordinal();
            var amount = Component.literal("     " + view.stores().count(good));
            var slot = button(12 + i % 6 * 48, 61 + i / 6 * 23, 44, amount, () -> {
                selected = good;
                rebuildWidgets();
            });
            slot.setTooltip(Tooltip.create(good.stack(1).getHoverName()));
        }
        if (view.manager()) {
            int count = view.stores().count(selected);
            button(12, 146, 91, text("deposit"), () -> send("deposit", selected.name()))
                    .active = count < SettlementStores.CAPACITY;
            button(108, 146, 91, text("take"), () -> send("take", selected.name())).active = count > 0;
            boolean farm = view.stores().farming();
            button(204, 146, 92, text(farm ? "farm_on" : "farm_off"), () -> send("farm", farm ? "off" : "on"))
                    .setTooltip(Tooltip.create(text("farm_hint")));
        }
    }

    private void drawStores(GuiGraphicsExtractor g) {
        for (Good good : Good.ALL) {
            int x = left + 12 + good.ordinal() % 6 * 48;
            int y = top + 61 + good.ordinal() / 6 * 23;
            if (selected == good) g.fill(x, y + 18, x + 44, y + 20, GOLD);
            g.item(good.stack(1), x + 3, y + 1);
        }
        line(g, text("stored", selected.stack(1).getHoverName(), view.stores().count(selected),
                SettlementStores.CAPACITY), 112, GOLD);
        line(g, text("supply." + selected.name().toLowerCase(Locale.ROOT)), 128, WHITE);
    }

    private void line(GuiGraphicsExtractor g, Component label, int y, int color) {
        g.centeredText(font, font.plainSubstrByWidth(label.getString(), 282), left + 154, top + y, color);
    }

    private void stat(GuiGraphicsExtractor g, int x, ItemStack icon, String key, int value, int minimum) {
        g.item(icon, left + x, top + 33);
        g.text(font, text(key, value, minimum), left + x + 19, top + 37, value >= minimum ? MINT : GOLD, false);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        g.fill(left, top, left + 308, top + 224, 0xFF946952);
        g.fill(left + 1, top + 1, left + 307, top + 223, 0xFF302632);
        g.fill(left + 6, top + 30, left + 302, top + 53, 0xFF211E29);
        if (!editing) {
            String name = view.name().isEmpty() ? title.getString() : view.name();
            g.text(font, font.plainSubstrByWidth(name, 198), left + 13, top + 5, GOLD);
            g.text(font, view.center().toShortString(), left + 13, top + 17, WHITE, false);
        }
        stat(g, 14, new ItemStack(Items.PLAYER_HEAD), "people", view.population(), 3);
        stat(g, 113, new ItemStack(Items.RED_BED), "beds", view.beds(), 3);
        stat(g, 204, new ItemStack(ToNekoItems.CATNIP), "crops", view.crops(), 5);
        if (view.progress() < 100) {
            line(g, text("prepare", view.progress()), 76, GOLD);
            g.fill(left + 33, top + 96, left + 275, top + 101, 0xFF564352);
            g.fill(left + 33, top + 96, left + 33 + 242 * view.progress() / 100, top + 101, MINT);
            line(g, text("conditions"), 118, WHITE);
            line(g, text("wait"), 136, WHITE);
            line(g, text("eligible"), 154, WHITE);
        } else if (page == Page.GROWTH) {
            drawGrowth(g);
        } else if (page == Page.BOARD) {
            drawBoard(g);
        } else if (page == Page.STORES) {
            g.nextStratum();
            super.extractRenderState(g, mouseX, mouseY, delta);
            g.nextStratum();
            drawStores(g);
        } else if (!view.rows().isEmpty()) {
            var row = view.rows().get(index);
            String role = row.member() ? Component.translatable(row.job().key()).getString() : text("visitor").getString();
            String label = (index + 1) + "/" + view.rows().size() + "   " + row.name() + " · " + role;
            g.centeredText(font, font.plainSubstrByWidth(label, 232), left + 154, top + 64, GOLD);
            if (row.member()) {
                line(g, text("home", row.bed().map(BlockPos::toShortString).orElse("—")), 84, WHITE);
                if (row.job() != Profession.NONE) {
                    line(g, text("site", row.job().station().getName(), row.station().map(BlockPos::toShortString).orElse("—")), 101, WHITE);
                    var offer = row.job().offer();
                    g.item(new ItemStack(Items.EMERALD), left + 12, top + 121);
                    g.text(font, "×" + row.job().price + "  →", left + 32, top + 125, WHITE);
                    g.item(offer, left + 65, top + 121);
                    g.text(font, font.plainSubstrByWidth(text("offer", offer.getCount(), offer.getHoverName(), row.stock()).getString(), 131),
                            left + 85, top + 125, MINT);
                } else line(g, text("jobs"), 111, WHITE);
            } else line(g, text("guest"), 104, MINT);
        } else line(g, text("empty"), 98, GOLD);
        if (!view.status().isEmpty() && (!view.status().equals("partial") || view.decline() == 0)) {
            line(g, text(view.status()), 175, GOLD);
        }
        else if (view.decline() > 0) line(g, text("grace", view.decline()), 175, GOLD);
        else if (page == Page.GROWTH) line(g, text("growth_hint"), 175, MINT);
        else if (page == Page.BOARD) line(g, text("board_hint"), 175, MINT);
        else if (page == Page.STORES) line(g, text(view.manager() ? "store_hint" : "store_guest"), 175, MINT);
        else if (!view.rows().isEmpty()) line(g, text(view.rows().get(index).present() ? "restock" : "away"), 175, MINT);
        if (page != Page.STORES) super.extractRenderState(g, mouseX, mouseY, delta);
    }

    @Override public boolean isPauseScreen() { return false; }
}
