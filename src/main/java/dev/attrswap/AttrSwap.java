package dev.attrswap;

import net.fabricmc.api.ModInitializer;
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

    @Override
    public void onInitialize() {
        LOG.info("Attribute Swap loaded.");
    }

    /** Called when a hotbar-slot packet arrives (server thread only). */
    public static void note(ServerPlayer p) {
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
    public static void around(ServerPlayer p, Runnable run) {
        MinecraftServer s = p.level().getServer();
        Rec r = LAST.get(p.getUUID());
        ItemStack now = p.getMainHandItem();
        if (s == null || r == null || r.tick() != s.getTickCount() || ItemStack.matches(r.old(), now)) { run.run(); return; }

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
