package dev.donutmeta;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

public class MetaScreen extends Screen {
    private static final String[] TABS = {"Meta", "Verkäufe", "Teuerste", "Steigend", "Orders"};
    private static int tab = 0;
    private int scroll = 0;

    public MetaScreen() { super(Text.literal("Donut Meta")); }

    @Override
    protected void init() {
        int left = width / 2 - 180;
        for (int i = 0; i < TABS.length; i++) {
            int t = i;
            addDrawableChild(ButtonWidget.builder(Text.literal(TABS[i]), b -> { tab = t; scroll = 0; })
                    .dimensions(left + i * 72, 28, 70, 20).build());
        }
        addDrawableChild(ButtonWidget.builder(Text.literal("Neu laden"), b -> MetaData.refresh(true))
                .dimensions(left + 290, 5, 70, 18).build());
    }

    private List<MetaData.Entry> rows() {
        Comparator<MetaData.Entry> by = switch (tab) {
            case 1 -> Comparator.comparingInt(MetaData.Entry::sales);
            case 2 -> Comparator.comparingDouble(MetaData.Entry::unit);
            case 3 -> Comparator.comparingDouble(MetaData.Entry::trend);
            case 4 -> Comparator.comparingDouble(e -> Math.abs(diff(e)) / Math.max(e.unit(), 0.01));
            default -> Comparator.comparingDouble(MetaData.Entry::volume);
        };
        return MetaData.entries.stream()
                .filter(e -> tab != 3 || (!Double.isNaN(e.trend()) && e.trend() > 0))
                .filter(e -> tab != 4 || MetaData.order(e.id()) != null)
                .sorted(by.reversed()).toList();
    }

    private static double diff(MetaData.Entry e) {
        MetaData.Order o = MetaData.order(e.id());
        return o == null ? 0 : o.price() - e.unit();
    }

    private static String money(double v) {
        if (v >= 1e9) return String.format(Locale.ROOT, "$%.1fB", v / 1e9);
        if (v >= 1e6) return String.format(Locale.ROOT, "$%.1fM", v / 1e6);
        if (v >= 1e3) return String.format(Locale.ROOT, "$%.1fK", v / 1e3);
        return String.format(Locale.ROOT, "$%.0f", v);
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        int left = width / 2 - 180;
        ctx.fill(left - 8, 2, left + 368, height - 4, 0xE0101014);
        super.render(ctx, mouseX, mouseY, delta);
        ctx.drawTextWithShadow(textRenderer, "Donut Meta", left, 6, 0xFFFFA030);
        ctx.drawTextWithShadow(textRenderer, MetaData.status, left, 17, 0xFFAAAAAA);

        List<MetaData.Entry> rows = rows();
        if (tab == 4 && rows.isEmpty())
            ctx.drawTextWithShadow(textRenderer, "Öffne zuerst /order, damit die Preise gelesen werden.", left, 58, 0xFFFFFF55);

        int visible = Math.max(1, (height - 62) / 24);
        scroll = Math.max(0, Math.min(scroll, rows.size() - visible));
        for (int i = 0; i < visible && scroll + i < rows.size(); i++) {
            MetaData.Entry e = rows.get(scroll + i);
            int y = 54 + i * 24;
            Identifier id = Identifier.tryParse(e.id());
            ItemStack stack = id == null ? ItemStack.EMPTY : new ItemStack(Registries.ITEM.get(id));
            String name = stack.isEmpty() ? e.id() : stack.getName().getString();
            ctx.drawItem(stack, left, y + 2);
            ctx.drawTextWithShadow(textRenderer, (scroll + i + 1) + ". " + name, left + 22, y, 0xFFFFFFFF);
            String price = money(e.unit()) + "/Stk · " + money(e.unit() * stack.getMaxCount()) + "/Stack";
            ctx.drawTextWithShadow(textRenderer, price, left + 360 - textRenderer.getWidth(price), y, 0xFF55FF55);

            String info = e.sales() + " Verkäufe · " + e.units() + " Stk · Umsatz " + money(e.volume());
            if (tab == 3) info = String.format(Locale.ROOT, "+%.1f%% · %d Verkäufe", e.trend(), e.sales());
            if (tab == 4) {
                double d = diff(e);
                info = "Order " + money(MetaData.order(e.id()).price()) + " · "
                        + (d > 0 ? "AH kaufen, in Order liefern: +" : "Selbst ordern, im AH verkaufen: +")
                        + money(Math.abs(d)) + "/Stk";
            }
            ctx.drawTextWithShadow(textRenderer, info, left + 22, y + 11, 0xFFAAAAAA);
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
        scroll -= (int) Math.signum(vertical);
        return true;
    }

    @Override
    public boolean shouldPause() { return false; }
}
