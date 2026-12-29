package dev.paypop;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.List;
import java.util.regex.Pattern;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;

public class PayPop implements ClientModInitializer {
    enum Fx { SPARKS, BUBBLES, FOUNTAIN, RAIN, BILLS, RINGS, SPIRAL, FIREWORKS, BEAMS, VORTEX, EVERYTHING }
    // lowest amount, name, title, colour, effect, particles, duration in ms
    record Tier(double min, String name, int rgb, Fx fx, int n, int ms) {}
    static final Tier[] TIERS = {
        new Tier(0,     "1k",        0x55FF55, Fx.SPARKS,     12, 2000),
        new Tier(1e4,   "10k",   0x99FF66, Fx.BUBBLES,    20, 2200),
        new Tier(1e5,   "100k",       0x66FFCC, Fx.FOUNTAIN,   30, 2400),
        new Tier(5e5,   "500k",     0x55DDFF, Fx.RINGS,       3, 2500),
        new Tier(1e6,   "1m",        0x55AAFF, Fx.RAIN,       45, 2700),
        new Tier(5e6,   "5m",       0x8888FF, Fx.SPIRAL,     60, 2900),
        new Tier(1e7,   "10m",      0x66DD66, Fx.BILLS,      25, 3100),
        new Tier(2.5e7, "25m",         0xFFEE66, Fx.FOUNTAIN,   90, 3300),
        new Tier(5e7,   "50m",      0xFFD700, Fx.FIREWORKS,   4, 3800),
        new Tier(1e8,   "100m",    0xFFBB00, Fx.BEAMS,      12, 4000),
        new Tier(2.5e8, "250m",         0xFF9900, Fx.BILLS,      70, 4200),
        new Tier(5e8,   "500m",       0xFF7700, Fx.FIREWORKS,   7, 4500),
        new Tier(1e9,   "1b",    0xFF55FF, Fx.VORTEX,    160, 5000),
        new Tier(1e10,  "10b",         0xBB55FF, Fx.BEAMS,      24, 5400),
        new Tier(5e10,  "50b",    0x55FFFF, Fx.RAIN,      300, 5800),
        new Tier(1e11,  "100b",    0xFFFFFF, Fx.SPIRAL,    250, 6200),
        new Tier(5e11,  "500b", 0xFF4488, Fx.FIREWORKS,  12, 6600),
        new Tier(1e12,  "1t",  0xFF3333, Fx.EVERYTHING, 220, 8000),
    };

    private record Pay(String who, double amount, Tier tier) {}
    private final ArrayDeque<Pay> queue = new ArrayDeque<>();
    private Pay current;
    private long start;
    private List<Pattern> patterns;

    @Override
    public void onInitializeClient() {
        patterns = loadPatterns();
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            PayParser.Payment p = PayParser.parse(message.getString(), patterns);
            if (p != null && p.amount() > 0) add(p.name(), p.amount());
        });
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("paypop", "popup"), this::draw);
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, access) -> {
            var root = ClientCommandManager.literal("paytest");
            for (Tier t : TIERS) {
                double v = t.min() == 0 ? 1e3 : t.min();
                root.then(ClientCommandManager.literal(t.name()).executes(c -> { add(me(), v); return 1; }));
            }
            root.then(ClientCommandManager.literal("all").executes(c -> {
                for (Tier t : TIERS) add(me(), t.min() == 0 ? 1e3 : t.min());
                return 1;
            }));
            dispatcher.register(root);
        });
    }

    /** config/paypop.txt: one regex per line, {amount} marks the money. */
    private static List<Pattern> loadPatterns() {
        Path file = FabricLoader.getInstance().getConfigDir().resolve("paypop-v2.txt");
        try {
            if (!Files.exists(file)) Files.write(file, PayParser.DEFAULTS);
            return PayParser.compile(Files.readAllLines(file).stream().filter(s -> !s.isBlank()).toList());
        } catch (IOException | IllegalArgumentException e) {
            System.err.println("[PayPop] bad config, using defaults: " + e.getMessage());
            return PayParser.compile(PayParser.DEFAULTS);
        }
    }

    private static String me() {
        return Minecraft.getInstance().getUser().getName();
    }

    private void add(String who, double amount) {
        Tier tier = TIERS[0];
        for (Tier t : TIERS) if (amount >= t.min()) tier = t;
        if (queue.size() < 20) queue.add(new Pay(who, amount, tier));
    }

    private static String money(double v) {
        String[] units = {"", "K", "M", "B", "T"};
        int i = 0;
        while (v >= 1000 && i < 4) { v /= 1000; i++; }
        return "$" + new java.text.DecimalFormat("#,##0.##").format(v) + units[i];
    }

    private void draw(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (current == null) {
            current = queue.poll();
            if (current == null) return;
            start = System.currentTimeMillis();
            double v = current.amount();
            play(SoundEvents.EXPERIENCE_ORB_PICKUP, 1f);
            if (v >= 1e6) play(SoundEvents.PLAYER_LEVELUP, 1f);
            if (v >= 5e7) play(SoundEvents.FIREWORK_ROCKET_LARGE_BLAST, 1f);
            if (v >= 5e8) play(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1f);
            if (v >= 1e9) {
                play(SoundEvents.TOTEM_USE, 1f);
                mc.gameRenderer.displayItemActivation(new ItemStack(Items.TOTEM_OF_UNDYING));
            }
            if (v >= 1e11) play(SoundEvents.LIGHTNING_BOLT_THUNDER, 1f);
        }
        Tier t = current.tier();
        float age = System.currentTimeMillis() - start;
        float life = age / t.ms();
        if (life >= 1) { current = null; return; }

        int w = g.guiWidth(), h = g.guiHeight();
        float fade = Math.min(1f, (1 - life) * 4);
        int alpha = Math.max(5, (int) (255 * fade)) << 24;
        boolean crazy = current.amount() >= 1e12;
        int rgb = crazy ? java.awt.Color.HSBtoRGB(age / 800f, 0.8f, 1f) & 0xFFFFFF : t.rgb();

        // screen edge glow for 500M and up
        if (current.amount() >= 5e8) {
            for (int i = 0; i < 6; i++) {
                int c = ((int) (60 * fade * (6 - i) / 6) << 24) | rgb;
                g.fill(0, i * 4, w, i * 4 + 4, c);
                g.fill(0, h - i * 4 - 4, w, h - i * 4, c);
            }
        }
        if (t.fx() == Fx.EVERYTHING) {
            for (Fx fx : new Fx[]{Fx.BEAMS, Fx.RINGS, Fx.RAIN, Fx.VORTEX, Fx.FIREWORKS, Fx.BILLS})
                effect(g, fx, fx == Fx.FIREWORKS ? 10 : fx == Fx.BEAMS ? 24 : t.n(), age, alpha, rgb, true);
        } else {
            effect(g, t.fx(), t.n(), age, alpha, rgb, false);
        }
        double v = current.amount();
        // white flash on arrival
        if (v >= 5e7 && age < 300)
            g.fill(0, 0, w, h, ((int) (170 * (1 - age / 300)) << 24) | 0xFFFFFF);
        // Vincent Vanilla theme: end crystals and maces raining down
        if (v >= 1e6) {
            int items = v >= 1e9 ? 40 : v >= 5e7 ? 22 : 10;
            for (int i = 0; i < items; i++) {
                int x = (int) (((i * 0.618) % 1) * w);
                int y = (int) (((age / (1500f + (i % 5) * 300) + (i * 0.381f) % 1f) % 1f) * (h + 32)) - 16;
                g.renderItem(new ItemStack(i % 4 == 0 ? Items.MACE : Items.END_CRYSTAL), x, y);
            }
        }
        // lightning strikes for 100B and up
        if (v >= 1e11 && (int) (age / 140) % 5 == 0) {
            java.util.Random rnd = new java.util.Random((long) (age / 700));
            for (int bolt = 0; bolt < 2; bolt++) {
                int x = rnd.nextInt(Math.max(1, w));
                for (int y = 0; y < h * 0.8; y += 8) {
                    x += rnd.nextInt(17) - 8;
                    g.fill(x, y, x + 3, y + 9, alpha | 0xDDEEFF);
                }
            }
        }

        float pop = Math.min(1f, age / 350f);
        float bounce = pop + 0.45f * (float) Math.sin(pop * Math.PI);
        float shake = v >= 1e9 && age < 1500 ? (float) Math.sin(age / 18f) * 5 : 0;
        float scale = (1.1f + Math.min(1.6f, (float) Math.log10(Math.max(1, v / 1000)) * 0.18f)) * bounce;
        // amount counts up
        double progress = Math.min(1.0, age / 1200.0);
        String amount = money(progress >= 1 ? v : v * (1 - Math.pow(1 - progress, 3)));

        g.pose().pushMatrix();
        g.pose().translate(w / 2f + shake, h / 3f);
        g.pose().scale(scale, scale);
        int half = Math.max(62, mc.font.width(current.who()) / 2 + 14);
        g.fill(-half - 2, -16, half + 2, 30, alpha | rgb);
        g.fill(-half, -14, half, 28, ((int) (225 * fade) << 24) | 0x100818);
        // payer's head (crystal if they are not in the tab list)
        var info = mc.getConnection() == null ? null : mc.getConnection().getPlayerInfo(current.who());
        g.fill(-18, -48, 18, -12, alpha | rgb);
        if (info != null) PlayerFaceRenderer.draw(g, info.getSkin(), -16, -46, 32);
        else {
            g.pose().pushMatrix();
            g.pose().translate(-16, -46);
            g.pose().scale(2f, 2f);
            g.renderItem(new ItemStack(Items.END_CRYSTAL), 0, 0);
            g.pose().popMatrix();
        }
        g.drawCenteredString(mc.font, current.who(), 0, -8, alpha | 0xFFFFFF);
        g.pose().pushMatrix();
        g.pose().translate(0, 4);
        g.pose().scale(1.7f, 1.7f);
        g.drawCenteredString(mc.font, amount, 0, 0, alpha | rgb);
        g.pose().popMatrix();
        g.drawCenteredString(mc.font, "VINCENT VANILLA", 0, 20, alpha | 0xB070FF);
        g.pose().popMatrix();

        // timer bar
        g.fill(w / 2 - 60, h - 70, w / 2 - 60 + (int) (120 * (1 - life)), h - 67, alpha | rgb);
    }

    private static void play(net.minecraft.sounds.SoundEvent sound, float pitch) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, 1f));
    }

    private static void dot(GuiGraphics g, double x, double y, int w, int h, int colour) {
        g.fill((int) x, (int) y, (int) x + w, (int) y + h, colour);
    }

    private void effect(GuiGraphics g, Fx fx, int n, float age, int alpha, int rgb, boolean rainbow) {
        int w = g.guiWidth(), h = g.guiHeight();
        double cx = w / 2.0, cy = h / 3.0, sec = age / 1000.0;
        for (int i = 0; i < n; i++) {
            double r = (i * 0.6180339) % 1, r2 = (i * 0.7548776) % 1, angle = r * Math.PI * 2;
            int c = alpha | (rainbow ? java.awt.Color.HSBtoRGB((float) (r + sec), 0.8f, 1f) & 0xFFFFFF : rgb);
            int size = 2 + i % 3;
            switch (fx) {
                case SPARKS -> { // burst outwards
                    double d = sec * (40 + 80 * r2);
                    dot(g, cx + Math.cos(angle) * d, cy + Math.sin(angle) * d, 2, 2, c);
                }
                case BUBBLES -> // float up
                    dot(g, r * w + Math.sin(sec * 3 + i) * 8, h - sec * (50 + 90 * r2), size + 1, size + 1, c);
                case FOUNTAIN -> { // shoot up from the bottom and fall
                    double t = (sec + r2 * 1.2) % 1.6;
                    dot(g, cx + (r - 0.5) * w * 0.7 * t, h - h * 1.3 * t + h * 0.85 * t * t, size, size, c);
                }
                case RAIN -> dot(g, r * w, ((sec / (0.9 + r2) + r2) % 1) * (h + 20) - 10, size, size + 2, c);
                case BILLS -> { // fluttering banknotes
                    double y = ((sec / (1.6 + r2) + r2) % 1) * (h + 20) - 10;
                    int bw = 2 + (int) (Math.abs(Math.sin(sec * 4 + i)) * 10);
                    double x = r * w + Math.sin(sec * 2 + i) * 20;
                    dot(g, x, y, bw, 6, alpha | 0x2E8B3A);
                    dot(g, x + bw / 2 - 1, y + 2, 2, 2, alpha | 0xB8F5B0);
                }
                case RINGS -> { // shockwaves
                    double d = ((sec * 0.8 + (double) i / n) % 1) * w * 0.45;
                    for (int k = 0; k < 90; k++)
                        dot(g, cx + Math.cos(k * Math.PI / 45) * d, cy + Math.sin(k * Math.PI / 45) * d, 2, 2, c);
                }
                case SPIRAL -> {
                    double a = i * 0.35 + sec * 3, d = 15 + i * (w * 0.45 / n);
                    dot(g, cx + Math.cos(a) * d, cy + Math.sin(a) * d * 0.6, size, size, c);
                }
                case FIREWORKS -> {
                    double t = (sec + i * 0.37) % 1.4;
                    double x = w * (0.1 + 0.8 * r), y = h * (0.15 + 0.5 * r2);
                    int fc = alpha | (java.awt.Color.HSBtoRGB((float) r, 0.7f, 1f) & 0xFFFFFF);
                    for (int k = 0; k < 24; k++)
                        dot(g, x + Math.cos(k * Math.PI / 12) * t * 55, y + Math.sin(k * Math.PI / 12) * t * 55 + t * t * 20, 2, 2, fc);
                }
                case BEAMS -> { // rotating light rays
                    g.pose().pushMatrix();
                    g.pose().translate((float) cx, (float) cy);
                    g.pose().rotate((float) (Math.PI * 2 * i / n + sec * 0.6));
                    g.fill(30, -2, w, 2, (c & 0xFFFFFF) | ((alpha >>> 24) / 4 << 24));
                    g.pose().popMatrix();
                }
                case VORTEX -> { // sucked into the middle
                    double t = (sec * 0.5 + r2) % 1, d = (1 - t) * w * 0.6, a = angle + t * 8;
                    dot(g, cx + Math.cos(a) * d, cy + Math.sin(a) * d, size, size, c);
                }
                default -> {}
            }
        }
    }
}
