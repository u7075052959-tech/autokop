package pl.boxpvp;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

public class AutoKop implements ClientModInitializer {
    // Jedna klatka nagrania = 1 tick (1/20 sekundy)
    private record Klatka(boolean[] klawisze, float yaw, float pitch) {}

    private final List<Klatka> nagranie = new ArrayList<>();
    private boolean nagrywa = false, odtwarza = false;
    private int pozycja = 0;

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
            // Ostatni klawisz to atak - jego nie nadpisujemy nagraniem
            for (int i = 0; i < s.length - 1; i++) s[i].setDown(k.klawisze()[i]);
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
                if (nagrywa) nagranie.clear();
                msg(mc, nagrywa ? "Nagrywanie..." : "Nagrano " + nagranie.size() / 20 + " s");
            }
            while (graj.consumeClick()) {
                if (odtwarza) { odtwarza = false; pusc(mc); }
                else if (!nagrywa) { odtwarza = true; pozycja = 0; }
                msg(mc, "Odtwarzanie: " + (odtwarza ? "WL" : "WYL"));
            }
            if (nagrywa && mc.screen == null) {
                KeyMapping[] s = sterowanie(mc);
                boolean[] stan = new boolean[s.length];
                for (int i = 0; i < s.length; i++) stan[i] = s[i].isDown();
                nagranie.add(new Klatka(stan, mc.player.getYRot(), mc.player.getXRot()));
            }
        });
    }
}
