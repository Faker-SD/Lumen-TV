# Lumen TV

Un launcher tranquilo para Android TV, Google TV y Fire TV, con **add-ons de Stremio / Nuvio** y **TV en vivo por listas M3U** integrados.

Basado en [Aura](https://github.com/cookedzera/aura-tv) (MIT). Todo lo de Aura sigue ahí: mosaicos de cristal sobre fotos que siguen al sol, Control Center, perfiles, salvapantallas, bloqueo de anuncios, envío desde el teléfono.

## Pestañas del inicio

Arriba del inicio: **All apps · Live TV · Sports · Movies**.

| Pestaña | Qué muestra |
|---|---|
| **All apps** | Tus apps, como siempre. |
| **Live TV** | Tus canales (lista M3U o cuenta **Xtream**) como mosaicos: favoritos primero y luego el resto. *Todos los canales* abre la guía por grupos. Mantén OK sobre un canal para hacerlo favorito. Mientras ves uno, Arriba/Abajo cambian de canal. |
| **Sports** | Los partidos de hoy (NFL, NBA, MLB, NHL, Liga MX, MLS, Premier, LaLiga, Champions…) del marcador público de ESPN, los que están en juego con **LIVE** y el marcador. Al elegir uno, Lumen busca en tu lista el canal que lo pasa. Debajo, tus canales de deportes. |
| **Movies** | Pósters de los catálogos de tus add-ons de Stremio/Nuvio, y *Buscar*. Un póster abre su ficha y sus fuentes. |

Mantener OK sobre Live TV, Sports o Movies abre su pantalla completa. Para volver a las pestañas de categorías de apps (Música, Juegos…), apaga *Ajustes → Pantalla de inicio → Play*.

**Desde Vesper:** en *Add-ons*, *Importar desde Vesper* inicia sesión con tu cuenta de Vesper (en la TV o desde el teléfono con el código QR) y trae tus listas de TV en vivo (M3U y Xtream) y los add-ons del perfil que elijas. Lee la cuenta una sola vez, no escribe nada en ella y no guarda tu contraseña de Vesper. Las cuentas de Nuvio no se pueden leer: su servidor no es público.

**Xtream:** en *Add-ons → Listas*, *Añadir Xtream* pide servidor, usuario y contraseña (también desde el teléfono con el código QR). La contraseña se guarda solo en la TV; las direcciones de los canales, que la llevan dentro, se arman al momento de reproducir y nunca se guardan ni se muestran.

## Lo nuevo: Play

Un mosaico **Play** en el inicio (justo después de *Watch*) abre una pantalla con cuatro secciones:

| Sección | Qué hace |
|---|---|
| **Descubrir** | Los catálogos de tus add-ons, una fila cada uno. Cinemeta (catálogo de películas y series de Stremio) viene instalado. |
| **Buscar** | Busca en todos los catálogos que aceptan búsqueda. |
| **TV en vivo** | Tus listas M3U/M3U8 por grupos, con favoritos. Mientras ves un canal, **Arriba/Abajo** (o CH+/CH−) cambian de canal. |
| **Add-ons** | Instala add-ons por su dirección `…/manifest.json` (o un enlace `stremio://`), añade listas M3U y elige el reproductor. |

Abrir un título muestra su ficha (temporadas y episodios en las series) y luego **todas las fuentes** que encontraron tus add-ons:

- **Enlaces directos** (HLS, DASH, TS, MP4, MKV, los de add-ons con debrid): se reproducen en el reproductor integrado, ExoPlayer (Media3, el de Nuvio), o en otra app (VLC, MX Player, Just Player). Se elige en *Add-ons → Reproductor*. Como en Vesper, si la imagen se queda quieta 12 segundos o se cae la conexión, se reconecta solo.
- **Torrents**: se abren en Stremio o en una app de torrents (Play no descarga torrents por sí mismo).
- **YouTube / enlaces web**: se abren en su app.
- Si tienes **Stremio** o **Nuvio** instalados, la ficha ofrece abrirlos.

**Desde el teléfono:** en *Add-ons*, *Desde el teléfono* muestra un código QR. Escanéalo, pega la dirección de un add-on o de una lista M3U y llega a la TV. Misma Wi-Fi, sin apps.

Mantén **OK** (o pulsa **Menú**) sobre un canal para marcarlo como favorito. En el reproductor, **Menú** abre lo que se está viendo en otra app.

Add-ons, listas y favoritos se guardan por perfil. Los perfiles infantiles no muestran Play. Se puede apagar en *Ajustes → Pantalla de inicio → Play*, o manteniendo OK sobre su mosaico.

> Nuvio usa los mismos add-ons de Stremio, así que funcionan tal cual. Los *plugins* propios de Nuvio (scrapers en JavaScript) no están soportados.

## Compilar

Sin Gradle: el SDK de Android directamente (aapt2 → javac → d8 → apksigner).

- **Windows:** `.\tools\build.ps1` → `launcher\Lumen.apk`
- **Linux / macOS:** `tools/build.sh 1 1.0` (código de versión, nombre) → `launcher/Lumen.apk`

Necesitas `ANDROID_HOME` con build-tools y una plataforma instaladas, y un JDK 11+. Tests: `mvn -f tests/pom.xml test` después de compilar.

## Publicar actualizaciones en GitHub

La app busca actualizaciones en las *releases* del repositorio indicado en `launcher/src/main/java/app/lumen/tv/Brand.java` (`OWNER` / `REPO`).

1. **Pon tu usuario de GitHub** (una vez):
   ```
   python tools/rebrand.py --name "Lumen" --package app.lumen.tv --owner Faker-SD --repo lumen-tv
   ```
   El mismo script sirve para cambiar el nombre o el paquete más adelante.
2. **Crea tu clave de firma** (una vez, y guárdala bien: todas las actualizaciones deben ir firmadas con ella):
   ```
   keytool -genkeypair -keystore app.keystore -alias app -keyalg RSA -keysize 2048 -validity 10000
   ```
3. En GitHub → *Settings → Secrets and variables → Actions*, añade `KEYSTORE_B64` (`base64 -w0 app.keystore`), `KEYSTORE_PASS`, `KEY_ALIAS` (`app`) y `KEY_PASS`.
4. **Para cada versión:** `git tag v1.1 && git push --tags`. El workflow `.github/workflows/release.yml` compila, firma y publica la release con el APK. Las TVs la ven en *Ajustes → Actualizaciones*.

## Instalar en la TV

1. Instala **Downloader** (de AFTVnews) desde la tienda de tu TV.
2. Ábrelo, escribe el código **`2553018`** y pulsa **Go**. Siempre baja la versión más nueva.
3. Si el código no carga, escribe la dirección: `github.com/Faker-SD/Lumen-TV/releases/latest/download/Lumen.apk`

En Google TV / Fire TV, la bienvenida guía la configuración por depuración USB, como en Aura.

## Licencia

MIT. Ver [LICENSE](LICENSE); se conserva el aviso del proyecto original.
