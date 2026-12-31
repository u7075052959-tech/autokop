package pl.boxpvp;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

public class AutoKop implements ClientModInitializer {
    // Jedna klatka nagrania = 1 tick (1/20 sekundy)
    // cel = blok kopany w tej klatce (albo null), punkt = gdzie celowal gracz
    private record Klatka(boolean[] klawisze, float yaw, float pitch, BlockPos cel, Vec3 punkt, Vec3 poz,
                          net.minecraft.world.level.block.Block blok) {}

    private final List<Klatka> nagranie = new ArrayList<>();
    private boolean nagrywa = false, odtwarza = false;
    private int pozycja = 0;
    private boolean widzialem = false; // czy blok-cel juz sie pojawil
    private int czekam = 0;            // ile tickow stoimy przy celu
    private int idzie = 0;             // ile tickow idziemy do jednego punktu
    private BlockPos ostatniCel = null;
    private net.minecraft.world.level.block.Block ostatniBlok = null;

    private static double odleglosc(Minecraft mc, Vec3 p) {
        return Math.hypot(p.x - mc.player.getX(), p.z - mc.player.getZ());
    }

    private static KeyMapping klawisz(String nazwa, int kod) {
        return KeyBindingHelper.registerKeyBinding(new KeyMapping(
            nazwa, InputConstants.Type.KEYSYM, kod, KeyMapping.Category.MISC));
    }

    private static KeyMapping[] sterowanie(Minecraft mc) {
        var o = mc.options;
        return new KeyMapping[] {o.keyUp, o.keyDown, o.keyLeft, o.keyRight,
            o.keyJump, o.keyShift, o.keySprint, o.keyAttack};
    }

    private static void pusc(Minecraft mc) {
        for (KeyMapping k : sterowanie(mc)) k.setDown(false);
    }

    private static void msg(Minecraft mc, String tekst) {
        mc.player.displayClientMessage(Component.literal(tekst), true);
    }

    @Override
    public void onInitializeClient() {
        KeyMapping nagraj = klawisz("AutoKop: nagrywaj", GLFW.GLFW_KEY_R);
        KeyMapping graj = klawisz("AutoKop: odtwarzaj", GLFW.GLFW_KEY_K);

        // Odtwarzanie: ustawiamy klawisze na poczatku ticka
        ClientTickEvents.START_CLIENT_TICK.register(mc -> {
            if (!odtwarza || mc.player == null || mc.screen != null) return;
            KeyMapping[] s = sterowanie(mc);
            // Kopanie trzymane caly czas, niezaleznie od nagrania
            mc.options.keyAttack.setDown(true);
            // Bez nagranej trasy bot tylko stoi i kopie
            if (nagranie.isEmpty()) return;
            Klatka k = nagranie.get(pozycja);
            // Pomijamy punkty, w ktorych juz jestesmy
            for (int n = 0; n < 10 && k.cel() == null && !k.klawisze()[4]
                    && odleglosc(mc, k.poz()) <= 0.35; n++) {
                pozycja = (pozycja + 1) % nagranie.size();
                k = nagranie.get(pozycja);
                idzie = 0;
            }
            for (int i = 0; i < s.length - 1; i++) s[i].setDown(false);
            double dist = odleglosc(mc, k.poz());
            if (dist > 0.35 && czekam == 0) {
                // Obracamy sie w strone zapisanego miejsca i idziemy do niego
                double dx = k.poz().x - mc.player.getX(), dz = k.poz().z - mc.player.getZ();
                mc.player.setYRot((float) Math.toDegrees(Math.atan2(-dx, dz)));
                mc.player.setXRot(k.pitch());
                s[0].setDown(true);
                s[4].setDown(k.klawisze()[4] || k.poz().y > mc.player.getY() + 0.5
                    || mc.player.horizontalCollision); // podskok, gdy cos blokuje
                // Blisko celu skradamy sie, zeby go nie przeskoczyc
                s[5].setDown(k.klawisze()[5] || (k.cel() != null && dist < 0.8));
                s[6].setDown(k.klawisze()[6] && dist > 1);
                if (++idzie > 100) { // nie da sie dojsc, pomijamy punkt
                    pozycja = (pozycja + 1) % nagranie.size();
                    idzie = 0;
                }
                return;
            }
            idzie = 0;
            if (k.cel() != null) {
                // Stoimy i kopiemy, az blok zniknie (max 15 s)
                s[5].setDown(k.klawisze()[5]);
                mc.player.lookAt(EntityAnchorArgument.Anchor.EYES,
                    k.punkt().lerp(Vec3.atCenterOf(k.cel()), 0.3));
                var stan = mc.level.getBlockState(k.cel());
                // Wykopane = na tym miejscu nie ma juz bloku z nagrania
                boolean pelny = stan.is(k.blok());
                if (pelny) widzialem = true;
                czekam++;
                if ((widzialem && !pelny) || czekam > 300) {
                    // Pomijamy reszte klatek z tym samym blokiem
                    for (int n = 0; n < nagranie.size()
                            && k.cel().equals(nagranie.get(pozycja).cel()); n++) {
                        pozycja = (pozycja + 1) % nagranie.size();
                    }
                    widzialem = false;
                    czekam = 0;
                }
                return;
            }
            s[4].setDown(k.klawisze()[4]);
            s[5].setDown(k.klawisze()[5]);
            mc.player.setYRot(k.yaw());
            mc.player.setXRot(k.pitch());
            pozycja = (pozycja + 1) % nagranie.size();
        });

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (mc.player == null || !mc.player.isAlive()) {
                if (odtwarza) pusc(mc);
                odtwarza = false;
                nagrywa = false;
                return;
            }
            while (nagraj.consumeClick()) {
                if (odtwarza) { odtwarza = false; pusc(mc); }
                nagrywa = !nagrywa;
                if (nagrywa) { nagranie.clear(); ostatniCel = null; ostatniBlok = null; }
                msg(mc, nagrywa ? "Nagrywanie..." : "Nagrano " + nagranie.size() / 20 + " s");
            }
            while (graj.consumeClick()) {
                if (odtwarza) { odtwarza = false; pusc(mc); }
                else if (!nagrywa) { odtwarza = true; pozycja = 0; widzialem = false; czekam = 0; idzie = 0; }
                msg(mc, "Odtwarzanie: " + (odtwarza ? "WL" : "WYL"));
            }
            if (nagrywa && mc.screen == null) {
                KeyMapping[] s = sterowanie(mc);
                boolean[] stan = new boolean[s.length];
                for (int i = 0; i < s.length; i++) stan[i] = s[i].isDown();
                BlockPos cel = null;
                Vec3 punkt = null;
                if (mc.options.keyAttack.isDown() && mc.hitResult instanceof BlockHitResult hit
                        && hit.getType() == HitResult.Type.BLOCK) {
                    var blok = mc.level.getBlockState(hit.getBlockPos());
                    if (!blok.isAir() && !blok.is(Blocks.BEDROCK)) {
                        // Ignorujemy blok zastepczy, ktory serwer stawia po wykopaniu
                        if (!hit.getBlockPos().equals(ostatniCel) || blok.is(ostatniBlok)) {
                            cel = hit.getBlockPos().immutable();
                            punkt = hit.getLocation();
                            ostatniCel = cel;
                            ostatniBlok = blok.getBlock();
                        }
                    }
                }
                nagranie.add(new Klatka(stan, mc.player.getYRot(), mc.player.getXRot(), cel, punkt,
                    mc.player.position(),
                    cel == null ? null : ostatniBlok));
            }
        });
    }
}
