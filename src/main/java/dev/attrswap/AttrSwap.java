package dev.attrswap;

import com.mojang.brigadier.CommandDispatcher;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.core.Holder;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;

public class AttrSwap implements ModInitializer {
    public static final Logger LOG = LoggerFactory.getLogger("attrswap");
    private record Rec(int tick, ItemStack old) {}
    private static final Map<UUID, Rec> LAST = new HashMap<>();
    public static boolean seenPacket = false;
    private static int swapLogs = 0;

    public static volatile boolean enabled = true;
    /** Spear jabs after a swap ignore the old item's attack cooldown (so a sword can be the carrier). */
    public static volatile boolean fullCharge = true;
    private static java.lang.reflect.Field fTicker;
    private static boolean tickerTried;

    private static java.nio.file.Path chargeFile() {
        return FabricLoader.getInstance().getConfigDir().resolve("attrswap-fullcharge.txt");
    }

    private static void setFullCharge(boolean on) {
        fullCharge = on;
        try { java.nio.file.Files.writeString(chargeFile(), on ? "on" : "off"); } catch (Exception ignored) {}
    }

    private static void fillAttackBar(ServerPlayer p) {
        try {
            if (!tickerTried) {
                tickerTried = true;
                for (Class<?> k = p.getClass(); k != null && fTicker == null; k = k.getSuperclass()) {
                    try { fTicker = k.getDeclaredField("attackStrengthTicker"); fTicker.setAccessible(true); } catch (Throwable ignored) {}
                }
                if (fTicker == null) LOG.warn("Attribute Swap: could not find the attack bar field, full-charge spear swaps are off.");
            }
            if (fTicker != null) fTicker.setInt(p, 1000);
        } catch (Throwable ignored) {}
    }

    private static java.nio.file.Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("attrswap.txt");
    }

    private static void setEnabled(boolean on) {
        enabled = on;
        try { java.nio.file.Files.writeString(file(), on ? "on" : "off"); } catch (Exception ignored) {}
    }

    @Override
    public void onInitialize() {
        try {
            if (java.nio.file.Files.exists(file())) enabled = !java.nio.file.Files.readString(file()).trim().equalsIgnoreCase("off");
        } catch (Exception ignored) {}
        try {
            if (java.nio.file.Files.exists(chargeFile())) fullCharge = !java.nio.file.Files.readString(chargeFile()).trim().equalsIgnoreCase("off");
        } catch (Exception ignored) {}
        LOG.info("Attribute Swap loaded. Currently {}.", enabled ? "ON" : "OFF");
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> register(dispatcher));
    }

    private static void register(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("attrswap")
                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .executes(c -> status(c.getSource()))
                .then(Commands.literal("status").executes(c -> status(c.getSource())))
                .then(Commands.literal("on").executes(c -> { setEnabled(true); return status(c.getSource()); }))
                .then(Commands.literal("off").executes(c -> { setEnabled(false); return status(c.getSource()); }))
                .then(Commands.literal("fullcharge")
                        .then(Commands.literal("on").executes(c -> { setFullCharge(true); return status(c.getSource()); }))
                        .then(Commands.literal("off").executes(c -> { setFullCharge(false); return status(c.getSource()); }))));
    }

    private static int status(CommandSourceStack src) {
        src.sendSuccess(() -> Component.literal("Attribute Swap mod is installed. Swapping is " + (enabled ? "ON" : "OFF")
                + ". Spear full-charge is " + (fullCharge ? "ON" : "OFF")
                + ". Use /attrswap on|off and /attrswap fullcharge on|off."), false);
        return 1;
    }

    /** Called when a hotbar-slot packet arrives (server thread only). */
    public static void note(ServerPlayer p) {
        if (!enabled) return;
        MinecraftServer s = p.level().getServer();
        if (s == null || !s.isSameThread()) return;
        int t = s.getTickCount();
        Rec r = LAST.get(p.getUUID());
        if (r != null && r.tick() == t) return;
        LAST.put(p.getUUID(), new Rec(t, p.getMainHandItem().copy()));
        if (!seenPacket) { seenPacket = true; LOG.info("Attribute Swap: slot hook is working."); }
    }

    private static Map<Holder<Attribute>, List<AttributeModifier>> mods(ItemStack st) {
        Map<Holder<Attribute>, List<AttributeModifier>> out = new LinkedHashMap<>();
        st.forEachModifier(EquipmentSlot.MAINHAND, (a, m) -> out.computeIfAbsent(a, k -> new ArrayList<>()).add(m));
        return out;
    }

    /** Runs an attack. If the player changed hotbar slot this very tick, the OLD item's attributes are used. */
    public static void around(ServerPlayer p, String tag, Runnable run) {
        if (!enabled) { run.run(); return; }
        MinecraftServer s = p.level().getServer();
        if (s != null && !s.isSameThread()) { run.run(); return; }
        Rec r = LAST.get(p.getUUID());
        ItemStack now = p.getMainHandItem();
        if (s == null || r == null || r.tick() != s.getTickCount() || ItemStack.matches(r.old(), now)) { run.run(); return; }

        if (swapLogs++ < 12) LOG.info("Attribute Swap applied on '{}' (old item: {}, new item: {})", tag, r.old().getItem(), now.getItem());
        if (fullCharge && net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(now.getItem()).toString().endsWith("_spear")) fillAttackBar(p);
        Map<Holder<Attribute>, List<AttributeModifier>> oldM = mods(r.old());
        Map<Holder<Attribute>, List<AttributeModifier>> newM = mods(now);
        Set<Holder<Attribute>> attrs = new LinkedHashSet<>(oldM.keySet());
        attrs.addAll(newM.keySet());

        Map<Holder<Attribute>, List<AttributeModifier>> before = new LinkedHashMap<>();
        for (Holder<Attribute> a : attrs) {
            AttributeInstance inst = p.getAttribute(a);
            if (inst == null) continue;
            before.put(a, new ArrayList<>(inst.getModifiers()));
            for (AttributeModifier m : newM.getOrDefault(a, List.of())) inst.removeModifier(m.id());
            for (AttributeModifier m : oldM.getOrDefault(a, List.of())) { inst.removeModifier(m.id()); inst.addTransientModifier(m); }
        }
        try {
            run.run();
        } finally {
            for (Map.Entry<Holder<Attribute>, List<AttributeModifier>> e : before.entrySet()) {
                AttributeInstance inst = p.getAttribute(e.getKey());
                if (inst == null) continue;
                for (AttributeModifier m : oldM.getOrDefault(e.getKey(), List.of())) inst.removeModifier(m.id());
                for (AttributeModifier m : newM.getOrDefault(e.getKey(), List.of())) inst.removeModifier(m.id());
                Set<Object> ids = new HashSet<>();
                for (AttributeModifier m : oldM.getOrDefault(e.getKey(), List.of())) ids.add(m.id());
                for (AttributeModifier m : newM.getOrDefault(e.getKey(), List.of())) ids.add(m.id());
                for (AttributeModifier m : e.getValue()) if (ids.contains(m.id()) && inst.getModifier(m.id()) == null) inst.addTransientModifier(m);
            }
        }
    }
}
