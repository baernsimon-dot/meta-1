package dev.donutmeta;

import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.tooltip.TooltipType;
import net.minecraft.registry.Registries;
import net.minecraft.screen.slot.Slot;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class DonutMeta implements ClientModInitializer {
    private static final Pattern EACH = Pattern.compile("\\$\\s*([\\d.,]+)\\s*([KkMmBb]?)\\s*(?:each|ᴇᴀᴄʜ)");

    @Override
    public void onInitializeClient() {
        MetaData.loadKey();
        KeyBinding open = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.donutmeta.open", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_RIGHT_ALT, KeyBinding.Category.MISC));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (open.wasPressed()) {
                client.setScreen(new MetaScreen());
                MetaData.refresh(false);
            }
        });

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, access) -> dispatcher.register(
                ClientCommandManager.literal("metakey").then(
                        ClientCommandManager.argument("key", StringArgumentType.greedyString()).executes(ctx -> {
                            MetaData.saveKey(StringArgumentType.getString(ctx, "key"));
                            ctx.getSource().sendFeedback(Text.literal("API-Key gespeichert. Rechts-Alt öffnet die Meta."));
                            return 1;
                        }))));

        // Orderpreise mitlesen, während du selbst das Order-Menü offen hast
        ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
            if (!(screen instanceof HandledScreen<?> handled)) return;
            String title = screen.getTitle().getString().toLowerCase(Locale.ROOT);
            if (!title.contains("order") && !title.contains("ᴏʀᴅᴇʀ")) return;
            ScreenEvents.afterTick(screen).register(s -> {
                if (client.world == null) return;
                for (Slot slot : handled.getScreenHandler().slots) {
                    ItemStack stack = slot.getStack();
                    if (stack.isEmpty() || slot.inventory instanceof PlayerInventory) continue;
                    for (Text line : stack.getTooltip(Item.TooltipContext.create(client.world), client.player, TooltipType.BASIC)) {
                        Matcher m = EACH.matcher(line.getString());
                        if (!m.find()) continue;
                        try {
                            double price = Double.parseDouble(m.group(1).replace(",", ""));
                            price *= switch (m.group(2).toUpperCase(Locale.ROOT)) {
                                case "K" -> 1e3; case "M" -> 1e6; case "B" -> 1e9; default -> 1;
                            };
                            MetaData.addOrder(Registries.ITEM.getId(stack.getItem()).toString(), price);
                        } catch (NumberFormatException ignored) { }
                    }
                }
            });
        });
    }
}
