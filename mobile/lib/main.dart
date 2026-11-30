import 'package:flutter/material.dart';
import 'package:media_kit/media_kit.dart';

import 'downloads.dart';
import 'home.dart';
import 'store.dart';
import 'ui.dart';

Future<void> main() async {
  WidgetsFlutterBinding.ensureInitialized();
  MediaKit.ensureInitialized();
  await Store.i.load();
  await Downloads.i.start();
  runApp(const LumenApp());
}

class LumenApp extends StatelessWidget {
  const LumenApp({super.key});
  @override
  Widget build(BuildContext context) {
    return MaterialApp(
      title: 'Lumen',
      debugShowCheckedModeBanner: false,
      theme: ThemeData(
        brightness: Brightness.dark,
        scaffoldBackgroundColor: Ink2.bg,
        colorScheme: const ColorScheme.dark(primary: Colors.white, secondary: Ink2.accent, surface: Ink2.bg),
        useMaterial3: true,
      ),
      home: const Shell(),
    );
  }
}

/// Movies, Live TV, Sports, Downloads and Settings: a bar at the bottom on the phone, a rail at the left on the iPad.
class Shell extends StatefulWidget {
  const Shell({super.key});
  @override
  State<Shell> createState() => _ShellState();
}

class _ShellState extends State<Shell> {
  int at = 0;
  static const tabs = [
    [Icons.movie_outlined, 'Movies'],
    [Icons.live_tv_outlined, 'Live TV'],
    [Icons.sports_soccer_outlined, 'Sports'],
    [Icons.search_rounded, 'Search'],
    [Icons.download_outlined, 'Downloads'],
    [Icons.settings_outlined, 'Settings'],
  ];

  Widget _page(int i) {
    switch (i) {
      case 0:
        return const MoviesPage();
      case 1:
        return const _Soon('Live TV', 'Your channel lists, with flags and the guide, come in the next version.');
      case 2:
        return const _Soon('Sports', 'Today\'s games and where to watch them come after Live TV.');
      case 3:
        return const SearchPage();
      case 4:
        return const DownloadsPage();
      default:
        return const SettingsPage();
    }
  }

  @override
  Widget build(BuildContext context) {
    final wide = MediaQuery.of(context).size.width > 700;
    final body = IndexedStack(index: at, children: [for (var i = 0; i < tabs.length; i++) _page(i)]);
    if (wide) {
      return Scaffold(
        body: Row(children: [
          NavigationRail(
            backgroundColor: Colors.black,
            selectedIndex: at,
            labelType: NavigationRailLabelType.all,
            onDestinationSelected: (i) => setState(() => at = i),
            destinations: [for (final t in tabs) NavigationRailDestination(icon: Icon(t[0] as IconData), label: Text(t[1] as String))],
          ),
          Expanded(child: body),
        ]),
      );
    }
    return Scaffold(
      body: body,
      bottomNavigationBar: NavigationBar(
        backgroundColor: Colors.black,
        selectedIndex: at,
        labelBehavior: NavigationDestinationLabelBehavior.onlyShowSelected,
        onDestinationSelected: (i) => setState(() => at = i),
        destinations: [for (final t in tabs) NavigationDestination(icon: Icon(t[0] as IconData), label: t[1] as String)],
      ),
    );
  }
}

class _Soon extends StatelessWidget {
  final String title, text;
  const _Soon(this.title, this.text);
  @override
  Widget build(BuildContext context) => Scaffold(
        backgroundColor: Ink2.bg,
        body: SafeArea(
          child: Padding(
            padding: const EdgeInsets.all(24),
            child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              Text(title, style: const TextStyle(fontSize: 30, fontWeight: FontWeight.w800)),
              const SizedBox(height: 12),
              Text(text, style: const TextStyle(color: Ink2.soft)),
            ]),
          ),
        ),
      );
}

/// The add-ons: Cinemeta's catalogs at first; a sources add-on added by its address.
class SettingsPage extends StatefulWidget {
  const SettingsPage({super.key});
  @override
  State<SettingsPage> createState() => _SettingsPageState();
}

class _SettingsPageState extends State<SettingsPage> {
  final field = TextEditingController();
  bool busy = false;

  Future<void> _add() async {
    if (field.text.trim().isEmpty) return;
    setState(() => busy = true);
    final err = await Store.i.addAddon(field.text);
    if (!mounted) return;
    setState(() => busy = false);
    if (err == null) field.clear();
    ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(err ?? 'Added')));
  }

  @override
  Widget build(BuildContext context) {
    return ListenableBuilder(
      listenable: Store.i,
      builder: (context, _) => Scaffold(
        backgroundColor: Ink2.bg,
        body: SafeArea(
          child: ListView(padding: const EdgeInsets.all(20), children: [
            const Text('Settings', style: TextStyle(fontSize: 30, fontWeight: FontWeight.w800)),
            const SizedBox(height: 18),
            const Text('Add-ons', style: TextStyle(fontSize: 18, fontWeight: FontWeight.w700)),
            const SizedBox(height: 4),
            const Text('Where the rows, the details and the sources come from. Paste an add-on\'s address (…/manifest.json).', style: TextStyle(color: Ink2.soft)),
            const SizedBox(height: 10),
            Row(children: [
              Expanded(child: TextField(controller: field, decoration: const InputDecoration(hintText: 'https://…/manifest.json', filled: true), onSubmitted: (_) => _add())),
              const SizedBox(width: 10),
              busy ? const CircularProgressIndicator() : FilledButton(onPressed: _add, child: const Text('Add')),
            ]),
            const SizedBox(height: 10),
            for (final a in Store.i.addons)
              ListTile(
                contentPadding: EdgeInsets.zero,
                title: Text(a.name),
                subtitle: Text([if (a.catalogs.isNotEmpty) '${a.catalogs.length} rows', ...a.resources].join(' · ')),
                trailing: IconButton(icon: const Icon(Icons.delete_outline_rounded), onPressed: () => Store.i.removeAddon(a)),
              ),
          ]),
        ),
      ),
    );
  }
}
