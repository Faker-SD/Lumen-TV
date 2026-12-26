package app.lumen.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

/** Settings' search: words only near a setting's name still find it. */
public class LooseTest {
    private static final List<Loose.Entry> ALL = Arrays.asList(
            new Loose.Entry("font", "Fuente de subtítulos Subtitle font", "Subtítulos"),
            new Loose.Entry("size", "Tamaño de subtítulos Subtitle size", "Subtítulos"),
            new Loose.Entry("color", "Color de subtítulos Subtitle color", "Subtítulos"),
            new Loose.Entry("outline", "Color del contorno Outline color", "Subtítulos"),
            new Loose.Entry("ads", "Bloquear anuncios Block ads", "Esta tele"),
            new Loose.Entry("wall", "Fondo de pantalla Wallpaper", "General"),
            new Loose.Entry("upd", "Actualizaciones Updates", "Lumen"));

    @Test
    public void slipsHalvesOtherWordsAndBothLanguages() {
        String[][] asked = {{"tamano subtitlos", "size"}, {"subtitulos amarilos", "color"}, {"captions font", "font"}, {"contrno", "outline"}, {"bloq", "ads"},
                {"anunsios", "ads"}, {"wallpaper", "wall"}, {"actualisar", "upd"}, {"tamaño letra", "size"}};
        for (String[] q : asked) assertEquals(q[0], q[1], Loose.find(ALL, q[0], 5).get(0));
        assertTrue(Loose.find(ALL, "zzzz", 5).isEmpty());
        assertTrue(Loose.find(ALL, " ", 5).isEmpty());
    }
}
