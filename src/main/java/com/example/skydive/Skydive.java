package com.example.skydive;

import java.util.*;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.*;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.network.*;
import net.minecraftforge.network.simple.SimpleChannel;
import net.minecraftforge.registries.*;
import top.theillusivec4.curios.api.CuriosApi;

@Mod(Skydive.ID)
public class Skydive {
    public static final String ID = "skydive";
    static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, ID);
    static final RegistryObject<Item> PARACHUTE =
            ITEMS.register("parachute", () -> new Item(new Item.Properties().stacksTo(1)));
    static final int FALL = 1, CHUTE = 2;
    static final Map<UUID, Integer> OPEN = new HashMap<>(); // server
    static final Map<UUID, Integer> CLIENT_OPEN = new HashMap<>();
    static final SimpleChannel NET = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(ID, "main"), () -> "1", "1"::equals, "1"::equals);

    public Skydive() {
        var bus = FMLJavaModLoadingContext.get().getModEventBus();
        ITEMS.register(bus);
        bus.addListener((BuildCreativeModeTabContentsEvent e) -> {
            if (e.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) e.accept(PARACHUTE);
        });
        NET.registerMessage(0, Pull.class, (m, b) -> b.writeBoolean(m.chute), b -> new Pull(b.readBoolean()), Skydive::onPull);
        NET.registerMessage(1, Sync.class, Sync::write, Sync::read, Skydive::onSync);
        MinecraftForge.EVENT_BUS.addListener(this::tick);
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.StartTracking e) -> {
            if (e.getTarget() instanceof Player p && OPEN.containsKey(p.getUUID()))
                NET.send(PacketDistributor.PLAYER.with(() -> (ServerPlayer) e.getEntity()), new Sync(p.getUUID(), OPEN.get(p.getUUID())));
        });
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> OPEN.remove(e.getEntity().getUUID()));
    }

    record Pull(boolean chute) {}
    record Sync(UUID id, int state) {
        void write(FriendlyByteBuf b) { b.writeUUID(id); b.writeInt(state); }
        static Sync read(FriendlyByteBuf b) { return new Sync(b.readUUID(), b.readInt()); }
    }

    static boolean canFly(Player p) {
        return p.isAlive() && !p.onGround() && !p.isInWater() && !p.isPassenger()
                && !p.isFallFlying() && !p.getAbilities().flying
                && CuriosApi.getCuriosInventory(p).resolve()
                        .flatMap(h -> h.findFirstCurio(PARACHUTE.get())).isPresent();
    }

    static void setState(ServerPlayer p, int state) {
        if (state == 0) OPEN.remove(p.getUUID()); else OPEN.put(p.getUUID(), state);
        NET.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> p), new Sync(p.getUUID(), state));
    }

    static void onPull(Pull m, Supplier<NetworkEvent.Context> c) {
        c.get().enqueueWork(() -> {
            ServerPlayer p = c.get().getSender();
            if (p == null || !canFly(p)) return;
            int now = OPEN.getOrDefault(p.getUUID(), 0);
            if (m.chute) setState(p, now == CHUTE ? FALL : CHUTE);   // pull / cut away
            else if (now != CHUTE) setState(p, now == FALL ? 0 : FALL); // skydive on / off
        });
        c.get().setPacketHandled(true);
    }

    static void onSync(Sync m, Supplier<NetworkEvent.Context> c) {
        c.get().enqueueWork(() -> { if (m.state > 0) CLIENT_OPEN.put(m.id, m.state); else CLIENT_OPEN.remove(m.id); });
        c.get().setPacketHandled(true);
    }

    void tick(TickEvent.PlayerTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        Player p = e.player;
        boolean client = p.level().isClientSide;
        int state = (client ? CLIENT_OPEN : OPEN).getOrDefault(p.getUUID(), 0);
        if (state == 0) return;
        if (!client && !canFly(p)) { setState((ServerPlayer) p, 0); return; }
        p.resetFallDistance();
        if (client && p.isLocalPlayer()) steer(p, state == CHUTE);
    }

    static void steer(Player p, boolean chute) {
        float yaw = p.getYRot() * ((float) Math.PI / 180), f = p.zza, side = p.xxa;
        double forward = chute ? 0.35 + 0.25 * f : 0.8 * f;
        double left = (chute ? 0.2 : 0.6) * side;
        double x = -Math.sin(yaw) * forward + Math.cos(yaw) * left;
        double z = Math.cos(yaw) * forward + Math.sin(yaw) * left;
        Vec3 v = p.getDeltaMovement();
        double y = chute ? -0.15 - 0.1 * f                  // W dives, S brakes
                : Math.max(v.y, -0.9 - 0.6 * Math.max(f, 0)); // W dives faster
        p.setDeltaMovement(v.x + (x - v.x) * 0.25, y, v.z + (z - v.z) * 0.25);
    }
}
