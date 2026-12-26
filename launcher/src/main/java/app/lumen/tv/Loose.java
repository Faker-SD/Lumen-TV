package app.lumen.tv;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Finding a setting by words that are only near its name: half a word, a slip of the keys, another word for the same
 * thing, in English or Spanish ("subtitulos amarilos", "volumen", "captions"). The phone and the PC match the same
 * way ({@code settings_search.dart}, {@code loose.dart}): a change here goes there too. Nothing of Android in it.
 */
final class Loose {
    private Loose() {
    }

    /** One thing to find: {@code name} counts most, {@code more} (its section, what it does, other names) less. */
    static final class Entry {
        final String id;
        final String[] name, more;

        Entry(String id, String name, String more) {
            this.id = id;
            this.name = words(name);
            this.more = words(more);
        }
    }

    /** Words for the same thing, in both languages, each line one meaning. */
    private static final String[] SAME = {
            "subtitle subtitles subtitulo subtitulos captions caption cc sub subs letra letras legendas untertitel",
            "color colour colores colours colors tint tinte tono white blanco yellow amarillo amarillos red rojo green verde blue azul orange naranja black negro",
            "size tamano grande pequeno big small bigger smaller larger grandor",
            "font letra letras tipografia fuente typeface text texto",
            "outline borde contorno edge border",
            "background fondo box caja",
            "position posicion height altura lugar",
            "audio sound sonido voz volume volumen speaker",
            "language languages idioma idiomas lengua lang spanish espanol english ingles",
            "picture imagen image pictures imagenes video",
            "wallpaper fondo pantalla photo photos foto fotos background",
            "remote control mando controlremoto",
            "button buttons boton botones key keys tecla teclas",
            "channel channels canal canales",
            "list lists lista listas playlist m3u xtream iptv sources source fuente fuentes",
            "guide guia epg schedule programacion",
            "movie movies film films pelicula peliculas series shows",
            "sport sports deporte deportes game games partido partidos juego juegos match",
            "team teams equipo equipos",
            "league leagues liga ligas competition competitions competicion competiciones",
            "score scores marcador marcadores resultado resultados",
            "update updates actualizar actualizacion actualizaciones version upgrade",
            "account cuenta login sign iniciar sesion user usuario",
            "profile profiles perfil perfiles kids ninos who quien",
            "weather clima tiempo temperature temperatura city ciudad",
            "clock reloj hora time hour",
            "hide hidden esconder escondido ocultar oculto ocultos",
            "show shown mostrar ver visible",
            "next siguiente proximo autoplay",
            "episode episodio episodes episodios chapter capitulo",
            "skip saltar intro outro recap",
            "start inicio startup arranque boot launch home pantalla",
            "restart reiniciar reboot",
            "delete remove borrar quitar eliminar uninstall desinstalar clear limpiar",
            "download downloads descarga descargas bajar offline",
            "quality calidad resolution resolucion 4k 1080p 720p hd",
            "addon addons add-on add-ons complemento complementos stremio extension",
            "poster posters caratula caratulas cover covers cartel portada portadas",
            "corner corners esquina esquinas rounded redondeado",
            "look aspecto apariencia appearance theme tema style estilo diseno layout",
            "row rows fila filas",
            "order orden ordenar sort arrange",
            "ads ad anuncios anuncio publicidad block bloquear dns shield",
            "phone telefono celular movil mobile iphone",
            "problem problema report informe reporte error bug issue fallo",
            "memory memoria slow lento speed velocidad fast rapido light ligero",
            "screensaver protector salvapantallas saver",
            "trailer trailers avance avances preview vista previa",
            "watching viendo continue continuar resume seguir",
            "backup respaldo copia save guardar restore restaurar",
            "notification notifications notificacion notificaciones alert alerts aviso avisos",
            "animation animations animacion animaciones motion movimiento",
            "on encender prender activar enable", "off apagar desactivar disable",
            "buffer bufer cortes stall freezing congela pausa",
            "surround dolby dts passthrough soundbar receiver barra",
            "rating ratings nota notas puntuacion calificacion imdb",
            "tab tabs bar pestana pestanas barra menu",
            "recording recordings record grabacion grabaciones grabar",
            "privacy privacidad private",
            "storage almacenamiento espacio cache",
            "history historial visto",
            "keyboard teclado shortcut shortcuts atajo atajos",
            "cast actores actor reparto elenco",
            "spoiler spoilers",
            "folder folders carpeta carpetas",
    };
    private static final Map<String, Set<String>> SYN = new HashMap<>();
    /** Words that say nothing about which setting. */
    private static final Set<String> SMALL = new HashSet<>(Arrays.asList("de", "del", "la", "el", "los", "las", "en", "un", "una", "y", "a", "al", "que", "con", "para", "por", "mi", "mis", "se",
            "the", "of", "to", "and", "in", "an", "my", "for", "is", "how", "como", "quiero", "cambiar", "change", "poner", "set", "ajuste", "ajustes", "setting", "settings", "todavia", "still"));

    static {
        for (String line : SAME) {
            Set<String> all = new HashSet<>(Arrays.asList(words(line)));
            for (String w : all) {
                if (!SYN.containsKey(w)) SYN.put(w, new HashSet<String>());
                SYN.get(w).addAll(all);
            }
        }
    }

    /** Small letters, no accents, split at anything that's neither letter nor digit. */
    static String[] words(String s) {
        if (s == null) return new String[0];
        String n = Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT).replace("add-on", "addon");
        List<String> out = new ArrayList<>();
        for (String w : n.split("[^\\p{L}\\p{N}]+")) if (!w.isEmpty()) out.add(w);
        return out.toArray(new String[0]);
    }

    /** The entries' ids nearest {@code query}, the nearest first; none when nothing comes near. */
    static List<String> find(List<Entry> all, String query, int most) {
        String[] asked = words(query);
        List<String> q = new ArrayList<>();
        for (String w : asked) if (!SMALL.contains(w)) q.add(w);
        if (q.isEmpty()) q.addAll(Arrays.asList(asked));
        if (q.isEmpty()) return new ArrayList<>();
        // a slip in a word that has others for it ("subtitlos"): the word meant, for its synonyms
        List<Set<String>> same = new ArrayList<>();
        for (String w : q) same.add(meant(w));
        final double[] score = new double[all.size()];
        List<Integer> hit = new ArrayList<>();
        double best = 0;
        for (int i = 0; i < all.size(); i++) {
            Entry e = all.get(i);
            double sum = 0, inName = 0;
            int missed = 0;
            for (int k = 0; k < q.size(); k++) {
                double n = near(q.get(k), same.get(k), e.name), m = 0.7 * near(q.get(k), same.get(k), e.more);
                double got = Math.max(n, m);
                if (got == 0) missed++;
                sum += got;
                inName += n;
            }
            double s = sum / q.size() * (missed == 0 ? 1 : 0.75);
            if (s <= 0.3) continue;
            // of two as near, the one whose name says little else ("Size" before "Size of the clock")
            score[i] = s + 0.12 * Math.min(1, inName / Math.max(1, e.name.length));
            best = Math.max(best, score[i]);
            hit.add(i);
        }
        final double floor = best * 0.55;
        Collections.sort(hit, (a, b) -> Double.compare(score[b], score[a]));
        List<String> out = new ArrayList<>();
        for (int i : hit) if (score[i] >= floor && out.size() < most) out.add(all.get(i).id);
        return out;
    }

    private static Set<String> meant(String w) {
        Set<String> s = SYN.get(w);
        if (s != null) return s;
        double best = 0;
        for (Map.Entry<String, Set<String>> e : SYN.entrySet()) {
            double n = one(w, e.getKey());
            if (n > best) {
                best = n;
                s = e.getValue();
            }
        }
        return best >= 0.6 ? s : Collections.<String>emptySet();
    }

    /** How near {@code w} comes to one of {@code in}: 1 the word itself, 0 none of them. */
    private static double near(String w, Set<String> same, String[] in) {
        double best = 0;
        for (String x : in) {
            best = Math.max(best, one(w, x));
            if (best == 1) return 1;
            if (same.contains(x)) best = Math.max(best, 0.8);
        }
        return best;
    }

    private static double one(String w, String x) {
        if (w.equals(x)) return 1;
        if (x.startsWith(w)) return w.length() >= 3 ? 0.92 : w.length() == 2 ? 0.7 : 0.4;
        if (w.length() >= 4 && x.length() >= 4 && w.startsWith(x)) return 0.8;
        if (w.length() >= 4 && x.contains(w)) return 0.75;
        if (w.length() < 4 || x.length() < 3) return 0;
        int may = w.length() >= 8 ? 2 : 1;
        int d = apart(w, x, may);
        // still being typed: against as much of the word as is there
        if (d > may && x.length() > w.length()) d = apart(w, x.substring(0, w.length()), may) + (w.length() < 6 ? 1 : 0);
        return d > may ? 0 : d == 1 ? 0.72 : 0.6;
    }

    /** Letters changed, missing, extra or swapped between the two; more than {@code most} says only that. */
    static int apart(String a, String b, int most) {
        if (Math.abs(a.length() - b.length()) > most) return most + 1;
        int[][] d = new int[a.length() + 1][b.length() + 1];
        for (int i = 0; i <= a.length(); i++) d[i][0] = i;
        for (int j = 0; j <= b.length(); j++) d[0][j] = j;
        for (int i = 1; i <= a.length(); i++) {
            for (int j = 1; j <= b.length(); j++) {
                int c = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                d[i][j] = Math.min(Math.min(d[i - 1][j] + 1, d[i][j - 1] + 1), d[i - 1][j - 1] + c);
                if (i > 1 && j > 1 && a.charAt(i - 1) == b.charAt(j - 2) && a.charAt(i - 2) == b.charAt(j - 1)) d[i][j] = Math.min(d[i][j], d[i - 2][j - 2] + 1);
            }
        }
        return d[a.length()][b.length()];
    }
}
