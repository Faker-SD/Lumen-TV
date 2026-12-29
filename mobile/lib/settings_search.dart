import 'package:flutter/material.dart';

import 'account_page.dart';
import 'addons_page.dart';
import 'collections.dart';
import 'downloads.dart';
import 'found_row.dart';
import 'jellyfin_page.dart';
import 'lights_page.dart';
import 'lists_page.dart';
import 'live_edit.dart';
import 'live_more.dart';
import 'look_preview.dart';
import 'looks.dart';
import 'loose.dart';
import 'notes.dart';
import 'pair_page.dart';
import 'play_prefs.dart';
import 'problems.dart';
import 'check_page.dart';
import 'settings.dart';
import 'sports.dart';
import 'subs_settings.dart';
import 'ui.dart';

/// The pages settings live on: where they are, said as the way there, and how each opens.
enum SettingsPlace {
  main('Settings'),
  account('Lumen account'),
  home('Home'),
  sports('Sports'),
  leagues('Sports › Sports and leagues'),
  teams('Sports › Your teams'),
  live('Live TV'),
  liveLook('Live TV › Look'),
  lists('Live TV › Your lists'),
  guides('Live TV › Guides'),
  channels('Live TV › Edit channels'),
  hidden('Live TV › Hidden'),
  movies('Movies'),
  looks('The app › Appearance and layout'),
  addons('Movies › Add-ons'),
  collections('Movies › Collections'),
  player('Movies › Player'),
  audio('Movies › Audio'),
  subtitles('Movies › Subtitles'),
  downloads('Movies › Downloads'),
  jellyfin('Jellyfin'),
  lights('Lights'),
  app('The app'),
  tv('The app › Sign in your TV'),
  notes('The app › Notifications'),
  check('Check Lumen'),
  problems('Problem reports');

  const SettingsPlace(this.way);
  final String way;

  Widget get page => switch (this) {
        main => const SettingsPage(pushed: true),
        account => const AccountPage(),
        home => const SettingsPage(section: 'home'),
        sports => const SettingsPage(section: 'sports'),
        leagues => const ChoosePage(),
        teams => const TeamsPage(),
        live => const SettingsPage(section: 'live'),
        liveLook => const LiveLookPage(),
        lists => const ListsPage(),
        guides => const GuidesPage(),
        channels => const EditChannelsPage(),
        hidden => const HiddenPage(),
        movies => const SettingsPage(section: 'movies'),
        looks => const LooksPage(),
        addons => const AddonsPage(),
        collections => const CollectionsPage(),
        player => const PlayerSettingsPage(),
        audio => const AudioSettingsPage(),
        subtitles => const SubtitlesSettingsPage(),
        downloads => const DownloadsPage(),
        jellyfin => const JellyfinSettingsPage(),
        lights => const LightsPage(),
        app => const SettingsPage(section: 'app'),
        tv => const ScanTvPage(),
        notes => const NotesPage(),
        check => const CheckPage(),
        problems => const ProblemsPage(),
      };
}

/// Every setting: its name as its page writes it, then what else it's called, in Spanish and in English. One added to
/// a page goes here too (`settings_search_test.dart` checks the names against the pages).
const settingsIndex = <SettingsPlace, Map<String, String>>{
  SettingsPlace.main: {
    'Home': 'inicio pantalla principal filas',
    'Sports': 'deportes partidos',
    'Live TV': 'television en vivo canales',
    'Movies': 'peliculas series',
    'The app': 'aplicacion telefono general',
  },
  SettingsPlace.account: {'Lumen account': 'cuenta iniciar sesion sincronizar dispositivos sign in out sync devices'},
  SettingsPlace.home: {
    'Look': 'aspecto diseno cine hub classic inicio',
    'Rows': 'filas orden mover esconder home rows order',
    'Featured': 'destacado titulo grande spotlight',
    'Add a row from Movies': 'anadir agregar fila catalogo coleccion',
    'Resume at once': 'reanudar seguir directo continuar viendo',
  },
  SettingsPlace.sports: {
    'Live scores': 'marcadores resultados spoiler esconder',
    'Open a game\'s add-on at once': 'abrir complemento partido directo',
    'Highlights': 'resumenes mejores jugadas youtube clave key goles',
    'How games show': 'aspecto tarjetas lista tablero cards board featured look',
    'Removed channels': 'canales quitados recuperar traer bring back',
  },
  SettingsPlace.lights: {'Lights': 'luces apagar bajar pelicula alexa voice monkey lutron philips hue wiz lifx govee focos lamparas dim smart home hora'},
  SettingsPlace.leagues: {'Sports and leagues': 'deportes ligas competiciones orden prender apagar'},
  SettingsPlace.teams: {'Your teams': 'mis equipos favoritos seguir follow'},
  SettingsPlace.live: {
    'Use my lists': 'usar listas apagar iptv only add-ons',
    'What\'s on now': 'que dan ahora guia programa',
    'Adult categories': 'adultos categorias',
  },
  SettingsPlace.liveLook: {
    'The countries': 'paises banderas flags tiles pills aspecto',
    'The channels': 'canales tarjetas lista cards grid cuadricula',
  },
  SettingsPlace.lists: {'Your lists': 'listas m3u xtream iptv anadir agregar servidor playlist add'},
  SettingsPlace.guides: {'Guides': 'guias epg xmltv programacion'},
  SettingsPlace.channels: {'Edit channels': 'editar canales paises carpetas folders countries apagar'},
  SettingsPlace.hidden: {'Hidden': 'canales ocultos escondidos mostrar hidden channels'},
  SettingsPlace.movies: {
    'Movies tab': 'pestana peliculas mostrar esconder',
    'Rows and their order': 'filas orden catalogos mover',
    'Movies from your IPTV': 'peliculas del iptv vod',
    'Use add-ons in Movies': 'usar complementos peliculas',
    'Subtitles from OpenSubtitles': 'subtitulos gratis opensubtitles',
    'Languages of your IPTV\'s movies': 'idiomas peliculas iptv',
    'Ratings · MDBList': 'notas calificaciones clave key imdb rotten tomatoes metacritic',
    'Pictures and details · TMDB': 'imagenes detalles clave key tmdb logos',
    'Posters': 'continuar viendo caratulas tarjetas anchas wide cards',
    'Play at once': 'reproducir directo continuar viendo reanudar resume',
    'Download size': 'descargas calidad tamano 4k 1080p quality',
    'Downloads from': 'descargas debrid real-debrid servicio',
  },
  SettingsPlace.looks: {
    'Lumen\'s colour': 'color de la app acento naranja accent color tint',
    'Text size': 'tamano de letra texto grande font',
    'Pure black': 'negro puro oled fondo oscuro dark',
    'Glass bar': 'barra de vidrio transparente cristal',
    'Corners': 'esquinas redondeadas posters',
    'Poster size': 'tamano de caratulas posters grandes',
    'Continue watching size': 'tamano continuar viendo',
    'Continue watching wide': 'continuar viendo ancho',
    'Names under posters': 'nombres titulos bajo las caratulas',
    'Ratings on posters': 'notas calificacion en las caratulas',
    'Trailers & videos': 'avances pagina de la pelicula',
    'Cast': 'actores reparto elenco',
    'You might like': 'recomendaciones parecidas similar',
    'Recent searches': 'busquedas recientes historial',
  },
  SettingsPlace.addons: {'Add-ons': 'complementos stremio instalar install'},
  SettingsPlace.collections: {'Collections': 'colecciones carpetas nuvio folders'},
  SettingsPlace.player: {
    'Next episode by itself': 'siguiente episodio automatico autoplay',
    'Are you still watching?': 'sigues viendo dormido sleep',
    'Your add-on first': 'complemento primero fuente preferida source',
    'Resolutions': 'resolucion calidad 4k 1080p 720p quality',
    'Largest file': 'tamano maximo archivo gb',
    'Smallest file first': 'archivo mas pequeno primero',
    'Most per resolution': 'maximo por calidad fuentes',
    'Next episode card': 'tarjeta siguiente episodio segundos',
    'Intro and outro': 'saltar intro final creditos resumen skip recap credits',
    'Double tap': 'doble toque adelantar atrasar segundos seek',
    'Show the title\'s logo': 'logo de la pelicula',
    'Loading picture': 'imagen cargando',
    'Player buttons': 'botones del reproductor barra controles',
  },
  SettingsPlace.audio: {
    'Preferred audio language': 'idioma del audio espanol ingles doblaje sonido dub sound',
    'Second choice': 'segundo idioma audio',
    'Third choice': 'tercer idioma audio',
    'Night mode button': 'modo noche volumen bajo voces',
  },
  SettingsPlace.subtitles: {
    'Preferred language': 'idioma de los subtitulos espanol ingles',
    'Use forced subtitles': 'subtitulos forzados letreros signs',
    'Only preferred languages': 'solo mi idioma subtitulos',
    'Languages shown': 'idiomas que salen lista subtitulos',
    'Most per language': 'maximo por idioma subtitulos',
    'Font': 'letra fuente tipografia subtitulos',
    'Bold': 'negrita gruesa letra subtitulos',
    'Size': 'tamano letra subtitulos grande',
    'Colour': 'color amarillo blanco subtitulos yellow white color',
    'Background': 'fondo caja negra subtitulos box',
    'Outline': 'contorno borde subtitulos edge',
    'Outline colour': 'color del contorno borde subtitulos',
    'Outline blur': 'borde borroso suave subtitulos',
    'Drop shadow': 'sombra subtitulos shadow',
    'Height on the screen': 'posicion altura subir bajar subtitulos position',
    'Reset the look': 'restablecer subtitulos como al principio',
  },
  SettingsPlace.downloads: {'Downloads': 'descargas bajar guardadas offline sin internet'},
  SettingsPlace.jellyfin: {'Jellyfin': 'servidor propio emby server'},
  SettingsPlace.app: {
    'Set it up again': 'configurar de nuevo bienvenida asistente welcome setup',
    'Bottom bar': 'barra de abajo botones orden pestanas tabs',
    'Watch party': 'ver juntos fiesta codigo',
    '12-hour clock': 'reloj hora 12 24 am pm',
    'Check for updates': 'buscar actualizaciones version nueva',
    'New versions first': 'versiones nuevas primero prueba antes beta early test',
    'Add Lumen to Feather': 'feather instalar',
    'Remove everything from this phone': 'borrar todo eliminar reset delete',
  },
  SettingsPlace.tv: {'Sign in your TV': 'conectar la tele codigo qr escanear scan'},
  SettingsPlace.check: {'Check Lumen': 'revisar comprobar que falla internet no funciona lista addon test diagnose'},
  SettingsPlace.problems: {'Send report': 'enviar reporte problema error fallo bug ayuda help problem reports'},
  SettingsPlace.notes: {
    'New episodes': 'notificaciones avisos episodios nuevos notifications',
    'Your teams\' games': 'notificaciones avisos partidos equipos',
  },
};

final _all = [
  for (final p in settingsIndex.entries)
    for (final e in p.value.entries) LooseEntry((p.key, e.key), e.key, '${e.value} ${p.key.way}'),
];

/// The settings nearest [query], the nearest first: where each is, and its name.
List<(SettingsPlace, String)> findSettings(String query) => looseFind(_all, query);

/// Settings' magnifier: any word, even half of it or misspelt, in English or Spanish, and the closest settings; a tap
/// opens the page with that row lit (the owner, 2026-12-25).
class SettingsSearchPage extends StatefulWidget {
  const SettingsSearchPage({super.key});
  @override
  State<SettingsSearchPage> createState() => _SettingsSearchPageState();
}

class _SettingsSearchPageState extends State<SettingsSearchPage> {
  final _text = TextEditingController();

  @override
  void dispose() {
    _text.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final asked = _text.text.trim().isNotEmpty;
    final hits = findSettings(_text.text);
    return Scaffold(
      backgroundColor: Ink2.page,
      appBar: AppBar(
        backgroundColor: Ink2.bar,
        titleSpacing: 0,
        title: TextField(
          controller: _text,
          autofocus: true,
          autocorrect: false,
          textInputAction: TextInputAction.search,
          onChanged: (_) => setState(() {}),
          decoration: const InputDecoration(border: InputBorder.none, hintText: 'Search Settings'),
        ),
        actions: [
          if (_text.text.isNotEmpty) IconButton(tooltip: 'Clear', icon: const Icon(Icons.close_rounded), onPressed: () => setState(_text.clear)),
        ],
      ),
      body: hits.isEmpty
          ? Padding(
              padding: const EdgeInsets.fromLTRB(20, 24, 20, 0),
              child: Text(asked ? 'Nothing like that. Try another word.' : 'Any word will do, even half of it, in English or Spanish.', style: const TextStyle(color: Ink2.soft, fontSize: 15)),
            )
          : ListView(keyboardDismissBehavior: ScrollViewKeyboardDismissBehavior.onDrag, padding: const EdgeInsets.only(bottom: 40), children: [
              for (final (place, name) in hits)
                ListTile(
                  title: Text(name, style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w600)),
                  subtitle: Text(place.way, style: const TextStyle(color: Ink2.soft)),
                  trailing: const Icon(Icons.chevron_right_rounded, color: Colors.white38),
                  onTap: () {
                    FocusManager.instance.primaryFocus?.unfocus();
                    Navigator.of(context).push(MaterialPageRoute(builder: (_) => FoundRow(label: name, light: Ink2.accent, child: place.page)));
                  },
                ),
            ]),
    );
  }
}
