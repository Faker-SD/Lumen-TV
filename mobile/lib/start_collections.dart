import 'dart:convert';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:shared_preferences/shared_preferences.dart';
import 'package:url_launcher/url_launcher.dart';

import 'collections.dart';
import 'prefs.dart';
import 'ui.dart';

/// The collections Lumen starts with: Discover, Platform Streaming, Genres and Decades (the owner, 2026-12-26). They
/// show once there's a TMDB key, until someone makes the list their own by changing it; all of them taken off stays
/// so. The same file as the TV's, with Lumen's own covers (tools/collections/make.py).
class StartCollections {
  static List<Map<String, dynamic>> _list = [];
  static bool noteOff = false;

  static Future<void> load() async {
    final p = await SharedPreferences.getInstance();
    noteOff = p.getBool('col_start_note_off') ?? false;
    // read again each time: a folder changed for one person isn't the next one's start
    _list = await read();
  }

  /// A fresh copy, for a list about to be someone's own.
  static Future<List<Map<String, dynamic>>> read() async =>
      [for (final c in jsonDecode(await rootBundle.loadString('assets/collections/start.json')) as List) Map<String, dynamic>.from(c as Map)];

  static List<Map<String, dynamic>> get list => AppPrefs.i.tmdbKey.isEmpty ? const [] : _list;

  static Future<void> hideNote() async {
    noteOff = true;
    await (await SharedPreferences.getInstance()).setBool('col_start_note_off', true);
    Collections.i.touch();
  }
}

/// In Movies, for someone new with no TMDB key: one card saying what a free one brings.
class StartNote extends StatelessWidget {
  const StartNote({super.key});

  @override
  Widget build(BuildContext context) => Padding(
        padding: const EdgeInsets.fromLTRB(16, 20, 16, 4),
        child: ClipRRect(
          borderRadius: BorderRadius.circular(18),
          child: Stack(children: [
            Positioned.fill(child: Image.asset('assets/collections/top-shows.jpg', fit: BoxFit.cover)),
            const Positioned.fill(child: ColoredBox(color: Color(0xB3000000))),
            Padding(
              padding: const EdgeInsets.fromLTRB(18, 16, 6, 12),
              child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
                  const Expanded(child: Text('Discover, Netflix, genres and decades', style: TextStyle(fontSize: 18, fontWeight: FontWeight.w700))),
                  IconButton(tooltip: 'Don\'t show this again', icon: const Icon(Icons.close_rounded, size: 20), onPressed: StartCollections.hideNote),
                ]),
                const Padding(
                  padding: EdgeInsets.only(right: 12, bottom: 10),
                  child: Text('Four rows of ready collections. They need a free TMDB key of your own.', style: TextStyle(color: Colors.white70, height: 1.35)),
                ),
                FilledButton(onPressed: () => askTmdbKey(context), child: const Text('Add my free key')),
              ]),
            ),
          ]),
        ),
      );
}

/// The key, with how to get one; checked with TMDB before it's kept.
Future<void> askTmdbKey(BuildContext context) async {
  final box = TextEditingController();
  final k = await showDialog<String>(
    context: context,
    builder: (c) => AlertDialog(
      title: const Text('Your free TMDB key'),
      content: SingleChildScrollView(
        child: Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.start, children: [
          const Text('1. Make a free account at themoviedb.org\n2. Open Settings → API and ask for a key\n3. Copy the API key and paste it here', style: TextStyle(height: 1.5)),
          TextButton.icon(
            onPressed: () => launchUrl(Uri.parse('https://www.themoviedb.org/settings/api'), mode: LaunchMode.externalApplication),
            icon: const Icon(Icons.open_in_new_rounded, size: 18),
            label: const Text('Open TMDB'),
          ),
          TextField(controller: box, autocorrect: false, decoration: const InputDecoration(hintText: 'Paste your TMDB key')),
        ]),
      ),
      actions: [
        TextButton(onPressed: () => Navigator.pop(c), child: const Text('Cancel')),
        TextButton(onPressed: () => Navigator.pop(c, box.text.trim()), child: const Text('Save')),
      ],
    ),
  );
  if (k == null || k.isEmpty || !context.mounted) return;
  if (!await tmdbWorks(k)) {
    if (context.mounted) toast(context, 'TMDB didn\'t take that key', icon: Icons.error_outline_rounded);
    return;
  }
  await AppPrefs.i.setTmdbKey(k);
  if (context.mounted) toast(context, 'Your collections are ready');
}
